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
import cn.youth996.ui.telemetry.TripEnergyTracker;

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
        cn.youth996.ui.service.GlobalBarService.refreshStatusBarConfig();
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
                widthValueView.setText(w + " dp");
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                int w = minW + seekBar.getProgress();
                CardPreferences.setCustomCardWidthDp(ctx, cardId, w);
                widthValueView.setText(w + " dp");
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            }
        });

        btnAutoWidth.setOnClickListener(v -> {
            CardPreferences.setCustomCardWidthDp(ctx, cardId, 0);
            int eff = CardPreferences.getEffectiveCardWidthDp(ctx, cardId);
            seekWidth.setProgress(Math.max(0, Math.min(maxW - minW, eff - minW)));
            widthValueView.setText(eff + " dp (Авто)");
            notifyCardsAndWidgetsChanged(ctx);
            if (onChanged != null) onChanged.run();
        });

        // 2б. Размер шрифта (для карточек телеметрии)
        if (CardPreferences.supportsFontScale(cardId)) {
            LinearLayout fontHeader = new LinearLayout(ctx);
            fontHeader.setOrientation(LinearLayout.HORIZONTAL);
            fontHeader.setGravity(Gravity.CENTER_VERTICAL);
            fontHeader.setPadding(0, Math.round(12 * d), 0, Math.round(4 * d));

            TextView fontTitle = new TextView(ctx);
            fontTitle.setText("Размер шрифта");
            fontTitle.setTextColor(textPrimary);
            fontTitle.setTextSize(15f);
            fontTitle.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            fontHeader.addView(fontTitle);

            TextView fontValueView = new TextView(ctx);
            fontValueView.setTextColor(accent);
            fontValueView.setTextSize(14f);
            fontHeader.addView(fontValueView);

            Button btnAutoFont = new Button(ctx);
            btnAutoFont.setText("Авто");
            btnAutoFont.setTextSize(12f);
            LinearLayout.LayoutParams fontAutoLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(34 * d));
            fontAutoLp.setMarginStart(Math.round(8 * d));
            btnAutoFont.setLayoutParams(fontAutoLp);
            fontHeader.addView(btnAutoFont);

            root.addView(fontHeader);

            final int minF = CardPreferences.MIN_FONT_SCALE_PCT;
            final int maxF = CardPreferences.MAX_FONT_SCALE_PCT;
            final int defF = CardPreferences.DEFAULT_FONT_SCALE_PCT;
            SeekBar seekFont = new SeekBar(ctx);
            seekFont.setMax(maxF - minF);
            int curFont = CardPreferences.getCardFontScalePct(ctx, cardId);
            seekFont.setProgress(Math.max(0, Math.min(maxF - minF, curFont - minF)));
            fontValueView.setText(curFont == defF ? (curFont + "% (Авто)") : (curFont + "%"));
            root.addView(seekFont);

            seekFont.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    int pct = minF + progress;
                    fontValueView.setText(pct == defF ? (pct + "% (Авто)") : (pct + "%"));
                    if (fromUser) {
                        CardPreferences.setCardFontScalePct(ctx, cardId, pct);
                        notifyCardsAndWidgetsChanged(ctx);
                    }
                }

                @Override public void onStartTrackingTouch(SeekBar seekBar) {}

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    int pct = minF + seekBar.getProgress();
                    CardPreferences.setCardFontScalePct(ctx, cardId, pct);
                    fontValueView.setText(pct == defF ? (pct + "% (Авто)") : (pct + "%"));
                    notifyCardsAndWidgetsChanged(ctx);
                    if (onChanged != null) onChanged.run();
                }
            });

            btnAutoFont.setOnClickListener(v -> {
                CardPreferences.setCardFontScalePct(ctx, cardId, defF);
                seekFont.setProgress(defF - minF);
                fontValueView.setText(defF + "% (Авто)");
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            });
        }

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
            TextView info = new TextView(ctx);
            info.setText("Строка 1: расход кВт·ч за поездку, от старта дня /100 км, в движении (> 5 км/ч, > 100 м) и на стоянке.\nСтрока 2: пробег, кВт·ч, средний /100 км и стоянка (% от дневного) за день.");
            info.setTextColor(textSecondary);
            info.setTextSize(13f);
            info.setPadding(0, 0, 0, Math.round(8 * d));
            root.addView(info);

            TextView btnResetTrip = addClickableOptionRow(ctx, root, "Сбросить текущую поездку",
                    "Обнулить счётчики текущей поездки от текущего остатка батареи",
                    textPrimary, textSecondary);
            btnResetTrip.setOnClickListener(v -> {
                TripEnergyTracker.get().resetCurrentTrip(ctx);
                Toast.makeText(ctx, "Текущая поездка сброшена", Toast.LENGTH_SHORT).show();
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            });

            TextView btnResetDay = addClickableOptionRow(ctx, root, "Сбросить статистику за день",
                    "Обнулить дневной пробег, расход и траты на стоянке",
                    textPrimary, textSecondary);
            btnResetDay.setOnClickListener(v -> {
                TripEnergyTracker.get().resetDailyStats(ctx);
                Toast.makeText(ctx, "Дневная статистика сброшена", Toast.LENGTH_SHORT).show();
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            });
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

    public static void showStatusBarConfigDialog(Context ctx, Runnable onChanged) {
        if (ctx == null) return;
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

        // 1. Цифровая телеметрия в верхней панели
        TextView telemetryHeader = new TextView(ctx);
        telemetryHeader.setText("Телеметрия авто в верхней панели (из техпанели / пушей)");
        telemetryHeader.setTextColor(accent);
        telemetryHeader.setTextSize(14f);
        telemetryHeader.setTypeface(Typeface.DEFAULT_BOLD);
        telemetryHeader.setPadding(0, 0, 0, Math.round(4 * d));
        root.addView(telemetryHeader);

        final TextView metricsBtn = addClickableOptionRow(ctx, root,
                "Выводимые параметры (до " + StatusBarPreferences.MAX_BAR_METRICS + ")",
                formatBarMetricsSummary(ctx), textPrimary, textSecondary);
        metricsBtn.setOnClickListener(v -> showMetricMultiPickerDialog(ctx,
                "Телеметрия в верхней панели (до " + StatusBarPreferences.MAX_BAR_METRICS + ")",
                StatusBarPreferences.getSelectedMetrics(ctx),
                StatusBarPreferences.MAX_BAR_METRICS,
                StatusBarPreferences.PRESET_POWER_TEMPS,
                selected -> {
                    StatusBarPreferences.setSelectedMetrics(ctx, selected);
                    metricsBtn.setText(formatBarMetricsSummary(ctx));
                    notifyCardsAndWidgetsChanged(ctx);
                    if (onChanged != null) onChanged.run();
                }));

        final Switch swLabels = addSwitchRow(ctx, root, "Показывать подписи параметров",
                StatusBarPreferences.isShowMetricLabels(ctx), textPrimary);
        swLabels.setOnCheckedChangeListener((b, on) -> {
            StatusBarPreferences.setShowMetricLabels(ctx, on);
            notifyCardsAndWidgetsChanged(ctx);
            if (onChanged != null) onChanged.run();
        });

        final Switch swChips = addSwitchRow(ctx, root, "Фоновые плашки у значений",
                StatusBarPreferences.isCompactChips(ctx), textPrimary);
        swChips.setOnCheckedChangeListener((b, on) -> {
            StatusBarPreferences.setCompactChips(ctx, on);
            notifyCardsAndWidgetsChanged(ctx);
            if (onChanged != null) onChanged.run();
        });

        LinearLayout sizeRow = new LinearLayout(ctx);
        sizeRow.setOrientation(LinearLayout.HORIZONTAL);
        sizeRow.setGravity(Gravity.CENTER_VERTICAL);
        sizeRow.setPadding(0, Math.round(6 * d), 0, Math.round(2 * d));
        TextView sizeTitle = new TextView(ctx);
        sizeTitle.setText("Размер текста телеметрии");
        sizeTitle.setTextColor(textPrimary);
        sizeTitle.setTextSize(15f);
        sizeTitle.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sizeRow.addView(sizeTitle);
        final TextView sizeVal = new TextView(ctx);
        sizeVal.setTextColor(accent);
        sizeVal.setTextSize(14f);
        int curSp = StatusBarPreferences.getMetricTextSp(ctx);
        sizeVal.setText(curSp + " sp");
        sizeRow.addView(sizeVal);
        root.addView(sizeRow);

        final SeekBar seekText = new SeekBar(ctx);
        seekText.setMax(StatusBarPreferences.MAX_TEXT_SP - StatusBarPreferences.MIN_TEXT_SP);
        seekText.setProgress(curSp - StatusBarPreferences.MIN_TEXT_SP);
        root.addView(seekText);
        seekText.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                sizeVal.setText((StatusBarPreferences.MIN_TEXT_SP + progress) + " sp");
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {
                StatusBarPreferences.setMetricTextSp(ctx, StatusBarPreferences.MIN_TEXT_SP + sb.getProgress());
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            }
        });

        LinearLayout alphaRow = new LinearLayout(ctx);
        alphaRow.setOrientation(LinearLayout.HORIZONTAL);
        alphaRow.setGravity(Gravity.CENTER_VERTICAL);
        alphaRow.setPadding(0, Math.round(10 * d), 0, Math.round(2 * d));
        TextView alphaTitle = new TextView(ctx);
        alphaTitle.setText("Непрозрачность верхней панели");
        alphaTitle.setTextColor(textPrimary);
        alphaTitle.setTextSize(15f);
        alphaTitle.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        alphaRow.addView(alphaTitle);
        final TextView alphaVal = new TextView(ctx);
        alphaVal.setTextColor(accent);
        alphaVal.setTextSize(14f);
        int curAlpha = StatusBarPreferences.getStatusBarAlphaPct(ctx);
        alphaVal.setText(curAlpha + "%");
        alphaRow.addView(alphaVal);
        root.addView(alphaRow);

        final SeekBar seekAlpha = new SeekBar(ctx);
        seekAlpha.setMax(100);
        seekAlpha.setProgress(curAlpha);
        root.addView(seekAlpha);
        seekAlpha.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                alphaVal.setText(progress + "%");
                if (fromUser) {
                    StatusBarPreferences.setStatusBarAlphaPct(ctx, progress);
                    notifyCardsAndWidgetsChanged(ctx);
                    if (onChanged != null) onChanged.run();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {
                StatusBarPreferences.setStatusBarAlphaPct(ctx, sb.getProgress());
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            }
        });

        // 2. Штатные значки верхней панели (можно убрать ненужные)
        TextView builtInHeader = new TextView(ctx);
        builtInHeader.setText("Штатные элементы верхней панели");
        builtInHeader.setTextColor(accent);
        builtInHeader.setTextSize(14f);
        builtInHeader.setTypeface(Typeface.DEFAULT_BOLD);
        builtInHeader.setPadding(0, Math.round(14 * d), 0, Math.round(4 * d));
        root.addView(builtInHeader);

        final Switch swVoice = addBarToggle(ctx, root, "Голосовой помощник",
                StatusBarPreferences.isShowVoice(ctx), textPrimary,
                on -> StatusBarPreferences.setShowVoice(ctx, on), onChanged);
        final Switch swGear = addBarToggle(ctx, root, "Передачи (P R N D)",
                StatusBarPreferences.isShowGear(ctx), textPrimary,
                on -> StatusBarPreferences.setShowGear(ctx, on), onChanged);
        final Switch swBattery = addBarToggle(ctx, root, "Заряд батареи и запас хода",
                StatusBarPreferences.isShowBattery(ctx), textPrimary,
                on -> StatusBarPreferences.setShowBattery(ctx, on), onChanged);
        final Switch swIsland = addBarToggle(ctx, root, "Динамический остров (текст трека)",
                StatusBarPreferences.isShowIsland(ctx), textPrimary,
                on -> StatusBarPreferences.setShowIsland(ctx, on), onChanged);
        final Switch swWifi = addBarToggle(ctx, root, "Значок Wi-Fi",
                StatusBarPreferences.isShowWifi(ctx), textPrimary,
                on -> StatusBarPreferences.setShowWifi(ctx, on), onChanged);
        final Switch swBt = addBarToggle(ctx, root, "Значок Bluetooth",
                StatusBarPreferences.isShowBluetooth(ctx), textPrimary,
                on -> StatusBarPreferences.setShowBluetooth(ctx, on), onChanged);
        final Switch sw4g = addBarToggle(ctx, root, "Мобильная сеть (4G)",
                StatusBarPreferences.isShow4g(ctx), textPrimary,
                on -> StatusBarPreferences.setShow4g(ctx, on), onChanged);
        final Switch swDvr = addBarToggle(ctx, root, "Видеорегистратор",
                StatusBarPreferences.isShowDvr(ctx), textPrimary,
                on -> StatusBarPreferences.setShowDvr(ctx, on), onChanged);
        final Switch swTime = addBarToggle(ctx, root, "Часы",
                StatusBarPreferences.isShowTime(ctx), textPrimary,
                on -> StatusBarPreferences.setShowTime(ctx, on), onChanged);

        AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setTitle("Настройка верхней панели")
                .setView(scroll)
                .setNeutralButton("Сбросить", null)
                .setPositiveButton("Готово", null)
                .create();
        dialog.setOnShowListener(d1 -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            StatusBarPreferences.resetDefaults(ctx);
            swVoice.setChecked(true);
            swGear.setChecked(true);
            swBattery.setChecked(true);
            swIsland.setChecked(true);
            swWifi.setChecked(true);
            swBt.setChecked(true);
            sw4g.setChecked(true);
            swDvr.setChecked(true);
            swTime.setChecked(true);
            swLabels.setChecked(true);
            swChips.setChecked(true);
            seekText.setProgress(StatusBarPreferences.DEFAULT_TEXT_SP - StatusBarPreferences.MIN_TEXT_SP);
            sizeVal.setText(StatusBarPreferences.DEFAULT_TEXT_SP + " sp");
            seekAlpha.setProgress(StatusBarPreferences.DEFAULT_BAR_ALPHA_PCT);
            alphaVal.setText(StatusBarPreferences.DEFAULT_BAR_ALPHA_PCT + "%");
            metricsBtn.setText(formatBarMetricsSummary(ctx));
            notifyCardsAndWidgetsChanged(ctx);
            if (onChanged != null) onChanged.run();
        }));
        dialog.show();
    }

    private interface BoolSetter {
        void set(boolean value);
    }

    private static Switch addBarToggle(Context ctx, LinearLayout root, String label,
                                       boolean initial, int textColor,
                                       BoolSetter setter, Runnable onChanged) {
        Switch sw = addSwitchRow(ctx, root, label, initial, textColor);
        sw.setOnCheckedChangeListener((b, isChecked) -> {
            setter.set(isChecked);
            notifyCardsAndWidgetsChanged(ctx);
            if (onChanged != null) onChanged.run();
        });
        return sw;
    }

    private static String formatBarMetricsSummary(Context ctx) {
        List<String> ids = StatusBarPreferences.getSelectedMetrics(ctx);
        if (ids.isEmpty()) {
            return "Не выбрано — нажмите, чтобы добавить вольтажи, температуры и др.";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            BydMetricRegistry.MetricDef def = BydMetricRegistry.find(ids.get(i));
            if (def != null) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(def.barLabel);
            }
        }
        return sb.length() > 0 ? sb.toString() : (ids.size() + " шт.");
    }

    public static void showTaskbarConfigDialog(Context ctx, Runnable onChanged) {
        if (ctx == null) return;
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
        int dividerColor = ContextCompat.getColor(ctx, R.color.settings_divider);

        // Контейнеры для живого обновления
        LinearLayout presetsRow = new LinearLayout(ctx);
        presetsRow.setOrientation(LinearLayout.HORIZONTAL);
        presetsRow.setPadding(0, 0, 0, Math.round(10 * d));
        root.addView(presetsRow);

        // Размер иконок
        LinearLayout sizeRow = new LinearLayout(ctx);
        sizeRow.setOrientation(LinearLayout.HORIZONTAL);
        sizeRow.setGravity(Gravity.CENTER_VERTICAL);
        sizeRow.setPadding(0, Math.round(4 * d), 0, Math.round(2 * d));
        TextView sizeTitle = new TextView(ctx);
        sizeTitle.setText("Единый размер иконок");
        sizeTitle.setTextColor(textPrimary);
        sizeTitle.setTextSize(15f);
        sizeTitle.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sizeRow.addView(sizeTitle);
        final TextView sizeVal = new TextView(ctx);
        sizeVal.setTextColor(accent);
        sizeVal.setTextSize(14f);
        sizeRow.addView(sizeVal);
        root.addView(sizeRow);

        final SeekBar seekIconSize = new SeekBar(ctx);
        seekIconSize.setMax(TaskbarPreferences.MAX_ICON_SIZE_DP - TaskbarPreferences.MIN_ICON_SIZE_DP);
        int curIconDp = TaskbarPreferences.getIconSizeDp(ctx);
        seekIconSize.setProgress(curIconDp - TaskbarPreferences.MIN_ICON_SIZE_DP);
        sizeVal.setText(curIconDp + " dp");
        root.addView(seekIconSize);
        seekIconSize.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                int dpVal = TaskbarPreferences.MIN_ICON_SIZE_DP + progress;
                sizeVal.setText(dpVal + " dp");
                if (fromUser) {
                    TaskbarPreferences.setIconSizeDp(ctx, dpVal);
                    notifyCardsAndWidgetsChanged(ctx);
                    if (onChanged != null) onChanged.run();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {
                int dpVal = TaskbarPreferences.MIN_ICON_SIZE_DP + sb.getProgress();
                TaskbarPreferences.setIconSizeDp(ctx, dpVal);
                notifyCardsAndWidgetsChanged(ctx);
                if (onChanged != null) onChanged.run();
            }
        });

        final Switch swDividers = addSwitchRow(ctx, root, "Разделители между группами",
                TaskbarPreferences.isShowDividers(ctx), textPrimary);
        swDividers.setOnCheckedChangeListener((b, isChecked) -> {
            TaskbarPreferences.setShowDividers(ctx, isChecked);
            notifyCardsAndWidgetsChanged(ctx);
            if (onChanged != null) onChanged.run();
        });

        final Switch swSpread = addSwitchRow(ctx, root, "Распределить группы по ширине",
                TaskbarPreferences.isSpreadGroups(ctx), textPrimary);
        swSpread.setOnCheckedChangeListener((b, isChecked) -> {
            TaskbarPreferences.setSpreadGroups(ctx, isChecked);
            notifyCardsAndWidgetsChanged(ctx);
            if (onChanged != null) onChanged.run();
        });

        TextView groupsHeader = new TextView(ctx);
        groupsHeader.setText("Порядок групп на панели");
        groupsHeader.setTextColor(accent);
        groupsHeader.setTextSize(14f);
        groupsHeader.setTypeface(Typeface.DEFAULT_BOLD);
        groupsHeader.setPadding(0, Math.round(14 * d), 0, Math.round(4 * d));
        root.addView(groupsHeader);

        final LinearLayout groupsContainer = new LinearLayout(ctx);
        groupsContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(groupsContainer);

        TextView itemsHeader = new TextView(ctx);
        itemsHeader.setText("Кнопки, их группы и порядок");
        itemsHeader.setTextColor(accent);
        itemsHeader.setTextSize(14f);
        itemsHeader.setTypeface(Typeface.DEFAULT_BOLD);
        itemsHeader.setPadding(0, Math.round(14 * d), 0, Math.round(4 * d));
        root.addView(itemsHeader);

        final LinearLayout itemsContainer = new LinearLayout(ctx);
        itemsContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(itemsContainer);

        final Runnable[] refreshGroupsHolder = new Runnable[1];
        final Runnable[] refreshItemsHolder = new Runnable[1];

        refreshGroupsHolder[0] = () -> {
            groupsContainer.removeAllViews();
            List<String> order = TaskbarPreferences.getGroupOrder(ctx);
            for (int i = 0; i < order.size(); i++) {
                final int idx = i;
                String gid = order.get(i);
                TaskbarPreferences.GroupDef gd = TaskbarPreferences.findGroup(gid);
                String title = gd != null ? gd.title : gid;

                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, Math.round(4 * d), 0, Math.round(4 * d));

                TextView tv = new TextView(ctx);
                tv.setText((i + 1) + ". " + title);
                tv.setTextColor(textPrimary);
                tv.setTextSize(14f);
                tv.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(tv);

                Button upBtn = createMiniMoveButton(ctx, "↑", i > 0);
                upBtn.setOnClickListener(v -> {
                    if (idx <= 0) return;
                    List<String> next = TaskbarPreferences.getGroupOrder(ctx);
                    String cur = next.remove(idx);
                    next.add(idx - 1, cur);
                    TaskbarPreferences.setGroupOrder(ctx, next);
                    refreshGroupsHolder[0].run();
                    notifyCardsAndWidgetsChanged(ctx);
                    if (onChanged != null) onChanged.run();
                });
                row.addView(upBtn);

                Button downBtn = createMiniMoveButton(ctx, "↓", i < order.size() - 1);
                downBtn.setOnClickListener(v -> {
                    if (idx >= order.size() - 1) return;
                    List<String> next = TaskbarPreferences.getGroupOrder(ctx);
                    String cur = next.remove(idx);
                    next.add(idx + 1, cur);
                    TaskbarPreferences.setGroupOrder(ctx, next);
                    refreshGroupsHolder[0].run();
                    notifyCardsAndWidgetsChanged(ctx);
                    if (onChanged != null) onChanged.run();
                });
                row.addView(downBtn);

                groupsContainer.addView(row);
            }
        };

        refreshItemsHolder[0] = () -> {
            itemsContainer.removeAllViews();
            List<TaskbarPreferences.ItemConfig> items = TaskbarPreferences.getItems(ctx);
            List<TaskbarPreferences.GroupDef> allGroups = TaskbarPreferences.getAllGroups();
            String[] groupTitles = new String[allGroups.size()];
            for (int g = 0; g < allGroups.size(); g++) {
                groupTitles[g] = allGroups.get(g).title;
            }

            for (int i = 0; i < items.size(); i++) {
                final int idx = i;
                final TaskbarPreferences.ItemConfig cfg = items.get(i);
                TaskbarPreferences.ItemDef def = TaskbarPreferences.findItemDef(cfg.id);
                if (def == null) continue;
                TaskbarPreferences.GroupDef grp = TaskbarPreferences.findGroup(cfg.groupId);
                String grpTitle = grp != null ? grp.title : cfg.groupId;

                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, Math.round(6 * d), 0, Math.round(6 * d));

                LinearLayout textCol = new LinearLayout(ctx);
                textCol.setOrientation(LinearLayout.VERTICAL);
                textCol.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView titleView = new TextView(ctx);
                titleView.setText(def.title);
                titleView.setTextColor(textPrimary);
                titleView.setTextSize(14f);
                textCol.addView(titleView);

                TextView subView = new TextView(ctx);
                subView.setText(def.subtitle);
                subView.setTextColor(textSecondary);
                subView.setTextSize(11f);
                textCol.addView(subView);

                Button grpBtn = new Button(ctx);
                grpBtn.setText("Группа: " + grpTitle);
                grpBtn.setTextSize(11f);
                grpBtn.setAllCaps(false);
                grpBtn.setPadding(Math.round(8 * d), 0, Math.round(8 * d), 0);
                LinearLayout.LayoutParams grpLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(28 * d));
                grpLp.topMargin = Math.round(4 * d);
                grpBtn.setLayoutParams(grpLp);
                grpBtn.setOnClickListener(v -> {
                    int checkedIdx = 0;
                    for (int g = 0; g < allGroups.size(); g++) {
                        if (allGroups.get(g).id.equals(cfg.groupId)) {
                            checkedIdx = g;
                            break;
                        }
                    }
                    new AlertDialog.Builder(ctx)
                            .setTitle("Группа для «" + def.title + "»")
                            .setSingleChoiceItems(groupTitles, checkedIdx, (d2, which) -> {
                                List<TaskbarPreferences.ItemConfig> updated = TaskbarPreferences.getItems(ctx);
                                for (TaskbarPreferences.ItemConfig item : updated) {
                                    if (item.id.equals(cfg.id)) {
                                        item.groupId = allGroups.get(which).id;
                                        break;
                                    }
                                }
                                TaskbarPreferences.setItems(ctx, updated);
                                d2.dismiss();
                                refreshItemsHolder[0].run();
                                notifyCardsAndWidgetsChanged(ctx);
                                if (onChanged != null) onChanged.run();
                            })
                            .setNegativeButton("Отмена", null)
                            .show();
                });
                textCol.addView(grpBtn);
                row.addView(textCol);

                Button upBtn = createMiniMoveButton(ctx, "↑", i > 0);
                upBtn.setOnClickListener(v -> {
                    if (idx <= 0) return;
                    List<TaskbarPreferences.ItemConfig> updated = TaskbarPreferences.getItems(ctx);
                    TaskbarPreferences.ItemConfig moved = updated.remove(idx);
                    updated.add(idx - 1, moved);
                    TaskbarPreferences.setItems(ctx, updated);
                    refreshItemsHolder[0].run();
                    notifyCardsAndWidgetsChanged(ctx);
                    if (onChanged != null) onChanged.run();
                });
                row.addView(upBtn);

                Button downBtn = createMiniMoveButton(ctx, "↓", i < items.size() - 1);
                downBtn.setOnClickListener(v -> {
                    if (idx >= items.size() - 1) return;
                    List<TaskbarPreferences.ItemConfig> updated = TaskbarPreferences.getItems(ctx);
                    TaskbarPreferences.ItemConfig moved = updated.remove(idx);
                    updated.add(idx + 1, moved);
                    TaskbarPreferences.setItems(ctx, updated);
                    refreshItemsHolder[0].run();
                    notifyCardsAndWidgetsChanged(ctx);
                    if (onChanged != null) onChanged.run();
                });
                row.addView(downBtn);

                Switch sw = new Switch(ctx);
                sw.setChecked(cfg.enabled);
                sw.setOnCheckedChangeListener((b, isChecked) -> {
                    List<TaskbarPreferences.ItemConfig> updated = TaskbarPreferences.getItems(ctx);
                    for (TaskbarPreferences.ItemConfig item : updated) {
                        if (item.id.equals(cfg.id)) {
                            item.enabled = isChecked;
                            break;
                        }
                    }
                    TaskbarPreferences.setItems(ctx, updated);
                    notifyCardsAndWidgetsChanged(ctx);
                    if (onChanged != null) onChanged.run();
                });
                row.addView(sw);

                itemsContainer.addView(row);

                View div = new View(ctx);
                div.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 1));
                div.setBackgroundColor(dividerColor);
                itemsContainer.addView(div);
            }
        };

        Runnable syncAllWidgets = () -> {
            int dpVal = TaskbarPreferences.getIconSizeDp(ctx);
            seekIconSize.setProgress(dpVal - TaskbarPreferences.MIN_ICON_SIZE_DP);
            sizeVal.setText(dpVal + " dp");
            swDividers.setChecked(TaskbarPreferences.isShowDividers(ctx));
            swSpread.setChecked(TaskbarPreferences.isSpreadGroups(ctx));
            refreshGroupsHolder[0].run();
            refreshItemsHolder[0].run();
            notifyCardsAndWidgetsChanged(ctx);
            if (onChanged != null) onChanged.run();
        };

        addPresetButton(ctx, presetsRow, "Стандарт + ДХО", () -> {
            TaskbarPreferences.applyPreset(ctx, false);
            syncAllWidgets.run();
        });
        addPresetButton(ctx, presetsRow, "Расширенный авто", () -> {
            TaskbarPreferences.applyPreset(ctx, true);
            syncAllWidgets.run();
        });

        refreshGroupsHolder[0].run();
        refreshItemsHolder[0].run();

        AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setTitle("Нижняя панель: кнопки и группы")
                .setView(scroll)
                .setNeutralButton("Сбросить", null)
                .setPositiveButton("Готово", null)
                .create();
        dialog.setOnShowListener(d1 -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            TaskbarPreferences.resetDefaults(ctx);
            syncAllWidgets.run();
        }));
        dialog.show();
    }

    private static Button createMiniMoveButton(Context ctx, String text, boolean enabled) {
        float d = ctx.getResources().getDisplayMetrics().density;
        Button b = new Button(ctx);
        b.setText(text);
        b.setTextSize(13f);
        b.setEnabled(enabled);
        b.setAlpha(enabled ? 1f : 0.35f);
        b.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Math.round(34 * d), Math.round(32 * d));
        lp.setMarginEnd(Math.round(4 * d));
        b.setLayoutParams(lp);
        return b;
    }
}
