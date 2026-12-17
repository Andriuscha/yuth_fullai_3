package cn.youth996.ui.manager;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.media.session.MediaController;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;

import java.util.ArrayList;
import java.util.List;

import cn.youth996.ui.R;
import cn.youth996.ui.core.StatusBarPreferences;

public class MusicPlayerManager {
    private static final String TAG = "MusicPlayerManager";
    private static final long REFRESH_INTERVAL = 2000;
    
    private Activity activity;
    private Handler handler;
    private NotificationMonitor notificationMonitor;
    private Runnable refreshRunnable;
    
    private ImageView imgAlbumCover;
    private ImageView imgMusicSource;
    private TextView textMusicSource;
    private TextView textSongTitle;
    private TextView textSongArtist;
    private ViewGroup lyricsContainer;
    private List<String> lyricTexts = new ArrayList<>();
    private int lastRenderedIndex = -1;
    private List<String> lastRenderedLyrics = null;
    private int lastRenderedLineCount = -1;
    /** Максимальное число строк текста песни (включая текущую) во избежание перегрузки крупных карточек */
    private static final int LYRIC_LINE_MAX = 9;
    /** Размер шрифта текста песни: текущая строка / соседние строки (sp) */
    private static final int LYRIC_CURRENT_SIZE_SP = 20;
    private static final int LYRIC_NEIGHBOR_SIZE_SP = 15;
    /** Вертикальный отступ строк текста песни (dp) для разделения многострочного текста */
    private static final int LYRIC_CURRENT_PADDING_DP = 4;
    private static final int LYRIC_NEIGHBOR_PADDING_DP = 3;
    private ImageView btnPlayPause;
    private Bitmap btnPlayBitmap;
    private Bitmap btnPauseBitmap;

    // Размытый атмосферный фон обложки
    private ImageView imgBlurBackground;
    private Bitmap lastCoverBitmap = null;
    private Bitmap defaultCoverBitmap = null;
    private String lastTrackKey = "";

    // Текст песни в «Динамическом острове» строки состояния
    private View islandContainer;
    private ImageView islandWave;
    private TextView islandTitle;
    private TextView islandLyric;
    private Bitmap waveIdleFrame;
    private Bitmap[] waveFrames;
    private int waveFrameIndex = 0;
    private Runnable waveAnimRunnable;
    private Runnable onIslandVisibilityChangedListener;
    
    private String currentPackageName = "";
    private String currentTitle = "";
    private String currentArtist = "";
    private Bitmap currentAlbumArt = null;
    private boolean isPlaying = false;
    private int currentLyricIndex = 0;
    private String[] currentLyrics = {};
    private long currentPosition = 0;
    private Runnable lyricsUpdateRunnable;
    
    private OnMusicUpdateListener listener;
    
    public interface OnMusicUpdateListener {
        void onMusicUpdate(String packageName, String title, String artist, Bitmap albumArt, boolean isPlaying);
        void onPlaybackStateChanged(boolean isPlaying);
    }
    
    public MusicPlayerManager(Activity activity) {
        this.activity = activity;
        this.handler = new Handler(Looper.getMainLooper());
        loadControlButtonBitmaps();
        loadDefaultCoverBitmap();
    }

    private void loadDefaultCoverBitmap() {
        try (java.io.InputStream is = activity.getAssets().open("webui/img/widget/music_cover.jpg")) {
            defaultCoverBitmap = BitmapFactory.decodeStream(is);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка загрузки стандартной обложки: " + e.getMessage());
        }
    }

    /**
     * Загрузка ресурсов кнопок управления плеером
     */
    private void loadControlButtonBitmaps() {
        try {
            btnPlayBitmap = BitmapFactory.decodeStream(
                    activity.getAssets().open("webui/img/widget/music_btn_play.png"));
            btnPauseBitmap = BitmapFactory.decodeStream(
                    activity.getAssets().open("webui/img/widget/music_btn_pause.png"));
        } catch (Exception e) {
            Log.e(TAG, "Ошибка загрузки иконок управления плеером: " + e.getMessage());
        }
    }

