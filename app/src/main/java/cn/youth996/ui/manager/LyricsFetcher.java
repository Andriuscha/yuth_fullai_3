package cn.youth996.ui.manager;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Онлайн-поиск текстов песен: запрос LRC по «название + исполнитель + длительность».
 * Приоритет отдан открытой базе LRCLIB (актуально для Яндекс Музыки, VK, Spotify, YouTube Music и др.),
 * с резервным поиском в NetEase / QQ Music. Результаты кэшируются локально.
 */
public class LyricsFetcher {
    private static final String TAG = "LyricsFetcher";
    private static final String USER_AGENT = "YouthDesktop/1.0.0 (Android)";
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int READ_TIMEOUT_MS = 4000;

    private static final String LRCLIB_BASE = "https://lrclib.net/api";
    private static final String NETEASE_SEARCH = "https://music.163.com/api/search/get";
    private static final String NETEASE_LYRIC = "https://music.163.com/api/song/lyric";
    private static final String QQ_SEARCH =
            "https://c.y.qq.com/soso/fcgi-bin/client_search_cp";
    private static final String QQ_LYRIC =
            "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg";
    private static final String QISHUI_SHARE =
            "https://music.douyin.com/qishui/share/track";

    private static final Pattern LRC_TAG_PATTERN =
            Pattern.compile("\\[\\d+:\\d+(?:[.:]\\d+)?\\]");

    private static final Map<String, String> NETEASE_HEADERS;
    private static final Map<String, String> QQ_HEADERS;

