package cn.youth996.ui.settings;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import cn.youth996.ui.R;
import cn.youth996.ui.core.CardConfigDialogs;
import cn.youth996.ui.core.CardPreferences;
import cn.youth996.ui.core.DesktopWidgetPreferences;
import cn.youth996.ui.core.MainActivity;
import cn.youth996.ui.core.StatusBarPreferences;

/**
 * Основные настройки: видимость, положение, размеры и шрифт блока «Часы + Дата + Погода»,
 * а также переключение карточки давления в шинах.
 * Все ползунки сохраняются и применяются только в onStopTrackingTouch.
 */
public class SettingsBasicFragment extends Fragment {

    public static final String PREFS_NAME = DesktopWidgetPreferences.PREFS_NAME;
    public static final String KEY_TIME_MODE = DesktopWidgetPreferences.KEY_TIME_MODE;
    public static final String KEY_TIME_RIGHT = DesktopWidgetPreferences.KEY_TIME_RIGHT;
    public static final String KEY_TIRE_VISIBLE = DesktopWidgetPreferences.KEY_TIRE_VISIBLE;
    public static final String KEY_WEATHER_VISIBLE = DesktopWidgetPreferences.KEY_WEATHER_VISIBLE;

    private TextView segTimeOff;
    private TextView segTimeDynamic;
    private TextView segTimeFixed;
    private TextView segPosLeft;
    private TextView segPosCenter;
    private TextView segPosRight;
    private Switch switchTireCard;
    private Switch switchWeather;

    private SeekBar seekPosX;
    private SeekBar seekPosY;
    private TextView textPosXValue;
    private TextView textPosYValue;

    private View rowClockFont;
    private TextView textClockFontValue;
    private SeekBar seekClockSize;
    private SeekBar seekDateSize;
    private SeekBar seekForecastSize;
    private SeekBar seekLocationSize;
    private SeekBar seekWeatherIconSize;
    private TextView textClockSizeValue;
    private TextView textDateSizeValue;
    private TextView textForecastSizeValue;
    private TextView textLocationSizeValue;
    private TextView textWeatherIconSizeValue;
    private View btnResetWidget;
    private View rowStatusbarCustomize;
    private TextView textBasicStatusbarSummary;

    private SharedPreferences prefs;
    private boolean binding;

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

    @Override
    public void onResume() {
        super.onResume();
        if (prefs != null) {
            loadSettings();
        }
    }

    private void initViews(View view) {
        segTimeOff = view.findViewById(R.id.seg_time_off);
        segTimeDynamic = view.findViewById(R.id.seg_time_dynamic);
        segTimeFixed = view.findViewById(R.id.seg_time_fixed);
        segPosLeft = view.findViewById(R.id.seg_time_left);
        segPosCenter = view.findViewById(R.id.seg_time_center);
        segPosRight = view.findViewById(R.id.seg_time_right);
        switchTireCard = view.findViewById(R.id.switch_tire_card);
        switchWeather = view.findViewById(R.id.switch_weather);

        seekPosX = view.findViewById(R.id.seekbar_widget_pos_x);
        seekPosY = view.findViewById(R.id.seekbar_widget_pos_y);
        textPosXValue = view.findViewById(R.id.text_widget_pos_x_value);
        textPosYValue = view.findViewById(R.id.text_widget_pos_y_value);

        rowClockFont = view.findViewById(R.id.row_clock_font);
        textClockFontValue = view.findViewById(R.id.text_clock_font_value);
        seekClockSize = view.findViewById(R.id.seekbar_clock_size);
        seekDateSize = view.findViewById(R.id.seekbar_date_size);
        seekForecastSize = view.findViewById(R.id.seekbar_weather_forecast_size);
        seekLocationSize = view.findViewById(R.id.seekbar_weather_location_size);
        seekWeatherIconSize = view.findViewById(R.id.seekbar_weather_icon_size);
        textClockSizeValue = view.findViewById(R.id.text_clock_size_value);
        textDateSizeValue = view.findViewById(R.id.text_date_size_value);
        textForecastSizeValue = view.findViewById(R.id.text_weather_forecast_size_value);
        textLocationSizeValue = view.findViewById(R.id.text_weather_location_size_value);
        textWeatherIconSizeValue = view.findViewById(R.id.text_weather_icon_size_value);
        btnResetWidget = view.findViewById(R.id.btn_reset_widget);
        rowStatusbarCustomize = view.findViewById(R.id.row_statusbar_customize);
        textBasicStatusbarSummary = view.findViewById(R.id.text_basic_statusbar_summary);
    }

