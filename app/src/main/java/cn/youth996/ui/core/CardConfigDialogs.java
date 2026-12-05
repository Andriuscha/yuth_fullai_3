package cn.youth996.ui.core;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import cn.youth996.ui.R;
import cn.youth996.ui.telemetry.BydMetricRegistry;

/**
 * Диалоги выбора выводимых параметров телеметрии и настройки размеров/содержимого карточек.
 * Используются как с рабочего стола (долгое нажатие по карточке / кнопка «Параметры» техпанели),
 * так и из экрана «Настройки → Карточки экрана».
 */
public final class CardConfigDialogs {

    public interface OnMetricsSelectedListener {
        void onSelected(List<String> metricIds);
    }

    public interface OnMetricSingleListener {
        void onSelected(String metricId);
    }

    private CardConfigDialogs() {
    }

    public static void notifyCardsAndWidgetsChanged(Context ctx) {
        if (ctx == null) return;
        Intent intent = new Intent(MainActivity.ACTION_DESKTOP_WIDGETS_CHANGED);
        intent.setPackage(ctx.getPackageName());
        ctx.sendBroadcast(intent);
    }

    public static void showSingleCardConfigDialog(Context ctx, String cardId, Runnable onChanged) {
        if (ctx == null || cardId == null) return;
        float d = ctx.getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * d);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        int textPrimary = ContextCompat.getColor(ctx, R.color.dark_tech_text);
        int textSecondary = ContextCompat.getColor(ctx, R.color.dark_tech_text_secondary);
        int accent = ContextCompat.getColor(ctx, R.color.dark_tech_accent);

        // 1. Включение карточки
        Switch switchEnabled = addSwitchRow(ctx, root, "Показывать карточку",
                CardPreferences.isCardEnabled(ctx, cardId), textPrimary);
        switchEnabled.setOnCheckedChangeListener((b, isChecked) -> {
            CardPreferences.setCardEnabled(ctx, cardId, isChecked);
            notifyCardsAndWidgetsChanged(ctx);
            if (onChanged != null) onChanged.run();
        });

        // 2. Ширина карточки
        LinearLayout widthHeader = new LinearLayout(ctx);
        widthHeader.setOrientation(LinearLayout.HORIZONTAL);
        widthHeader.setGravity(Gravity.CENTER_VERTICAL);
        widthHeader.setPadding(0, Math.round(10 * d), 0, Math.round(4 * d));

        TextView widthTitle = new TextView(ctx);
        widthTitle.setText("Ширина карточки");
        widthTitle.setTextColor(textPrimary);
        widthTitle.setTextSize(15f);
        widthTitle.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        widthHeader.addView(widthTitle);

        TextView widthValueView = new TextView(ctx);
        widthValueView.setTextColor(accent);
        widthValueView.setTextSize(14f);
        widthHeader.addView(widthValueView);