    /**
     * Переключение иконки кнопки «Play / Pause»
     * Примечание к именам файлов ресурсов: music_btn_play.png — иконка паузы (показывается во время игры),
     * music_btn_pause.png — треугольник (показывается на паузе)
     */
    public void updatePlayPauseButton(boolean playing) {
        if (btnPlayPause != null && btnPlayBitmap != null && btnPauseBitmap != null) {
            btnPlayPause.setImageBitmap(playing ? btnPlayBitmap : btnPauseBitmap);
        }
    }

    /**
     * Привязка размытого атмосферного фона обложки
     */
    public void bindBlurBackground(ImageView blurBackground) {
        this.imgBlurBackground = blurBackground;
    }

    /**
     * Генерация размытого фона обложки: сжатие с последующим билинейным увеличением в ImageView
     */
    private void updateBlurBackground(Bitmap cover) {
        if (imgBlurBackground == null || cover == null) {
            return;
        }
        int w = Math.max(1, cover.getWidth() / 12);
        int h = Math.max(1, cover.getHeight() / 12);
        imgBlurBackground.setImageBitmap(Bitmap.createScaledBitmap(cover, w, h, true));
    }
    
    public void setOnMusicUpdateListener(OnMusicUpdateListener listener) {
        this.listener = listener;
    }
    
    public void bindViews(ImageView albumCover, ImageView musicSource, TextView sourceText, 
                         TextView titleText, TextView artistText,
                         ImageView playPauseBtn) {
        this.imgAlbumCover = albumCover;
        this.imgMusicSource = musicSource;
        this.textMusicSource = sourceText;
        this.textSongTitle = titleText;
        this.textSongArtist = artistText;
        this.btnPlayPause = playPauseBtn;
    }
    
    public void bindLyricsViews(ViewGroup container) {
        this.lyricsContainer = container;
        if (container != null) {
            // После завершения или изменения разметки пересчитываем число видимых строк текста песни
            container.getViewTreeObserver().addOnGlobalLayoutListener(this::updateLyricsDisplay);
        }
    }
    
    /**
     * Привязка «Динамического острова» в строке состояния: анимация волны + название + текущая строка
     */
    public void bindIslandViews(View container, ImageView wave, TextView title, TextView lyric) {
        this.islandContainer = container;
        this.islandWave = wave;
        this.islandTitle = title;
        this.islandLyric = lyric;
        if (lyric != null) {
            lyric.setSelected(true); // Запуск бегущей строки
        }
        loadWaveFrames();
    }

    private void loadWaveFrames() {
        try {
            waveIdleFrame = BitmapFactory.decodeStream(
                    activity.getAssets().open("webui/img/island/Y1.png"));
            waveFrames = new Bitmap[5];
            for (int i = 0; i < waveFrames.length; i++) {
                waveFrames[i] = BitmapFactory.decodeStream(
                        activity.getAssets().open("webui/img/island/Y" + (11 + i) + ".png"));
            }
            if (islandWave != null) {
                islandWave.setImageBitmap(waveIdleFrame);
            }
        } catch (Exception e) {
            Log.e(TAG, "Ошибка загрузки анимации эквалайзера: " + e.getMessage());
        }
    }

    private void updateIslandLyric(String text) {
        String safe = text == null ? "" : text;
        setTextIfChanged(islandLyric, safe);
        if (islandLyric != null) {
            int lyricVis = safe.isEmpty() ? View.GONE : View.VISIBLE;
            if (islandLyric.getVisibility() != lyricVis) {
                islandLyric.setVisibility(lyricVis);
            }
            if (lyricVis == View.VISIBLE) {
                islandLyric.setSelected(true);
            }
        }
        updateIslandVisibility();
    }

    /**
     * Вызываем setText только при смене текста, чтобы избежать лишнего срабатывания марquee и
     * предупреждения StaticLayout «maxLineHeight should not be -1»
     */
    private void setTextIfChanged(TextView tv, String text) {
        if (tv == null) return;
        CharSequence old = tv.getText();
        if (old == null || !old.toString().equals(text)) {
            tv.setText(text);
        }
    }

    public void setOnIslandVisibilityChangedListener(Runnable listener) {
        this.onIslandVisibilityChangedListener = listener;
    }

    public void refreshIslandVisibility() {
        updateIslandVisibility();
    }