    static {
        Map<String, String> headers = new HashMap<>();
        headers.put("Referer", "https://music.163.com/");
        headers.put("User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
        NETEASE_HEADERS = Collections.unmodifiableMap(headers);

        Map<String, String> qqHeaders = new HashMap<>();
        qqHeaders.put("Referer", "https://y.qq.com/");
        qqHeaders.put("User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
        QQ_HEADERS = Collections.unmodifiableMap(qqHeaders);
    }

    private final File cacheDir;

    public LyricsFetcher(Context context) {
        File dir = new File(context.getCacheDir(), "lyrics");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        cacheDir = dir;
    }

    /**
     * Поиск текста песни. Возвращает текст LRC или null, с кэшированием на диске.
     *
     * @param pkg     пакет плеера
     * @param mediaId MEDIA_ID из MediaSession (track_id в Qishui Music)
     */
    public String fetch(String pkg, String mediaId, String title,
                        String artist, long durationMs) {
        if (title == null || title.trim().isEmpty()) {
            return null;
        }
        boolean qishui = "com.luna.music".equals(pkg)
                && mediaId != null && !mediaId.isEmpty();
        boolean neteaseApp = isNetEasePackage(pkg);
        boolean qqApp = isQQMusicPackage(pkg);
        String cacheKey = qishui ? "qishui:" + mediaId
                : title + "|" + (artist == null ? "" : artist);
        String cached = readCache(cacheKey);
        if (cached != null) {
            return cached.isEmpty() ? null : cached;
        }

        String primaryArtist = firstArtist(artist);
        String lrc = null;
        boolean triedLrclib = false;
        boolean triedNetease = false;
        boolean triedQQ = false;

        // Для китайских плееров проверяем сначала их собственные источники,
        // для всех остальных (Яндекс Музыка, VK, Spotify, AIMP и т.д.) — сначала LRCLIB
        if (qishui) {
            lrc = fetchFromQishui(mediaId);
            if (lrc != null) {
                Log.i(TAG, "Текст найден в Qishui: " + mediaId);
            }
        } else if (neteaseApp) {
            lrc = fetchFromNetEase(title, primaryArtist, durationMs);
            triedNetease = true;
            if (lrc != null) {
                Log.i(TAG, "Текст найден в NetEase: " + title);
            }
        } else if (qqApp) {
            lrc = fetchFromQQ(title, primaryArtist, durationMs);
            triedQQ = true;
            if (lrc != null) {
                Log.i(TAG, "Текст найден в QQ Music: " + title);
            }
        } else {
            lrc = fetchFromLrclib(title, primaryArtist, durationMs);
            triedLrclib = true;
            if (lrc != null) {
                Log.i(TAG, "Текст найден в LRCLIB: " + title);
            }
        }

        if (lrc == null && !triedLrclib) {
            lrc = fetchFromLrclib(title, primaryArtist, durationMs);
            if (lrc != null) {
                Log.i(TAG, "Текст найден в LRCLIB: " + title);
            }
        }
        if (lrc == null && !triedNetease) {
            lrc = fetchFromNetEase(title, primaryArtist, durationMs);
            if (lrc != null) {
                Log.i(TAG, "Текст найден в NetEase: " + title);
            }
        }
        if (lrc == null && !triedQQ) {
            lrc = fetchFromQQ(title, primaryArtist, durationMs);
            if (lrc != null) {
                Log.i(TAG, "Текст найден в QQ Music: " + title);
            }
        }

        if (lrc != null) {
            writeCache(cacheKey, lrc);
        }
        return lrc;
    }

    // ==================== Qishui Music ====================

    private String fetchFromQishui(String trackId) {
        try {
            String url = QISHUI_SHARE + "?track_id=" + enc(trackId) + "&auto_play_bgm=1";
            String html = httpGet(url, null);
            String json = extractBalancedJson(html, "_ROUTER_DATA");
            if (json == null) {
                return null;
            }
            JSONObject root = new JSONObject(json);
            JSONObject loader = root.optJSONObject("loaderData");
            JSONObject page = loader == null ? null : loader.optJSONObject("track_page");
            JSONObject audio = page == null ? null : page.optJSONObject("audioWithLyricsOption");
            JSONObject lyrics = audio == null ? null : audio.optJSONObject("lyrics");
            JSONArray sentences = lyrics == null ? null : lyrics.optJSONArray("sentences");
            if (sentences == null) {
                return null;
            }

            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < sentences.length(); i++) {
                JSONObject sentence = sentences.optJSONObject(i);
                if (sentence == null) {
                    continue;
                }
                long startMs = sentence.optLong("startMs", -1);
                String text = optString(sentence, "text");
                if (startMs < 0 || text == null) {
                    continue;
                }
                text = text.trim();
                if (text.isEmpty()) {
                    continue;
                }
                sb.append('[').append(formatLrcTime(startMs)).append(']')
                        .append(text).append('\n');
            }
            String lrc = sb.toString();
            return isLrc(lrc) ? lrc : null;
        } catch (Exception e) {
            Log.w(TAG, "Ошибка получения текста Qishui: " + e.getMessage());
            return null;
        }
    }

    /**
     * Извлекает полный JSON _ROUTER_DATA = {...} из HTML страницы шаринга,
     * учитывая баланс скобок и строковые литералы.
     */
    private String extractBalancedJson(String html, String marker) {
        if (html == null) {
            return null;
        }
        int markerIndex = html.indexOf(marker);
        if (markerIndex < 0) {
            return null;
        }
        int start = html.indexOf('{', markerIndex);
        if (start < 0) {
            return null;
        }
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < html.length(); i++) {
            char c = html.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return html.substring(start, i + 1);
                }
            }
        }
        return null;
    }

    private String formatLrcTime(long ms) {
        long minutes = ms / 60000;
        long seconds = (ms % 60000) / 1000;
        long millis = ms % 1000;
        return String.format(Locale.ROOT, "%02d:%02d.%03d", minutes, seconds, millis);
    }

    // ==================== QQ Music ====================

    private String fetchFromQQ(String title, String artist, long durationMs) {
        try {
            String keyword = (artist == null || artist.isEmpty()) ? title : title + " " + artist;
            String searchUrl = QQ_SEARCH + "?format=json&p=1&n=10&cr=1&g_tk=5381&w="
                    + enc(keyword);
            JSONObject searchResult = getJson(searchUrl, QQ_HEADERS);
            JSONObject data = searchResult == null
                    ? null : searchResult.optJSONObject("data");
            JSONObject songObj = data == null ? null : data.optJSONObject("song");
            JSONArray songs = songObj == null ? null : songObj.optJSONArray("list");
            String songMid = pickBestQQSong(songs, title, artist, durationMs);
            if (songMid == null) {
                return null;
            }

            String lyricUrl = QQ_LYRIC + "?songmid=" + enc(songMid)
                    + "&format=json&nobase64=1&g_tk=5381";
            JSONObject lyricObj = getJson(lyricUrl, QQ_HEADERS);
            String lyric = optString(lyricObj, "lyric");
            if (isLrc(lyric)) {
                return lyric;
            }
            // Отдельные методы игнорируют nobase64 и возвращают Base64-строку
            if (lyric != null && !lyric.isEmpty()) {
                try {
                    String decoded = new String(
                            android.util.Base64.decode(lyric, android.util.Base64.DEFAULT),
                            StandardCharsets.UTF_8);
                    return isLrc(decoded) ? decoded : null;
                } catch (Exception ignored) {
                }
            }
            return null;
        } catch (Exception e) {
            Log.w(TAG, "Ошибка получения текста QQ Music: " + e.getMessage());
            return null;
        }
    }

    private String pickBestQQSong(JSONArray songs, String title,
                                  String artist, long durationMs) {
        if (songs == null) {
            return null;
        }
        String bestMid = null;
        int bestScore = 0;
        for (int i = 0; i < songs.length(); i++) {
            JSONObject song = songs.optJSONObject(i);
            if (song == null) {
                continue;
            }
            String songName = optString(song, "songname");
            String itemArtist = joinQQSingerNames(song.optJSONArray("singer"));
            boolean titleMatch = similarTitle(songName, title);
            boolean titleExact = exactTitle(songName, title);
            boolean artistMatch = artistMatches(itemArtist, artist);
            if (!titleExact && !artistMatch) {
                continue;
            }
            int score = 0;
            if (titleMatch) {
                score += 2;
            }
            if (artistMatch) {
                score += 2;
            }
            long intervalSec = song.optLong("interval", 0);
            if (durationMs > 0 && intervalSec > 0) {
                long diff = Math.abs(intervalSec * 1000 - durationMs);
                if (diff <= 5000) {
                    score += 2;
                } else if (diff <= 15000) {
                    score += 1;
                }
            }
            if (i == 0) {
                score += 1;
            }
            if (score > bestScore) {
                bestScore = score;
                bestMid = optString(song, "songmid");
            }
        }
        return bestScore >= 2 ? bestMid : null;
    }

    private String joinQQSingerNames(JSONArray singers) {
        if (singers == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < singers.length(); i++) {
            JSONObject item = singers.optJSONObject(i);
            String name = item == null ? null : optString(item, "name");
            if (name != null && !name.isEmpty()) {
                if (sb.length() > 0) {
                    sb.append('/');
                }
                sb.append(name);
            }
        }
        return sb.toString();
    }

    // ==================== LRCLIB ====================

    private String fetchFromLrclib(String title, String artist, long durationMs) {
        // LRCLIB в некоторых сетях бывает медленным — ограничиваем таймаут во избежание долгого ожидания
        long deadline = System.currentTimeMillis() + 6000;
        try {
            StringBuilder url = new StringBuilder(LRCLIB_BASE)
                    .append("/get?track_name=").append(enc(title));
            if (artist != null && !artist.isEmpty()) {
                url.append("&artist_name=").append(enc(artist));
            }
            if (durationMs > 0) {
                url.append("&duration=").append(durationMs / 1000);
            }
            String synced = optString(getJson(url.toString()), "syncedLyrics");
            if (isLrc(synced)) {
                return synced;
            }
        } catch (Exception e) {
            Log.w(TAG, "Ошибка LRCLIB get: " + e.getMessage());
        }

        if (System.currentTimeMillis() > deadline) {
            return null;
        }

        try {
            StringBuilder url = new StringBuilder(LRCLIB_BASE)
                    .append("/search?track_name=").append(enc(title));
            if (artist != null && !artist.isEmpty()) {
                url.append("&artist_name=").append(enc(artist));
            }
            String lrc = pickBestLrclib(getJsonArray(url.toString()), title, artist, durationMs);
            if (lrc != null) {
                return lrc;
            }
        } catch (Exception e) {
            Log.w(TAG, "Ошибка LRCLIB search: " + e.getMessage());
        }

        if (System.currentTimeMillis() > deadline) {
            return null;
        }

        try {
            String url = LRCLIB_BASE + "/search?q=" + enc(title);
            return pickBestLrclib(getJsonArray(url), title, artist, durationMs);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка LRCLIB q-поиска: " + e.getMessage());
        }
        return null;
    }

    private String pickBestLrclib(JSONArray results, String title, String artist, long durationMs) {
        if (results == null) {
            return null;
        }
        String best = null;
        int bestScore = 0;
        for (int i = 0; i < results.length(); i++) {
            JSONObject item = results.optJSONObject(i);
            String synced = optString(item, "syncedLyrics");
            if (!isLrc(synced)) {
                continue;
            }
            String trackName = optString(item, "trackName");
            String itemArtist = optString(item, "artistName");
            boolean titleMatch = similarTitle(trackName, title);
            boolean titleExact = exactTitle(trackName, title);
            boolean artistMatch = artistMatches(itemArtist, artist);
            if (!titleExact && !artistMatch) {
                continue;
            }
            int score = 0;
            if (titleMatch) {
                score += 2;
            }
            if (artistMatch) {
                score += 1;
            }
            double durationSec = item == null ? 0 : item.optDouble("duration", 0);
            if (durationMs > 0 && durationSec > 0) {
                long diff = Math.abs((long) (durationSec * 1000) - durationMs);
                if (diff <= 5000) {
                    score += 2;
                } else if (diff <= 15000) {
                    score += 1;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = synced;
            }
        }
        return bestScore > 0 ? best : null;
    }

    // ==================== NetEase Cloud Music ====================

    private String fetchFromNetEase(String title, String artist, long durationMs) {
        try {
            String keyword = (artist == null || artist.isEmpty()) ? title : title + " " + artist;
            String searchUrl = NETEASE_SEARCH + "?s=" + enc(keyword)
                    + "&type=1&limit=10&offset=0";
            JSONObject searchResult = getJson(searchUrl, NETEASE_HEADERS);
            JSONObject result = searchResult == null ? null : searchResult.optJSONObject("result");
            JSONArray songs = result == null ? null : result.optJSONArray("songs");
            long songId = pickBestNetEaseSong(songs, title, artist, durationMs);
            if (songId <= 0) {
                return null;
            }

            String lyricUrl = NETEASE_LYRIC + "?id=" + songId + "&lv=-1&kv=-1&tv=-1";
            JSONObject lyricObj = getJson(lyricUrl, NETEASE_HEADERS);
            JSONObject lrc = lyricObj == null ? null : lyricObj.optJSONObject("lrc");
            String lyric = optString(lrc, "lyric");
            return isLrc(lyric) ? lyric : null;
        } catch (Exception e) {
            Log.w(TAG, "Ошибка получения текста NetEase: " + e.getMessage());
            return null;
        }
    }

    private long pickBestNetEaseSong(JSONArray songs, String title,
                                     String artist, long durationMs) {
        if (songs == null) {
            return -1;
        }
        long bestId = -1;
        int bestScore = 0;
        for (int i = 0; i < songs.length(); i++) {
            JSONObject song = songs.optJSONObject(i);
            if (song == null) {
                continue;
            }
            String songName = optString(song, "name");
            String itemArtist = joinArtistNames(song.optJSONArray("artists"));
            boolean titleMatch = similarTitle(songName, title);
            boolean titleExact = exactTitle(songName, title);
            boolean artistMatch = artistMatches(itemArtist, artist);
            if (!titleExact && !artistMatch) {
                continue;
            }
            int score = 0;
            if (titleMatch) {
                score += 2;
            }
            if (artistMatch) {
                score += 2;
            }
            long itemDuration = song.optLong("duration", 0);
            if (durationMs > 0 && itemDuration > 0) {
                long diff = Math.abs(itemDuration - durationMs);
                if (diff <= 5000) {
                    score += 2;
                } else if (diff <= 15000) {
                    score += 1;
                }
            }
            // Поисковый запрос уже содержит исполнителя — первый результат обычно точный
            if (i == 0) {
                score += 1;
            }
            if (score > bestScore) {
                bestScore = score;
                bestId = song.optLong("id", -1);
            }
        }
        return bestScore >= 2 ? bestId : -1;
    }

    private String joinArtistNames(JSONArray artists) {
        if (artists == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < artists.length(); i++) {
            JSONObject item = artists.optJSONObject(i);
            String name = item == null ? null : optString(item, "name");
            if (name != null && !name.isEmpty()) {
                if (sb.length() > 0) {
                    sb.append('/');
                }
                sb.append(name);
            }
        }
        return sb.toString();
    }

    // ==================== HTTP / JSON ====================

    private JSONObject getJson(String url) {
        return getJson(url, null);
    }

    private JSONObject getJson(String url, Map<String, String> headers) {
        String body = httpGet(url, headers);
        if (body == null) {
            return null;
        }
        try {
            return new JSONObject(body);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка разбора JSON: " + e.getMessage());
            return null;
        }
    }

    private JSONArray getJsonArray(String url) {
        String body = httpGet(url, null);
        if (body == null) {
            return null;
        }
        try {
            return new JSONArray(body);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка разбора JSON-массива: " + e.getMessage());
            return null;
        }
    }

    private String httpGet(String urlStr, Map<String, String> headers) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(urlStr);
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.setRequestProperty("Accept", "application/json");
            if (headers != null) {
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    connection.setRequestProperty(entry.getKey(), entry.getValue());
                }
            }
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                return null;
            }
            InputStream input = connection.getInputStream();
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(input, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
            reader.close();
            return sb.toString();
        } catch (Exception e) {
            Log.w(TAG, "Ошибка запроса: " + urlStr + " - " + e.getMessage());
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String optString(JSONObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.isNull(key)) {
            return null;
        }
        String value = obj.optString(key, null);
        return value == null || value.isEmpty() ? null : value;
    }

    private static String enc(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private boolean isLrc(String text) {
        return text != null && LRC_TAG_PATTERN.matcher(text).find();
    }

    private boolean similarTitle(String a, String b) {
        String na = normalize(a);
        String nb = normalize(b);
        if (na.isEmpty() || nb.isEmpty()) {
            return false;
        }
        return na.equals(nb) || na.contains(nb) || nb.contains(na);
    }

    private boolean exactTitle(String a, String b) {
        String na = normalize(a);
        String nb = normalize(b);
        return !na.isEmpty() && na.equals(nb);
    }

    private boolean artistMatches(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        String la = a.trim().toLowerCase(Locale.ROOT);
        String lb = b.trim().toLowerCase(Locale.ROOT);
        return !la.isEmpty() && !lb.isEmpty() && (la.contains(lb) || lb.contains(la));
    }

    private String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.toLowerCase(Locale.ROOT)
                .replaceAll("[\\s\\-_()（）\\[\\]【】·.,，!！?？]", "");
    }

    private boolean isNetEasePackage(String pkg) {
        return "com.netease.cloudmusic".equals(pkg)
                || "com.netease.cloudmusic.iot".equals(pkg);
    }

    private boolean isQQMusicPackage(String pkg) {
        return "com.tencent.qqmusic".equals(pkg)
                || "com.tencent.qqmusiccar".equals(pkg);
    }

    private String firstArtist(String artist) {
        if (artist == null) {
            return null;
        }
        String[] parts = artist.split("[/、,，&;]");
        for (String part : parts) {
            if (!part.trim().isEmpty()) {
                return part.trim();
            }
        }
        return artist.trim();
    }

    // ==================== Локальный кэш ====================

    private String readCache(String key) {
        File file = cacheFile(key);
        if (!file.exists()) {
            return null;
        }
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[(int) file.length()];
            int offset = 0;
            int read;
            while (offset < buffer.length
                    && (read = in.read(buffer, offset, buffer.length - offset)) > 0) {
                offset += read;
            }
            return new String(buffer, 0, offset, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private void writeCache(String key, String content) {
        if (cacheDir == null) {
            return;
        }
        try {
            if (!cacheDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                cacheDir.mkdirs();
            }
            try (FileOutputStream out = new FileOutputStream(cacheFile(key))) {
                out.write(content.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }

    private File cacheFile(String key) {
        return new File(cacheDir, md5(key) + ".lrc");
    }

    private String md5(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) {
                sb.append(String.format(Locale.ROOT, "%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(text.hashCode());
        }
    }
}
