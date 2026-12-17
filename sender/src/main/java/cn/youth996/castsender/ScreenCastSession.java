package cn.youth996.castsender;

import android.content.Context;
import android.content.res.Resources;
import android.hardware.display.VirtualDisplay;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.Surface;
import android.view.WindowManager;

import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Сессия трансляции экрана: захват -> кодирование H.264 -> отправка по TCP на ГУ
 *
 * Протокол с приёмником на ГУ:
 *   [4 байта длина big-endian][1 байт тип][payload]
 *   type 1 = AnnexB SPS/PPS, type 2 = кадр H.264, type 3 = JSON-команда
 */
public class ScreenCastSession {

    private static final String TAG = "ScreenCastSession";

    public static final int PORT = 9010;

    /** Ограничение длинной стороны захвата: чётко на экране ГУ и умеренная нагрузка на телефон */
    private static final int MAX_LONG_SIDE = 1600;
    private static final int DPI = 160;
    /** Базовые FPS и битрейт: при изменении FPS битрейт масштабируется пропорционально */
    private static final int BASE_FRAME_RATE = 30;
    private static final int BASE_BIT_RATE = 4_000_000;
    private static final int MIN_BIT_RATE = 1_500_000;
    private static final int MAX_BIT_RATE = 8_000_000;
    private static final int I_FRAME_INTERVAL = 2;

    /** Режимы заполнения экрана: поместиться / обрезка / растянуть */
    public static final int FILL_FIT = 0;
    public static final int FILL_CROP = 1;
    public static final int FILL_STRETCH = 2;

    public interface Listener {
        void onState(String text);
    }

    private final Context context;
    private final MediaProjection projection;
    private final String host;
    private final Listener listener;

    /** Выбранная частота кадров */
    private final int frameRate;
    /** Соотношение сторон на ГУ (ширина/высота), 0 = исходное */
    private volatile float displayAspect;
    /** Режим заполнения на ГУ (константы FILL_*) */
    private volatile int fillMode;

    /** Разрешение захвата: подстраивается под текущую ориентацию телефона */
    private volatile int captureWidth;
    private volatile int captureHeight;
    /** Последняя зафиксированная ориентация экрана для отслеживания поворота */
    private volatile int lastRotation;
    private long lastRotationCheckMs;

    private volatile boolean stopped;

    private Thread worker;
    private Thread controlThread;

    private Socket socket;
    private DataOutputStream out;
    private DataInputStream in;

    private MediaCodec codec;
    private Surface inputSurface;
    private VirtualDisplay virtualDisplay;

    private byte[] codecConfig;

    public ScreenCastSession(Context context, MediaProjection projection, String host, int frameRate,
                             float displayAspect, int fillMode, Listener listener) {
        this.context = context == null ? null : context.getApplicationContext();
        this.projection = projection;
        this.host = host;
        this.frameRate = frameRate > 0 ? frameRate : BASE_FRAME_RATE;
        this.displayAspect = displayAspect;
        this.fillMode = fillMode;
        this.listener = listener;
        int[] size = computeCaptureSize();
        this.captureWidth = size[0];
        this.captureHeight = size[1];
        this.lastRotation = currentRotation();
    }

    /**
     * Обновляет пропорции и режим заполнения на лету без переподключения
     */
    public void updateDisplayConfig(float aspect, int mode) {
        this.displayAspect = aspect;
        this.fillMode = mode;
        try {
            synchronized (this) {
                if (out != null) {
                    sendControl(buildDisplayJson());
                }
            }
        } catch (IOException e) {
            Log.w(TAG, "Ошибка отправки конфигурации экрана: " + e.getMessage());
        }
    }

    /**
     * Кодек H.264 требует чётные ширина и высота во избежание отказа или обрезки
     */
    private static int toEvenSize(int value) {
        int even = value & ~1;
        return Math.max(2, even);
    }

