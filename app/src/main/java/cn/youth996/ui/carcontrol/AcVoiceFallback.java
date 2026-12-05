package cn.youth996.ui.carcontrol;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * 空调语音广播兜底（参考迪粉桌面 com.miktone.dilauncher 的实现）
 *
 * 当 BYD 车机 SDK 不可用（非系统签名、非特权进程、车型不支持等）时，
 * 把自然语言指令广播给车机自带语音助手，由语音助手代执行。
 *
 * 协议来自迪粉桌面反编译：
 *   action : com.intent.action.Voice_self_From_Screen
 *   extra  : Scrren_ViewText（原样拼写，接收方按此键取值）
 */
public final class AcVoiceFallback {

    private static final String TAG = "AcVoiceFallback";

    public static final String ACTION = "com.intent.action.Voice_self_From_Screen";
    public static final String EXTRA_TEXT = "Scrren_ViewText";

    private AcVoiceFallback() {
    }

    /**
     * 该指令是否支持语音兜底
     */
    public static boolean supports(String key) {
        return buildCommand(key, 0) != null;
    }

    /**
     * 把 key/value 翻译成车机语音助手能识别的中文指令。
     * 指令文案与迪粉桌面保持一致。
     */
    public static String buildCommand(String key, int value) {
        switch (key) {
            case "power":
                return value != 0 ? "打开空调" : "关闭空调";
            case "temp":
                return "空调温度" + value + "度";
            case "wind":
                // 与迪粉桌面一致：风量为 0 时发送“关闭空调”
                return value > 0 ? "风量" + value : "关闭空调";
            case "cycle":
                // 与迪粉桌面一致：0=内循环，1=外循环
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
                // auto / separate / mode 等没有可靠的语音文案，保持不支持
                return null;
        }
    }

    /**
     * 发送语音指令，返回是否已成功发出广播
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
