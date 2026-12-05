package cn.youth996.ui.carcontrol;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;

import cn.youth996.ui.core.YouthAccessibilityService;

import java.util.List;

public class CarControlHelper {
    private static final String TAG = "CarControlHelper";
    private Context context;
    private static CarControlHelper instance;

    public interface CarControlListener {
        void onAcStateChanged(boolean isOn, int temperature, int windLevel);
        void onLightStateChanged(int lightType, boolean isOn);
        void onDoorStateChanged(int doorType, boolean isLocked);
        void onCarControlResult(boolean success, String message);
    }

    private CarControlListener listener;

    private CarControlHelper(Context context) {
        this.context = context.getApplicationContext();
        instance = this;
        Log.i(TAG, "═══════════════════════════════════════════════════════════");
        Log.i(TAG, "[Помощник авто] CarControlHelper инициализирован");
        Log.i(TAG, "═══════════════════════════════════════════════════════════");
    }

    public static CarControlHelper getInstance(Context context) {
        if (instance == null) {
            Log.i(TAG, "[Помощник авто] Создание нового экземпляра");
            instance = new CarControlHelper(context);
        } else {
            Log.d(TAG, "[Помощник авто] Возврат существующего экземпляра");
        }
        return instance;
    }

    public void setListener(CarControlListener listener) {
        this.listener = listener;
        if (listener != null) {
            Log.i(TAG, "[Помощник авто] ✓ Слушатель зарегистрирован");
        } else {
            Log.w(TAG, "[Помощник авто] Слушатель сброшен в null");
        }
    }

    public boolean isAccessibilityServiceEnabled() {
        Log.d(TAG, "[Проверка спецвозможностей] Проверка статуса службы...");

        AccessibilityManager am = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (am == null) {
            Log.e(TAG, "[Проверка спецвозможностей] ✗ Не удалось получить AccessibilityManager");
            return false;
        }

        List<AccessibilityServiceInfo> enabledServices = am.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_GENERIC
        );

        String serviceName = YouthAccessibilityService.class.getName();
        Log.d(TAG, "[Проверка спецвозможностей] Поиск службы: " + serviceName);
        Log.d(TAG, "[Проверка спецвозможностей] Включено служб: " + enabledServices.size());

        for (AccessibilityServiceInfo service : enabledServices) {
            if (service.getId() != null) {
                Log.d(TAG, "[Проверка спецвозможностей] Найдена служба: " + service.getId());
                if (service.getId().contains(serviceName)) {
                    Log.i(TAG, "[Проверка спецвозможностей] ✓ Целевая служба найдена: " + service.getId());
                    return true;
                }
            }
        }

