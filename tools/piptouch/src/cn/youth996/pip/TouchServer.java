package cn.youth996.pip;

import android.hardware.input.InputManager;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Сервис проброса касаний для окон PiP (запускается от имени shell через app_process)
 *
 * Принимает события касания из окон PiP лаунчера по локальному TCP-сокету,
 * преобразует их в MotionEvent и инжектирует на нужный виртуальный экран.
 *
 * Поддерживает несколько окон PiP одновременно: один процесс слушает порт 18927,
 * каждое событие содержит displayId, соединения обрабатываются параллельно.
 *
 * Протокол (построчно):
 *   "displayId action x y"  режим нескольких PiP (рекомендуется)
 *   "action x y"            совместимость с одним экраном (используется displayId из запуска)
 *   action: 0=DOWN 1=UP 2=MOVE 3=CANCEL
 *   x, y: пиксельные координаты виртуального экрана
 *
 * Способ запуска:
 *   CLASSPATH=/data/local/tmp/pip_touch_server.jar \
 *   app_process /system/bin cn.youth996.pip.TouchServer &
 */
public final class TouchServer {

    private static final int PORT = 18927;

    private static Object injector;
    private static Method inject;
    private static Method setDisplayId;
    private static Field displayIdField;

    public static void main(String[] args) {
        final int defaultDisplayId = args.length > 0 ? Integer.parseInt(args[0]) : -1;
        try {
            // С Android 13 InputManager требует Looper главного потока — готовим его заранее в app_process
            try {
                android.os.Looper.prepareMainLooper();
            } catch (Throwable ignored) {
            }

            // С Android 14 InputManager.getInstance() требует Context приложения (которого нет в app_process),
            // поэтому инжект выполняем через InputManagerGlobal.getInstance().injectInputEvent()
            try {
                Class<?> globalClass = Class.forName("android.hardware.input.InputManagerGlobal");
                injector = globalClass.getMethod("getInstance").invoke(null);
                inject = globalClass.getMethod("injectInputEvent", InputEvent.class, int.class);
                System.out.println("TOUCH_SERVER_DEBUG injector=InputManagerGlobal");
            } catch (Throwable t) {
                Method getInstance = InputManager.class.getDeclaredMethod("getInstance");
                getInstance.setAccessible(true);
                injector = getInstance.invoke(null);
                inject = InputManager.class.getMethod("injectInputEvent", InputEvent.class, int.class);
                System.out.println("TOUCH_SERVER_DEBUG injector=InputManager(legacy)");
            }
            if (injector == null) {
                System.out.println("TOUCH_SERVER_ERROR injector is null");
                return;
            }

            try {
                setDisplayId = InputEvent.class.getMethod("setDisplayId", int.class);
            } catch (NoSuchMethodException ignored) {
                // До Android 10 нет метода setDisplayId — меняем поле mDisplayId через рефлексию
                try {
                    displayIdField = InputEvent.class.getDeclaredField("mDisplayId");
                    displayIdField.setAccessible(true);
                } catch (Throwable t) {
                    System.out.println("TOUCH_SERVER_WARN no displayId field: " + t.getMessage());
                }
            }

            ServerSocket serverSocket = new ServerSocket(PORT);
            boolean canTargetDisplay = setDisplayId != null || displayIdField != null;
            System.out.println("TOUCH_SERVER_READY port=" + PORT + " defaultDisplay=" + defaultDisplayId
                    + " canTargetDisplay=" + canTargetDisplay);
            while (true) {
                final Socket socket = serverSocket.accept();
                if (!canTargetDisplay) {
                    // Если нельзя направить на виртуальный экран — отбрасываем во избежание случайных нажатий на основном экране
                    System.out.println("TOUCH_SERVER_DROP 系统版本不支持定向注入");
                    try { socket.close(); } catch (Throwable ignored) {}
                    continue;
                }
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        handleConnection(socket, defaultDisplayId);
                    }
                }, "pip-touch-conn").start();
            }
        } catch (Throwable t) {
            System.out.println("TOUCH_SERVER_ERROR " + t);
            t.printStackTrace(System.out);
        }
    }

    private static void handleConnection(Socket socket, int defaultDisplayId) {
        long downTime = 0;
        try {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.trim().split("\\s+");
                int displayId;
                int action;
                float x;
                float y;
                if (parts.length == 4) {
                    displayId = Integer.parseInt(parts[0]);
                    action = Integer.parseInt(parts[1]);
                    x = Float.parseFloat(parts[2]);
                    y = Float.parseFloat(parts[3]);
                } else if (parts.length == 3 && defaultDisplayId >= 0) {
                    displayId = defaultDisplayId;
                    action = Integer.parseInt(parts[0]);
                    x = Float.parseFloat(parts[1]);
                    y = Float.parseFloat(parts[2]);
                } else {
                    continue;
                }

                long now = SystemClock.uptimeMillis();
                if (action == MotionEvent.ACTION_DOWN) {
                    downTime = now;
                }
                MotionEvent event = MotionEvent.obtain(downTime, now, action, x, y, 0);
                // Обязательно задаём source касания: при source=0 InputDispatcher не считает событие pointer-событием
                // и не доставляет его ни в одно окно (даже если injectInputEvent возвращает true)
                event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                if (setDisplayId != null) {
                    setDisplayId.invoke(event, displayId);
                } else if (displayIdField != null) {
                    displayIdField.setInt(event, displayId);
                }
                Object result = inject.invoke(injector, event, 0 /* INJECT_INPUT_EVENT_MODE_ASYNC */);
                if (action != MotionEvent.ACTION_MOVE) {
                    System.out.println("INJECT display=" + displayId + " action=" + action
                            + " x=" + x + " y=" + y + " result=" + result);
                }
                event.recycle();
            }
            socket.close();
        } catch (Throwable t) {
            System.out.println("TOUCH_SERVER_CONN_ERROR " + t.getMessage());
        }
    }
}