    private void updateIslandVisibility() {
        if (islandContainer == null) return;
        int oldVis = islandContainer.getVisibility();
        if (activity != null && !StatusBarPreferences.isShowIsland(activity)) {
            islandContainer.setVisibility(View.GONE);
            if (oldVis != View.GONE && onIslandVisibilityChangedListener != null) {
                onIslandVisibilityChangedListener.run();
            }
            return;
        }
        boolean hasTitle = currentTitle != null && !currentTitle.isEmpty();
        boolean hasLyric = islandLyric != null && islandLyric.getText().length() > 0;
        int newVis = (hasTitle || hasLyric) ? View.VISIBLE : View.GONE;
        islandContainer.setVisibility(newVis);
        if (onIslandVisibilityChangedListener != null && (oldVis != newVis || newVis == View.VISIBLE)) {
            onIslandVisibilityChangedListener.run();
        }
    }

    private void startWaveAnimation() {
        if (islandWave == null || waveFrames == null || waveAnimRunnable != null) return;
        waveAnimRunnable = new Runnable() {
            @Override
            public void run() {
                islandWave.setImageBitmap(waveFrames[waveFrameIndex]);
                waveFrameIndex = (waveFrameIndex + 1) % waveFrames.length;
                handler.postDelayed(this, 150);
            }
        };
        handler.post(waveAnimRunnable);
    }

    private void stopWaveAnimation() {
        if (waveAnimRunnable != null) {
            handler.removeCallbacks(waveAnimRunnable);
            waveAnimRunnable = null;
        }
        waveFrameIndex = 0;
        if (islandWave != null && waveIdleFrame != null) {
            islandWave.setImageBitmap(waveIdleFrame);
        }
    }