    /**
     * Вычисляет разрешение захвата по ориентации (в ландшафте длинная сторона — ширина) с ограничением максимума
     */
    private int[] computeCaptureSize() {
        int width = 0;
        int height = 0;
        Display display = getDefaultDisplay();
        if (display != null) {
            DisplayMetrics metrics = new DisplayMetrics();
            display.getRealMetrics(metrics);
            width = metrics.widthPixels;
            height = metrics.heightPixels;
        }
        if (width <= 0 || height <= 0) {
            DisplayMetrics metrics = Resources.getSystem().getDisplayMetrics();
            width = metrics.widthPixels;
            height = metrics.heightPixels;
        }
        if (width <= 0 || height <= 0) {
            width = 720;
            height = 1280;
        }
        int longSide = Math.max(width, height);
        float scale = Math.min(1f, MAX_LONG_SIDE / (float) longSide);
        return new int[]{
                toEvenSize(Math.round(width * scale)),
                toEvenSize(Math.round(height * scale))};
    }

    @SuppressWarnings("deprecation")
    private Display getDefaultDisplay() {
        if (context == null) {
            return null;
        }
        WindowManager manager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        return manager == null ? null : manager.getDefaultDisplay();
    }

    private int currentRotation() {
        Display display = getDefaultDisplay();
        return display == null ? Surface.ROTATION_0 : display.getRotation();
    }

    /**
     * Увеличивает битрейт с ростом FPS для сохранения чёткости картинки
     */
    private int computeBitRate() {
        int bitRate = (int) ((long) BASE_BIT_RATE * frameRate / BASE_FRAME_RATE);
        return Math.max(MIN_BIT_RATE, Math.min(MAX_BIT_RATE, bitRate));
    }

    public void start() {
        worker = new Thread(this::run, "cast-sender");
        worker.start();
    }

    public void stop() {
        stopped = true;
        closeSocket();
        Thread t = worker;
        if (t != null) {
            t.interrupt();
        }
    }

    private void run() {
        while (!stopped) {
            try {
                connect();
                notifyState("Подключено к " + host + ", запуск захвата экрана");
                runEncoder();
            } catch (Exception e) {
                Log.w(TAG, "Трансляция прервана", e);
                if (!stopped) {
                    notifyState(describeError(e));
                }
            } finally {
                releaseEncoder();
                closeSocket();
            }
            if (stopped) {
                break;
            }
            sleepQuietly(2000);
        }
        notifyState("Остановлено");
    }

    private void connect() throws IOException {
        Socket s = new Socket();
        s.connect(new InetSocketAddress(host, PORT), 4000);
        s.setTcpNoDelay(true);
        socket = s;
        out = new DataOutputStream(s.getOutputStream());
        in = new DataInputStream(s.getInputStream());
        // Сообщаем ГУ разрешение декодера и параметры отображения
        sendControl(buildDisplayJson());
        startControlReader();
    }

    /**
     * Параметры отображения отправляются при каждом подключении для корректного масштабирования на ГУ
     */
    private String buildDisplayJson() {
        return "{\"width\":" + captureWidth + ",\"height\":" + captureHeight
                + ",\"rotation\":0,\"aspect\":" + displayAspect + ",\"mode\":" + fillMode + "}";
    }

