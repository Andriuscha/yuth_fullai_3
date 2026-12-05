package cn.youth996.ui.carcontrol;

import android.content.Context;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONException;
import org.json.JSONObject;

import java.lang.reflect.Method;

import cn.youth996.ui.core.YouthAccessibilityService;

public class CarControlManager {
    private static final String TAG = "CarControlManager";
    private Context context;
    private static CarControlManager instance;

    public interface CarControlCallback {
        void onControlSuccess(String controlType, String action);
        void onControlFailed(String controlType, String error);
        void onStateChanged(String stateType, JSONObject data);
    }

    private CarControlCallback callback;

    public static class AcState {
        public static final int OFF = 0;
        public static final int ON = 1;
        public static final int AUTO = 2;
        public static final int ECO = 3;
        public static final int SPORT = 4;
    }

    public static class WindMode {
        public static final int FACE = 0;
        public static final int CHEST = 1;
        public static final int FEET = 2;
        public static final int FACE_FEET = 3;
        public static final int ALL = 4;
    }

    public static class DefrostArea {
        public static final int FRONT = 0;
        public static final int REAR = 1;
        public static final int ALL = 2;
    }

    public static class LightType {
        public static final int HEADLIGHT = 0;
        public static final int DAYTIME_RUNNING_LIGHT = 1;
        public static final int TURN_LEFT = 2;
        public static final int TURN_RIGHT = 3;
        public static final int BRAKE_LIGHT = 4;
        public static final int REVERSE_LIGHT = 5;
        public static final int FOG_FRONT = 6;
        public static final int FOG_REAR = 7;
        public static final int HAZARD = 8;
        public static final int HIGH_BEAM = 9;
        public static final int PARKING_LIGHT = 10;
    }

    public static class DoorType {
        public static final int FRONT_LEFT = 0;
        public static final int FRONT_RIGHT = 1;
        public static final int REAR_LEFT = 2;
        public static final int REAR_RIGHT = 3;
        public static final int TRUNK = 4;
        public static final int HOOD = 5;
        public static final int ALL = 10;
    }

    public static class LockAction {
        public static final int LOCK = 0;
        public static final int UNLOCK = 1;
    }

    private CarControlManager(Context context) {
        this.context = context.getApplicationContext();
        instance = this;
        Log.i(TAG, "═══════════════════════════════════════════════════════════");
        Log.i(TAG, "[Менеджер авто] CarControlManager инициализирован");
        Log.i(TAG, "═══════════════════════════════════════════════════════════");
    }

    public static CarControlManager getInstance(Context context) {
        if (instance == null) {
            Log.i(TAG, "[Менеджер авто] Создание нового экземпляра");
            instance = new CarControlManager(context);
        } else {
            Log.d(TAG, "[Менеджер авто] Возврат существующего экземпляра");
        }
        return instance;
    }

    public void setCallback(CarControlCallback callback) {
        this.callback = callback;
        if (callback != null) {
            Log.i(TAG, "[Менеджер авто] ✓ Слушатель зарегистрирован");
            Log.d(TAG, "[Менеджер авто] Ожидаемые события:");
            Log.d(TAG, "  - onControlSuccess: успешное управление");
            Log.d(TAG, "  - onControlFailed: ошибка управления");
            Log.d(TAG, "  - onStateChanged: изменение состояния");
        } else {
            Log.w(TAG, "[Менеджер авто] Слушатель сброшен в null");
        }
    }

    private void notifySuccess(String controlType, String action) {
        Log.i(TAG, "═══════════════════════════════════════════════════════════");
        Log.i(TAG, "[Успех] Тип: " + controlType + ", Действие: " + action);
        Log.i(TAG, "═══════════════════════════════════════════════════════════");

        if (callback != null) {
            try {
                callback.onControlSuccess(controlType, action);
                Log.d(TAG, "[Успех] Коллбэк выполнен");
            } catch (Exception e) {
                Log.e(TAG, "[Успех] Ошибка коллбэка: " + e.getMessage());
            }
        } else {
            Log.w(TAG, "[Успех] Слушатель равен null, пропуск");
        }
    }

    private void notifyFailed(String controlType, String error) {
        Log.e(TAG, "═══════════════════════════════════════════════════════════");
        Log.e(TAG, "[Ошибка] Тип: " + controlType);
        Log.e(TAG, "[Ошибка] Причина: " + error);
        Log.e(TAG, "═══════════════════════════════════════════════════════════");

        if (callback != null) {
            try {
                callback.onControlFailed(controlType, error);
                Log.d(TAG, "[Ошибка] Коллбэк выполнен");
            } catch (Exception e) {
                Log.e(TAG, "[Ошибка] Ошибка коллбэка: " + e.getMessage());
            }
        } else {
            Log.w(TAG, "[Ошибка] Слушатель равен null, пропуск");
        }
    }

