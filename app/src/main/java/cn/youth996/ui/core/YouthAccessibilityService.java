package cn.youth996.ui.core;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.SparseLongArray;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.HashSet;
import java.util.Set;

import cn.youth996.ui.service.QuickControlOverlayManager;

public class YouthAccessibilityService extends AccessibilityService {
    private static final String TAG = "YouthAccessibilityService";
    private static final long STEERING_BOUNCE_DEBOUNCE_MS = 350L;
    private static YouthAccessibilityService instance;
    private static volatile LearnCallback learnCallback;
    private static volatile long lastKeyEventElapsedMs = 0L;
    private static volatile long serviceConnectedElapsedMs = 0L;
    private static volatile int lastConsumedKeyCode = 0;
    private static volatile long lastConsumedUptimeMs = 0L;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Set<Integer> consumedDownKeys = new HashSet<>();
    private final Set<Integer> consumedPopupDownKeys = new HashSet<>();
    private final SparseLongArray lastExecutedByKeyCode = new SparseLongArray();

    public interface LearnCallback {
        void onKeyCaptured(int keyCode, boolean assignable, String displayName);
    }

    public static void startLearnMode(LearnCallback callback) {
        learnCallback = callback;
    }

    public static void stopLearnMode() {
        learnCallback = null;
    }

    public static long getLastKeyEventElapsedMs() {
        return lastKeyEventElapsedMs;
    }

    public static long getServiceConnectedElapsedMs() {
        return serviceConnectedElapsedMs;
    }

    public static boolean wasKeyRecentlyConsumed(int keyCode) {
        return keyCode > 0
                && keyCode == lastConsumedKeyCode
                && (SystemClock.uptimeMillis() - lastConsumedUptimeMs) < 300L;
    }
    
    // 高德地图常量
    private static final String AMAP_PACKAGE = "com.autonavi.amapauto.chenmo";
    private static final String AMAP_STANDALONE_PACKAGE = "com.autonavi.map";
    
    // 应用切换监听器
    public interface OnAppChangeListener {
        void onAppChanged(String packageName, String className);
    }
    private OnAppChangeListener appChangeListener;
    
    // 高德地图画中画监听器
    public interface OnAmapPipListener {
        void onAmapEnterPip();
        void onAmapExitPip();
        void onAmapEnterFullscreen();
        void onAmapExitFullscreen();
    }
    private static OnAmapPipListener amapPipListener;
    
    // 状态标记
    private boolean isAmapInPipMode = false;
    private boolean isAmapFullscreen = false;
    
    public static YouthAccessibilityService getInstance() {
        return instance;
    }

    /**
     * 打开系统最近任务（RecentsActivity 未导出，普通 startActivity 会被拒绝，
     * 只能通过无障碍的全局动作触发）
     */
    public static boolean openRecents() {
        YouthAccessibilityService service = instance;
        return service != null && service.performGlobalAction(GLOBAL_ACTION_RECENTS);
    }

    /** 全局返回（供全局导航栏使用） */
    public static boolean performBack() {
        YouthAccessibilityService service = instance;
        return service != null && service.performGlobalAction(GLOBAL_ACTION_BACK);
    }
    
    public void setOnAppChangeListener(OnAppChangeListener listener) {
        this.appChangeListener = listener;
    }
    
    public static void setOnAmapPipListener(OnAmapPipListener listener) {
        amapPipListener = listener;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        Log.i(TAG, "═══════════════════════════════════════════════════════════");
        Log.i(TAG, "[Спец. возможности] Служба создана - YouthAccessibilityService");
        Log.i(TAG, "═══════════════════════════════════════════════════════════");
    }

    @Override
    public void onDestroy() {
        Log.w(TAG, "[Спец. возможности] Служба уничтожается");
        mainHandler.removeCallbacksAndMessages(null);
        learnCallback = null;
        consumedDownKeys.clear();
        consumedPopupDownKeys.clear();
        if (instance == this) {
            instance = null;
        }
        super.onDestroy();
        Log.w(TAG, "[Спец. возможности] Служба уничтожена, экземпляр очищен");
    }

    @Override
    public boolean onUnbind(Intent intent) {
        Log.w(TAG, "[Спец. возможности] Служба отвязана (onUnbind)");
        mainHandler.removeCallbacksAndMessages(null);
        if (instance == this) {
            instance = null;
        }
        return super.onUnbind(intent);
    }