    private void runEncoder() throws IOException {
        MediaCodec encoder = createEncoder(captureWidth, captureHeight);
        Surface surface = encoder.createInputSurface();
        encoder.start();

        synchronized (this) {
            codec = encoder;
            inputSurface = surface;
        }

        virtualDisplay = projection.createVirtualDisplay("youthcast", captureWidth, captureHeight, DPI,
                android.hardware.display.DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface, null, null);

        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (!stopped) {
            // При смене ориентации пересоздаём кодек во избежание растяжения или чёрных полос
            maybeSwitchForRotation();
            MediaCodec current = codec;
            if (current == null) {
                sleepQuietly(20);
                continue;
            }
            int index = current.dequeueOutputBuffer(info, 5000);
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                captureCodecConfig(current.getOutputFormat());
                continue;
            }
            if (index < 0) {
                continue;
            }
            if (info.size > 0) {
                ByteBuffer buffer = current.getOutputBuffer(index);
                if (buffer != null) {
                    buffer.position(info.offset);
                    buffer.limit(info.offset + info.size);
                    byte[] data = new byte[info.size];
                    buffer.get(data);
                    sendVideo(data);
                    buffer.clear();
                }
            }
            current.releaseOutputBuffer(index, false);
        }
    }

    /**
     * Создаёт кодек H.264 с входом через Surface
     */
    private MediaCodec createEncoder(int width, int height) throws IOException {
        MediaCodec encoder = MediaCodec.createEncoderByType("video/avc");
        MediaFormat format = MediaFormat.createVideoFormat("video/avc", width, height);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        format.setInteger(MediaFormat.KEY_BIT_RATE, computeBitRate());
        format.setInteger(MediaFormat.KEY_FRAME_RATE, frameRate);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL);
        // С Android 10 позволяет кодеку отбрасывать лишние кадры для соблюдения выбранного FPS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            format.setInteger(MediaFormat.KEY_MAX_FPS_TO_ENCODER, frameRate);
        }
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        return encoder;
    }

    /**
     * Опрашивает ориентацию экрана и пересоздаёт кодек при повороте
     */
    private void maybeSwitchForRotation() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastRotationCheckMs < 250) {
            return;
        }
        lastRotationCheckMs = now;
        int rotation = currentRotation();
        if (rotation == lastRotation) {
            return;
        }
        lastRotation = rotation;
        int[] size = computeCaptureSize();
        if (size[0] == captureWidth && size[1] == captureHeight) {
            return;
        }
        try {
            switchEncoder(size[0], size[1]);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка смены разрешения кодирования: " + e.getMessage());
        }
    }

    /**
     * Сохраняет те же MediaProjection / VirtualDisplay, заменяя только кодек и размер (resize).
     * С Android 14 один MediaProjection допускает лишь один VirtualDisplay, поэтому обязателен resize.
     */
    private void switchEncoder(int width, int height) throws IOException {
        Log.i(TAG, "Ориентация изменена, разрешение захвата: " + width + "x" + height);
        MediaCodec newCodec = createEncoder(width, height);
        Surface newSurface = newCodec.createInputSurface();
        newCodec.start();

        MediaCodec oldCodec;
        Surface oldSurface;
        synchronized (this) {
            oldCodec = codec;
            oldSurface = inputSurface;
            codec = newCodec;
            inputSurface = newSurface;
            codecConfig = null;
        }
        captureWidth = width;
        captureHeight = height;

        try {
            VirtualDisplay display = virtualDisplay;
            if (display != null) {
                display.setSurface(newSurface);
                display.resize(width, height, DPI);
            }
            // Сначала отправляем новое разрешение, затем новые параметры кодека и кадр
            sendControl(buildDisplayJson());
        } finally {
            releaseCodec(oldCodec, oldSurface);
        }
    }

    private void captureCodecConfig(MediaFormat format) {
        ByteBuffer csd0 = format.getByteBuffer("csd-0");
        ByteBuffer csd1 = format.getByteBuffer("csd-1");
        byte[] first = toBytes(csd0);
        byte[] second = toBytes(csd1);
        if (first == null && second == null) {
            return;
        }
        byte[] merged = first == null ? second
                : (second == null ? first : concat(first, second));
        codecConfig = merged;
        Log.i(TAG, "Параметры кодека получены, длина " + merged.length);
    }

    private void sendVideo(byte[] data) throws IOException {
        if (codecConfig != null) {
            sendPacket(1, codecConfig);
            codecConfig = null;
        }
        sendPacket(2, data);
    }

    private void sendControl(String json) throws IOException {
        byte[] payload = json.getBytes("UTF-8");
        sendPacket(3, payload);
    }

    private void sendPacket(int type, byte[] payload) throws IOException {
        DataOutputStream stream = out;
        Socket current = socket;
        if (stream == null || current == null || current.isClosed()) {
            throw new IOException("Соединение разорвано");
        }
        synchronized (this) {
            stream.writeInt(payload.length);
            stream.writeByte(type);
            stream.write(payload);
            stream.flush();
        }
    }

    /**
     * По команде {"cmd":"keyframe"} от ГУ немедленно запрашивает ключевой кадр у кодека
     */
    private void startControlReader() {
        controlThread = new Thread(() -> {
            try {
                while (!stopped) {
                    int length = in.readInt();
                    int type = in.readUnsignedByte();
                    if (length <= 0 || length > 64 * 1024) {
                        break;
                    }
                    byte[] payload = new byte[length];
                    in.readFully(payload);
                    if (type != 3) {
                        continue;
                    }
                    JSONObject json = new JSONObject(new String(payload, "UTF-8"));
                    if ("keyframe".equals(json.optString("cmd"))) {
                        requestSyncFrame();
                    }
                }
            } catch (Exception e) {
                Log.d(TAG, "Канал управления закрыт: " + e.getMessage());
            }
        }, "cast-control");
        controlThread.start();
    }

    private void requestSyncFrame() {
        MediaCodec encoder;
        synchronized (this) {
            encoder = codec;
        }
        if (encoder == null) {
            return;
        }
        try {
            Bundle params = new Bundle();
            params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
            encoder.setParameters(params);
            Log.i(TAG, "Запрошен ключевой кадр");
        } catch (Exception e) {
            Log.w(TAG, "Ошибка запроса ключевого кадра: " + e.getMessage());
        }
    }

    private void releaseEncoder() {
        MediaCodec encoder;
        Surface surface;
        VirtualDisplay display;
        synchronized (this) {
            encoder = codec;
            surface = inputSurface;
            display = virtualDisplay;
            codec = null;
            inputSurface = null;
            virtualDisplay = null;
        }
        if (display != null) {
            try {
                display.release();
            } catch (Exception ignored) {
            }
        }
        releaseCodec(encoder, surface);
    }

    private void releaseCodec(MediaCodec encoder, Surface surface) {
        if (surface != null) {
            try {
                surface.release();
            } catch (Exception ignored) {
            }
        }
        if (encoder != null) {
            try {
                encoder.stop();
            } catch (Exception ignored) {
            }
            try {
                encoder.release();
            } catch (Exception ignored) {
            }
        }
    }

    private void closeSocket() {
        Socket current;
        synchronized (this) {
            current = socket;
            socket = null;
            out = null;
            in = null;
        }
        if (current != null) {
            try {
                current.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void notifyState(String text) {
        if (listener != null) {
            listener.onState(text);
        }
    }

    /**
     * Преобразует сетевые ошибки в понятные пользователю сообщения
     */
    private String describeError(Exception e) {
        if (e instanceof java.net.SocketTimeoutException) {
            return "Тайм-аут подключения: телефон и ГУ могут быть в разных сетях Wi-Fi (" + host + ":" + PORT + ")";
        }
        if (e instanceof java.net.ConnectException) {
            return "Не удалось подключиться к " + host + ":" + PORT + ": ГУ недоступно или неверный адрес";
        }
        if (e instanceof java.net.UnknownHostException) {
            return "Неверный адрес: " + host;
        }
        return "Ошибка трансляции: " + e.getClass().getSimpleName()
                + (e.getMessage() == null ? "" : " (" + e.getMessage() + ")");
    }

    private static byte[] toBytes(ByteBuffer buffer) {
        if (buffer == null) {
            return null;
        }
        ByteBuffer copy = buffer.duplicate();
        copy.rewind();
        byte[] data = new byte[copy.remaining()];
        copy.get(data);
        return data;
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] merged = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, merged, a.length, b.length);
        return merged;
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }
}
