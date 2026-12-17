package cn.youth996.ui.core;

import android.util.Log;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Клиент передачи касаний для окон PiP
 *
 * Общается с {@code cn.youth996.pip.TouchServer} на стороне shell по локальному порту 18927;
 * каждое событие содержит displayId, поэтому одно соединение обслуживает все окна PiP.
 *
 * Протокол: {@code displayId action x y}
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
     * Отправка события касания (неблокирующая, внутренняя последовательная запись)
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
     * Закрытие соединения (после перезапуска службы переподключится автоматически)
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