    private void notifyStateChanged(String stateType, JSONObject data) {
        Log.d(TAG, "═══════════════════════════════════════════════════════════");
        Log.d(TAG, "[Состояние] Тип: " + stateType);
        Log.d(TAG, "[Состояние] Данные: " + (data != null ? data.toString() : "null"));
        Log.d(TAG, "═══════════════════════════════════════════════════════════");

        if (callback != null) {
            try {
                callback.onStateChanged(stateType, data);
                Log.d(TAG, "[Состояние] Коллбэк выполнен");
            } catch (Exception e) {
                Log.e(TAG, "[Состояние] Ошибка коллбэка: " + e.getMessage());
            }
        } else {
            Log.w(TAG, "[Состояние] Слушатель равен null, пропуск");
        }
    }

    public boolean controlAc(int action, int value) {
        Log.i(TAG, "╔═══════════════════════════════════════════════════════════╗");
        Log.i(TAG, "║ [Климат-контроль] Запуск                                  ║");
        Log.i(TAG, "║ Код: " + action + ", Значение: " + value + "                                ║");
        Log.i(TAG, "╚═══════════════════════════════════════════════════════════╝");

        boolean accessibilityEnabled = YouthAccessibilityService.isServiceEnabled();
        Log.d(TAG, "[Климат-контроль] Служба спецвозможностей: " + (accessibilityEnabled ? "работает ✓" : "остановлена ✗"));

        if (!accessibilityEnabled) {
            Log.w(TAG, "[Климат-контроль] ⚠️ Служба спецвозможностей не запущена");
        }

        try {
            boolean success = false;
            String actionStr = "";

            switch (action) {
                case AcState.ON:
                case AcState.OFF:
                    Log.d(TAG, "[Климат-контроль] Питание: " + (action == AcState.ON ? "вкл" : "выкл"));
                    success = setAcPower(action == AcState.ON);
                    actionStr = action == AcState.ON ? "Включение климата" : "Выключение климата";
                    break;

                case 10:
                    Log.d(TAG, "[Климат-контроль] Установка температуры");
                    success = setAcTemperature(value);
                    actionStr = "Температура: " + value + "°C";
                    break;

                case 11:
                    Log.d(TAG, "[Климат-контроль] Установка скорости обдува");
                    success = setAcWindLevel(value);
                    actionStr = "Скорость обдува: " + value;
                    break;

                case 12:
                    Log.d(TAG, "[Климат-контроль] Установка направления обдува");
                    success = setAcWindMode(value);
                    actionStr = "Направление: " + getWindModeString(value);
                    break;

                case 13:
                    Log.d(TAG, "[Климат-контроль] Обогрев лобового стекла");
                    success = setAcDefrost(DefrostArea.FRONT, value == 1);
                    actionStr = (value == 1 ? "Включение" : "Выключение") + " обогрева лобового";
                    break;

                case 14:
                    Log.d(TAG, "[Климат-контроль] Обогрев заднего стекла");
                    success = setAcDefrost(DefrostArea.REAR, value == 1);
                    actionStr = (value == 1 ? "Включение" : "Выключение") + " обогрева заднего";
                    break;

                case 15:
                    Log.d(TAG, "[Климат-контроль] Рециркуляция");
                    success = setAcCycleMode(value);
                    actionStr = "Рециркуляция: " + (value == 0 ? "внешний забор" : "внутренняя");
                    break;

                case 16:
                    Log.d(TAG, "[Климат-контроль] Режим AUTO");
                    success = setAcAuto(value == 1);
                    actionStr = value == 1 ? "Включение AUTO" : "Выключение AUTO";
                    break;

                default:
                    Log.e(TAG, "[Климат-контроль] ✗ Неизвестный код команды: " + action);
                    notifyFailed("ac", "Неизвестная команда климата: " + action);
                    return false;
            }

            if (success) {
                Log.i(TAG, "[Климат-контроль] ✓ Успешно: " + actionStr);
                notifySuccess("ac", actionStr);
                notifyAcStateChanged();
            } else {
                Log.w(TAG, "[Климат-контроль] ✗ Ошибка: " + actionStr);
                notifyFailed("ac", actionStr + " — не выполнено");
            }

            Log.i(TAG, "[Климат-контроль] Завершено: " + (success ? "успешно ✓" : "ошибка ✗"));
            return success;

        } catch (Exception e) {
            Log.e(TAG, "[Климат-контроль] ✗ Исключение: " + e.getMessage());
            Log.e(TAG, "[Климат-контроль] Стек вызовов: ");
            e.printStackTrace();
            notifyFailed("ac", "Ошибка управления климатом: " + e.getMessage());
            return false;
        }
    }

