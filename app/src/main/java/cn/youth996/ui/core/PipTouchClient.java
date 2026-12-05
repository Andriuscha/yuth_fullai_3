package cn.youth996.ui.core;

import android.util.Log;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 画中画触摸转发客户端
 *
 * 与 shell 侧 {@code cn.youth996.pip.TouchServer} 通过本机 18927 端口通信，
 * 每条事件携带 displayId，因此一个连接即可同时服务多个画中画窗口。
 *
 * 协议：{@code displayId action x y}
 */
public final class PipTouchClient {

    private static final String TAG = "PipTouchClient";
    private static final int PORT = 18927;
    private static final PipTouchClient INSTANCE = new PipTouchClient();

    public static PipTouchClient get() {
        return INSTANCE;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Object lock = new Object();
    private Socket socket;
    private OutputStream out;

    private PipTouchClient() {
    }

    /**
     * 转发一次触摸事件（非阻塞，内部串行写出）
     */
    public void send(int displayId, int action, float x, float y) {
        if (displayId < 0) {
            return;
        }
        final String line = displayId + " " + action + " " + x + " " + y + "\n";
        executor.execute(() -> write(line));
    }

    private void write(String line) {
        synchronized (lock) {
            for (int attempt = 0; attempt < 2; attempt++) {
                try {
                    if (socket == null || socket.isClosed() || !socket.isConnected()) {
                        socket = new Socket();
                        socket.connect(new InetSocketAddress("127.0.0.1", PORT), 600);
                        out = socket.getOutputStream();
                    }
                    out.write(line.getBytes("UTF-8"));
                    out.flush();
                    return;
                } catch (Exception e) {
                    Log.w(TAG, "Ошибка пересылки касания: " + e.getMessage());
                    closeQuietly();
                }
            }
        }
    }

    /**
     * 断开连接（触摸服务重启后调用，下次发送会自动重连）
     */
    public void close() {
        synchronized (lock) {
            closeQuietly();
        }
    }

    private void closeQuietly() {
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (Exception ignored) {
        }
        socket = null;
        out = null;
    }
}