        Log.w(TAG, "[Проверка спецвозможностей] ✗ Целевая служба не найдена");
        return false;
    }

    public boolean toggleAcPower() {
        Log.i(TAG, "╔═══════════════════════════════════════════════════════════╗");
        Log.i(TAG, "║ [Климат-контроль] Переключение питания                    ║");
        Log.i(TAG, "╚═══════════════════════════════════════════════════════════╝");

        if (!isAccessibilityServiceEnabled()) {
            Log.e(TAG, "[Климат-контроль] ✗ Служба спецвозможностей не включена");
            notifyResult(false, "Служба спецвозможностей не включена");
            return false;
        }

        try {
            YouthAccessibilityService accessibilityService = YouthAccessibilityService.getInstance();
            if (accessibilityService == null) {
                Log.e(TAG, "[Климат-контроль] ✗ Экземпляр службы спецвозможностей равен null");
                notifyResult(false, "Служба спецвозможностей недоступна");
                return false;
            }

            Log.d(TAG, "[Климат-контроль] Поиск кнопки '空调开关'...");
            boolean clicked = accessibilityService.findAndClickNodeByContentDescription("空调开关");

            if (!clicked) {
                Log.d(TAG, "[Климат-контроль] Поиск кнопки '空调'...");
                clicked = accessibilityService.findAndClickNodeByContentDescription("空调");
            }

            if (!clicked) {
                Log.d(TAG, "[Климат-контроль] Поиск текста '空调'...");
                clicked = accessibilityService.findAndClickNodeByText("空调");
            }

            if (clicked) {
                Log.i(TAG, "[Климат-контроль] ✓ Питание климата переключено");
                notifyResult(true, "Питание климата переключено");
                return true;
            } else {
                Log.e(TAG, "[Климат-контроль] ✗ Кнопка климат-контроля не найдена");
                notifyResult(false, "Кнопка климат-контроля не найдена");
                return false;
            }

        } catch (Exception e) {
            Log.e(TAG, "[Климат-контроль] ✗ Ошибка переключения питания: " + e.getMessage());
            e.printStackTrace();
            notifyResult(false, "Ошибка переключения: " + e.getMessage());
            return false;
        }
    }

    public boolean adjustTemperature(boolean increase) {
        Log.d(TAG, "Регулировка температуры: " + (increase ? "выше" : "ниже"));

        if (!isAccessibilityServiceEnabled()) {
            Log.w(TAG, "Служба спецвозможностей не включена");
            notifyResult(false, "Служба спецвозможностей не включена");
            return false;
        }

        try {
            String buttonDesc = increase ? "温度增加" : "温度减少";
            boolean clicked = YouthAccessibilityService.getInstance().findAndClickNodeByContentDescription(buttonDesc);

            if (!clicked) {
                clicked = YouthAccessibilityService.getInstance().findAndClickNodeByContentDescription(increase ? "+" : "-");
            }

            if (!clicked) {
                clicked = YouthAccessibilityService.getInstance().findAndClickNodeByText(increase ? "+" : "-");
            }

            if (clicked) {
                Log.d(TAG, "Температура изменена");
                notifyResult(true, "Температура " + (increase ? "повышена" : "понижена"));
                return true;
            } else {
                Log.w(TAG, "Кнопка регулировки температуры не найдена");
                notifyResult(false, "Кнопка регулировки температуры не найдена");
                return false;
            }

        } catch (Exception e) {
            Log.e(TAG, "Ошибка регулировки температуры: " + e.getMessage());
            notifyResult(false, "Ошибка регулировки: " + e.getMessage());
            return false;
        }
    }

    public boolean adjustWindLevel(boolean increase) {
        Log.d(TAG, "Регулировка обдува: " + (increase ? "сильнее" : "слабее"));

        if (!isAccessibilityServiceEnabled()) {
            notifyResult(false, "Служба спецвозможностей не включена");
            return false;
        }

        try {
            String buttonDesc = increase ? "风速增加" : "风速减少";
            boolean clicked = YouthAccessibilityService.getInstance().findAndClickNodeByContentDescription(buttonDesc);

            if (!clicked) {
                clicked = YouthAccessibilityService.getInstance().findAndClickNodeByText("风速");
            }

            if (clicked) {
                Log.d(TAG, "Скорость обдува изменена");
                notifyResult(true, "Обдув " + (increase ? "увеличен" : "уменьшен"));
                return true;
            } else {
                Log.w(TAG, "Кнопка регулировки обдува не найдена");
                notifyResult(false, "Кнопка регулировки обдува не найдена");
                return false;
            }

        } catch (Exception e) {
            Log.e(TAG, "Ошибка регулировки обдува: " + e.getMessage());
            notifyResult(false, "Ошибка регулировки: " + e.getMessage());
            return false;
        }
    }

    public boolean controlLight(int lightType, boolean enable) {
        Log.d(TAG, "Управление светом: type=" + lightType + ", enable=" + enable);

        if (!isAccessibilityServiceEnabled()) {
            notifyResult(false, "Служба спецвозможностей не включена");
            return false;
        }

        try {
            String nodeName = getLightNodeString(lightType);
            String lightName = getLightTypeString(lightType);
            boolean clicked = YouthAccessibilityService.getInstance().findAndClickNodeByContentDescription(nodeName);

            if (!clicked) {
                clicked = YouthAccessibilityService.getInstance().findAndClickNodeByText(nodeName);
            }

            if (clicked) {
                Log.d(TAG, lightName + ": " + (enable ? "включено" : "выключено"));
                notifyResult(true, lightName + (enable ? " включено" : " выключено"));
                notifyLightStateChanged(lightType, enable);
                return true;
            } else {
                Log.w(TAG, "Кнопка управления светом не найдена: " + lightName);
                notifyResult(false, "Кнопка управления светом не найдена: " + lightName);
                return false;
            }

        } catch (Exception e) {
            Log.e(TAG, "Ошибка управления светом: " + e.getMessage());
            notifyResult(false, "Ошибка управления: " + e.getMessage());
            return false;
        }
    }

    public boolean controlDoorLock(int doorType, boolean lock) {
        Log.d(TAG, "Управление замком двери: door=" + doorType + ", lock=" + lock);

        if (!isAccessibilityServiceEnabled()) {
            notifyResult(false, "Служба спецвозможностей не включена");
            return false;
        }

        try {
            String doorNode = getDoorNodeString(doorType);
            String lockNode = lock ? "锁定" : "解锁";
            String doorName = getDoorTypeString(doorType);
            String actionLabel = lock ? "заблокировано" : "разблокировано";

            boolean clicked = YouthAccessibilityService.getInstance().findAndClickNodeByContentDescription(doorNode + lockNode);

            if (!clicked && doorType == 10) {
                clicked = YouthAccessibilityService.getInstance().findAndClickNodeByContentDescription(lockNode);
            }

            if (!clicked) {
                clicked = YouthAccessibilityService.getInstance().findAndClickNodeByText(lockNode);
            }

            if (clicked) {
                Log.d(TAG, doorName + " " + actionLabel);
                notifyResult(true, doorName + ": " + actionLabel);
                notifyDoorStateChanged(doorType, lock);
                return true;
            } else {
                Log.w(TAG, "Кнопка управления дверью не найдена: " + doorName);
                notifyResult(false, "Кнопка управления дверью не найдена: " + doorName);
                return false;
            }

        } catch (Exception e) {
            Log.e(TAG, "Ошибка управления замком двери: " + e.getMessage());
            notifyResult(false, "Ошибка управления: " + e.getMessage());
            return false;
        }
    }

    public boolean controlDefrost(int area, boolean enable) {
        Log.d(TAG, "Управление обогревом: area=" + area + ", enable=" + enable);

        if (!isAccessibilityServiceEnabled()) {
            notifyResult(false, "Служба спецвозможностей не включена");
            return false;
        }

        try {
            String nodeDesc = (area == 0 ? "前" : "后") + "除霜";
            String areaLabel = area == 0 ? "Обогрев лобового стекла" : "Обогрев заднего стекла";

            boolean clicked = YouthAccessibilityService.getInstance().findAndClickNodeByContentDescription(nodeDesc);

            if (!clicked) {
                clicked = YouthAccessibilityService.getInstance().findAndClickNodeByText(nodeDesc);
            }

            if (clicked) {
                Log.d(TAG, areaLabel + (enable ? " включён" : " выключен"));
                notifyResult(true, areaLabel + (enable ? " включён" : " выключен"));
                return true;
            } else {
                Log.w(TAG, "Кнопка обогрева не найдена: " + areaLabel);
                notifyResult(false, "Кнопка обогрева не найдена: " + areaLabel);
                return false;
            }

        } catch (Exception e) {
            Log.e(TAG, "Ошибка управления обогревом: " + e.getMessage());
            notifyResult(false, "Ошибка управления: " + e.getMessage());
            return false;
        }
    }

    public boolean controlWindDirection(int mode) {
        Log.d(TAG, "Управление направлением обдува: mode=" + mode);

        if (!isAccessibilityServiceEnabled()) {
            notifyResult(false, "Служба спецвозможностей не включена");
            return false;
        }

        try {
            String nodeMode = getWindModeNodeString(mode);
            String modeStr = getWindModeString(mode);
            boolean clicked = YouthAccessibilityService.getInstance().findAndClickNodeByContentDescription(nodeMode);

            if (!clicked) {
                clicked = YouthAccessibilityService.getInstance().findAndClickNodeByText(nodeMode);
            }

            if (clicked) {
                Log.d(TAG, "Направление обдува переключено: " + modeStr);
                notifyResult(true, "Направление обдува: " + modeStr);
                return true;
            } else {
                Log.w(TAG, "Кнопка направления обдува не найдена");
                notifyResult(false, "Кнопка направления обдува не найдена");
                return false;
            }

        } catch (Exception e) {
            Log.e(TAG, "Ошибка переключения направления обдува: " + e.getMessage());
            notifyResult(false, "Ошибка управления: " + e.getMessage());
            return false;
        }
    }

    private String getLightNodeString(int type) {
        switch (type) {
            case 0: return "大灯";
            case 1: return "日间行车灯";
            case 2: return "左转向灯";
            case 3: return "右转向灯";
            case 4: return "刹车灯";
            case 5: return "倒车灯";
            case 6: return "前雾灯";
            case 7: return "后雾灯";
            case 8: return "双闪";
            case 9: return "远光灯";
            case 10: return "示廓灯";
            default: return "灯光";
        }
    }

    private String getLightTypeString(int type) {
        switch (type) {
            case 0: return "Фары";
            case 1: return "ДХО";
            case 2: return "Левый поворотник";
            case 3: return "Правый поворотник";
            case 4: return "Стоп-сигналы";
            case 5: return "Фонари заднего хода";
            case 6: return "Передние ПТФ";
            case 7: return "Задние ПТФ";
            case 8: return "Аварийка";
            case 9: return "Дальний свет";
            case 10: return "Габариты";
            default: return "Освещение";
        }
    }

    private String getDoorNodeString(int type) {
        switch (type) {
            case 0: return "左前门";
            case 1: return "右前门";
            case 2: return "左后门";
            case 3: return "右后门";
            case 4: return "后备箱";
            case 5: return "引擎盖";
            case 10: return "全部车门";
            default: return "车门";
        }
    }

    private String getDoorTypeString(int type) {
        switch (type) {
            case 0: return "Передняя левая дверь";
            case 1: return "Передняя правая дверь";
            case 2: return "Задняя левая дверь";
            case 3: return "Задняя правая дверь";
            case 4: return "Багажник";
            case 5: return "Капот";
            case 10: return "Все двери";
            default: return "Дверь";
        }
    }

    private String getWindModeNodeString(int mode) {
        switch (mode) {
            case 0: return "面部";
            case 1: return "胸部";
            case 2: return "脚部";
            case 3: return "面部+脚部";
            case 4: return "全部";
            default: return "风向";
        }
    }

    private String getWindModeString(int mode) {
        switch (mode) {
            case 0: return "В лицо";
            case 1: return "В грудь";
            case 2: return "В ноги";
            case 3: return "Лицо + ноги";
            case 4: return "Все направления";
            default: return "Направление обдува";
        }
    }

    private void notifyResult(boolean success, String message) {
        if (listener != null) {
            listener.onCarControlResult(success, message);
        }
    }

    private void notifyLightStateChanged(int lightType, boolean isOn) {
        if (listener != null) {
            listener.onLightStateChanged(lightType, isOn);
        }
    }

    private void notifyDoorStateChanged(int doorType, boolean isLocked) {
        if (listener != null) {
            listener.onDoorStateChanged(doorType, isLocked);
        }
    }
}