    private void loadSettings() {
        if (getContext() == null) return;
        Context ctx = requireContext();
        binding = true;

        setSegmentSelection(prefs.getInt(KEY_TIME_MODE, 2), segTimeOff, segTimeDynamic, segTimeFixed);
        updatePositionPresetHighlight(DesktopWidgetPreferences.getPositionPreset(ctx));

        if (switchTireCard != null) {
            switchTireCard.setChecked(CardPreferences.isCardEnabled(ctx, CardPreferences.CARD_TIRE));
        }
        if (switchWeather != null) {
            switchWeather.setChecked(prefs.getBoolean(KEY_WEATHER_VISIBLE, true));
        }

        int posX = DesktopWidgetPreferences.getPosXPct(ctx);
        int posY = DesktopWidgetPreferences.getPosYPct(ctx);
        if (seekPosX != null) seekPosX.setProgress(posX);
        if (textPosXValue != null) textPosXValue.setText(posX + "%");
        if (seekPosY != null) seekPosY.setProgress(posY);
        if (textPosYValue != null) textPosYValue.setText(posY + "%");

        DesktopWidgetPreferences.FontOption fontOpt =
                DesktopWidgetPreferences.getFontOption(DesktopWidgetPreferences.getClockFontId(ctx));
        if (textClockFontValue != null && fontOpt != null) {
            textClockFontValue.setText(fontOpt.title);
        }

        int clockSp = DesktopWidgetPreferences.getClockSizeSp(ctx);
        if (seekClockSize != null) {
            seekClockSize.setProgress(clockSp - DesktopWidgetPreferences.MIN_CLOCK_SP);
        }
        if (textClockSizeValue != null) textClockSizeValue.setText(clockSp + " sp");

        int dateSp = DesktopWidgetPreferences.getDateSizeSp(ctx);
        if (seekDateSize != null) {
            seekDateSize.setProgress(dateSp - DesktopWidgetPreferences.MIN_DATE_SP);
        }
        if (textDateSizeValue != null) textDateSizeValue.setText(dateSp + " sp");

        int forecastSp = DesktopWidgetPreferences.getWeatherForecastSizeSp(ctx);
        if (seekForecastSize != null) {
            seekForecastSize.setProgress(forecastSp - DesktopWidgetPreferences.MIN_WEATHER_TEXT_SP);
        }
        if (textForecastSizeValue != null) textForecastSizeValue.setText(forecastSp + " sp");

        int locationSp = DesktopWidgetPreferences.getWeatherLocationSizeSp(ctx);
        if (seekLocationSize != null) {
            seekLocationSize.setProgress(locationSp - DesktopWidgetPreferences.MIN_WEATHER_TEXT_SP);
        }
        if (textLocationSizeValue != null) textLocationSizeValue.setText(locationSp + " sp");

        int iconDp = DesktopWidgetPreferences.getWeatherIconSizeDp(ctx);
        if (seekWeatherIconSize != null) {
            seekWeatherIconSize.setProgress(iconDp - DesktopWidgetPreferences.MIN_WEATHER_ICON_DP);
        }
        if (textWeatherIconSizeValue != null) textWeatherIconSizeValue.setText(iconDp + " dp");
        if (textBasicStatusbarSummary != null) {
            textBasicStatusbarSummary.setText(StatusBarPreferences.getSummaryText(ctx));
        }

        binding = false;
    }

