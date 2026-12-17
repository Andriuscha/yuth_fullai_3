package cn.youth996.ui.service;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.Rating;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cn.youth996.ui.core.DesktopCardSettings;
import cn.youth996.ui.manager.LyricsFetcher;

public class MediaNotificationListenerService extends NotificationListenerService {
    private static final String TAG = "MediaNotificationService";
    private static MediaNotificationListenerService instance = null;
    private static final int POLL_INTERVAL = 500;
    private static final int MAX_COVER_DIM_PX = 512;
    /** Тег времени LRC: [mm:ss], [mm:ss.xx], [mm:ss.xxx] */
    private static final Pattern LRC_TAG_PATTERN =
            Pattern.compile("\\[\\d+:\\d+(?:[.:]\\d+)?\\]");
    /** Тег времени LRC с группами для построчного разбора */
    private static final Pattern LRC_LINE_PATTERN =
            Pattern.compile("\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\]");
    
    private MediaSessionManager mediaSessionManager;
    private MediaController mediaController;
    private MediaController.Callback mediaCallback;
    private Handler handler;
    private Runnable pollRunnable;
    
    private String currentPackage = "";
    private String currentTitle = "";
    private String currentArtist = "";
    private Bitmap currentAlbumArt = null;
    private boolean isPlaying = false;
    private List<LyricLine> currentLyrics = new ArrayList<>();
    private long currentPosition = 0;
    /** Предыдущий сырой текст песни во избежание повторного парсинга при опросе */
    private String lastParsedLyric = null;
    /** Поиск текстов песен онлайн и локальное кэширование */
    private LyricsFetcher lyricsFetcher;
    private ExecutorService lyricExecutor;
    private ExecutorService artExecutor;
    /** Порядковый номер онлайн-запроса для отбрасывания устаревших ответов после смены трека */
    private int lyricRequestSeq = 0;
    private int artRequestSeq = 0;
    /** Ключ текущего трека (плеер|название|исполнитель), для которого загружен текст */
    private String currentLyricSongKey = null;
    private String currentTrackKey = null;
    private String lastLoadedArtUri = null;
    private String lastLoadedArtSongKey = null;
    private Bitmap lastLoadedUriBitmap = null;
    
    public interface OnMediaInfoListener {
        void onMediaInfoChanged(String packageName, String title, String artist, Bitmap albumArt, boolean isPlaying);
    }
    
    public interface OnLyricsUpdateListener {
        void onLyricsUpdate(List<String> lyrics, int index);
    }
    
    private static OnMediaInfoListener listener;
    private static OnLyricsUpdateListener lyricsListener;
    private static final CopyOnWriteArrayList<OnMediaInfoListener> mediaObservers = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<OnLyricsUpdateListener> lyricsObservers = new CopyOnWriteArrayList<>();
    private int currentLyricIndex = 0;
    
    public static class LyricLine {
        public long time;
        public String text;
        
        public LyricLine(long time, String text) {
            this.time = time;
            this.text = text;
        }
    }
    
    public static void setListener(OnMediaInfoListener l) {
        listener = l;
    }
    
    public static void clearListener() {
        listener = null;
    }
    
    public static void setLyricsListener(OnLyricsUpdateListener l) {
        lyricsListener = l;
    }
    
    public static void clearLyricsListener() {
        lyricsListener = null;
    }

    public static void addMediaObserver(OnMediaInfoListener observer) {
        if (observer != null) {
            mediaObservers.addIfAbsent(observer);
        }
    }

    public static void removeMediaObserver(OnMediaInfoListener observer) {
        if (observer != null) {
            mediaObservers.remove(observer);
        }
    }

    public static void addLyricsObserver(OnLyricsUpdateListener observer) {
        if (observer != null) {
            lyricsObservers.addIfAbsent(observer);
        }
    }

    public static void removeLyricsObserver(OnLyricsUpdateListener observer) {
        if (observer != null) {
            lyricsObservers.remove(observer);
        }
    }
    
    public static MediaNotificationListenerService getInstance() {
        return instance;
    }
    
    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        Log.i(TAG, "═══════════════════════════════════════════════════════════");
        Log.i(TAG, "[MediaNotificationListenerService] Служба создана");

        lyricsFetcher = new LyricsFetcher(getApplicationContext());
        lyricExecutor = Executors.newFixedThreadPool(2);
        artExecutor = Executors.newSingleThreadExecutor();
        
        try {
            mediaSessionManager = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (mediaSessionManager != null) {
                Log.i(TAG, "[MediaNotificationListenerService] MediaSessionManager инициализирован");
                setupMediaCallback();
                startPolling();
                Log.i(TAG, "[MediaNotificationListenerService] Запущен опрос музыкальных приложений");
            } else {
                Log.e(TAG, "[MediaNotificationListenerService] MediaSessionManager недоступен");
            }
        } catch (Exception e) {
            Log.e(TAG, "[MediaNotificationListenerService] Ошибка инициализации: " + e.getMessage());
        }
        