    /**
     * Чисто отвязывает службу в AccessibilityManagerService перед уходом ГУ в сон,
     * чтобы принудительная остановка пакета системой BYD не оставила компонент в mBindingServices.
     */
    public static boolean disableSelfForSleep() {
        final YouthAccessibilityService service = instance;
        if (service == null) {
            return false;
        }
        try {
            service.mainHandler.removeCallbacksAndMessages(null);
        } catch (Throwable ignored) {
        }
        learnCallback = null;
        try {
            service.disableSelf();
            Log.i(TAG, "[Спец. возможности] Вызван disableSelf() перед сном");
        } catch (Throwable t) {
            Log.w(TAG, "[Спец. возможности] Ошибка disableSelf() перед сном: " + t.getMessage());
        }
        if (instance == service) {
            instance = null;
        }
        return true;
    }

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        serviceConnectedElapsedMs = SystemClock.elapsedRealtime();
        Log.i(TAG, "[Спец. возможности] Служба подключена (elapsed=" + serviceConnectedElapsedMs + "ms)");
        cn.youth996.ui.adb.AdbAuthorizationKeeper.onAccessibilityServiceConnected(this);

        applyServiceInfo("onServiceConnected");
        // После холодного старта повторно подтверждаем FILTER_KEY_EVENTS, когда системный InputManager готов
        mainHandler.postDelayed(() -> {
            if (instance == this) {
                applyServiceInfo("postConnectVerify");
            }
        }, 1500L);
    }

    public static void refreshServiceInfoOnWake(String reason) {
        final YouthAccessibilityService service = instance;
        if (service == null) {
            return;
        }
        service.mainHandler.post(() -> {
            if (instance == service) {
                service.applyServiceInfo("wake:" + reason);
            }
        });
        service.mainHandler.postDelayed(() -> {
            if (instance == service) {
                service.applyServiceInfo("wakeVerify:" + reason);
            }
        }, 1500L);
    }

    private void applyServiceInfo(String stage) {
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) {
                info = new AccessibilityServiceInfo();
            }
            info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
            info.flags = AccessibilityServiceInfo.DEFAULT
                    | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                    | AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
            info.notificationTimeout = 100;
            setServiceInfo(info);
            Log.i(TAG, "[Спец. возможности] Конфигурация (" + stage + "): FILTER_KEY_EVENTS включён");
        } catch (Throwable t) {
            Log.e(TAG, "[Спец. возможности] Ошибка настройки (" + stage + "): " + t.getMessage());
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) {
            return;
        }
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            handleWindowStateChanged(event);
        }
    }

    @Override
    public void onInterrupt() {
        Log.w(TAG, "[Спец. возможности] Служба прервана");
    }

    @Override
    public boolean onKeyEvent(KeyEvent event) {
        if (event == null) {
            return false;
        }
        lastKeyEventElapsedMs = SystemClock.elapsedRealtime();
        int keyCode = event.getKeyCode();
        int action = event.getAction();

        if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            Log.i(TAG, "[Клавиша] code=" + keyCode
                    + " scan=" + event.getScanCode()
                    + " device=" + event.getDeviceId()
                    + " source=0x" + Integer.toHexString(event.getSource()));
        }

        LearnCallback cb = learnCallback;
        if (cb != null) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                boolean assignable = SteeringWheelKeyPreferences.isAssignableKeyCode(keyCode);
                String displayName = SteeringWheelKeyPreferences.getKeyDisplayName(keyCode);
                Log.i(TAG, "[Обучение кнопок] keyCode=" + keyCode
                        + " (" + displayName + "), assignable=" + assignable);
                if (assignable) {
                    learnCallback = null;
                }
                mainHandler.post(() -> cb.onKeyCaptured(keyCode, assignable, displayName));
            }
            markConsumed(keyCode);
            return true;
        }

        // Контекстное управление открытыми всплывающими окнами (климат / обогрев сидений)
        if (QuickControlOverlayManager.get().isAnyPopupShown()) {
            int popupControl = QuickControlOverlayManager.get().resolvePopupControl(this, event);
            if (popupControl != 0) {
                if (action == KeyEvent.ACTION_DOWN) {
                    consumedPopupDownKeys.add(keyCode);
                    if (!QuickControlOverlayManager.get().shouldThrottlePopupDown(event.getRepeatCount())) {
                        QuickControlOverlayManager.get().handlePopupControl(this, popupControl);
                    }
                    markConsumed(keyCode);
                    return true;
                } else if (action == KeyEvent.ACTION_UP) {
                    consumedPopupDownKeys.remove(keyCode);
                    return true;
                } else {
                    return true;
                }
            }
        }
        if (action == KeyEvent.ACTION_UP && consumedPopupDownKeys.remove(keyCode)) {
            return true;
        }
        if (action != KeyEvent.ACTION_DOWN && consumedPopupDownKeys.contains(keyCode)) {
            return true;
        }

        SteeringWheelKeyPreferences.Binding binding =
                SteeringWheelKeyPreferences.getBinding(this, keyCode);
        if (binding != null && isIdentityMediaBinding(keyCode, binding)) {
            markConsumed(keyCode);
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                Log.i(TAG, "[Кнопка руля] Пропуск штатной медиа-клавиши keyCode=" + keyCode + " -> system");
            }
            return false;
        }
        if (action == KeyEvent.ACTION_DOWN) {
            if (binding == null) {
                return false;
            }
            if (event.getRepeatCount() == 0) {
                consumedDownKeys.add(keyCode);
                long now = SystemClock.uptimeMillis();
                long prev = lastExecutedByKeyCode.get(keyCode, 0L);
                if (now - prev >= STEERING_BOUNCE_DEBOUNCE_MS) {
                    lastExecutedByKeyCode.put(keyCode, now);
                    SteeringWheelActionExecutor.execute(this, binding);
                } else {
                    Log.d(TAG, "[Кнопка руля] Подавлен дребезг keyCode=" + keyCode);
                }
            }
            markConsumed(keyCode);
            return true;
        } else if (action == KeyEvent.ACTION_UP) {
            boolean wasConsumed = consumedDownKeys.remove(keyCode);
            return wasConsumed || binding != null;
        } else {
            return consumedDownKeys.contains(keyCode) || binding != null;
        }
    }

    private static boolean isIdentityMediaBinding(int keyCode, SteeringWheelKeyPreferences.Binding binding) {
        if (binding == null) return false;
        return (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT
                && SteeringWheelKeyPreferences.ACTION_MEDIA_NEXT.equals(binding.action))
                || (keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS
                && SteeringWheelKeyPreferences.ACTION_MEDIA_PREV.equals(binding.action))
                || (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                && SteeringWheelKeyPreferences.ACTION_MEDIA_PLAY_PAUSE.equals(binding.action));
    }

    private static void markConsumed(int keyCode) {
        lastConsumedKeyCode = keyCode;
        lastConsumedUptimeMs = SystemClock.uptimeMillis();
    }

    private void handleWindowStateChanged(AccessibilityEvent event) {
        String className = event.getClassName() != null
                ? event.getClassName().toString() : "null";
        String packageName = event.getPackageName() != null
                ? event.getPackageName().toString() : "null";

        if (amapPipListener != null) {
            detectAmapPipMode(packageName, className);
        }

        if (appChangeListener != null) {
            try {
                appChangeListener.onAppChanged(packageName, className);
            } catch (Exception e) {
                Log.e(TAG, "[Спец. возможности] Ошибка слушателя смены приложения: " + e.getMessage());
            }
        }
    }
    
    /**
     * 检测高德地图画中画模式
     */
    private void detectAmapPipMode(String packageName, String className) {
        // 检测是否是高德地图
        boolean isAmap = packageName.equals(AMAP_PACKAGE) || 
                       packageName.equals(AMAP_STANDALONE_PACKAGE);
        
        // 检测是否是画中画模式
        boolean isPipMode = className.contains("MainMapActivity") ;
        
        if (isAmap) {
            if (isPipMode) {
                // 高德地图进入画中画模式
                if (!isAmapInPipMode) {
                    isAmapInPipMode = true;
                    isAmapFullscreen = false;
                    Log.d(TAG, "[Карта] Вход в режим PiP");
                    
                    if (amapPipListener != null) {
                        amapPipListener.onAmapEnterPip();
                    }
                }
            } else {
                // 高德地图全屏模式
                if (isAmapInPipMode) {
                    isAmapInPipMode = false;
                    Log.d(TAG, "[Карта] Переключение из PiP в полный экран");
                    
                    if (amapPipListener != null) {
                        amapPipListener.onAmapExitPip();
                    }
                }
                if (!isAmapFullscreen) {
                    isAmapFullscreen = true;
                    Log.d(TAG, "[Карта] Вход в полноэкранный режим");
                    
                    if (amapPipListener != null) {
                        amapPipListener.onAmapEnterFullscreen();
                    }
                }
            }
        } else {
            // 非高德应用
            if (isAmapInPipMode) {
                isAmapInPipMode = false;
                Log.d(TAG, "[Карта] Выход из PiP");
                
                if (amapPipListener != null) {
                    amapPipListener.onAmapExitPip();
                }
            }
            if (isAmapFullscreen) {
                isAmapFullscreen = false;
                Log.d(TAG, "[Карта] Выход из полного экрана");
                
                if (amapPipListener != null) {
                    amapPipListener.onAmapExitFullscreen();
                }
            }
        }
    }

    public void removeOnAppChangeListener() {
        Log.i(TAG, "[Спец. возможности] Удаление слушателя смены приложения");
        this.appChangeListener = null;
        Log.i(TAG, "[Спец. возможности] Слушатель смены приложения удалён");
    }

    public static boolean isServiceEnabled() {
        // 检查实例是否存在即可
        // 如果实例存在，说明服务正在运行
        boolean enabled = instance != null;
        Log.d(TAG, "[Спец. возможности] Проверка статуса службы: " + (enabled ? "активна" : "не запущена"));
        return enabled;
    }
    

    public AccessibilityNodeInfo getRootInActiveWindow() {
        AccessibilityNodeInfo rootNode = super.getRootInActiveWindow();
        if (rootNode != null) {
            Log.v(TAG, "[Спец. возможности] Получен корневой узел окна, заголовок: " +
                      (rootNode.getText() != null ? rootNode.getText().toString() : "без заголовка"));
        } else {
            Log.w(TAG, "[Спец. возможности] Не удалось получить корневой узел окна (нет активного окна)");
        }
        return rootNode;
    }

    public boolean findAndClickNodeByText(String text) {
        Log.d(TAG, "═══════════════════════════════════════════════════════════");
        Log.d(TAG, "[Поиск и клик по тексту] Искомый текст: \"" + text + "\"");
        Log.d(TAG, "[Поиск и клик по тексту] Обход дерева узлов...");

        AccessibilityNodeInfo rootNode = getRootInActiveWindow();
        if (rootNode == null) {
            Log.e(TAG, "[Поиск и клик по тексту] Ошибка: корневой узел пуст");
            return false;
        }

        try {
            boolean found = findAndClickNode(rootNode, text, true);
            if (found) {
                Log.i(TAG, "[Поиск и клик по тексту] Успешно: найден и нажат узел с текстом \"" + text + "\"");
            } else {
                Log.w(TAG, "[Поиск и клик по тексту] Не найден узел с текстом \"" + text + "\"");
            }
            return found;
        } finally {
            rootNode.recycle();
            Log.d(TAG, "[Поиск и клик по тексту] Обход узлов завершён");
            Log.d(TAG, "═══════════════════════════════════════════════════════════");
        }
    }

    public boolean findAndClickNodeByContentDescription(String contentDescription) {
        Log.d(TAG, "═══════════════════════════════════════════════════════════");
        Log.d(TAG, "[Поиск и клик по описанию] Искомое описание: \"" + contentDescription + "\"");
        Log.d(TAG, "[Поиск и клик по описанию] Обход дерева узлов...");

        AccessibilityNodeInfo rootNode = getRootInActiveWindow();
        if (rootNode == null) {
            Log.e(TAG, "[Поиск и клик по описанию] Ошибка: корневой узел пуст");
            return false;
        }

        try {
            boolean found = findAndClickNodeByDesc(rootNode, contentDescription, true);
            if (found) {
                Log.i(TAG, "[Поиск и клик по описанию] Успешно: найден и нажат узел с описанием \"" + contentDescription + "\"");
            } else {
                Log.w(TAG, "[Поиск и клик по описанию] Не найден узел с описанием \"" + contentDescription + "\"");
            }
            return found;
        } finally {
            rootNode.recycle();
            Log.d(TAG, "[Поиск и клик по описанию] Обход узлов завершён");
            Log.d(TAG, "═══════════════════════════════════════════════════════════");
        }
    }

    public boolean hasNodeText(String text) {
        AccessibilityNodeInfo rootNode = getRootInActiveWindow();
        if (rootNode == null) return false;
        try {
            return containsText(rootNode, text);
        } finally {
            rootNode.recycle();
        }
    }

    private boolean containsText(AccessibilityNodeInfo node, String text) {
        if (node == null) return false;
        CharSequence nodeText = node.getText();
        if (nodeText != null && nodeText.toString().contains(text)) return true;

        int childCount = node.getChildCount();
        for (int i = 0; i < childCount; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                try {
                    if (containsText(child, text)) return true;
                } finally {
                    child.recycle();
                }
            }
        }
        return false;
    }

    private boolean findAndClickNode(AccessibilityNodeInfo node, String text, boolean recursive) {
        if (node == null) return false;

        int childCount = node.getChildCount();
        Log.v(TAG, "  ├─ Проверка узла: text=[" + (node.getText() != null ? node.getText().toString() : "null") +
                  "], childCount=" + childCount);

        CharSequence nodeText = node.getText();
        if (nodeText != null && nodeText.toString().contains(text)) {
            Log.v(TAG, "  │  └─ Совпадение! Выполняется клик...");
            boolean result = node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            Log.v(TAG, "  │     └─ Клик: " + (result ? "успешно" : "ошибка"));
            return result;
        }

        if (recursive && childCount > 0) {
            Log.v(TAG, "  │  └─ Обход " + childCount + " дочерних узлов...");
            for (int i = 0; i < childCount; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) {
                    try {
                        if (findAndClickNode(child, text, true)) {
                            Log.v(TAG, "  │     └─ Цель найдена в дочернем узле " + i);
                            return true;
                        }
                    } finally {
                        child.recycle();
                    }
                }
            }
        }

        return false;
    }

    private boolean findAndClickNodeByDesc(AccessibilityNodeInfo node, String contentDescription, boolean recursive) {
        if (node == null) return false;

        int childCount = node.getChildCount();
        CharSequence nodeDesc = node.getContentDescription();
        Log.v(TAG, "  ├─ Проверка узла: desc=[" + (nodeDesc != null ? nodeDesc.toString() : "null") +
                  "], childCount=" + childCount);

        if (nodeDesc != null && nodeDesc.toString().contains(contentDescription)) {
            Log.v(TAG, "  │  └─ Совпадение! Выполняется клик...");
            boolean result = node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            Log.v(TAG, "  │     └─ Клик: " + (result ? "успешно" : "ошибка"));
            return result;
        }

        if (recursive && childCount > 0) {
            Log.v(TAG, "  │  └─ Обход " + childCount + " дочерних узлов...");
            for (int i = 0; i < childCount; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) {
                    try {
                        if (findAndClickNodeByDesc(child, contentDescription, true)) {
                            Log.v(TAG, "  │     └─ Цель найдена в дочернем узле " + i);
                            return true;
                        }
                    } finally {
                        child.recycle();
                    }
                }
            }
        }

        return false;
    }

    public boolean clickButtonWithId(String viewId) {
        Log.d(TAG, "═══════════════════════════════════════════════════════════");
        Log.d(TAG, "[Клик по ID] Искомый ViewID: \"" + viewId + "\"");

        AccessibilityNodeInfo rootNode = getRootInActiveWindow();
        if (rootNode == null) {
            Log.e(TAG, "[Клик по ID] Ошибка: корневой узел пуст");
            return false;
        }

        try {
            boolean found = clickNodeByViewId(rootNode, viewId);
            if (found) {
                Log.i(TAG, "[Клик по ID] Успешно: найден и нажат узел с ID \"" + viewId + "\"");
            } else {
                Log.w(TAG, "[Клик по ID] Не найден узел с ID \"" + viewId + "\"");
            }
            return found;
        } finally {
            rootNode.recycle();
            Log.d(TAG, "═══════════════════════════════════════════════════════════");
        }
    }

    private boolean clickNodeByViewId(AccessibilityNodeInfo node, String viewId) {
        if (node == null) return false;

        String nodeViewId = node.getViewIdResourceName();
        if (nodeViewId != null && nodeViewId.contains(viewId)) {
            Log.v(TAG, "  └─ ViewID найден! Выполняется клик...");
            boolean result = node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            Log.v(TAG, "     └─ Клик: " + (result ? "успешно" : "ошибка"));
            return result;
        }

        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                try {
                    if (clickNodeByViewId(child, viewId)) {
                        return true;
                    }
                } finally {
                    child.recycle();
                }
            }
        }

        return false;
    }
}
