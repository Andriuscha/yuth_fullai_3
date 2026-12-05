package cn.youth996.ui.settings;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import cn.youth996.ui.R;
import cn.youth996.ui.core.MainActivity;

/**
 * 基本设置：桌面组件显示/位置开关
 *
 * 设置项会实时广播给桌面（{@link MainActivity#ACTION_DESKTOP_WIDGETS_CHANGED}），
 * 修改后无需重启桌面即可生效。
 */
public class SettingsBasicFragment extends Fragment {

    /** 与桌面共用的偏好文件名 */
    public static final String PREFS_NAME = "basic_settings";
    /** 时间组件显示：0=一直隐藏 1=动态显示 2=固定显示 */
    public static final String KEY_TIME_MODE = "time_widget_mode";
    /** 时间组件是否在右侧 */
    public static final String KEY_TIME_RIGHT = "time_widget_right";
    /** 胎压卡片是否显示 */
    public static final String KEY_TIRE_VISIBLE = "tire_card_visible";
    /** 天气组件是否显示 */
    public static final String KEY_WEATHER_VISIBLE = "weather_visible";

    private TextView segTimeOff;
    private TextView segTimeDynamic;
    private TextView segTimeFixed;
    private TextView segTimeLeft;
    private TextView segTimeRight;
    private Switch switchTireCard;
    private Switch switchWeather;

    private SharedPreferences prefs;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_basic, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        initViews(view);
        loadSettings();
        setupListeners();
    }

    private void initViews(View view) {
        segTimeOff = view.findViewById(R.id.seg_time_off);
        segTimeDynamic = view.findViewById(R.id.seg_time_dynamic);
        segTimeFixed = view.findViewById(R.id.seg_time_fixed);
        segTimeLeft = view.findViewById(R.id.seg_time_left);
        segTimeRight = view.findViewById(R.id.seg_time_right);
        switchTireCard = view.findViewById(R.id.switch_tire_card);
        switchWeather = view.findViewById(R.id.switch_weather);
    }

    private void loadSettings() {
        setSegmentSelection(prefs.getInt(KEY_TIME_MODE, 2), segTimeOff, segTimeDynamic, segTimeFixed);
        boolean timeRight = prefs.getBoolean(KEY_TIME_RIGHT, false);
        setSegmentSelection(timeRight ? 1 : 0, segTimeLeft, segTimeRight);
        switchTireCard.setChecked(cn.youth996.ui.core.CardPreferences.isCardEnabled(
                requireContext(), cn.youth996.ui.core.CardPreferences.CARD_TIRE));
        switchWeather.setChecked(prefs.getBoolean(KEY_WEATHER_VISIBLE, true));
    }

    private void setSegmentSelection(int selected, TextView... items) {
        for (int i = 0; i < items.length; i++) {
            if (items[i] != null) {
                items[i].setSelected(i == selected);
            }
        }
    }

    private void setupListeners() {
        setupSegment(0, segTimeOff, segTimeDynamic, segTimeFixed);
        setupSegment(1, segTimeLeft, segTimeRight);

        switchTireCard.setOnCheckedChangeListener((buttonView, isChecked) -> {
            cn.youth996.ui.core.CardPreferences.setCardEnabled(
                    requireContext(), cn.youth996.ui.core.CardPreferences.CARD_TIRE, isChecked);
            notifyDesktopChanged();
        });
        switchWeather.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean(KEY_WEATHER_VISIBLE, isChecked).apply();
            notifyDesktopChanged();
        });
    }

    /**
     * 绑定一组分段选项
     *
     * @param type 0=时间显示模式 1=时间位置
     */
    private void setupSegment(int type, TextView... items) {
        for (int i = 0; i < items.length; i++) {
            final int index = i;
            items[i].setOnClickListener(v -> {
                setSegmentSelection(index, items);
                applySegmentValue(type, index);
            });
        }
    }

    private void applySegmentValue(int type, int index) {
        switch (type) {
            case 0:
                prefs.edit().putInt(KEY_TIME_MODE, index).apply();
                break;
            case 1:
                prefs.edit().putBoolean(KEY_TIME_RIGHT, index == 1).apply();
                break;
            default:
                return;
        }
        notifyDesktopChanged();
    }

    /** 通知桌面立即应用组件设置 */
    private void notifyDesktopChanged() {
        if (getContext() == null) {
            return;
        }
        Intent intent = new Intent(MainActivity.ACTION_DESKTOP_WIDGETS_CHANGED);
        intent.setPackage(requireContext().getPackageName());
        requireContext().sendBroadcast(intent);
    }
}