    public void startListening() {
        try {
            notificationMonitor = new NotificationMonitor(activity);
            notificationMonitor.setOnMediaInfoListener(new NotificationMonitor.OnMediaInfoListener() {
                @Override
                public void onMediaInfoChanged(String packageName, String title, String artist, Bitmap albumArt, boolean playing) {
                    handler.post(() -> {
                        currentPackageName = packageName != null ? packageName : "";
                        currentTitle = title != null ? title : "";
                        currentArtist = artist != null ? artist : "";
                        currentAlbumArt = albumArt;
                        isPlaying = playing;
                        updateMusicUI();
                    });
                }
                
                @Override
                public void onNotificationServiceConnected() {
                }
            });
            
            notificationMonitor.startMonitoring();
            
            startPeriodicRefresh();
            
        } catch (Exception e) {
            Log.e(TAG, "Ошибка запуска отслеживания музыки: " + e.getMessage());
            Toast.makeText(activity, "Ошибка отслеживания музыки: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }
    
    private void startPeriodicRefresh() {
        refreshRunnable = new Runnable() {
            @Override
            public void run() {
                notificationMonitor.refreshFromNotificationService();
                handler.postDelayed(this, REFRESH_INTERVAL);
            }
        };
        handler.postDelayed(refreshRunnable, 1000);
    }
    
    private void updateMusicUI() {
        boolean hasTitle = currentTitle != null && !currentTitle.isEmpty();
        boolean hasArtist = currentArtist != null && !currentArtist.isEmpty();
        String newTrackKey = currentPackageName + "\u0000" + currentTitle + "\u0000" + currentArtist;
        boolean trackChanged = !newTrackKey.equals(lastTrackKey);
        if (trackChanged) {
            lastTrackKey = newTrackKey;
        }

        setTextIfChanged(textSongTitle, hasTitle ? currentTitle : "Нет воспроизведения");
        setTextIfChanged(islandTitle, currentTitle);
        if (lyricTexts.isEmpty()) {
            updateIslandLyric(hasTitle && hasArtist ? currentArtist : null);
        } else {
            updateIslandVisibility();
        }

        setTextIfChanged(textSongArtist, currentArtist);
        // При отсутствии сведений о треке скрываем заглушку исполнителя
        if (textSongArtist != null) {
            textSongArtist.setVisibility(hasTitle && hasArtist ? View.VISIBLE : View.GONE);
        }
        
        if (imgAlbumCover != null) {
            if (currentAlbumArt != null && currentAlbumArt != lastCoverBitmap) {
                lastCoverBitmap = currentAlbumArt;
                RoundedBitmapDrawable circular = RoundedBitmapDrawableFactory.create(
                        activity.getResources(), currentAlbumArt);
                circular.setCircular(true);
                imgAlbumCover.setImageDrawable(circular);
                updateBlurBackground(currentAlbumArt);
            } else if (currentAlbumArt == null && (trackChanged || !hasTitle) && lastCoverBitmap != null) {
                lastCoverBitmap = null;
                if (defaultCoverBitmap != null) {
                    RoundedBitmapDrawable circular = RoundedBitmapDrawableFactory.create(
                            activity.getResources(), defaultCoverBitmap);
                    circular.setCircular(true);
                    imgAlbumCover.setImageDrawable(circular);
                    updateBlurBackground(defaultCoverBitmap);
                } else {
                    imgAlbumCover.setImageDrawable(null);
                    if (imgBlurBackground != null) {
                        imgBlurBackground.setImageDrawable(null);
                    }
                }
            }
        }
        
        // При отсутствии сведений о треке скрываем иконку и название источника
        String sourceName = hasTitle && !currentPackageName.isEmpty()
                ? getAppName(currentPackageName) : "";
        if (textMusicSource != null) {
            setTextIfChanged(textMusicSource, sourceName);
            textMusicSource.setVisibility(sourceName.isEmpty() ? View.GONE : View.VISIBLE);
        }
        
        if (imgMusicSource != null) {
            if (!sourceName.isEmpty()) {
                Drawable appIcon = getAppIcon(currentPackageName);
                if (appIcon != null) {
                    imgMusicSource.setImageDrawable(appIcon);
                }
            }
            imgMusicSource.setVisibility(sourceName.isEmpty() ? View.GONE : View.VISIBLE);
        }
        
        if (btnPlayPause != null) {
            updatePlayPauseButton(isPlaying);
        }
        
        if (isPlaying) {
            startLyricsUpdateTimer();
            startWaveAnimation();
        } else {
            stopLyricsUpdateTimer();
            stopWaveAnimation();
        }
        
        if (listener != null) {
            listener.onMusicUpdate(currentPackageName, currentTitle, currentArtist, 
                                   currentAlbumArt, isPlaying);
            listener.onPlaybackStateChanged(isPlaying);
        }
    }
    
    private void stopLyricsUpdateTimer() {
        if (lyricsUpdateRunnable != null) {
            handler.removeCallbacks(lyricsUpdateRunnable);
            lyricsUpdateRunnable = null;
        }
    }
    
    private void updateLyricsDisplay() {
        if (lyricsContainer == null) return;

        if (lyricTexts.isEmpty()) {
            lyricsContainer.removeAllViews();
            lastRenderedIndex = -1;
            lastRenderedLyrics = null;
            lastRenderedLineCount = -1;
            boolean hasTitle = currentTitle != null && !currentTitle.isEmpty();
            boolean hasArtist = currentArtist != null && !currentArtist.isEmpty();
            updateIslandLyric(hasTitle && hasArtist ? currentArtist : null);
            return;
        }

        if (currentLyricIndex < 0 || currentLyricIndex >= lyricTexts.size()) {
            return;
        }

        updateIslandLyric(lyricTexts.get(currentLyricIndex));

        // Перерисовка при смене текста песни или изменении размеров карточки
        int lineCount = computeLyricLineCount();
        if (currentLyricIndex == lastRenderedIndex
                && lyricTexts == lastRenderedLyrics
                && lineCount == lastRenderedLineCount) {
            return;
        }
        lastRenderedIndex = currentLyricIndex;
        lastRenderedLyrics = lyricTexts;
        lastRenderedLineCount = lineCount;

        renderLyricLines(lineCount);
    }

    /**
     * Расчёт числа видимых строк по доступной высоте между текстом и кнопками
     * (текущая строка 20sp, остальные 15sp), по умолчанию 3 строки.
     */
    private int computeLyricLineCount() {
        int available = computeAvailableLyricHeight();
        if (available <= 0) {
            return 3;
        }
        int currentH = measureLyricLineHeight(LYRIC_CURRENT_SIZE_SP, LYRIC_CURRENT_PADDING_DP);
        int neighborH = measureLyricLineHeight(LYRIC_NEIGHBOR_SIZE_SP, LYRIC_NEIGHBOR_PADDING_DP);
        if (currentH <= 0 || neighborH <= 0) {
            return 3;
        }
        int count = 1;
        int used = currentH;
        // Увеличиваем симметрично вверх и вниз, сохраняя текущую строку по центру
        while (count + 2 <= LYRIC_LINE_MAX && used + neighborH * 2 <= available) {
            count += 2;
            used += neighborH * 2;
        }
        return count;
    }

    /** Доступная высота под текст песни над кнопками управления (px), 0 если разметка не завершена */
    private int computeAvailableLyricHeight() {
        if (!(lyricsContainer.getParent() instanceof View)) {
            return 0;
        }
        View parent = (View) lyricsContainer.getParent();
        View controls = parent.findViewById(R.id.layout_music_controls);
        View artist = parent.findViewById(R.id.text_song_artist_center);
        if (controls == null || artist == null) {
            return 0;
        }
        // Оставляем по 8dp отступов сверху и снизу (marginTop/marginBottom контейнера)
        return controls.getTop() - artist.getBottom() - dpToPx(16);
    }

    /** Измерение высоты строки текста песни для заданного размера шрифта (px) */
    private int measureLyricLineHeight(int textSizeSp, int verticalPaddingDp) {
        TextView tv = new TextView(activity);
        tv.setText("А");
        tv.setTextSize(textSizeSp);
        int padding = dpToPx(verticalPaddingDp);
        tv.setPadding(0, padding, 0, padding);
        tv.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return tv.getMeasuredHeight();
    }

    /**
     * Отрисовка текста песни: текущая строка (акцент) по центру, сверху и снизу — соседние строки
     * (стиль карточки музыкального плеера)
     */
    private void renderLyricLines(int lineCount) {
        lyricsContainer.removeAllViews();

        int accentColor = cn.youth996.ui.manager.ThemeManager.getEffectiveAccentColor(activity);
        int secondaryColor = ContextCompat.getColor(activity, R.color.dark_tech_text_secondary);
        Typeface mediumTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL);

        int size = lyricTexts.size();
        // Текущая строка всегда по центру: по (lineCount-1)/2 строк сверху и снизу, пустые строки для центровки
        int start = currentLyricIndex - (lineCount - 1) / 2;
        int end = start + lineCount;

        for (int idx = start; idx < end; idx++) {
            TextView tv = new TextView(activity);
            if (idx >= 0 && idx < size) {
                tv.setText(lyricTexts.get(idx));
            } else {
                tv.setText(" "); // Пустая строка-заглушка для центровки и стабильной высоты
            }
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);

            if (idx == currentLyricIndex) {
                // Текущая строка: 20sp + акцентный цвет + жирный шрифт
                tv.setTextSize(LYRIC_CURRENT_SIZE_SP);
                tv.setTextColor(accentColor);
                tv.setTypeface(mediumTypeface);
                tv.setAlpha(1.0f);
                applyLyricShadow(tv, 0x40000000);
                int padding = dpToPx(LYRIC_CURRENT_PADDING_DP);
                tv.setPadding(0, padding, 0, padding);
            } else {
                // Соседние строки: 15sp + полупрозрачный цвет (повышенная непрозрачность для читаемости на размытом фоне)
                tv.setTextSize(LYRIC_NEIGHBOR_SIZE_SP);
                tv.setTextColor(secondaryColor);
                tv.setAlpha(0.9f);
                applyLyricShadow(tv, 0x33000000);
                int padding = dpToPx(LYRIC_NEIGHBOR_PADDING_DP);
                tv.setPadding(0, padding, 0, padding);
            }
            lyricsContainer.addView(tv);
        }
    }

    /**
     * Тень текста песни для контраста на светлых и тёмных участках размытой обложки
     * (до API 28 аппаратное ускорение игнорирует тень, поэтому включаем программный слой)
     */
    private void applyLyricShadow(TextView tv, int shadowColor) {
        tv.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        tv.setShadowLayer(3f, 0f, 1f, shadowColor);
    }

    private int dpToPx(int dp) {
        return Math.round(dp * activity.getResources().getDisplayMetrics().density);
    }
    
    private String removeTimeTag(String lyric) {
        if (lyric == null) return "";
        return lyric.replaceAll("\\[\\d{2}:\\d{2}\\.\\d{2,}\\]", "").trim();
    }
    
    public void updateLyrics(String[] lyrics) {
        if (lyrics != null && lyrics.length > 0) {
            this.currentLyrics = lyrics;
            List<String> texts = new ArrayList<>(lyrics.length);
            for (String line : lyrics) {
                texts.add(removeTimeTag(line));
            }
            this.lyricTexts = texts;
            this.currentLyricIndex = 0;
            updateLyricsDisplay();
            startLyricsUpdateTimer();
        }
    }

    /**
     * Внешнее управление текстом: передаётся полный список строк (без тегов времени) и индекс текущей.
     * Пустой список очищает остаточный текст на карточке и в «Динамическом острове».
     */
    public void updateLyrics(List<String> lyrics, int index) {
        if (lyrics == null) {
            lyrics = new ArrayList<>();
        }
        this.lyricTexts = lyrics;
        // Обнуляем встроенный источник текста во избежание конфликта с внешним сервисом
        this.currentLyrics = new String[0];
        this.currentLyricIndex = lyrics.isEmpty()
                ? 0
                : Math.max(0, Math.min(index, lyrics.size() - 1));
        updateLyricsDisplay();
    }
    
    private void startLyricsUpdateTimer() {
        if (lyricsUpdateRunnable != null) {
            handler.removeCallbacks(lyricsUpdateRunnable);
        }
        
        lyricsUpdateRunnable = new Runnable() {
            @Override
            public void run() {
                updateCurrentLyricPosition();
                handler.postDelayed(this, 500);
            }
        };
        handler.post(lyricsUpdateRunnable);
    }
    
    private void updateCurrentLyricPosition() {
        if (notificationMonitor == null || !isPlaying || currentLyrics.length == 0) {
            return;
        }
        
        try {
            MediaController controller = notificationMonitor.getMediaController();
            if (controller != null) {
                android.media.session.PlaybackState state = controller.getPlaybackState();
                if (state != null) {
                    long position = state.getPosition();
                    if (position != currentPosition) {
                        currentPosition = position;
                        updateLyricIndexByPosition(position);
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error getting position: " + e.getMessage());
        }
    }
    
    private void updateLyricIndexByPosition(long positionMs) {
        if (currentLyrics.length == 0) return;
        
        int newIndex = 0;
        for (int i = 0; i < currentLyrics.length; i++) {
            if (getLyricTimeMs(currentLyrics[i]) <= positionMs) {
                newIndex = i;
            } else {
                break;
            }
        }
        
        if (newIndex != currentLyricIndex) {
            currentLyricIndex = newIndex;
            updateLyricsDisplay();
        }
    }
    
    private long getLyricTimeMs(String lyric) {
        try {
            if (lyric == null || lyric.length() < 10) return 0;
            
            int bracketStart = lyric.indexOf('[');
            int bracketEnd = lyric.indexOf(']');
            
            if (bracketStart >= 0 && bracketEnd > bracketStart) {
                String timeStr = lyric.substring(bracketStart + 1, bracketEnd);
                String[] parts = timeStr.split(":");
                if (parts.length == 2) {
                    int minutes = Integer.parseInt(parts[0]);
                    String[] secParts = parts[1].split("\\.");
                    int seconds = Integer.parseInt(secParts[0]);
                    int millis = 0;
                    if (secParts.length > 1) {
                        millis = Integer.parseInt(secParts[1]);
                        if (secParts[1].length() == 2) {
                            millis *= 10;
                        }
                    }
                    return (minutes * 60 + seconds) * 1000L + millis;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error parsing lyric time: " + e.getMessage());
        }
        return 0;
    }
    
    public void highlightLyric(int index) {
        if (index >= 0 && index < lyricTexts.size()) {
            this.currentLyricIndex = index;
            updateLyricsDisplay();
        }
    }

    public void updateCurrentLyrics(String lyrics) {
        if (lyrics != null && !lyrics.isEmpty()) {
            this.currentLyrics = new String[]{lyrics};
            this.lyricTexts = new ArrayList<>();
            this.lyricTexts.add(removeTimeTag(lyrics));
            this.currentLyricIndex = 0;
            updateLyricsDisplay();
            Log.d(TAG, "Updated lyrics: " + lyrics);
        }
    }
    
    private String getAppName(String packageName) {
        try {
            if (packageName.contains(".")) {
                PackageManager pm = activity.getPackageManager();
                ApplicationInfo appInfo = pm.getApplicationInfo(packageName, 0);
                return pm.getApplicationLabel(appInfo).toString();
            }
            return packageName;
        } catch (Exception e) {
            return packageName;
        }
    }
    
    private Drawable getAppIcon(String packageName) {
        try {
            if (packageName.contains(".")) {
                PackageManager pm = activity.getPackageManager();
                return pm.getApplicationIcon(packageName);
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }
    
    public void playPause() {
        cn.youth996.ui.core.SteeringWheelActionExecutor.dispatchMediaAction(
                activity, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
    }

    public void nextTrack() {
        cn.youth996.ui.core.SteeringWheelActionExecutor.dispatchMediaAction(
                activity, android.view.KeyEvent.KEYCODE_MEDIA_NEXT);
    }

    public void previousTrack() {
        cn.youth996.ui.core.SteeringWheelActionExecutor.dispatchMediaAction(
                activity, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS);
    }
    
    public void openMusicApp() {
        String targetPkg = currentPackageName;
        if (targetPkg == null || targetPkg.isEmpty() || targetPkg.equals("music.broadcast")) {
            targetPkg = cn.youth996.ui.core.DesktopCardSettings.getMusicPackage(activity);
        }
        if (targetPkg == null || targetPkg.isEmpty()) {
            String[] belarusMusicPackages = {
                    "ru.yandex.music",
                    "com.badmanners2",
                    "com.badmanners.murglar",
                    "com.vk.music",
                    "com.vkontakte.android",
                    "com.spotify.music",
                    "com.google.android.apps.youtube.music",
                    "com.zvooq.openplay",
                    "fm.mts.music",
                    "com.aimp.player",
                    "com.maxmpz.audioplayer",
                    "org.videolan.vlc",
                    "by.unistar.radio",
                    "com.android.music"
            };
            PackageManager pm = activity.getPackageManager();
            for (String pkg : belarusMusicPackages) {
                if (pm.getLaunchIntentForPackage(pkg) != null) {
                    targetPkg = pkg;
                    break;
                }
            }
        }
        if (targetPkg != null && !targetPkg.isEmpty() && !targetPkg.equals("music.broadcast")) {
            try {
                Intent launchIntent = activity.getPackageManager().getLaunchIntentForPackage(targetPkg);
                if (launchIntent != null) {
                    activity.startActivity(launchIntent);
                    return;
                }
            } catch (Exception e) {
                Log.e(TAG, "Ошибка запуска музыкального приложения: " + e.getMessage());
            }
        }
        Toast.makeText(activity, "Музыкальное приложение не найдено", Toast.LENGTH_SHORT).show();
    }
    
    public boolean hasActiveMusic() {
        return currentPackageName != null && !currentPackageName.isEmpty();
    }
    
    public String getCurrentPackageName() {
        return currentPackageName;
    }
    
    public boolean isCurrentlyPlaying() {
        return isPlaying;
    }
    
    public void stopListening() {
        stopWaveAnimation();
        if (refreshRunnable != null) {
            handler.removeCallbacks(refreshRunnable);
        }
        if (notificationMonitor != null) {
            notificationMonitor.stopMonitoring();
        }
    }
    
    /**
     * Возвращает экземпляр NotificationMonitor
     * Внешняя проверка состояния разрешения
     */
    public NotificationMonitor getNotificationMonitor() {
        return notificationMonitor;
    }
    
    /**
     * Перезапуск слушателя музыки (после выдачи прав ADB)
     */
    public void restartListening() {
        stopListening();
        
        handler.postDelayed(() -> {
            notificationMonitor = new NotificationMonitor(activity);
            notificationMonitor.setOnMediaInfoListener(new NotificationMonitor.OnMediaInfoListener() {
                @Override
                public void onMediaInfoChanged(String packageName, String title, String artist, Bitmap albumArt, boolean playing) {
                    handler.post(() -> {
                        currentPackageName = packageName != null ? packageName : "";
                        currentTitle = title != null ? title : "";
                        currentArtist = artist != null ? artist : "";
                        currentAlbumArt = albumArt;
                        isPlaying = playing;
                        updateMusicUI();
                    });
                }
                
                @Override
                public void onNotificationServiceConnected() {
                }
            });
            
            notificationMonitor.checkPermissionAndStart();
            startPeriodicRefresh();
        }, 500);
    }
}