    private void updatePositionPresetHighlight(int preset) {
        int selectedIdx;
        if (preset == DesktopWidgetPreferences.POS_LEFT) {
            selectedIdx = 0;
        } else if (preset == DesktopWidgetPreferences.POS_CENTER) {
            selectedIdx = 1;
        } else if (preset == DesktopWidgetPreferences.POS_RIGHT) {
            selectedIdx = 2;
        } else {
            selectedIdx = -1;
        }
        setSegmentSelection(selectedIdx, segPosLeft, segPosCenter, segPosRight);
    }

    private void setSegmentSelection(int selected, TextView... items) {
        for (int i = 0; i < items.length; i++) {
            if (items[i] != null) {
                items[i].setSelected(i == selected);
            }
        }
    }

    private void setupListeners() {
        setupTimeModeSegments();
        setupPositionPresetSegments();

        if (switchTireCard != null) {
            switchTireCard.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (binding || getContext() == null) return;
                CardPreferences.setCardEnabled(requireContext(), CardPreferences.CARD_TIRE, isChecked);
                notifyDesktopChanged();
            });
        }
        if (switchWeather != null) {
            switchWeather.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (binding) return;
                prefs.edit().putBoolean(KEY_WEATHER_VISIBLE, isChecked).apply();
                notifyDesktopChanged();
            });
        }

        if (seekPosX != null) {
            seekPosX.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (textPosXValue != null) textPosXValue.setText(progress + "%");
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {
                    if (getContext() == null) return;
                    DesktopWidgetPreferences.setPosXPct(requireContext(), seekBar.getProgress());
                    updatePositionPresetHighlight(DesktopWidgetPreferences.POS_CUSTOM);
                    notifyDesktopChanged();
                }
            });
        }

        if (seekPosY != null) {
            seekPosY.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (textPosYValue != null) textPosYValue.setText(progress + "%");
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {
                    if (getContext() == null) return;
                    DesktopWidgetPreferences.setPosYPct(requireContext(), seekBar.getProgress());
                    notifyDesktopChanged();
                }
            });
        }

        if (rowClockFont != null) {
            rowClockFont.setOnClickListener(v -> showClockFontPickerDialog());
        }

        bindUnitSeekBar(seekClockSize, textClockSizeValue,
                DesktopWidgetPreferences.MIN_CLOCK_SP, " sp",
                val -> DesktopWidgetPreferences.setClockSizeSp(requireContext(), val));

        bindUnitSeekBar(seekDateSize, textDateSizeValue,
                DesktopWidgetPreferences.MIN_DATE_SP, " sp",
                val -> DesktopWidgetPreferences.setDateSizeSp(requireContext(), val));

        bindUnitSeekBar(seekForecastSize, textForecastSizeValue,
                DesktopWidgetPreferences.MIN_WEATHER_TEXT_SP, " sp",
                val -> DesktopWidgetPreferences.setWeatherForecastSizeSp(requireContext(), val));

        bindUnitSeekBar(seekLocationSize, textLocationSizeValue,
                DesktopWidgetPreferences.MIN_WEATHER_TEXT_SP, " sp",
                val -> DesktopWidgetPreferences.setWeatherLocationSizeSp(requireContext(), val));

        bindUnitSeekBar(seekWeatherIconSize, textWeatherIconSizeValue,
                DesktopWidgetPreferences.MIN_WEATHER_ICON_DP, " dp",
                val -> DesktopWidgetPreferences.setWeatherIconSizeDp(requireContext(), val));

        if (btnResetWidget != null) {
            btnResetWidget.setOnClickListener(v -> {
                if (getContext() == null) return;
                DesktopWidgetPreferences.resetWidgetAppearanceAndPosition(requireContext());
                loadSettings();
                notifyDesktopChanged();
            });
        }

        if (rowStatusbarCustomize != null) {
            rowStatusbarCustomize.setOnClickListener(v -> {
                if (getContext() == null) return;
                CardConfigDialogs.showStatusBarConfigDialog(requireContext(), () -> {
                    if (getContext() != null && textBasicStatusbarSummary != null) {
                        textBasicStatusbarSummary.setText(
                                StatusBarPreferences.getSummaryText(requireContext()));
                    }
                });
            });
        }
    }

    private interface IntConsumer {
        void accept(int value);
    }

    private void bindUnitSeekBar(SeekBar seekBar, TextView valueView,
                                 int minVal, String suffix, IntConsumer onSave) {
        if (seekBar == null) return;
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (valueView != null) {
                    valueView.setText((minVal + progress) + suffix);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {
                if (getContext() == null) return;
                onSave.accept(minVal + sb.getProgress());
                notifyDesktopChanged();
            }
        });
    }

    private void setupTimeModeSegments() {
        TextView[] items = {segTimeOff, segTimeDynamic, segTimeFixed};
        for (int i = 0; i < items.length; i++) {
            final int index = i;
            if (items[i] == null) continue;
            items[i].setOnClickListener(v -> {
                setSegmentSelection(index, items);
                prefs.edit().putInt(KEY_TIME_MODE, index).apply();
                notifyDesktopChanged();
            });
        }
    }

    private void setupPositionPresetSegments() {
        TextView[] items = {segPosLeft, segPosCenter, segPosRight};
        for (int i = 0; i < items.length; i++) {
            final int preset = i;
            if (items[i] == null) continue;
            items[i].setOnClickListener(v -> {
                if (getContext() == null) return;
                DesktopWidgetPreferences.setPositionPreset(requireContext(), preset);
                updatePositionPresetHighlight(preset);
                int xPct = DesktopWidgetPreferences.getPosXPct(requireContext());
                if (seekPosX != null) seekPosX.setProgress(xPct);
                if (textPosXValue != null) textPosXValue.setText(xPct + "%");
                notifyDesktopChanged();
            });
        }
    }

    private void showClockFontPickerDialog() {
        if (getContext() == null) return;
        Context ctx = requireContext();
        final DesktopWidgetPreferences.FontOption[] options = DesktopWidgetPreferences.getFontOptions();
        final String currentId = DesktopWidgetPreferences.getClockFontId(ctx);
        int checked = 0;
        for (int i = 0; i < options.length; i++) {
            if (options[i].id.equals(currentId)) {
                checked = i;
                break;
            }
        }
        final int checkedIndex = checked;

        ArrayAdapter<DesktopWidgetPreferences.FontOption> adapter =
                new ArrayAdapter<DesktopWidgetPreferences.FontOption>(
                        ctx, android.R.layout.select_dialog_singlechoice, options) {
                    @NonNull
                    @Override
                    public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                        View v = super.getView(position, convertView, parent);
                        TextView tv = v.findViewById(android.R.id.text1);
                        if (tv != null) {
                            DesktopWidgetPreferences.FontOption item = options[position];
                            tv.setText(item.title + " — 12:34");
                            tv.setTypeface(item.typeface);
                        }
                        return v;
                    }
                };

        new AlertDialog.Builder(ctx)
                .setTitle("Выберите шрифт часов")
                .setSingleChoiceItems(adapter, checkedIndex, (dialog, which) -> {
                    DesktopWidgetPreferences.FontOption chosen = options[which];
                    DesktopWidgetPreferences.setClockFontId(ctx, chosen.id);
                    if (textClockFontValue != null) {
                        textClockFontValue.setText(chosen.title);
                    }
                    notifyDesktopChanged();
                    dialog.dismiss();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void notifyDesktopChanged() {
        if (getContext() == null) {
            return;
        }
        Intent intent = new Intent(MainActivity.ACTION_DESKTOP_WIDGETS_CHANGED);
        intent.setPackage(requireContext().getPackageName());
        requireContext().sendBroadcast(intent);
    }
}