        Log.i(TAG, "═══════════════════════════════════════════════════════════");
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        Log.i(TAG, "[MediaNotificationListenerService] Слушатель уведомлений подключён");
        refreshMediaSessions();
    }
    
    @Override
    public void onDestroy() {
        super.onDestroy();
        instance = null;
        stopPolling();
        if (lyricExecutor != null) {
            lyricExecutor.shutdownNow();
            lyricExecutor = null;
        }
        if (artExecutor != null) {
            artExecutor.shutdownNow();
            artExecutor = null;
        }
        Log.d(TAG, "MediaNotificationListenerService destroyed");
    }
    
    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;
        String packageName = sbn.getPackageName();
        
        if (isMusicApp(packageName) || hasMediaSessionExtra(sbn)) {
            refreshMediaSessions();
        }
    }
    
    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn == null) return;
        String packageName = sbn.getPackageName();
        
        // Очищаем данные плеера только если уничтожена и сама медиасессия;
        // временное удаление уведомления не должно затирать currentPackage
        if ((isMusicApp(packageName) || packageName.equals(currentPackage))
                && packageName.equals(currentPackage)
                && mediaController == null) {
            currentPackage = "";
            currentTitle = "";
            currentArtist = "";
            currentAlbumArt = null;
            currentTrackKey = null;
            isPlaying = false;
            clearLyricsAndNotify();
            notifyClearAll();
        }
    }
    
    private void setupMediaCallback() {
        mediaCallback = new MediaController.Callback() {
            @Override
            public void onMetadataChanged(MediaMetadata metadata) {
                updateFromMetadata(metadata);
            }
            
            @Override
            public void onPlaybackStateChanged(PlaybackState state) {
                if (state != null) {
                    isPlaying = (state.getState() == PlaybackState.STATE_PLAYING);
                    notifyUpdate();
                }
            }
            
            @Override
            public void onSessionDestroyed() {
                if (mediaController != null) {
                    mediaController.unregisterCallback(mediaCallback);
                    mediaController = null;
                }
                currentPackage = "";
                clearLyricsAndNotify();
                notifyUpdate();
            }
        };
    }
    
    private void startPolling() {
        if (handler == null) {
            handler = new Handler(Looper.getMainLooper());
        }
        
        pollRunnable = new Runnable() {
            @Override
            public void run() {
                refreshMediaSessions();
                handler.postDelayed(pollRunnable, POLL_INTERVAL);
            }
        };
        handler.post(pollRunnable);
    }
    
    private void stopPolling() {
        if (handler != null && pollRunnable != null) {
            handler.removeCallbacks(pollRunnable);
        }
    }
    
    private void refreshMediaSessions() {
        if (mediaSessionManager == null) {
            Log.w(TAG, "[MediaSession] MediaSessionManager недоступен, чтение из уведомлений");
            updateFromNotification();
            return;
        }
        
        try {
            ComponentName componentName = new ComponentName(this, MediaNotificationListenerService.class);
            List<MediaController> controllers = mediaSessionManager.getActiveSessions(componentName);
            String configuredPkg = DesktopCardSettings.getMusicPackage(this);

            MediaController playingMusicController = null;
            MediaController playingConfiguredController = null;
            MediaController bufferingMusicController = null;
            MediaController fallbackPlayingController = null;
            MediaController bydFallbackPlayingController = null;
            MediaController pausedConfiguredController = null;
            MediaController pausedWithMetadataController = null;
            MediaController pausedMusicController = null;

            for (MediaController controller : controllers) {
                try {
                    String pkg = controller.getPackageName();
                    if (pkg == null || pkg.equals(getPackageName())) {
                        continue;
                    }
                    PlaybackState state = controller.getPlaybackState();
                    int pbState = state != null ? state.getState() : PlaybackState.STATE_NONE;
                    boolean playing = (pbState == PlaybackState.STATE_PLAYING);
                    boolean buffering = (pbState == PlaybackState.STATE_BUFFERING
                            || pbState == PlaybackState.STATE_CONNECTING);

                    boolean knownMusic = isMusicApp(pkg);
                    boolean isConfigured = configuredPkg != null && !configuredPkg.isEmpty()
                            && configuredPkg.equalsIgnoreCase(pkg);

                    if (knownMusic) {
                        if (playing) {
                            if (isConfigured) {
                                playingConfiguredController = controller;
                                break;
                            }
                            if (playingMusicController == null) {
                                playingMusicController = controller;
                            }
                        } else if (buffering) {
                            if (bufferingMusicController == null) {
                                bufferingMusicController = controller;
                            }
                        } else {
                            if (isConfigured && pausedConfiguredController == null) {
                                pausedConfiguredController = controller;
                            }
                            if (pausedWithMetadataController == null && hasTitleMetadata(controller.getMetadata())) {
                                pausedWithMetadataController = controller;
                            }
                            if (pausedMusicController == null) {
                                pausedMusicController = controller;
                            }
                        }
                    } else if (playing
                            && !isIgnoredNonMusicPackage(pkg)
                            && hasTitleMetadata(controller.getMetadata())) {
                        if (pkg.toLowerCase(Locale.ROOT).startsWith("com.byd.")) {
                            if (bydFallbackPlayingController == null) {
                                bydFallbackPlayingController = controller;
                            }
                        } else if (fallbackPlayingController == null) {
                            fallbackPlayingController = controller;
                        }
                    }
                } catch (Exception e) {
                    Log.w(TAG, "[MediaSession] Ошибка чтения состояния сессии, пропуск: "
                            + controller.getPackageName() + " - " + e.getMessage());
                }
            }

            MediaController newController = playingConfiguredController;
            if (newController == null) newController = playingMusicController;
            if (newController == null) newController = bufferingMusicController;
            if (newController == null) newController = fallbackPlayingController;
            if (newController == null) newController = bydFallbackPlayingController;
            if (newController == null) newController = pausedConfiguredController;
            if (newController == null) newController = pausedWithMetadataController;
            if (newController == null) newController = pausedMusicController;
            
            boolean sameSession = newController != null && mediaController != null
                    && newController.getSessionToken().equals(mediaController.getSessionToken());
            if (newController != null && !sameSession) {
                if (mediaController != null) {
                    mediaController.unregisterCallback(mediaCallback);
                }
                
                String previousPackage = currentPackage;
                mediaController = newController;
                currentPackage = mediaController.getPackageName();
                Log.i(TAG, "[MediaSession] Переключение на плеер: " + currentPackage);
                if (!currentPackage.equals(previousPackage)) {
                    clearLyricsAndNotify();
                }

                mediaController.registerCallback(mediaCallback);
                
                updateFromMediaController();
            } else if (newController != null && mediaController != null) {
                updateFromMediaController();
            } else if (newController == null) {
                if (mediaController != null) {
                    try {
                        mediaController.unregisterCallback(mediaCallback);
                    } catch (Exception ignored) {
                    }
                    mediaController = null;
                }
                updateFromNotification();
            }
            
        } catch (SecurityException e) {
            Log.e(TAG, "[MediaSession] Нет доступа к медиа-сессиям: " + e.getMessage());
            updateFromNotification();
        } catch (Exception e) {
            Log.e(TAG, "[MediaSession] Ошибка обновления сессий: " + e.getMessage());
            updateFromNotification();
        }
    }

    private void updateFromMediaController() {
        if (mediaController == null) return;
        
        try {

            MediaMetadata metadata = mediaController.getMetadata();
            if (metadata != null) {
                updateFromMetadata(metadata);
            }
            
            PlaybackState state = mediaController.getPlaybackState();
            if (state != null) {
                isPlaying = (state.getState() == PlaybackState.STATE_PLAYING);
                notifyUpdate();
            }
            
        } catch (Exception e) {
            Log.e(TAG, "Error updating from media controller: " + e.getMessage(), e);
        }
    }


    private Bundle getMediaMetadataBundle(MediaMetadata metadata) {
        if (metadata == null) {
            return Bundle.EMPTY;
        }

        Bundle result = new Bundle();

        try {
            for (String key : metadata.keySet()) {
                if (key == null || !metadata.containsKey(key)) {
                    continue;
                }

                try {
                    // Поля изображений: вызываем getBitmap() только для известных ключей изображений
                    if (MediaMetadata.METADATA_KEY_ART.equals(key)
                            || MediaMetadata.METADATA_KEY_ALBUM_ART.equals(key)
                            || MediaMetadata.METADATA_KEY_DISPLAY_ICON.equals(key)) {

                        Bitmap bitmap = metadata.getBitmap(key);
                        if (bitmap != null) {
                            result.putParcelable(key, bitmap);
                        }
                        continue;
                    }

                    // Поля Rating: вызываем getRating() только для известных Rating-ключей
                    if (MediaMetadata.METADATA_KEY_RATING.equals(key)
                            || MediaMetadata.METADATA_KEY_USER_RATING.equals(key)) {

                        Rating rating = metadata.getRating(key);
                        if (rating != null) {
                            result.putParcelable(key, rating);
                        }
                        continue;
                    }

                    // Известные числовые поля
                    if (MediaMetadata.METADATA_KEY_DURATION.equals(key)
                            || MediaMetadata.METADATA_KEY_TRACK_NUMBER.equals(key)
                            || MediaMetadata.METADATA_KEY_NUM_TRACKS.equals(key)
                            || MediaMetadata.METADATA_KEY_DISC_NUMBER.equals(key)
                            || MediaMetadata.METADATA_KEY_YEAR.equals(key)
                            || MediaMetadata.METADATA_KEY_BT_FOLDER_TYPE.equals(key)) {

                        result.putLong(key, metadata.getLong(key));
                        continue;
                    }

                    // Остальные поля читаем в первую очередь как текст
                    CharSequence text = metadata.getText(key);
                    if (text != null) {
                        result.putCharSequence(key, text);
                        continue;
                    }

                    // Пользовательские поля, включая текст песни, mediaId, URI
                    String value = metadata.getString(key);
                    if (value != null) {
                        result.putString(key, value);
                    }

                } catch (RuntimeException e) {
                    Log.w(TAG, "Пропуск нечитаемого поля: " + key, e);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Ошибка чтения метаданных медиа", e);
        }

        return result;
    }

    private void updateFromMetadata(MediaMetadata metadata) {
        if (metadata == null) return;
        
        String pkg = currentPackage;
        if ((pkg == null || pkg.isEmpty()) && mediaController != null) {
            pkg = mediaController.getPackageName();
            if (pkg != null) {
                currentPackage = pkg;
            }
        }

        String rawTitle = firstNonEmpty(
                metadata.getString(MediaMetadata.METADATA_KEY_TITLE),
                metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
        String rawArtist = firstNonEmpty(
                metadata.getString(MediaMetadata.METADATA_KEY_ARTIST),
                metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
                metadata.getString(MediaMetadata.METADATA_KEY_AUTHOR),
                metadata.getString(MediaMetadata.METADATA_KEY_WRITER));

        StatusBarNotification activeNotif = findActiveNotification(pkg);
        if ((rawTitle == null || rawTitle.isEmpty()) && activeNotif != null
                && activeNotif.getNotification() != null
                && activeNotif.getNotification().extras != null) {
            Bundle extras = activeNotif.getNotification().extras;
            rawTitle = firstNonEmpty(
                    asText(extras.getCharSequence(Notification.EXTRA_TITLE)),
                    asText(extras.getCharSequence(Notification.EXTRA_TITLE_BIG)));
        }
        if ((rawArtist == null || rawArtist.isEmpty()) && activeNotif != null
                && activeNotif.getNotification() != null
                && activeNotif.getNotification().extras != null) {
            Bundle extras = activeNotif.getNotification().extras;
            String text = asText(extras.getCharSequence(Notification.EXTRA_TEXT));
            String subText = asText(extras.getCharSequence(Notification.EXTRA_SUB_TEXT));
            if (text != null && !text.isEmpty()) {
                rawArtist = text;
            } else if (subText != null && !subText.isEmpty()) {
                rawArtist = subText;
            }
        }

        String resolvedTitle = (rawTitle != null && !rawTitle.isEmpty()) ? rawTitle : "Неизвестный трек";
        String resolvedArtist = (rawArtist != null && !rawArtist.isEmpty()) ? rawArtist : "Неизвестный исполнитель";
        String newTrackKey = (pkg == null ? "" : pkg) + "\u0000" + resolvedTitle + "\u0000" + resolvedArtist;
        boolean songChanged = !newTrackKey.equals(currentTrackKey);
        if (songChanged) {
            currentTrackKey = newTrackKey;
            currentAlbumArt = null;
        }

        long durationMs = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION);
        String mediaId = metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
        try {
            String lyrics = extractLyrics(metadata);
            if (lyrics != null && !lyrics.isEmpty()) {
                lyricRequestSeq++;
                currentLyricSongKey = buildSongKey(pkg, mediaId, rawTitle, rawArtist);
                parseAndNotifyLyrics(lyrics);
            } else {
                String songKey = buildSongKey(pkg, mediaId, rawTitle, rawArtist);
                boolean keyChanged = songKey != null && !songKey.equals(currentLyricSongKey);
                if (songChanged || keyChanged) {
                    clearLyricsAndNotify();
                    if (songKey != null) {
                        currentLyricSongKey = songKey;
                    }
                    if (DesktopCardSettings.isOnlineLyricsEnabled(this) && rawTitle != null && !rawTitle.isEmpty()) {
                        Log.w(TAG, "Плеер не передал текст песни, поиск в сети: " + resolvedTitle + " - " + resolvedArtist);
                        fetchLyricsOnline(songKey, pkg, mediaId,
                                resolvedTitle, resolvedArtist, durationMs);
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Ошибка получения текста песни: " + e.getMessage(), e);
        }

        currentTitle = resolvedTitle;
        currentArtist = resolvedArtist;

        Bitmap albumArt = extractMetadataBitmap(metadata);
        if (albumArt == null && activeNotif != null) {
            albumArt = extractNotificationAlbumArt(activeNotif.getNotification());
        }
        if (albumArt != null) {
            currentAlbumArt = albumArt;
        } else {
            String artUri = firstNonEmpty(
                    metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI),
                    metadata.getString(MediaMetadata.METADATA_KEY_ART_URI),
                    metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI));
            if (artUri != null && !artUri.isEmpty()) {
                String normalizedUri = normalizeAlbumArtUri(pkg, artUri);
                if (normalizedUri != null && normalizedUri.equals(lastLoadedArtUri)
                        && newTrackKey.equals(lastLoadedArtSongKey)
                        && lastLoadedUriBitmap != null) {
                    currentAlbumArt = lastLoadedUriBitmap;
                } else if (normalizedUri != null) {
                    loadAlbumArtFromUriAsync(normalizedUri, newTrackKey);
                }
            }
        }
        
        notifyUpdate();
    }
    
    private void parseAndNotifyLyrics(String lyrics) {
        if (lyrics == null || lyrics.isEmpty()) {
            return;
        }
        // При опросе приходят те же метаданные — пропускаем без сброса текста песни
        if (lyrics.equals(lastParsedLyric)) {
            return;
        }
        
        currentLyrics.clear();
        String[] lines = lyrics.split("\n");
        
        for (String line : lines) {
            Matcher matcher = LRC_LINE_PATTERN.matcher(line);
            List<Long> times = new ArrayList<>();
            int lastTagEnd = -1;
            while (matcher.find()) {
                long min = Long.parseLong(matcher.group(1));
                long sec = Long.parseLong(matcher.group(2));
                times.add(min * 60 * 1000 + sec * 1000 + parseFractionMs(matcher.group(3)));
                lastTagEnd = matcher.end();
            }
            if (times.isEmpty() || lastTagEnd < 0) {
                continue;
            }
            // В одной строке может быть несколько тегов времени; текст начинается после последнего
            String text = line.substring(lastTagEnd).trim();
            if (text.isEmpty()) {
                continue;
            }
            for (long time : times) {
                currentLyrics.add(new LyricLine(time, text));
            }
        }
        // Несколько тегов времени могут нарушать порядок — сортируем все строки по времени
        Collections.sort(currentLyrics, (a, b) -> Long.compare(a.time, b.time));
        
        lastParsedLyric = lyrics;
        if (!currentLyrics.isEmpty()) {
            currentPosition = -1;
            startLyricsSync();
        }
    }

    /**
     * Уникальный ключ трека: плеер + название + исполнитель для дедупликации онлайн-запросов.
     * Для Qishui Music MEDIA_ID является track_id — используем в первую очередь.
     */
    private String buildSongKey(String pkg, String mediaId, String title, String artist) {
        if (title == null || title.isEmpty()) {
            return null;
        }
        if ("com.luna.music".equals(pkg) && mediaId != null && !mediaId.isEmpty()) {
            return pkg + "\u0000" + mediaId;
        }
        return (pkg == null ? "" : pkg) + "\u0000" + title + "\u0000"
                + (artist == null ? "" : artist);
    }

    /**
     * Если плеер не отдаёт текст песни, ищем его онлайн по «название + исполнитель + длительность»
     * в фоновом потоке и сохраняем результат в локальный кэш.
     */
    private void fetchLyricsOnline(final String songKey, final String pkg,
                                   final String mediaId, final String title,
                                   final String artist, final long durationMs) {
        if (songKey == null || lyricsFetcher == null
                || !DesktopCardSettings.isOnlineLyricsEnabled(this)) {
            return;
        }
        final int requestId = ++lyricRequestSeq;
        Log.d(TAG, "Запрос текста песни: " + pkg + " mediaId=" + mediaId
                + " " + title + " - " + artist);

        ExecutorService executor = lyricExecutor;
        if (executor == null || executor.isShutdown()) {
            return;
        }
        executor.execute(() -> {
            if (requestId != lyricRequestSeq) {
                return;
            }
            String lrc = null;
            try {
                lrc = lyricsFetcher.fetch(pkg, mediaId, title, artist, durationMs);
            } catch (Exception e) {
                Log.w(TAG, "Ошибка загрузки текста песни: " + e.getMessage());
            }
            final String result = lrc;
            handler.post(() -> {
                if (!DesktopCardSettings.isOnlineLyricsEnabled(
                        MediaNotificationListenerService.this)) {
                    return;
                }
                if (requestId != lyricRequestSeq || !songKey.equals(currentLyricSongKey)) {
                    return;
                }
                if (result != null && !result.trim().isEmpty()) {
                    Log.i(TAG, "Текст песни найден: " + title);
                    parseAndNotifyLyrics(result);
                } else {
                    Log.w(TAG, "Текст песни не найден: " + title + " - " + artist);
                }
            });
        });
    }

    /**
     * Обновить текст текущей песни после включения онлайн-поиска текстов
     */
    public void requestOnlineLyricsRefresh() {
        if (handler == null) {
            return;
        }
        handler.post(() -> {
            currentLyricSongKey = null;
            if (mediaController != null) {
                updateFromMediaController();
            } else {
                refreshMediaSessions();
            }
        });
    }

    private String extractLyrics(MediaMetadata metadata) {
        String lyric = pickLyricFromBundle(
                metadata == null ? null : getMediaMetadataBundle(metadata));
        if (lyric != null) {
            return lyric;
        }
        if (mediaController == null) {
            return null;
        }
        try {
            lyric = pickLyricFromBundle(mediaController.getExtras());
            if (lyric != null) {
                return lyric;
            }
            PlaybackState state = mediaController.getPlaybackState();
            if (state != null) {
                lyric = pickLyricFromBundle(state.getExtras());
                if (lyric != null) {
                    return lyric;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Ошибка чтения дополнительных данных текста: " + e.getMessage());
        }
        return null;
    }

    /**
     * Выбор LRC из Bundle: сначала стандартные ключи, затем ключи с lyric/lrc;
     * из нескольких вариантов выбирается версия с наибольшим числом временных меток.
     */
    private String pickLyricFromBundle(Bundle bundle) {
        if (bundle == null || bundle.isEmpty()) {
            return null;
        }
        
        String standard = asText(bundle.get("android.media.metadata.LYRIC"));
        if (looksLikeLrc(standard)) {
            return standard;
        }
        
        String best = null;
        int bestTagCount = 0;
        for (String key : bundle.keySet()) {
            if (key == null) {
                continue;
            }
            String lower = key.toLowerCase(java.util.Locale.ROOT);
            if (!lower.contains("lyric") && !lower.contains("lrc")) {
                continue;
            }
            if ("android.media.metadata.LYRIC".equals(key)) {
                continue;
            }
            String text = asText(bundle.get(key));
            if (!looksLikeLrc(text)) {
                continue;
            }
            int tagCount = countLrcTags(text);
            if (tagCount > bestTagCount) {
                best = text;
                bestTagCount = tagCount;
            }
        }
        return best;
    }

    private String asText(Object value) {
        return value instanceof CharSequence ? value.toString() : null;
    }

    private boolean looksLikeLrc(String text) {
        return text != null && LRC_TAG_PATTERN.matcher(text).find();
    }

    private int countLrcTags(String text) {
        if (text == null) {
            return 0;
        }
        int count = 0;
        Matcher matcher = LRC_TAG_PATTERN.matcher(text);
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    /**
     * Перевод дробной части в миллисекунды: 1 знак = сотни мс, 2 = десятки мс, 3 = мс
     */
    private long parseFractionMs(String fraction) {
        if (fraction == null || fraction.isEmpty()) {
            return 0;
        }
        if (fraction.length() > 3) {
            fraction = fraction.substring(0, 3);
        }
        long value = Long.parseLong(fraction);
        if (fraction.length() == 1) {
            return value * 100;
        }
        if (fraction.length() == 2) {
            return value * 10;
        }
        return value;
    }

    /**
     * Очистка текущего текста песни и уведомление UI при смене трека или отсутствии текста
     */
    private void clearLyricsAndNotify() {
        if (currentLyrics.isEmpty() && lastParsedLyric == null) {
            return;
        }
        currentLyrics.clear();
        lastParsedLyric = null;
        currentPosition = -1;
        currentLyricIndex = 0;
        if (handler != null) {
            handler.removeCallbacks(lyricsSyncRunnable);
        }
        notifyLyricsObservers(new ArrayList<>(), 0);
    }
    
    private void startLyricsSync() {
        handler.removeCallbacks(lyricsSyncRunnable);
        handler.post(lyricsSyncRunnable);
    }
    
    private Runnable lyricsSyncRunnable = new Runnable() {
        @Override
        public void run() {
            updateLyricsPosition();
            handler.postDelayed(this, 300);
        }
    };
    
    private void updateLyricsPosition() {
        if (mediaController == null || currentLyrics.isEmpty()) {
            return;
        }
        
        try {
            PlaybackState state = mediaController.getPlaybackState();
            // Некоторые плееры (например, Qishui Music) возвращают POSITION_UNKNOWN (-1);
            // трактуем как 0, чтобы текст хотя бы отображался и продолжил скроллиться позже
            long position = state == null ? 0 : state.getPosition();
            if (position < 0) {
                position = 0;
            }
            if (position != currentPosition) {
                currentPosition = position;
                
                int index = findCurrentLyricIndex(position);
                if (index >= 0) {
                    currentLyricIndex = index;
                    // Передаём полный список строк; число видимых строк рассчитывает UI по доступной высоте
                    List<String> texts = new ArrayList<>(currentLyrics.size());
                    for (LyricLine line : currentLyrics) {
                        texts.add(line.text);
                    }
                    notifyLyricsObservers(texts, index);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error getting position: " + e.getMessage());
        }
    }
    
    private int findCurrentLyricIndex(long position) {
        if (currentLyrics.isEmpty()) {
            return -1;
        }
        
        for (int i = currentLyrics.size() - 1; i >= 0; i--) {
            if (position >= currentLyrics.get(i).time) {
                return i;
            }
        }
        
        return 0;
    }
    
    private void updateFromNotification() {
        try {
            StatusBarNotification[] notifications = getActiveNotifications();
            if (notifications == null) {
                return;
            }
            
            for (StatusBarNotification sbn : notifications) {
                if (sbn == null) continue;
                String pkg = sbn.getPackageName();
                if (isMusicApp(pkg) || hasMediaSessionExtra(sbn)) {
                    Notification notification = sbn.getNotification();
                    if (notification == null) continue;
                    
                    Bundle extras = notification.extras;
                    if (extras == null) continue;
                    
                    String title = firstNonEmpty(
                            asText(extras.getCharSequence(Notification.EXTRA_TITLE)),
                            asText(extras.getCharSequence(Notification.EXTRA_TITLE_BIG)));
                    String text = asText(extras.getCharSequence(Notification.EXTRA_TEXT));
                    String subText = asText(extras.getCharSequence(Notification.EXTRA_SUB_TEXT));
                    
                    if (title == null || title.isEmpty()) {
                        continue;
                    }
                    
                    String artist = extractArtist(text, subText);
                    Bitmap largeIcon = extractNotificationAlbumArt(notification);
                    boolean playing = isPlaybackActive(text, notification);
                    String newKey = (pkg == null ? "" : pkg) + "\u0000" + title + "\u0000" + artist;
                    boolean trackChanged = !pkg.equals(currentPackage)
                            || !title.equals(currentTitle)
                            || !artist.equals(currentArtist);
                    boolean artArrived = (largeIcon != null && currentAlbumArt == null);
                    boolean playChanged = (playing != isPlaying);

                    if (trackChanged || artArrived || playChanged) {
                        currentPackage = pkg;
                        currentTitle = title;
                        currentArtist = artist;
                        currentTrackKey = newKey;
                        if (trackChanged) {
                            currentAlbumArt = largeIcon;
                            // Если текст через уведомление не получен — при смене трека/плеера очищаем предыдущий
                            clearLyricsAndNotify();
                        } else if (largeIcon != null) {
                            currentAlbumArt = largeIcon;
                        }
                        isPlaying = playing;
                        notifyUpdate();
                    }
                    break;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error updating from notification: " + e.getMessage());
        }
    }
    
    private String extractArtist(String text, String subText) {
        if (text != null && !text.trim().isEmpty()) {
            String trimmed = text.trim();
            if (trimmed.contains(" - ")) {
                String[] parts = trimmed.split(" - ", 2);
                if (parts.length > 0 && !parts[0].trim().isEmpty()) {
                    return parts[0].trim();
                }
            } else if (trimmed.contains(" · ")) {
                String[] parts = trimmed.split(" · ", 2);
                if (parts.length > 0 && !parts[0].trim().isEmpty()) {
                    return parts[0].trim();
                }
            }
            return trimmed;
        }

        if (subText != null && !subText.trim().isEmpty()) {
            return subText.trim();
        }
        
        return "Неизвестный исполнитель";
    }
    
    private boolean isPlaybackActive(String text, Notification notification) {
        if (notification != null && notification.actions != null) {
            for (Notification.Action action : notification.actions) {
                if (action == null || action.title == null) continue;
                String actionLower = action.title.toString().toLowerCase(Locale.ROOT);
                if (actionLower.contains("pause") || actionLower.contains("пауза")
                        || actionLower.contains("приостанов") || actionLower.contains("останов")) {
                    return true;
                }
                if (actionLower.equals("play") || actionLower.contains("воспроизв")
                        || actionLower.contains("играть") || actionLower.contains("продолж")) {
                    return false;
                }
            }
        }
        if (text == null) return false;
        
        String lower = text.toLowerCase(Locale.ROOT);
        
        if (lower.contains("paused") || lower.contains("пауза") ||
            lower.contains("остановлено") || lower.contains("⏸") || lower.contains("❚❚")) {
            return false;
        }
        
        return true;
    }

    private void notifyLyricsObservers(List<String> lyrics, int index) {
        if (lyricsListener != null) {
            lyricsListener.onLyricsUpdate(lyrics, index);
        }
        for (OnLyricsUpdateListener observer : lyricsObservers) {
            try {
                observer.onLyricsUpdate(lyrics, index);
            } catch (Exception e) {
                Log.w(TAG, "Ошибка уведомления подписчика текста: " + e.getMessage());
            }
        }
    }

    private void notifyClearAll() {
        if (listener != null) {
            listener.onMediaInfoChanged("", "", "", null, false);
        }
        for (OnMediaInfoListener observer : mediaObservers) {
            try {
                observer.onMediaInfoChanged("", "", "", null, false);
            } catch (Exception e) {
                Log.w(TAG, "Ошибка уведомления очистки медиа: " + e.getMessage());
            }
        }
    }
    
    private void notifyUpdate() {
        if (currentPackage == null || currentPackage.isEmpty()) {
            return;
        }
        if (listener != null) {
            listener.onMediaInfoChanged(currentPackage, currentTitle, currentArtist, 
                                      currentAlbumArt, isPlaying);
        }
        for (OnMediaInfoListener observer : mediaObservers) {
            try {
                observer.onMediaInfoChanged(currentPackage, currentTitle, currentArtist,
                        currentAlbumArt, isPlaying);
            } catch (Exception e) {
                Log.w(TAG, "Ошибка уведомления подписчика медиа: " + e.getMessage());
            }
        }
    }

    private boolean hasMediaSessionExtra(StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null || sbn.getNotification().extras == null) {
            return false;
        }
        Bundle extras = sbn.getNotification().extras;
        return extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
                && !isIgnoredNonMusicPackage(sbn.getPackageName());
    }

    private boolean hasTitleMetadata(MediaMetadata metadata) {
        if (metadata == null) return false;
        String t = firstNonEmpty(
                metadata.getString(MediaMetadata.METADATA_KEY_TITLE),
                metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
        return t != null && !t.isEmpty();
    }

    private boolean isIgnoredNonMusicPackage(String packageName) {
        if (packageName == null || packageName.isEmpty()) return true;
        if (packageName.equals(getPackageName())) return true;
        String lower = packageName.toLowerCase(Locale.ROOT);
        return lower.contains("autonavi") || lower.contains("maps")
                || lower.contains("yandexnavi") || lower.contains("navigator")
                || lower.equals("ru.yandex.yandexmaps") || lower.contains("2gis")
                || lower.contains("autovoice") || lower.contains("bluetoothcall")
                || lower.contains("incallui") || lower.contains("dialer")
                || lower.contains("google.android.tts") || lower.contains("speechkit");
    }

    private StatusBarNotification findActiveNotification(String targetPkg) {
        if (targetPkg == null || targetPkg.isEmpty()) return null;
        try {
            StatusBarNotification[] notifications = getActiveNotifications();
            if (notifications == null) return null;
            for (StatusBarNotification sbn : notifications) {
                if (sbn != null && targetPkg.equals(sbn.getPackageName())) {
                    return sbn;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private Bitmap extractMetadataBitmap(MediaMetadata metadata) {
        if (metadata == null) return null;
        Bitmap bmp = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (bmp != null) return bmp;
        bmp = metadata.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (bmp != null) return bmp;
        return metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
    }

    @SuppressWarnings("deprecation")
    private Bitmap extractNotificationAlbumArt(Notification notification) {
        if (notification == null) return null;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Icon largeIcon = notification.getLargeIcon();
                Bitmap fromIcon = bitmapFromIcon(largeIcon);
                if (fromIcon != null) return fromIcon;
            }
            Bundle extras = notification.extras;
            if (extras != null) {
                Object iconObj = extras.get(Notification.EXTRA_LARGE_ICON);
                Bitmap bmp = bitmapFromExtraObject(iconObj);
                if (bmp != null) return bmp;

                Object bigIconObj = extras.get(Notification.EXTRA_LARGE_ICON_BIG);
                bmp = bitmapFromExtraObject(bigIconObj);
                if (bmp != null) return bmp;

                Object pictureObj = extras.get(Notification.EXTRA_PICTURE);
                bmp = bitmapFromExtraObject(pictureObj);
                if (bmp != null) return bmp;
            }
        } catch (Exception e) {
            Log.w(TAG, "Ошибка чтения обложки из уведомления: " + e.getMessage());
        }
        return null;
    }

    private Bitmap bitmapFromExtraObject(Object obj) {
        if (obj instanceof Bitmap) {
            return (Bitmap) obj;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && obj instanceof Icon) {
            return bitmapFromIcon((Icon) obj);
        }
        return null;
    }

    private Bitmap bitmapFromIcon(Icon icon) {
        if (icon == null) return null;
        try {
            Drawable d = icon.loadDrawable(this);
            if (d == null) return null;
            if (d instanceof BitmapDrawable) {
                Bitmap b = ((BitmapDrawable) d).getBitmap();
                if (b != null) return b;
            }
            int w = d.getIntrinsicWidth() > 0 ? Math.min(d.getIntrinsicWidth(), MAX_COVER_DIM_PX) : 256;
            int h = d.getIntrinsicHeight() > 0 ? Math.min(d.getIntrinsicHeight(), MAX_COVER_DIM_PX) : 256;
            Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            d.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
            d.draw(canvas);
            return bitmap;
        } catch (Exception e) {
            Log.w(TAG, "Ошибка декодирования Icon обложки: " + e.getMessage());
            return null;
        }
    }

    private String normalizeAlbumArtUri(String pkg, String rawUri) {
        if (rawUri == null) return null;
        String uri = rawUri.trim();
        if (uri.isEmpty()) return null;
        // Яндекс.Музыка часто отдаёт шаблон аватарки вида .../%%
        if (uri.contains("%%")) {
            uri = uri.replace("%%", "400x400");
        }
        if (uri.startsWith("//")) {
            uri = "https:" + uri;
        }
        return uri;
    }

    private void loadAlbumArtFromUriAsync(final String uriStr, final String expectedTrackKey) {
        if (artExecutor == null || artExecutor.isShutdown() || uriStr == null || expectedTrackKey == null) {
            return;
        }
        final int seq = ++artRequestSeq;
        artExecutor.execute(() -> {
            if (seq != artRequestSeq) return;
            Bitmap decoded = decodeBitmapFromUri(uriStr);
            if (decoded == null) return;
            final Bitmap result = decoded;
            if (handler != null) {
                handler.post(() -> {
                    if (seq != artRequestSeq || !expectedTrackKey.equals(currentTrackKey)) {
                        return;
                    }
                    lastLoadedArtUri = uriStr;
                    lastLoadedArtSongKey = expectedTrackKey;
                    lastLoadedUriBitmap = result;
                    currentAlbumArt = result;
                    notifyUpdate();
                });
            }
        });
    }

    private Bitmap decodeBitmapFromUri(String uriStr) {
        try {
            byte[] bytes;
            if (uriStr.startsWith("http://") || uriStr.startsWith("https://")) {
                HttpURLConnection conn = (HttpURLConnection) new URL(uriStr).openConnection();
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(5000);
                conn.setInstanceFollowRedirects(true);
                try {
                    if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                        return null;
                    }
                    try (InputStream is = conn.getInputStream()) {
                        bytes = readBytesLimited(is, 3 * 1024 * 1024);
                    }
                } finally {
                    conn.disconnect();
                }
            } else {
                Uri uri = Uri.parse(uriStr);
                try (InputStream is = getContentResolver().openInputStream(uri)) {
                    if (is == null) return null;
                    bytes = readBytesLimited(is, 3 * 1024 * 1024);
                }
            }
            if (bytes == null || bytes.length == 0) return null;
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            int sample = 1;
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxDim / sample > MAX_COVER_DIM_PX) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = Math.max(1, sample);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка загрузки обложки по URI (" + uriStr + "): " + e.getMessage());
            return null;
        }
    }

    private static byte[] readBytesLimited(InputStream is, int maxBytes) throws Exception {
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int total = 0;
        int n;
        while ((n = is.read(chunk)) != -1) {
            total += n;
            if (total > maxBytes) {
                return null;
            }
            buffer.write(chunk, 0, n);
        }
        return buffer.toByteArray();
    }

    private static String firstNonEmpty(String... values) {
        if (values == null) return null;
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) {
                return v.trim();
            }
        }
        return null;
    }
    
    private boolean isMusicApp(String packageName) {
        return isKnownMusicPackage(this, packageName);
    }

    public static boolean isKnownMusicPackage(Context ctx, String packageName) {
        if (packageName == null || packageName.isEmpty()) return false;
        if (ctx != null && packageName.equals(ctx.getPackageName())) return false;

        if (ctx != null) {
            String configured = DesktopCardSettings.getMusicPackage(ctx);
            if (configured != null && !configured.isEmpty() && configured.equalsIgnoreCase(packageName)) {
                return true;
            }
        }

        String lower = packageName.toLowerCase(Locale.ROOT);

        // Актуальные музыкальные плееры и радио (включая Яндекс Музыку и Murglar)
        String[] exactMusicPackages = {
            "ru.yandex.music",                // Яндекс Музыка
            "ru.yandex.music.beta",
            "com.yandex.music",
            "ru.yandex.music.car",
            "com.badmanners2",                // Murglar (2)
            "com.badmanners.murglar",         // Murglar
            "com.badmanners.murglar.debug",
            "com.badmanners.murglar2",
            "com.vkontakte.android",          // ВКонтакте
            "com.vk.music",                   // VK Музыка
            "com.uma.musicvk",                // VK Музыка / BOOM
            "com.zvooq.openplay",             // Звук
            "com.zvuk.open",
            "ru.zvuk",
            "com.sberdevices.zvuk",
            "fm.mts.music",                   // МТС Музыка
            "ru.mts.music",
            "com.mts.music",
            "ru.mts.mymusic",
            "com.spotify.music",              // Spotify
            "com.google.android.apps.youtube.music", // YouTube Music
            "app.revanced.android.apps.youtube.music",
            "com.vanced.android.apps.youtube.music",
            "com.apple.android.music",        // Apple Music
            "deezer.android.app",             // Deezer
            "com.soundcloud.android",         // SoundCloud
            "com.aimp.player",                // AIMP
            "com.maxmpz.audioplayer",         // Poweramp
            "org.videolan.vlc",               // VLC
            "com.neutroncode.mp",             // Neutron
            "com.foobar2000.foobar2000",      // foobar2000
            "by.unistar.radio",               // Unistar Радио (Беларусь)
            "com.radio.fm",                   // Radio FM
            "tunein.player",                  // TuneIn Radio
            "com.android.music",              // Системный плеер Android
            "com.google.android.music",
            "com.sec.android.app.music",
            "com.netease.cloudmusic",
            "com.netease.cloudmusic.activity",
            "com.tencent.qqmusic",
            "com.tencent.qqmusiccar",
            "com.tencent.qqmusiccar.activity",
            "com.kugou.android",
            "com.kugou.android.lite",
            "com.kugou.player",
            "cn.kuwo.player",
            "cn.kuwo.kwmusiccar",
            "com.huawei.himusic",
            "com.huawei.music",
            "com.xiaomi.music",
            "com.miui.player",
            "com.oppo.music",
            "com.vivo.music",
            "com.coloros.music"
        };
        for (String exact : exactMusicPackages) {
            if (lower.equals(exact)) {
                return true;
            }
        }

        // Резервный поиск по ключевым словам в имени пакета
        String[] musicKeywords = {
            "badmanners", "murglar", "yandex.music", "yandexmusic",
            "spotify", "deezer", "soundcloud", "aimp", "poweramp",
            "music", "player", "audio", "radio", "zvuk", "zvooq"
        };
        for (String keyword : musicKeywords) {
            if (lower.contains(keyword)) {
                return true;
            }
        }

        return false;
    }
    
    public String getCurrentPackage() {
        return currentPackage;
    }
    
    public String getCurrentTitle() {
        return currentTitle;
    }
    
    public String getCurrentArtist() {
        return currentArtist;
    }
    
    public Bitmap getCurrentAlbumArt() {
        return currentAlbumArt;
    }
    
    public boolean isPlaying() {
        return isPlaying;
    }

    public String getCurrentLyricText() {
        if (currentLyrics == null || currentLyrics.isEmpty()) {
            return null;
        }
        int idx = Math.max(0, Math.min(currentLyricIndex, currentLyrics.size() - 1));
        return currentLyrics.get(idx).text;
    }
    
    public MediaController getMediaController() {
        return mediaController;
    }
    
}