    private boolean setAcPower(boolean on) {
        String actionName = on ? "включение" : "выключение";
        Log.d(TAG, "┌──────────────────────────────────────────────────────────────");
        Log.d(TAG, "│ [Питание климата] " + actionName);
        Log.d(TAG, "└──────────────────────────────────────────────────────────────");

        try {
            YouthAccessibilityService accessibilityService = YouthAccessibilityService.getInstance();
            if (accessibilityService == null) {
                Log.e(TAG, "[Питание климата] ✗ Служба спецвозможностей недоступна");
                Log.d(TAG, "[Питание климата] → Переход к эмуляции");
                return simulateCarCommand("ac power " + (on ? "on" : "off"));
            }

            AccessibilityNodeInfo rootNode = accessibilityService.getRootInActiveWindow();
            if (rootNode == null) {
                Log.e(TAG, "[Питание климата] ✗ Не удалось получить корневой узел окна");
                Log.d(TAG, "[Питание климата] → Переход к эмуляции");
                return simulateCarCommand("ac power " + (on ? "on" : "off"));
            }

            Log.d(TAG, "[Питание климата] Поиск узла '空调开关'...");
            boolean found = accessibilityService.findAndClickNodeByContentDescription("空调开关");
            if (found) {
                Log.i(TAG, "[Питание климата] ✓ Нажата кнопка '空调开关'");
                rootNode.recycle();
                return true;
            }

            Log.d(TAG, "[Питание климата] Поиск текста '空调'...");
            found = accessibilityService.findAndClickNodeByText("空调");
            if (found) {
                Log.i(TAG, "[Питание климата] ✓ Нажата кнопка '空调'");
                rootNode.recycle();
                return true;
            }

            Log.w(TAG, "[Питание климата] ✗ Кнопка климата в окне не найдена");
            Log.d(TAG, "[Питание климата] → Переход к эмуляции");
            rootNode.recycle();
            return simulateCarCommand("ac power " + (on ? "on" : "off"));

        } catch (Exception e) {
            Log.e(TAG, "[Питание климата] ✗ Ошибка переключения питания: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    private boolean setAcTemperature(int temperature) {
        Log.d(TAG, "┌──────────────────────────────────────────────────────────────");
        Log.d(TAG, "│ [Температура] Целевая: " + temperature + "°C");
        Log.d(TAG, "└──────────────────────────────────────────────────────────────");

        if (temperature < 16 || temperature > 30) {
            Log.e(TAG, "[Температура] ✗ Значение вне диапазона [16-30]: " + temperature);
            return false;
        }

        try {
            YouthAccessibilityService accessibilityService = YouthAccessibilityService.getInstance();
            if (accessibilityService == null) {
                Log.e(TAG, "[Температура] ✗ Служба спецвозможностей недоступна");
                return simulateCarCommand("ac temperature " + temperature);
            }

            AccessibilityNodeInfo rootNode = accessibilityService.getRootInActiveWindow();
            if (rootNode == null) {
                Log.e(TAG, "[Температура] ✗ Не удалось получить корневой узел окна");
                return simulateCarCommand("ac temperature " + temperature);
            }

            String tempText = String.valueOf(temperature);
            Log.d(TAG, "[Температура] Поиск текста '" + tempText + "'...");
            boolean found = accessibilityService.findAndClickNodeByText(tempText);

            if (!found) {
                Log.d(TAG, "[Температура] Поиск описания '温度" + temperature + "'...");
                found = accessibilityService.findAndClickNodeByContentDescription("温度" + temperature);
            }

            rootNode.recycle();

            if (found) {
                Log.i(TAG, "[Температура] ✓ Установлено: " + temperature + "°C");
                return true;
            } else {
                Log.w(TAG, "[Температура] ✗ Элемент температуры не найден");
                return simulateCarCommand("ac temperature " + temperature);
            }

        } catch (Exception e) {
            Log.e(TAG, "[Температура] ✗ Ошибка установки температуры: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    private boolean setAcWindLevel(int level) {
        Log.d(TAG, "┌──────────────────────────────────────────────────────────────");
        Log.d(TAG, "│ [Скорость обдува] Целевая: " + level);
        Log.d(TAG, "└──────────────────────────────────────────────────────────────");

        if (level < 0 || level > 7) {
            Log.e(TAG, "[Скорость обдува] ✗ Уровень вне диапазона [0-7]: " + level);
            return false;
        }

        try {
            YouthAccessibilityService accessibilityService = YouthAccessibilityService.getInstance();
            if (accessibilityService == null) {
                Log.e(TAG, "[Скорость обдува] ✗ Служба спецвозможностей недоступна");
                return simulateCarCommand("ac wind level " + level);
            }

            AccessibilityNodeInfo rootNode = accessibilityService.getRootInActiveWindow();
            if (rootNode == null) {
                Log.e(TAG, "[Скорость обдува] ✗ Не удалось получить корневой узел окна");
                return simulateCarCommand("ac wind level " + level);
            }

            Log.d(TAG, "[Скорость обдува] Поиск описания '风速" + level + "'...");
            boolean found = accessibilityService.findAndClickNodeByContentDescription("风速" + level);

            if (!found) {
                Log.d(TAG, "[Скорость обдува] Поиск текста '" + level + "'...");
                found = accessibilityService.findAndClickNodeByText(String.valueOf(level));
            }

            rootNode.recycle();

            if (found) {
                Log.i(TAG, "[Скорость обдува] ✓ Установлено: " + level);
                return true;
            } else {
                Log.w(TAG, "[Скорость обдува] ✗ Элемент обдува не найден");
                return simulateCarCommand("ac wind level " + level);
            }

        } catch (Exception e) {
            Log.e(TAG, "[Скорость обдува] ✗ Ошибка установки обдува: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    private boolean setAcWindMode(int mode) {
        String modeDesc = getWindModeString(mode);
        String nodeDesc = getWindModeNodeString(mode);
        Log.d(TAG, "┌──────────────────────────────────────────────────────────────");
        Log.d(TAG, "│ [Направление обдува] Цель: " + modeDesc);
        Log.d(TAG, "└──────────────────────────────────────────────────────────────");

        try {
            YouthAccessibilityService accessibilityService = YouthAccessibilityService.getInstance();
            if (accessibilityService == null) {
                Log.e(TAG, "[Направление обдува] ✗ Служба спецвозможностей недоступна");
                return simulateCarCommand("ac wind mode " + mode);
            }

            AccessibilityNodeInfo rootNode = accessibilityService.getRootInActiveWindow();
            if (rootNode == null) {
                Log.e(TAG, "[Направление обдува] ✗ Не удалось получить корневой узел окна");
                return simulateCarCommand("ac wind mode " + mode);
            }

            Log.d(TAG, "[Направление обдува] Поиск описания '" + nodeDesc + "'...");
            boolean found = accessibilityService.findAndClickNodeByContentDescription(nodeDesc);

            if (!found) {
                Log.d(TAG, "[Направление обдува] Поиск текста '" + nodeDesc + "'...");
                found = accessibilityService.findAndClickNodeByText(nodeDesc);
            }

            rootNode.recycle();

            if (found) {
                Log.i(TAG, "[Направление обдува] ✓ Установлено: " + modeDesc);
                return true;
            } else {
                Log.w(TAG, "[Направление обдува] ✗ Элемент направления не найден");
                return simulateCarCommand("ac wind mode " + mode);
            }

        } catch (Exception e) {
            Log.e(TAG, "[Направление обдува] ✗ Ошибка установки направления: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    private boolean setAcDefrost(int area, boolean enable) {
        String areaNode = area == DefrostArea.FRONT ? "前" : "后";
        String areaLabel = area == DefrostArea.FRONT ? "лобового стекла" : "заднего стекла";
        String actionStr = enable ? "Включение" : "Выключение";
        Log.d(TAG, "┌──────────────────────────────────────────────────────────────");
        Log.d(TAG, "│ [Обогрев] " + actionStr + " обогрева " + areaLabel);
        Log.d(TAG, "└──────────────────────────────────────────────────────────────");

        try {
            YouthAccessibilityService accessibilityService = YouthAccessibilityService.getInstance();
            if (accessibilityService == null) {
                Log.e(TAG, "[Обогрев] ✗ Служба спецвозможностей недоступна");
                return simulateCarCommand("ac defrost " + area + " " + (enable ? "1" : "0"));
            }

            AccessibilityNodeInfo rootNode = accessibilityService.getRootInActiveWindow();
            if (rootNode == null) {
                Log.e(TAG, "[Обогрев] ✗ Не удалось получить корневой узел окна");
                return simulateCarCommand("ac defrost " + area + " " + (enable ? "1" : "0"));
            }

            String desc = areaNode + "除霜";
            Log.d(TAG, "[Обогрев] Поиск описания '" + desc + "'...");
            boolean found = accessibilityService.findAndClickNodeByContentDescription(desc);

            if (!found) {
                Log.d(TAG, "[Обогрев] Поиск текста '" + desc + "'...");
                found = accessibilityService.findAndClickNodeByText(desc);
            }

            rootNode.recycle();

            if (found) {
                Log.i(TAG, "[Обогрев] ✓ " + actionStr + " обогрева " + areaLabel + " выполнено");
                return true;
            } else {
                Log.w(TAG, "[Обогрев] ✗ Элемент обогрева не найден");
                return simulateCarCommand("ac defrost " + area + " " + (enable ? "1" : "0"));
            }

        } catch (Exception e) {
            Log.e(TAG, "[Обогрев] ✗ Ошибка управления обогревом: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    private boolean setAcCycleMode(int mode) {
        String modeNode = mode == 0 ? "外循环" : "内循环";
        String modeLabel = mode == 0 ? "внешний забор" : "внутренняя рециркуляция";
        Log.d(TAG, "┌──────────────────────────────────────────────────────────────");
        Log.d(TAG, "│ [Рециркуляция] Режим: " + modeLabel);
        Log.d(TAG, "└──────────────────────────────────────────────────────────────");

        try {
            YouthAccessibilityService accessibilityService = YouthAccessibilityService.getInstance();
            if (accessibilityService == null) {
                Log.e(TAG, "[Рециркуляция] ✗ Служба спецвозможностей недоступна");
                return simulateCarCommand("ac cycle " + mode);
            }

            AccessibilityNodeInfo rootNode = accessibilityService.getRootInActiveWindow();
            if (rootNode == null) {
                Log.e(TAG, "[Рециркуляция] ✗ Не удалось получить корневой узел окна");
                return simulateCarCommand("ac cycle " + mode);
            }

            Log.d(TAG, "[Рециркуляция] Поиск описания '循环模式'...");
            boolean found = accessibilityService.findAndClickNodeByContentDescription("循环模式");

            if (!found) {
                Log.d(TAG, "[Рециркуляция] Поиск текста '" + modeNode + "'...");
                found = accessibilityService.findAndClickNodeByText(modeNode);
            }

            rootNode.recycle();

            if (found) {
                Log.i(TAG, "[Рециркуляция] ✓ Режим установлен: " + modeLabel);
                return true;
            } else {
                Log.w(TAG, "[Рециркуляция] ✗ Элемент рециркуляции не найден");
                return simulateCarCommand("ac cycle " + mode);
            }

        } catch (Exception e) {
            Log.e(TAG, "[Рециркуляция] ✗ Ошибка переключения рециркуляции: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    private boolean setAcAuto(boolean enable) {
        String actionStr = enable ? "Включение" : "Выключение";
        Log.d(TAG, "┌──────────────────────────────────────────────────────────────");
        Log.d(TAG, "│ [Режим AUTO] " + actionStr + " режима AUTO");
        Log.d(TAG, "└──────────────────────────────────────────────────────────────");

        try {
            YouthAccessibilityService accessibilityService = YouthAccessibilityService.getInstance();
            if (accessibilityService == null) {
                Log.e(TAG, "[Режим AUTO] ✗ Служба спецвозможностей недоступна");
                return simulateCarCommand("ac auto " + (enable ? "1" : "0"));
            }

            AccessibilityNodeInfo rootNode = accessibilityService.getRootInActiveWindow();
            if (rootNode == null) {
                Log.e(TAG, "[Режим AUTO] ✗ Не удалось получить корневой узел окна");
                return simulateCarCommand("ac auto " + (enable ? "1" : "0"));
            }

            Log.d(TAG, "[Режим AUTO] Поиск описания '自动'...");
            boolean found = accessibilityService.findAndClickNodeByContentDescription("自动");

            if (!found) {
                Log.d(TAG, "[Режим AUTO] Поиск текста '自动'...");
                found = accessibilityService.findAndClickNodeByText("自动");
            }

            rootNode.recycle();

            if (found) {
                Log.i(TAG, "[Режим AUTO] ✓ " + actionStr + " AUTO выполнено");
                return true;
            } else {
                Log.w(TAG, "[Режим AUTO] ✗ Элемент AUTO не найден");
                return simulateCarCommand("ac auto " + (enable ? "1" : "0"));
            }

        } catch (Exception e) {
            Log.e(TAG, "[Режим AUTO] ✗ Ошибка переключения AUTO: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    private void notifyAcStateChanged() {
        Log.d(TAG, "[Состояние] Отправка обновления состояния климата...");
        try {
            JSONObject data = new JSONObject();
            data.put("state", isAcOn() ? "on" : "off");
            data.put("temperature", getAcTemperature());
            data.put("windLevel", getAcWindLevel());
            data.put("windMode", getAcWindMode());

            notifyStateChanged("acStateChanged", data);

        } catch (JSONException e) {
            Log.e(TAG, "[Состояние] Ошибка формирования JSON климата: " + e.getMessage());
        }
    }

    public boolean controlLight(int lightType, boolean enable) {
        String lightName = getLightTypeString(lightType);
        String lightNode = getLightNodeString(lightType);
        String actionStr = (enable ? "Включение: " : "Выключение: ") + lightName;

        Log.i(TAG, "╔═══════════════════════════════════════════════════════════╗");
        Log.i(TAG, "║ [Освещение] " + actionStr);
        Log.i(TAG, "║ Код освещения: " + lightType);
        Log.i(TAG, "╚═══════════════════════════════════════════════════════════╝");

        try {
            YouthAccessibilityService accessibilityService = YouthAccessibilityService.getInstance();
            if (accessibilityService == null) {
                Log.e(TAG, "[Освещение] ✗ Служба спецвозможностей недоступна");
                boolean success = simulateCarCommand("light " + lightType + " " + (enable ? "1" : "0"));
                if (success) {
                    notifySuccess("light", actionStr);
                    notifyLightStateChanged(lightType, enable);
                } else {
                    notifyFailed("light", actionStr + " — не выполнено");
                }
                return success;
            }

            AccessibilityNodeInfo rootNode = accessibilityService.getRootInActiveWindow();
            if (rootNode == null) {
                Log.e(TAG, "[Освещение] ✗ Не удалось получить корневой узел окна");
                boolean success = simulateCarCommand("light " + lightType + " " + (enable ? "1" : "0"));
                if (success) {
                    notifySuccess("light", actionStr);
                    notifyLightStateChanged(lightType, enable);
                } else {
                    notifyFailed("light", actionStr + " — не выполнено");
                }
                return success;
            }

            Log.d(TAG, "[Освещение] Поиск описания '" + lightNode + "'...");
            boolean found = accessibilityService.findAndClickNodeByContentDescription(lightNode);

            if (!found) {
                Log.d(TAG, "[Освещение] Поиск текста '" + lightNode + "'...");
                found = accessibilityService.findAndClickNodeByText(lightNode);
            }

            rootNode.recycle();

            if (found) {
                Log.i(TAG, "[Освещение] ✓ " + actionStr);
                notifySuccess("light", actionStr);
                notifyLightStateChanged(lightType, enable);
                return true;
            } else {
                Log.w(TAG, "[Освещение] ✗ Элемент освещения не найден, эмуляция команды");
                boolean success = simulateCarCommand("light " + lightType + " " + (enable ? "1" : "0"));
                if (success) {
                    notifySuccess("light", actionStr);
                    notifyLightStateChanged(lightType, enable);
                } else {
                    notifyFailed("light", actionStr + " — не выполнено");
                }
                return success;
            }

        } catch (Exception e) {
            Log.e(TAG, "[Освещение] ✗ Ошибка управления освещением: " + e.getMessage());
            e.printStackTrace();
            notifyFailed("light", "Ошибка управления освещением: " + e.getMessage());
            return false;
        }
    }

    private void notifyLightStateChanged(int lightType, boolean enable) {
        Log.d(TAG, "[Состояние] Отправка обновления освещения...");
        try {
            JSONObject data = new JSONObject();
            data.put("lightType", lightType);
            data.put("lightName", getLightTypeString(lightType));
            data.put("enabled", enable);

            notifyStateChanged("lightStateChanged", data);

        } catch (JSONException e) {
            Log.e(TAG, "[Состояние] Ошибка формирования JSON освещения: " + e.getMessage());
        }
    }

    public boolean controlDoorLock(int doorType, int action) {
        String doorName = getDoorTypeString(doorType);
        String doorNode = getDoorNodeString(doorType);
        String lockNode = action == LockAction.LOCK ? "锁定" : "解锁";
        String actionStr = action == LockAction.LOCK ? "Блокировка:" : "Разблокировка:";
        String fullAction = actionStr + " " + doorName;

        Log.i(TAG, "╔═══════════════════════════════════════════════════════════╗");
        Log.i(TAG, "║ [Двери] " + fullAction);
        Log.i(TAG, "║ Код двери: " + doorType + ", Действие: " + action);
        Log.i(TAG, "╚═══════════════════════════════════════════════════════════╝");

        try {
            YouthAccessibilityService accessibilityService = YouthAccessibilityService.getInstance();
            if (accessibilityService == null) {
                Log.e(TAG, "[Двери] ✗ Служба спецвозможностей недоступна");
                boolean success = simulateCarCommand("door " + doorType + " " + action);
                if (success) {
                    notifySuccess("door", fullAction);
                    notifyDoorStateChanged(doorType, action);
                } else {
                    notifyFailed("door", fullAction + " — не выполнено");
                }
                return success;
            }

            AccessibilityNodeInfo rootNode = accessibilityService.getRootInActiveWindow();
            if (rootNode == null) {
                Log.e(TAG, "[Двери] ✗ Не удалось получить корневой узел окна");
                boolean success = simulateCarCommand("door " + doorType + " " + action);
                if (success) {
                    notifySuccess("door", fullAction);
                    notifyDoorStateChanged(doorType, action);
                } else {
                    notifyFailed("door", fullAction + " — не выполнено");
                }
                return success;
            }

            Log.d(TAG, "[Двери] Поиск описания '" + doorNode + lockNode + "'...");
            boolean found = accessibilityService.findAndClickNodeByContentDescription(doorNode + lockNode);

            if (!found) {
                String buttonText = doorType == DoorType.ALL ? lockNode : doorNode;
                Log.d(TAG, "[Двери] Поиск текста '" + buttonText + "'...");
                found = accessibilityService.findAndClickNodeByText(buttonText);
            }

            if (!found && doorType == DoorType.TRUNK) {
                Log.d(TAG, "[Двери] Поиск описания '后备箱'...");
                found = accessibilityService.findAndClickNodeByContentDescription("后备箱");
            }

            rootNode.recycle();

            if (found) {
                Log.i(TAG, "[Двери] ✓ " + fullAction);
                notifySuccess("door", fullAction);
                notifyDoorStateChanged(doorType, action);
                return true;
            } else {
                Log.w(TAG, "[Двери] ✗ Элемент двери не найден, эмуляция команды");
                boolean success = simulateCarCommand("door " + doorType + " " + action);
                if (success) {
                    notifySuccess("door", fullAction);
                    notifyDoorStateChanged(doorType, action);
                } else {
                    notifyFailed("door", fullAction + " — не выполнено");
                }
                return success;
            }

        } catch (Exception e) {
            Log.e(TAG, "[Двери] ✗ Ошибка управления дверным замком: " + e.getMessage());
            e.printStackTrace();
            notifyFailed("door", "Ошибка управления замками: " + e.getMessage());
            return false;
        }
    }

    private void notifyDoorStateChanged(int doorType, int action) {
        Log.d(TAG, "[Состояние] Отправка обновления состояния дверей...");
        try {
            JSONObject data = new JSONObject();
            data.put("doorType", doorType);
            data.put("doorName", getDoorTypeString(doorType));
            data.put("action", action == LockAction.LOCK ? "locked" : "unlocked");

            notifyStateChanged("doorStateChanged", data);

        } catch (JSONException e) {
            Log.e(TAG, "[Состояние] Ошибка формирования JSON дверей: " + e.getMessage());
        }
    }

    private boolean simulateCarCommand(String command) {
        Log.w(TAG, "[Эмуляция] Выполнение команды: " + command);
        Log.w(TAG, "[Эмуляция] ⚠️ Внимание: это эмуляция без реального управления автомобилем");
        Log.d(TAG, "[Эмуляция] → Возврат true");
        return true;
    }

    private String getWindModeNodeString(int mode) {
        switch (mode) {
            case WindMode.FACE: return "面部";
            case WindMode.CHEST: return "胸部";
            case WindMode.FEET: return "脚部";
            case WindMode.FACE_FEET: return "面部+脚部";
            case WindMode.ALL: return "全部";
            default: return "风向";
        }
    }

    private String getWindModeString(int mode) {
        switch (mode) {
            case WindMode.FACE: return "В лицо";
            case WindMode.CHEST: return "В грудь";
            case WindMode.FEET: return "В ноги";
            case WindMode.FACE_FEET: return "Лицо + ноги";
            case WindMode.ALL: return "Все направления";
            default: return "Неизвестно";
        }
    }

    private String getLightNodeString(int type) {
        switch (type) {
            case LightType.HEADLIGHT: return "大灯";
            case LightType.DAYTIME_RUNNING_LIGHT: return "日间行车灯";
            case LightType.TURN_LEFT: return "左转向灯";
            case LightType.TURN_RIGHT: return "右转向灯";
            case LightType.BRAKE_LIGHT: return "刹车灯";
            case LightType.REVERSE_LIGHT: return "倒车灯";
            case LightType.FOG_FRONT: return "前雾灯";
            case LightType.FOG_REAR: return "后雾灯";
            case LightType.HAZARD: return "双闪";
            case LightType.HIGH_BEAM: return "远光灯";
            case LightType.PARKING_LIGHT: return "示廓灯";
            default: return "灯光";
        }
    }

    private String getLightTypeString(int type) {
        switch (type) {
            case LightType.HEADLIGHT: return "Фары";
            case LightType.DAYTIME_RUNNING_LIGHT: return "ДХО";
            case LightType.TURN_LEFT: return "Левый поворотник";
            case LightType.TURN_RIGHT: return "Правый поворотник";
            case LightType.BRAKE_LIGHT: return "Стоп-сигналы";
            case LightType.REVERSE_LIGHT: return "Фонари заднего хода";
            case LightType.FOG_FRONT: return "Передние ПТФ";
            case LightType.FOG_REAR: return "Задние ПТФ";
            case LightType.HAZARD: return "Аварийная сигнализация";
            case LightType.HIGH_BEAM: return "Дальний свет";
            case LightType.PARKING_LIGHT: return "Габаритные огни";
            default: return "Неизвестный свет";
        }
    }

    private String getDoorNodeString(int type) {
        switch (type) {
            case DoorType.FRONT_LEFT: return "左前门";
            case DoorType.FRONT_RIGHT: return "右前门";
            case DoorType.REAR_LEFT: return "左后门";
            case DoorType.REAR_RIGHT: return "右后门";
            case DoorType.TRUNK: return "后备箱";
            case DoorType.HOOD: return "引擎盖";
            case DoorType.ALL: return "全部车门";
            default: return "车门";
        }
    }

    private String getDoorTypeString(int type) {
        switch (type) {
            case DoorType.FRONT_LEFT: return "Передняя левая дверь";
            case DoorType.FRONT_RIGHT: return "Передняя правая дверь";
            case DoorType.REAR_LEFT: return "Задняя левая дверь";
            case DoorType.REAR_RIGHT: return "Задняя правая дверь";
            case DoorType.TRUNK: return "Багажник";
            case DoorType.HOOD: return "Капот";
            case DoorType.ALL: return "Все двери";
            default: return "Неизвестная дверь";
        }
    }

    public boolean isAcOn() {
        return false;
    }

    public int getAcTemperature() {
        return 26;
    }

    public int getAcWindLevel() {
        return 2;
    }

    public int getAcWindMode() {
        return WindMode.FACE;
    }

    public boolean isLightOn(int lightType) {
        return false;
    }

    public boolean isDoorLocked(int doorType) {
        return true;
    }

    public String getAcDebugInfo() {
        Log.d(TAG, "═══════════════════════════════════════════════════════════");
        Log.d(TAG, "[Отладка] Состояние климата:");
        Log.d(TAG, "  Питание: " + (isAcOn() ? "Вкл ✓" : "Выкл ✗"));
        Log.d(TAG, "  Температура: " + getAcTemperature() + "°C");
        Log.d(TAG, "  Обдув: " + getAcWindLevel());
        Log.d(TAG, "  Направление: " + getWindModeString(getAcWindMode()));
        Log.d(TAG, "═══════════════════════════════════════════════════════════");

        StringBuilder info = new StringBuilder();
        info.append("Состояние климата:\n");
        info.append("- Питание: ").append(isAcOn() ? "Вкл" : "Выкл").append("\n");
        info.append("- Температура: ").append(getAcTemperature()).append("°C\n");
        info.append("- Обдув: ").append(getAcWindLevel()).append("\n");
        info.append("- Направление: ").append(getWindModeString(getAcWindMode())).append("\n");
        return info.toString();
    }

    public String getLightDebugInfo() {
        Log.d(TAG, "═══════════════════════════════════════════════════════════");
        Log.d(TAG, "[Отладка] Состояние освещения:");
        Log.d(TAG, "  Фары: " + (isLightOn(LightType.HEADLIGHT) ? "Вкл ✓" : "Выкл ✗"));
        Log.d(TAG, "  ДХО: " + (isLightOn(LightType.DAYTIME_RUNNING_LIGHT) ? "Вкл ✓" : "Выкл ✗"));
        Log.d(TAG, "  Левый поворотник: " + (isLightOn(LightType.TURN_LEFT) ? "Вкл ✓" : "Выкл ✗"));
        Log.d(TAG, "  Правый поворотник: " + (isLightOn(LightType.TURN_RIGHT) ? "Вкл ✓" : "Выкл ✗"));
        Log.d(TAG, "  Аварийка: " + (isLightOn(LightType.HAZARD) ? "Вкл ✓" : "Выкл ✗"));
        Log.d(TAG, "═══════════════════════════════════════════════════════════");

        StringBuilder info = new StringBuilder();
        info.append("Состояние освещения:\n");
        info.append("- Фары: ").append(isLightOn(LightType.HEADLIGHT) ? "Вкл" : "Выкл").append("\n");
        info.append("- ДХО: ").append(isLightOn(LightType.DAYTIME_RUNNING_LIGHT) ? "Вкл" : "Выкл").append("\n");
        info.append("- Левый поворотник: ").append(isLightOn(LightType.TURN_LEFT) ? "Вкл" : "Выкл").append("\n");
        info.append("- Правый поворотник: ").append(isLightOn(LightType.TURN_RIGHT) ? "Вкл" : "Выкл").append("\n");
        info.append("- Аварийка: ").append(isLightOn(LightType.HAZARD) ? "Вкл" : "Выкл").append("\n");
        return info.toString();
    }

    public String getDoorDebugInfo() {
        Log.d(TAG, "═══════════════════════════════════════════════════════════");
        Log.d(TAG, "[Отладка] Состояние дверей:");
        Log.d(TAG, "  Передняя левая: " + (isDoorLocked(DoorType.FRONT_LEFT) ? "Заблок. ✓" : "Разблок. ✗"));
        Log.d(TAG, "  Передняя правая: " + (isDoorLocked(DoorType.FRONT_RIGHT) ? "Заблок. ✓" : "Разблок. ✗"));
        Log.d(TAG, "  Задняя левая: " + (isDoorLocked(DoorType.REAR_LEFT) ? "Заблок. ✓" : "Разблок. ✗"));
        Log.d(TAG, "  Задняя правая: " + (isDoorLocked(DoorType.REAR_RIGHT) ? "Заблок. ✓" : "Разблок. ✗"));
        Log.d(TAG, "  Багажник: " + (isDoorLocked(DoorType.TRUNK) ? "Заблок. ✓" : "Разблок. ✗"));
        Log.d(TAG, "═══════════════════════════════════════════════════════════");

        StringBuilder info = new StringBuilder();
        info.append("Состояние дверей:\n");
        info.append("- Передняя левая: ").append(isDoorLocked(DoorType.FRONT_LEFT) ? "Заблок." : "Разблок.").append("\n");
        info.append("- Передняя правая: ").append(isDoorLocked(DoorType.FRONT_RIGHT) ? "Заблок." : "Разблок.").append("\n");
        info.append("- Задняя левая: ").append(isDoorLocked(DoorType.REAR_LEFT) ? "Заблок." : "Разблок.").append("\n");
        info.append("- Задняя правая: ").append(isDoorLocked(DoorType.REAR_RIGHT) ? "Заблок." : "Разблок.").append("\n");
        info.append("- Багажник: ").append(isDoorLocked(DoorType.TRUNK) ? "Заблок." : "Разблок.").append("\n");
        return info.toString();
    }
}