        Button btnAutoWidth = new Button(ctx);
        btnAutoWidth.setText("Авто");
        btnAutoWidth.setTextSize(12f);
        LinearLayout.LayoutParams autoLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(34 * d));
        autoLp.setMarginStart(Math.round(8 * d));
        btnAutoWidth.setLayoutParams(autoLp);
        widthHeader.addView(btnAutoWidth);

        root.addView(widthHeader);

        final int minW = 130;
        final int maxW = 520;
        SeekBar seekWidth = new SeekBar(ctx);
        seekWidth.setMax(maxW - minW);
        int currentCustomW = CardPreferences.getCustomCardWidthDp(ctx, cardId);
        int effectiveW = CardPreferences.getEffectiveCardWidthDp(ctx, cardId);
        seekWidth.setProgress(Math.max(0, Math.min(maxW - minW, effectiveW - minW)));
        widthValueView.setText(currentCustomW > 0 ? (currentCustomW + " dp") : (effectiveW + " dp (Авто)"));
        root.addView(seekWidth);

        seekWidth.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                int w = minW + progress;
                CardPreferences.setCustomCardWidthDp(ctx, cardId, w);
                widthValueView.setText(w + " dp");
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        btnAutoWidth.setOnClickListener(v -> {
            CardPreferences.setCustomCardWidthDp(ctx, cardId, 0);
            int eff = CardPreferences.getEffectiveCardWidthDp(ctx, cardId);
            seekWidth.setProgress(Math.max(0, Math.min(maxW - minW, eff - minW)));
            widthValueView.setText(eff + " dp (Авто)");
            notifyCardsAndWidgetsChanged(ctx);
            if (onChanged != null) onChanged.run();
        });

        // 3. Содержимое в зависимости от типа карточки
        TextView contentSection = new TextView(ctx);
        contentSection.setText("Выводимая информация");
        contentSection.setTextColor(accent);
        contentSection.setTextSize(14f);
        contentSection.setTypeface(Typeface.DEFAULT_BOLD);
        contentSection.setPadding(0, Math.round(14 * d), 0, Math.round(6 * d));
        root.addView(contentSection);

        if (CardPreferences.CARD_NAV.equals(cardId)) {
            Switch sw = addSwitchRow(ctx, root, "Кнопки «Домой» и «На работу»",
                    CardPreferences.isNavShowShortcuts(ctx), textPrimary);
            sw.setOnCheckedChangeListener((b, on) -> {
                CardPreferences.setNavShowShortcuts(ctx, on);
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            });
        } else if (CardPreferences.CARD_MUSIC.equals(cardId)) {
            Switch swCover = addSwitchRow(ctx, root, "Показывать обложку трека",
                    CardPreferences.isMusicShowCover(ctx), textPrimary);
            swCover.setOnCheckedChangeListener((b, on) -> {
                CardPreferences.setMusicShowCover(ctx, on);
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            });
            Switch swCtrl = addSwitchRow(ctx, root, "Кнопки управления плеером",
                    CardPreferences.isMusicShowControls(ctx), textPrimary);
            swCtrl.setOnCheckedChangeListener((b, on) -> {
                CardPreferences.setMusicShowControls(ctx, on);
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            });
        } else if (CardPreferences.CARD_VEHICLE.equals(cardId)) {
            Switch swLock = addSwitchRow(ctx, root, "Кнопка замка дверей",
                    CardPreferences.isVehicleShowLock(ctx), textPrimary);
            swLock.setOnCheckedChangeListener((b, on) -> {
                CardPreferences.setVehicleShowLock(ctx, on);
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            });
            Switch swTrunk = addSwitchRow(ctx, root, "Кнопка багажника",
                    CardPreferences.isVehicleShowTrunk(ctx), textPrimary);
            swTrunk.setOnCheckedChangeListener((b, on) -> {
                CardPreferences.setVehicleShowTrunk(ctx, on);
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            });

            TextView slot1Btn = addClickableOptionRow(ctx, root, "Доп. параметр 1",
                    metricLabelOrNone(CardPreferences.getVehicleExtraMetric1(ctx)),
                    textPrimary, textSecondary);
            slot1Btn.setOnClickListener(v -> showMetricSinglePickerDialog(ctx,
                    "Параметр 1 на карточке авто",
                    CardPreferences.getVehicleExtraMetric1(ctx),
                    metricId -> {
                        CardPreferences.setVehicleExtraMetric1(ctx, metricId);
                        slot1Btn.setText(metricLabelOrNone(metricId));
                        notifyCardsAndWidgetsChanged(ctx);
                        if (onChanged != null) onChanged.run();
                    }));

            TextView slot2Btn = addClickableOptionRow(ctx, root, "Доп. параметр 2",
                    metricLabelOrNone(CardPreferences.getVehicleExtraMetric2(ctx)),
                    textPrimary, textSecondary);
            slot2Btn.setOnClickListener(v -> showMetricSinglePickerDialog(ctx,
                    "Параметр 2 на карточке авто",
                    CardPreferences.getVehicleExtraMetric2(ctx),
                    metricId -> {
                        CardPreferences.setVehicleExtraMetric2(ctx, metricId);
                        slot2Btn.setText(metricLabelOrNone(metricId));
                        notifyCardsAndWidgetsChanged(ctx);
                        if (onChanged != null) onChanged.run();
                    }));
        } else if (CardPreferences.CARD_TIRE.equals(cardId)) {
            Switch swTemp = addSwitchRow(ctx, root, "Показывать температуру шин (°C)",
                    CardPreferences.isTireShowTemp(ctx), textPrimary);
            swTemp.setOnCheckedChangeListener((b, on) -> {
                CardPreferences.setTireShowTemp(ctx, on);
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            });
            Switch swKpa = addSwitchRow(ctx, root, "Единицы в кПа (вместо bar)",
                    CardPreferences.isTireUnitKpa(ctx), textPrimary);
            swKpa.setOnCheckedChangeListener((b, on) -> {
                CardPreferences.setTireUnitKpa(ctx, on);
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            });
        } else if (CardPreferences.CARD_TECH.equals(cardId)) {
            List<String> current = CardPreferences.getTechCardMetrics(ctx);
            TextView metricsBtn = addClickableOptionRow(ctx, root, "Выбранные параметры",
                    current.size() + " шт. (нажмите для выбора)",
                    textPrimary, textSecondary);
            metricsBtn.setOnClickListener(v -> {
                List<String> cur = CardPreferences.getTechCardMetrics(ctx);
                showMetricMultiPickerDialog(ctx,
                        "Параметры карточки телеметрии (до 6)",
                        cur, 6, CardPreferences.DEFAULT_TECH_CARD_METRICS,
                        selected -> {
                            CardPreferences.setTechCardMetrics(ctx, selected);
                            metricsBtn.setText(selected.size() + " шт. (нажмите для выбора)");
                            notifyCardsAndWidgetsChanged(ctx);
                            if (onChanged != null) onChanged.run();
                        });
            });
        } else if (CardPreferences.CARD_APPS.equals(cardId)) {
            Switch swLabels = addSwitchRow(ctx, root, "Показывать подписи приложений",
                    CardPreferences.isAppsShowLabels(ctx), textPrimary);
            swLabels.setOnCheckedChangeListener((b, on) -> {
                CardPreferences.setAppsShowLabels(ctx, on);
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            });
        }

        new AlertDialog.Builder(ctx)
                .setTitle("Карточка: " + CardPreferences.getCardTitle(cardId))
                .setView(scroll)
                .setPositiveButton("Готово", null)
                .show();
    }

    public static void showMetricSinglePickerDialog(Context ctx, String title, String currentId,
                                                    OnMetricSingleListener listener) {
        List<BydMetricRegistry.MetricDef> all = BydMetricRegistry.getAllMetrics();
        String[] labels = new String[all.size() + 1];
        String[] ids = new String[all.size() + 1];
        labels[0] = "Не показывать";
        ids[0] = "";
        int checked = 0;
        for (int i = 0; i < all.size(); i++) {
            BydMetricRegistry.MetricDef m = all.get(i);
            labels[i + 1] = m.title;
            ids[i + 1] = m.id;
            if (m.id.equals(currentId)) {
                checked = i + 1;
            }
        }
        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    if (listener != null) {
                        listener.onSelected(ids[which]);
                    }
                    dialog.dismiss();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    public static void showMetricMultiPickerDialog(Context ctx, String title,
                                                   List<String> currentIds,
                                                   int maxCount,
                                                   List<String> defaultIds,
                                                   OnMetricsSelectedListener listener) {
        if (ctx == null) return;
        float d = ctx.getResources().getDisplayMetrics().density;
        int pad = Math.round(14 * d);

        final Set<String> selected = new LinkedHashSet<>();
        if (currentIds != null) {
            for (String id : currentIds) {
                if (BydMetricRegistry.find(id) != null) {
                    selected.add(id);
                }
            }
        }

        LinearLayout outer = new LinearLayout(ctx);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(pad, Math.round(8 * d), pad, Math.round(4 * d));

        int textPrimary = ContextCompat.getColor(ctx, R.color.dark_tech_text);
        int textSecondary = ContextCompat.getColor(ctx, R.color.dark_tech_text_secondary);
        int accent = ContextCompat.getColor(ctx, R.color.dark_tech_accent);

        TextView counterView = new TextView(ctx);
        counterView.setTextColor(accent);
        counterView.setTextSize(13f);
        counterView.setPadding(0, 0, 0, Math.round(6 * d));
        outer.addView(counterView);

        // Быстрые пресеты
        LinearLayout presetsRow = new LinearLayout(ctx);
        presetsRow.setOrientation(LinearLayout.HORIZONTAL);
        presetsRow.setPadding(0, 0, 0, Math.round(8 * d));
        outer.addView(presetsRow);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(340 * d));
        scroll.setLayoutParams(scrollLp);

        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        outer.addView(scroll);

        final List<CheckBox> allBoxes = new ArrayList<>();
        Runnable updateCounter = () -> {
            counterView.setText(maxCount > 0
                    ? ("Выбрано: " + selected.size() + " из " + maxCount)
                    : ("Выбрано параметров: " + selected.size()));
            for (CheckBox cb : allBoxes) {
                String id = (String) cb.getTag();
                cb.setChecked(selected.contains(id));
            }
        };

        addPresetButton(ctx, presetsRow, "По умолчанию", () -> {
            selected.clear();
            if (defaultIds != null) {
                for (String id : defaultIds) {
                    if (maxCount <= 0 || selected.size() < maxCount) {
                        selected.add(id);
                    }
                }
            }
            updateCounter.run();
        });
        addPresetButton(ctx, presetsRow, "ВВБ и ячейки", () -> {
            selected.clear();
            List<String> bat = Arrays.asList("soc", "soh", "battery_remain_kwh", "hv_voltage",
                    "hv_current", "battery_power_kw", "cell_max_min", "cell_delta_mv",
                    "bat_temp_min_max", "insulation_kohm", "voltage_12v");
            for (String id : bat) {
                if (maxCount <= 0 || selected.size() < maxCount) {
                    selected.add(id);
                }
            }
            updateCounter.run();
        });
        if (maxCount <= 0) {
            addPresetButton(ctx, presetsRow, "Выбрать все", () -> {
                selected.clear();
                for (BydMetricRegistry.MetricDef m : BydMetricRegistry.getAllMetrics()) {
                    selected.add(m.id);
                }
                updateCounter.run();
            });
        }
        addPresetButton(ctx, presetsRow, "Очистить", () -> {
            selected.clear();
            updateCounter.run();
        });

        for (BydMetricRegistry.Category cat : BydMetricRegistry.getCategories()) {
            TextView header = new TextView(ctx);
            header.setText(cat.title);
            header.setTextColor(accent);
            header.setTextSize(14f);
            header.setTypeface(Typeface.DEFAULT_BOLD);
            header.setPadding(0, Math.round(10 * d), 0, Math.round(4 * d));
            list.addView(header);

            for (BydMetricRegistry.MetricDef m : BydMetricRegistry.getMetricsForCategory(cat.id)) {
                CheckBox cb = new CheckBox(ctx);
                cb.setText(m.title);
                cb.setTextColor(textPrimary);
                cb.setTextSize(14f);
                cb.setTag(m.id);
                cb.setChecked(selected.contains(m.id));
                cb.setPadding(Math.round(4 * d), Math.round(4 * d), 0, Math.round(4 * d));
                cb.setOnClickListener(v -> {
                    if (cb.isChecked()) {
                        if (maxCount > 0 && selected.size() >= maxCount) {
                            cb.setChecked(false);
                            Toast.makeText(ctx, "Можно выбрать не более " + maxCount + " параметров",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        selected.add(m.id);
                    } else {
                        selected.remove(m.id);
                    }
                    counterView.setText(maxCount > 0
                            ? ("Выбрано: " + selected.size() + " из " + maxCount)
                            : ("Выбрано параметров: " + selected.size()));
                });
                allBoxes.add(cb);
                list.addView(cb);
            }
        }

        updateCounter.run();

        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setView(outer)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сохранить", (d1, which) -> {
                    if (listener != null) {
                        listener.onSelected(new ArrayList<>(selected));
                    }
                })
                .show();
    }

    private static void addPresetButton(Context ctx, LinearLayout row, String text, Runnable action) {
        float d = ctx.getResources().getDisplayMetrics().density;
        Button b = new Button(ctx);
        b.setText(text);
        b.setTextSize(11f);
        b.setAllCaps(false);
        b.setPadding(Math.round(8 * d), 0, Math.round(8 * d), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(32 * d));
        lp.setMarginEnd(Math.round(6 * d));
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> action.run());
        row.addView(b);
    }

    private static Switch addSwitchRow(Context ctx, LinearLayout parent, String label, boolean checked, int color) {
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Math.round(6 * d), 0, Math.round(6 * d));

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(color);
        tv.setTextSize(15f);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tv);

        Switch sw = new Switch(ctx);
        sw.setChecked(checked);
        row.addView(sw);
        parent.addView(row);
        return sw;
    }

    private static TextView addClickableOptionRow(Context ctx, LinearLayout parent,
                                                  String title, String valueText,
                                                  int titleColor, int valueColor) {
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Math.round(8 * d), 0, Math.round(8 * d));
        TypedValue outValue = new TypedValue();
        ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
        row.setBackgroundResource(outValue.resourceId);

        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextColor(titleColor);
        t.setTextSize(15f);
        row.addView(t);

        TextView v = new TextView(ctx);
        v.setText(valueText);
        v.setTextColor(valueColor);
        v.setTextSize(13f);
        row.addView(v);

        row.setOnClickListener(view -> v.performClick());
        parent.addView(row);
        return v;
    }

    private static String metricLabelOrNone(String metricId) {
        if (metricId == null || metricId.isEmpty()) {
            return "Не показывать";
        }
        BydMetricRegistry.MetricDef def = BydMetricRegistry.find(metricId);
        return def != null ? def.title : "Не показывать";
    }
}
