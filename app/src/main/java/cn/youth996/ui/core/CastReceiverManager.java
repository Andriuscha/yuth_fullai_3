package cn.youth996.ui.core;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;

import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.Enumeration;

/**
 * 手机投屏接收端（一期：自研协议）
 *
 * 协议：TCP，默认端口 9010。每个数据包结构为
 * [4 字节长度 大端][1 字节类型][payload]
 *   type 1 = 编码参数（AnnexB 的 SPS/PPS）
 *   type 2 = 视频帧（AnnexB，通常为一帧 H.264）
 *   type 3 = 控制指令（JSON：{"width":1280,"height":720,"rotation":0}）
 *
 * 接收端使用 MediaCodec 解码 H.264 并直接输出到投屏卡片的 TextureView Surface。
 * 同时通过 NsdManager 注册 _youthcast._tcp 服务，供手机端自动发现车机。
 */
public final class CastReceiverManager {

    private static final String TAG = "CastReceiverManager";

    public static final int PORT = 9010;
    public static final String NSD_SERVICE_TYPE = "_youthcast._tcp";

    /** 状态回调 */
    public interface Listener {
        /**
         * @param state 0=空闲 1=监听中 2=已连接 3=投屏中 4=错误
         * @param info  附加信息（地址 / 分辨率 / 错误原因）
         */
        void onCastStateChanged(int state, String info);
    }

    /** 画面显示配置回调（手机端调整比例/填充方式时触发） */
    public interface DisplayConfigListener {
        /**
         * @param aspectRatio 目标宽高比，0 表示跟随手机原始比例
         * @param fillMode    0=完整显示 1=铺满裁切 2=拉伸铺满
         */
        void onDisplayConfigChanged(float aspectRatio, int fillMode);
    }

    public static final int STATE_IDLE = 0;
    public static final int STATE_LISTENING = 1;
    public static final int STATE_CONNECTED = 2;
    public static final int STATE_STREAMING = 3;
    public static final int STATE_ERROR = 4;

    private static final String MIME_TYPE = "video/avc";
    /** 单个包最大长度，防止非法长度导致内存暴涨 */
    private static final int MAX_PACKET_SIZE = 8 * 1024 * 1024;

    private static CastReceiverManager sInstance;

