package cn.youth996.ui.core;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

public class YouthAccessibilityService extends AccessibilityService {
    private static final String TAG = "YouthAccessibilityService";
    private static YouthAccessibilityService instance;
    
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
        instance = null;
        super.onDestroy();
        Log.w(TAG, "[Спец. возможности] Служба уничтожена, экземпляр очищен");
    }

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        Log.i(TAG, "[Спец. возможности] Служба подключена");

        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            Log.d(TAG, "[Спец. возможности] Параметры службы:");
            Log.d(TAG, "  - eventTypes: TYPE_WINDOW_STATE_CHANGED | TYPE_WINDOW_CONTENT_CHANGED | TYPE_VIEW_CLICKED | TYPE_VIEW_LONG_CLICKED | TYPE_VIEW_TEXT_CHANGED");
            Log.d(TAG, "  - feedbackType: FEEDBACK_GENERIC");
            Log.d(TAG, "  - flags: DEFAULT | FLAG_INCLUDE_NOT_IMPORTANT_VIEWS | FLAG_REPORT_VIEW_IDS | FLAG_REQUEST_TOUCH_EXPLORATION_MODE");
            Log.d(TAG, "  - notificationTimeout: 100ms");

            info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED |
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED |
                    AccessibilityEvent.TYPE_VIEW_CLICKED |
                    AccessibilityEvent.TYPE_VIEW_LONG_CLICKED |
                    AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED;
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
            info.flags = AccessibilityServiceInfo.DEFAULT |
                    AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS |
                    AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS |
                    AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE;
            info.notificationTimeout = 100;

            setServiceInfo(info);
            Log.i(TAG, "[Спец. возможности] Служба настроена и готова к событиям");
        } else {
            Log.e(TAG, "[Спец. возможности] ServiceInfo пуст, настройка не удалась!");
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) {
            Log.w(TAG, "[Спец. возможности] Получено пустое событие");
            return;
        }

        int eventType = event.getEventType();
        String eventTypeName = getEventTypeName(eventType);

        switch (eventType) {
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:
                handleWindowStateChanged(event);
                break;
            case AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED:
                handleWindowContentChanged(event);
                break;
            case AccessibilityEvent.TYPE_VIEW_CLICKED:
                handleViewClicked(event);
                break;
            case AccessibilityEvent.TYPE_VIEW_LONG_CLICKED:
                handleViewLongClicked(event);
                break;
            case AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED:
                handleViewTextChanged(event);
                break;
            default:
                Log.v(TAG, "[Спец. возможности] Другое событие: " + eventTypeName);
                break;
        }
    }

    @Override
    public void onInterrupt() {
        Log.w(TAG, "[Спец. возможности] Служба прервана!");
        Log.w(TAG, "[Спец. возможности] Проверьте системные настройки спец. возможностей");
    }

    @Override
    public boolean onKeyEvent(KeyEvent event) {
        if (event != null) {
            Log.v(TAG, "[Спец. возможности] Клавиша: keyCode=" + event.getKeyCode() +
                      ", action=" + event.getAction() +
                      ", eventTime=" + event.getEventTime());
        }
        return false;
    }

    private String getEventTypeName(int eventType) {
        switch (eventType) {
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED: return "WINDOW_STATE_CHANGED";
            case AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED: return "WINDOW_CONTENT_CHANGED";
            case AccessibilityEvent.TYPE_VIEW_CLICKED: return "VIEW_CLICKED";
            case AccessibilityEvent.TYPE_VIEW_LONG_CLICKED: return "VIEW_LONG_CLICKED";
            case AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED: return "VIEW_TEXT_CHANGED";
            default: return "UNKNOWN_" + eventType;
        }
    }

    private void handleWindowStateChanged(AccessibilityEvent event) {
        String className = event.getClassName() != null ?
                          event.getClassName().toString() : "null";
        String packageName = event.getPackageName() != null ?
                            event.getPackageName().toString() : "null";

        Log.i(TAG, "┌──────────────────────────────────────────────────────────────");
        Log.i(TAG, "│ [Смена состояния окна]");
        Log.i(TAG, "│   Пакет: " + packageName);
        Log.i(TAG, "│   Класс: " + className);
        Log.i(TAG, "└──────────────────────────────────────────────────────────────");
        
        // 检测高德地图画中画状态
        detectAmapPipMode(packageName, className);
        
        // 触发应用切换监听器回调
        if (appChangeListener != null) {
            Log.d(TAG, "[Спец. возможности] Вызов слушателя смены приложения");
            try {
                appChangeListener.onAppChanged(packageName, className);
                Log.d(TAG, "[Спец. возможности] Слушатель смены приложения выполнен");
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

    private void handleWindowContentChanged(AccessibilityEvent event) {
        String packageName = event.getPackageName() != null ?
                            event.getPackageName().toString() : "null";
        AccessibilityNodeInfo source = event.getSource();
        if (source != null) {
            source.recycle();
        } else {
            Log.v(TAG, "[Изменение содержимого] Пакет: " + packageName + ", нет корневого узла");
        }
    }

    private void handleViewClicked(AccessibilityEvent event) {
        AccessibilityNodeInfo source = event.getSource();
        if (source != null) {
            CharSequence text = source.getText();
            CharSequence contentDesc = source.getContentDescription();
            String nodeInfo = "text=[" + (text != null ? text.toString() : "null") + "], " +
                            "desc=[" + (contentDesc != null ? contentDesc.toString() : "null") + "]";

            Log.d(TAG, "[Клик по элементу] " + nodeInfo);

            if (contentDesc != null && contentDesc.toString().contains("空调")) {
                Log.d(TAG, "[Клик по элементу] Нажата кнопка климата: " + contentDesc);
            }

            source.recycle();
        }
    }

    private void handleViewLongClicked(AccessibilityEvent event) {
        AccessibilityNodeInfo source = event.getSource();
        if (source != null) {
            CharSequence text = source.getText();
            CharSequence contentDesc = source.getContentDescription();
            String nodeInfo = "text=[" + (text != null ? text.toString() : "null") + "], " +
                            "desc=[" + (contentDesc != null ? contentDesc.toString() : "null") + "]";

            Log.d(TAG, "[Долгое нажатие] " + nodeInfo);
            source.recycle();
        }
    }

    private void handleViewTextChanged(AccessibilityEvent event) {
        CharSequence beforeText = event.getBeforeText();
        List<CharSequence> textList = event.getText();
        
        StringBuilder textBuilder = new StringBuilder();
        if (textList != null && !textList.isEmpty()) {
            for (int i = 0; i < textList.size(); i++) {
                if (i > 0) textBuilder.append(", ");
                textBuilder.append(textList.get(i));
            }
        }
        
        String changeInfo = "before=[" + (beforeText != null ? beforeText.toString() : "null") + "], " +
                         "after=[" + textBuilder.toString() + "]";

        Log.v(TAG, "[Изменение текста] " + changeInfo);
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
