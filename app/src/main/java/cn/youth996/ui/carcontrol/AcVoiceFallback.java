package cn.youth996.ui.carcontrol;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Голосовой fallback для управления климатом (через системного ассистента BYD)
 *
 * Когда BYD SDK недоступен (нет системной подписи, прав или поддержки моделью),
 * отправляет естественную голосовую команду системному ассистенту через broadcast.
 *
 * Формат протокола:
 *   action : com.intent.action.Voice_self_From_Screen
 *   extra  : Scrren_ViewText (оригинальное написание ключа на стороне получателя)
 */
public final class AcVoiceFallback {

    private static final String TAG = "AcVoiceFallback";

    public static final String ACTION = "com.intent.action.Voice_self_From_Screen";
    public static final String EXTRA_TEXT = "Scrren_ViewText";

    private AcVoiceFallback() {
    }

    /**
     * Поддерживается ли команда голосовым fallback
     */
    public static boolean supports(String key) {
        return buildCommand(key, 0) != null;
    }

    /**
     * Преобразует пару key/value в команду, распознаваемую голосовым ассистентом BYD.
     * Формулировки соответствуют распознаванию штатного ассистента.
     */
    public static String buildCommand(String key, int value) {
        switch (key) {
            case "power":
                return value != 0 ? "打开空调" : "关闭空调";
            case "temp":
                return "空调温度" + value + "度";
            case "wind":
                // При скорости вентилятора = 0 отправляем команду выключения климата
                return value > 0 ? "风量" + value : "关闭空调";
            case "cycle":
                // 0 = внутренняя рециркуляция, 1 = наружный воздух
                return value == 0 ? "内循环" : "外循环";
            case "frontDefrost":
                return value != 0 ? "打开前除霜" : "关闭前除霜";
            case "rearDefrost":
                return value != 0 ? "打开后除霜" : "关闭后除霜";
            case "compressor":
                return value != 0 ? "打开制冷" : "关闭制冷";
            case "ventilation":
                return value != 0 ? "打开通风模式" : "关闭通风模式";
            case "airClean":
                return value != 0 ? "空气净化" : null;
            default:
                // Режимы auto / separate / mode не имеют надёжных голосовых фраз и не поддерживаются
                return null;
        }
    }

    /**
     * Отправка голосовой команды; возвращает признак успешной отправки broadcast
     */
    public static boolean send(Context context, String key, int value) {
        String command = buildCommand(key, value);
        if (command == null) {
            return false;
        }
        try {
            Intent intent = new Intent(ACTION);
            intent.putExtra(EXTRA_TEXT, command);
            context.sendBroadcast(intent);
            Log.i(TAG, "Голосовая команда отправлена: " + command);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Ошибка отправки голосовой команды: " + e.getMessage());
            return false;
        }
    }
}