    public static synchronized CastReceiverManager get() {
        if (sInstance == null) {
            sInstance = new CastReceiverManager();
        }
        return sInstance;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();

    private Listener listener;
    private DisplayConfigListener displayConfigListener;
    private Context appContext;

    private volatile boolean running;
    private ServerSocket serverSocket;
    private Socket clientSocket;
    private Thread acceptThread;
    private Thread readThread;

    private NsdManager nsdManager;
    private NsdManager.RegistrationListener registrationListener;

    private MediaCodec decoder;
    private Surface surface;
    private boolean surfaceReady;
    private byte[] sps;
    private byte[] pps;
    private int videoWidth = 1280;
    private int videoHeight = 720;
    /** 车机端显示比例（宽/高），0 表示跟随视频原始比例 */
    private float displayAspect;
    /** 0=完整显示 1=铺满裁切 2=拉伸铺满 */
    private int fillMode;
    private boolean keyframeRequested;
    /** 是否已经收到过视频帧（用于旋转后只刷新画面尺寸，不回到“已连接”状态） */
    private boolean streaming;

    private CastReceiverManager() {
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setDisplayConfigListener(DisplayConfigListener listener) {
        this.displayConfigListener = listener;
    }

    public float getDisplayAspect() {
        return displayAspect;
    }

    public int getFillMode() {
        return fillMode;
    }

    /**
     * 启动监听服务（幂等）
     */
    public void start(Context context) {
        if (context == null) {
            return;
        }
        appContext = context.getApplicationContext();
        synchronized (lock) {
            if (running) {
                return;
            }
            running = true;
            acceptThread = new Thread(this::acceptLoop, "cast-accept");
            acceptThread.start();
        }
        registerNsd();
    }

    /**
     * 停止监听并释放解码器（幂等）
     */
    public void stop() {
        synchronized (lock) {
            if (!running) {
                return;
            }
            running = false;
        }
        unregisterNsd();
        closeClient();
        closeServer();
        releaseDecoder();
        synchronized (lock) {
            sps = null;
            pps = null;
            keyframeRequested = false;
            streaming = false;
            displayAspect = 0f;
            fillMode = 0;
        }
        notifyState(STATE_IDLE, "");
        Log.i(TAG, "Приём трансляции остановлен");
    }

    public boolean isRunning() {
        return running;
    }

    /**
     * 设置解码输出画面；Surface 为空时仅保留连接
     */
    public void setSurface(Surface target) {
        synchronized (lock) {
            if (surface != null && surface != target) {
                releaseDecoderLocked();
            }
            surface = target;
            surfaceReady = target != null && target.isValid();
            if (surfaceReady) {
                tryCreateDecoderLocked();
            }
        }
    }

    /**
     * 画面被销毁（TextureView 销毁）时调用
     */
    public void clearSurface() {
        synchronized (lock) {
            releaseDecoderLocked();
            surface = null;
            surfaceReady = false;
        }
    }

    /**
     * 请求手机端立刻发送关键帧（解码器刚就绪时调用）
     */
    public void requestKeyframe() {
        synchronized (lock) {
            if (!running) {
                return;
            }
            sendControlLocked("{\"cmd\":\"keyframe\"}");
        }
    }

    // ==================== 网络接收 ====================

    private void acceptLoop() {
        try {
            ServerSocket socket = new ServerSocket(PORT);
            socket.setReuseAddress(true);
            synchronized (lock) {
                serverSocket = socket;
            }
            Log.i(TAG, "Сервер трансляции слушает порт " + PORT);
            notifyState(STATE_LISTENING, getLocalIp() + ":" + PORT);
            while (running) {
                Socket incoming = socket.accept();
                Log.i(TAG, "Телефон подключён: " + incoming.getRemoteSocketAddress());
                synchronized (lock) {
                    closeClientLocked();
                    clientSocket = incoming;
                    streaming = false;
                }
                startReadThread(incoming);
            }
        } catch (IOException e) {
            synchronized (lock) {
                if (!running) {
                    return;
                }
            }
            Log.e(TAG, "Ошибка запуска сервера трансляции: " + e.getMessage());
            notifyState(STATE_ERROR, "Не удалось открыть порт " + PORT);
        }
    }

    private void startReadThread(Socket socket) {
        readThread = new Thread(() -> readLoop(socket), "cast-read");
        readThread.start();
    }

    private void readLoop(Socket socket) {
        notifyState(STATE_CONNECTED, socket.getRemoteSocketAddress() == null
                ? "Подключено" : String.valueOf(socket.getRemoteSocketAddress()));
        try (DataInputStream in = new DataInputStream(socket.getInputStream())) {
            byte[] lengthBuf = new byte[4];
            while (running) {
                in.readFully(lengthBuf);
                int length = ((lengthBuf[0] & 0xFF) << 24) | ((lengthBuf[1] & 0xFF) << 16)
                        | ((lengthBuf[2] & 0xFF) << 8) | (lengthBuf[3] & 0xFF);
                if (length <= 0 || length > MAX_PACKET_SIZE) {
                    Log.w(TAG, "Недопустимая длина пакета: " + length);
                    break;
                }
                int type = in.readUnsignedByte();
                byte[] payload = new byte[length];
                in.readFully(payload);
                handlePacket(type, payload);
            }
        } catch (IOException e) {
            Log.w(TAG, "Соединение трансляции разорвано: " + e.getMessage());
        } catch (IllegalStateException e) {
            Log.w(TAG, "Ошибка данных трансляции: " + e.getMessage());
        } finally {
            synchronized (lock) {
                if (clientSocket == socket) {
                    clientSocket = null;
                }
            }
            if (running) {
                notifyState(STATE_LISTENING, getLocalIp() + ":" + PORT);
            }
        }
    }

    private void handlePacket(int type, byte[] payload) {
        switch (type) {
            case 1:
                handleCodecConfig(payload);
                break;
            case 2:
                handleVideoFrame(payload);
                break;
            case 3:
                handleControl(payload);
                break;
            default:
                Log.w(TAG, "Неизвестный тип пакета: " + type);
                break;
        }
    }

    private void handleCodecConfig(byte[] payload) {
        byte[] newSps = null;
        byte[] newPps = null;
        int offset = 0;
        int size = payload.length;
        while (offset + 4 <= size) {
            // 查找 AnnexB 起始码 00 00 00 01 / 00 00 01
            int start = offset;
            if (payload[offset] == 0 && payload[offset + 1] == 0
                    && payload[offset + 2] == 1) {
                start = offset + 3;
                offset = start;
            } else if (offset + 4 <= size && payload[offset] == 0 && payload[offset + 1] == 0
                    && payload[offset + 2] == 0 && payload[offset + 3] == 1) {
                start = offset + 4;
                offset = start;
            }
            int next = start;
            while (next + 3 <= size) {
                if (payload[next] == 0 && payload[next + 1] == 0
                        && (payload[next + 2] == 1
                        || (next + 3 < size && payload[next + 2] == 0 && payload[next + 3] == 1))) {
                    break;
                }
                next++;
            }
            if (start < next) {
                int nalType = payload[start] & 0x1F;
                byte[] nal = new byte[(next - start) + 4];
                nal[0] = 0;
                nal[1] = 0;
                nal[2] = 0;
                nal[3] = 1;
                System.arraycopy(payload, start, nal, 4, next - start);
                if (nalType == 7) {
                    newSps = nal;
                } else if (nalType == 8) {
                    newPps = nal;
                }
            }
            if (next <= offset) {
                break;
            }
            offset = next;
        }
        synchronized (lock) {
            if (newSps != null) {
                sps = newSps;
            }
            if (newPps != null) {
                pps = newPps;
            }
            releaseDecoderLocked();
            tryCreateDecoderLocked();
        }
        if (sps != null) {
            Log.i(TAG, "Получены параметры кодека SPS/PPS");
        }
    }

    private void handleVideoFrame(byte[] payload) {
        synchronized (lock) {
            if (!running) {
                return;
            }
            if (decoder == null) {
                if (surfaceReady) {
                    tryCreateDecoderLocked();
                }
                if (decoder == null) {
                    return;
                }
            }
            try {
                int index = decoder.dequeueInputBuffer(10000);
                if (index >= 0) {
                    ByteBuffer buffer = decoder.getInputBuffer(index);
                    if (buffer != null) {
                        buffer.clear();
                        buffer.put(payload);
                        decoder.queueInputBuffer(index, 0, payload.length,
                                System.nanoTime() / 1000, 0);
                    }
                }
                drainOutputLocked();
                streaming = true;
                if (!keyframeRequested) {
                    keyframeRequested = true;
                    notifyState(STATE_STREAMING, videoWidth + "x" + videoHeight);
                }
            } catch (IllegalStateException e) {
                Log.w(TAG, "Ошибка декодирования, пересоздание декодера: " + e.getMessage());
                releaseDecoderLocked();
            }
        }
    }

    private void handleControl(byte[] payload) {
        try {
            JSONObject json = new JSONObject(new String(payload, "UTF-8"));
            int width = json.optInt("width", videoWidth);
            int height = json.optInt("height", videoHeight);
            float aspect = (float) json.optDouble("aspect", displayAspect);
            int mode = json.optInt("mode", fillMode);
            if (Float.isNaN(aspect) || Float.isInfinite(aspect) || aspect < 0f || aspect > 10f) {
                aspect = displayAspect;
            }
            if (mode < 0) {
                mode = 0;
            } else if (mode > 2) {
                mode = 2;
            }
            boolean resolutionChanged = width > 0 && height > 0
                    && (width != videoWidth || height != videoHeight);
            boolean layoutChanged;
            synchronized (lock) {
                videoWidth = width > 0 ? width : videoWidth;
                videoHeight = height > 0 ? height : videoHeight;
                layoutChanged = Math.abs(aspect - displayAspect) > 0.001f || mode != fillMode;
                displayAspect = aspect;
                fillMode = mode;
                if (resolutionChanged) {
                    // 旋转投屏时保持“投屏中”状态，只刷新画面尺寸，避免状态回退到“已连接”
                    if (streaming) {
                        notifyState(STATE_STREAMING, videoWidth + "x" + videoHeight);
                    } else {
                        notifyState(STATE_CONNECTED, "Разрешение " + videoWidth + "x" + videoHeight);
                    }
                }
            }
            if (layoutChanged) {
                notifyDisplayConfig(aspect, mode);
            }
            Log.i(TAG, "Команда управления: " + json);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка разбора команды управления: " + e.getMessage());
        }
    }

    private void sendControlLocked(String json) {
        Socket socket = clientSocket;
        if (socket == null || socket.isClosed()) {
            return;
        }
        try {
            byte[] payload = json.getBytes("UTF-8");
            ByteBuffer out = ByteBuffer.allocate(4 + 1 + payload.length);
            out.putInt(payload.length);
            out.put((byte) 3);
            out.put(payload);
            socket.getOutputStream().write(out.array());
            socket.getOutputStream().flush();
        } catch (IOException e) {
            Log.w(TAG, "Ошибка отправки команды управления: " + e.getMessage());
        }
    }

    // ==================== 解码器 ====================

    private void tryCreateDecoderLocked() {
        if (decoder != null || !surfaceReady || surface == null || sps == null) {
            return;
        }
        try {
            MediaCodec codec = MediaCodec.createDecoderByType(MIME_TYPE);
            MediaFormat format = MediaFormat.createVideoFormat(MIME_TYPE, videoWidth, videoHeight);
            format.setByteBuffer("csd-0", ByteBuffer.wrap(sps));
            if (pps != null) {
                format.setByteBuffer("csd-1", ByteBuffer.wrap(pps));
            }
            codec.configure(format, surface, null, 0);
            codec.start();
            decoder = codec;
            keyframeRequested = false;
            requestKeyframe();
            Log.i(TAG, "Декодер готов " + videoWidth + "x" + videoHeight);
        } catch (Exception e) {
            Log.e(TAG, "Ошибка создания декодера: " + e.getMessage());
            decoder = null;
        }
    }

    private void drainOutputLocked() {
        if (decoder == null) {
            return;
        }
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        try {
            while (true) {
                int index = decoder.dequeueOutputBuffer(info, 0);
                if (index >= 0) {
                    decoder.releaseOutputBuffer(index, true);
                } else {
                    break;
                }
            }
        } catch (IllegalStateException e) {
            releaseDecoderLocked();
        }
    }

    private void releaseDecoderLocked() {
        if (decoder == null) {
            return;
        }
        try {
            decoder.stop();
        } catch (Exception ignored) {
        }
        try {
            decoder.release();
        } catch (Exception ignored) {
        }
        decoder = null;
    }

    private void releaseDecoder() {
        synchronized (lock) {
            releaseDecoderLocked();
        }
    }

    // ==================== 资源释放 ====================

    private void closeClientLocked() {
        if (clientSocket != null) {
            try {
                clientSocket.close();
            } catch (IOException ignored) {
            }
            clientSocket = null;
        }
    }

    private void closeClient() {
        synchronized (lock) {
            closeClientLocked();
        }
    }

    private void closeServer() {
        ServerSocket socket;
        synchronized (lock) {
            socket = serverSocket;
            serverSocket = null;
        }
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    // ==================== 服务发现 ====================

    private void registerNsd() {
        try {
            nsdManager = (NsdManager) appContext.getSystemService(Context.NSD_SERVICE);
            if (nsdManager == null) {
                return;
            }
            NsdServiceInfo info = new NsdServiceInfo();
            info.setServiceName("YouthCast-" + Build.MODEL);
            info.setServiceType(NSD_SERVICE_TYPE);
            info.setPort(PORT);
            registrationListener = new NsdManager.RegistrationListener() {
                @Override
                public void onServiceRegistered(NsdServiceInfo serviceInfo) {
                    Log.i(TAG, "NSD-служба трансляции зарегистрирована: " + serviceInfo.getServiceName());
                }

                @Override
                public void onRegistrationFailed(NsdServiceInfo serviceInfo, int errorCode) {
                    Log.w(TAG, "Ошибка регистрации NSD-службы: " + errorCode);
                }

                @Override
                public void onServiceUnregistered(NsdServiceInfo serviceInfo) {
                }

                @Override
                public void onUnregistrationFailed(NsdServiceInfo serviceInfo, int errorCode) {
                }
            };
            nsdManager.registerService(info, NsdManager.PROTOCOL_DNS_SD, registrationListener);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка запуска NSD: " + e.getMessage());
        }
    }

    private void unregisterNsd() {
        if (nsdManager == null || registrationListener == null) {
            return;
        }
        try {
            nsdManager.unregisterService(registrationListener);
        } catch (Exception ignored) {
        }
        registrationListener = null;
        nsdManager = null;
    }

    // ==================== 状态 / 工具 ====================

    private void notifyState(int state, String info) {
        Listener target = listener;
        if (target == null) {
            return;
        }
        main.post(() -> {
            Listener current = listener;
            if (current != null) {
                current.onCastStateChanged(state, info);
            }
        });
    }

    private void notifyDisplayConfig(float aspectRatio, int mode) {
        DisplayConfigListener target = displayConfigListener;
        if (target == null) {
            return;
        }
        main.post(() -> {
            DisplayConfigListener current = displayConfigListener;
            if (current != null) {
                current.onDisplayConfigChanged(aspectRatio, mode);
            }
        });
    }

    /**
     * 获取本机当前局域网 IPv4 地址
     */
    public static String getLocalIp() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            for (NetworkInterface nif : Collections.list(interfaces)) {
                if (!nif.isUp() || nif.isLoopback()) {
                    continue;
                }
                for (InetAddress address : Collections.list(nif.getInetAddresses())) {
                    if (!address.isLoopbackAddress() && address instanceof java.net.Inet4Address) {
                        String ip = address.getHostAddress();
                        if (ip != null && !ip.startsWith("169.254")) {
                            return ip;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "0.0.0.0";
    }
}
