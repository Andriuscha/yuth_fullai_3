package cn.youth996.ui.scenarios;

import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import cn.youth996.ui.R;
import cn.youth996.ui.scenarios.ScenarioModels.ActionCategory;
import cn.youth996.ui.scenarios.ScenarioModels.ActionType;
import cn.youth996.ui.scenarios.ScenarioModels.CombineMode;
import cn.youth996.ui.scenarios.ScenarioModels.ConditionType;
import cn.youth996.ui.scenarios.ScenarioModels.ScenarioAction;
import cn.youth996.ui.scenarios.ScenarioModels.ScenarioCondition;
import cn.youth996.ui.scenarios.ScenarioModels.ScenarioRule;
import cn.youth996.ui.scenarios.ScenarioModels.ValueInputKind;

/**
 * Диалоги создания, редактирования, тестирования и выбора шаблонов сценариев «Если → То».
 */
public final class ScenarioDialogs {

    private ScenarioDialogs() {
    }

    public static void showScenariosDialog(Context ctx, @Nullable Runnable onChanged) {
        if (ctx == null) return;
        float d = ctx.getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * d);

        int textPrimary = ContextCompat.getColor(ctx, R.color.dark_tech_text);
        int textSecondary = ContextCompat.getColor(ctx, R.color.dark_tech_text_secondary);
        int accent = ContextCompat.getColor(ctx, R.color.dark_tech_accent);
        int fieldBg = ContextCompat.getColor(ctx, R.color.settings_field_bg);
        int fieldStroke = ContextCompat.getColor(ctx, R.color.settings_field_stroke);
        int errorColor = ContextCompat.getColor(ctx, R.color.card_error);

        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, Math.round(10 * d), pad, pad);

        // Верхняя панель: уведомления + кнопки создания и шаблонов
        LinearLayout topSwitchRow = new LinearLayout(ctx);
        topSwitchRow.setOrientation(LinearLayout.HORIZONTAL);
        topSwitchRow.setGravity(Gravity.CENTER_VERTICAL);
        topSwitchRow.setPadding(0, 0, 0, Math.round(8 * d));

        TextView swTitle = new TextView(ctx);
        swTitle.setText("Показывать уведомление при срабатывании");
        swTitle.setTextColor(textPrimary);
        swTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        swTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topSwitchRow.addView(swTitle);

        Switch swToast = new Switch(ctx);
        swToast.setChecked(ScenarioPreferences.isToastOnTrigger(ctx));
        swToast.setOnCheckedChangeListener((b, on) -> ScenarioPreferences.setToastOnTrigger(ctx, on));
        topSwitchRow.addView(swToast);
        container.addView(topSwitchRow);

        LinearLayout actionsBar = new LinearLayout(ctx);
        actionsBar.setOrientation(LinearLayout.HORIZONTAL);
        actionsBar.setPadding(0, Math.round(2 * d), 0, Math.round(12 * d));

        Button btnAdd = makeActionButton(ctx, "+ Новый сценарий", accent, fieldBg, fieldStroke, d);
        LinearLayout.LayoutParams lpAdd = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lpAdd.setMarginEnd(Math.round(8 * d));
        btnAdd.setLayoutParams(lpAdd);

        Button btnPresets = makeActionButton(ctx, "Готовые шаблоны", textPrimary, fieldBg, fieldStroke, d);
        LinearLayout.LayoutParams lpPresets = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        btnPresets.setLayoutParams(lpPresets);

        actionsBar.addView(btnAdd);
        actionsBar.addView(btnPresets);
        container.addView(actionsBar);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(340 * d));
        scroll.setLayoutParams(scrollLp);

        LinearLayout listHost = new LinearLayout(ctx);
        listHost.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listHost);
        container.addView(scroll);

        final Runnable[] rebuildHolder = new Runnable[1];
        rebuildHolder[0] = () -> {
            listHost.removeAllViews();
            List<ScenarioRule> rules = ScenarioPreferences.getRules(ctx);
            if (rules.isEmpty()) {
                TextView empty = new TextView(ctx);
                empty.setText("Список сценариев пуст.\nНажмите «+ Новый сценарий» или выберите готовый вариант из «Готовые шаблоны».");
                empty.setTextColor(textSecondary);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(Math.round(12 * d), Math.round(28 * d), Math.round(12 * d), Math.round(28 * d));
                listHost.addView(empty);
                return;
            }
            SimpleDateFormat timeFmt = new SimpleDateFormat("dd.MM HH:mm", Locale.getDefault());
            for (ScenarioRule rule : rules) {
                LinearLayout card = new LinearLayout(ctx);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(Math.round(12 * d), Math.round(10 * d), Math.round(12 * d), Math.round(8 * d));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(fieldBg);
                bg.setCornerRadius(10 * d);
                bg.setStroke(Math.max(1, Math.round(1 * d)), fieldStroke);
                card.setBackground(bg);

                LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cardLp.bottomMargin = Math.round(10 * d);
                card.setLayoutParams(cardLp);

                LinearLayout header = new LinearLayout(ctx);
                header.setOrientation(LinearLayout.HORIZONTAL);
                header.setGravity(Gravity.CENTER_VERTICAL);

                TextView title = new TextView(ctx);
                String displayName = (rule.name == null || rule.name.trim().isEmpty())
                        ? "Сценарий без названия"
                        : rule.name.trim();
                title.setText(displayName);
                title.setTextColor(textPrimary);
                title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                title.setTypeface(Typeface.DEFAULT_BOLD);
                title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                header.addView(title);

                Switch swRule = new Switch(ctx);
                swRule.setChecked(rule.enabled);
                swRule.setOnCheckedChangeListener((b, checked) -> {
                    ScenarioPreferences.setRuleEnabled(ctx, rule.id, checked);
                    ScenarioEngine.get().reloadRules(ctx, rule.id);
                    if (onChanged != null) onChanged.run();
                });
                header.addView(swRule);
                card.addView(header);

                TextView tvIf = new TextView(ctx);
                tvIf.setText("Если: " + rule.describeIf());
                tvIf.setTextColor(accent);
                tvIf.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                tvIf.setPadding(0, Math.round(4 * d), 0, Math.round(2 * d));
                card.addView(tvIf);

                TextView tvThen = new TextView(ctx);
                tvThen.setText("То: " + rule.describeThen());
                tvThen.setTextColor(textSecondary);
                tvThen.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                card.addView(tvThen);

                if (rule.lastTriggeredAt > 0) {
                    TextView tvMeta = new TextView(ctx);
                    String status = (rule.lastResult == null || rule.lastResult.isEmpty())
                            ? "Выполнено" : rule.lastResult;
                    tvMeta.setText("Последний запуск: " + timeFmt.format(new Date(rule.lastTriggeredAt))
                            + " • " + status + " • Пауза: " + formatCooldown(rule.cooldownSec));
                    tvMeta.setTextColor(textSecondary);
                    tvMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                    tvMeta.setPadding(0, Math.round(4 * d), 0, 0);
                    card.addView(tvMeta);
                } else {
                    TextView tvMeta = new TextView(ctx);
                    tvMeta.setText("Пауза между срабатываниями: " + formatCooldown(rule.cooldownSec));
                    tvMeta.setTextColor(textSecondary);
                    tvMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                    tvMeta.setPadding(0, Math.round(4 * d), 0, 0);
                    card.addView(tvMeta);
                }

                LinearLayout btnRow = new LinearLayout(ctx);
                btnRow.setOrientation(LinearLayout.HORIZONTAL);
                btnRow.setGravity(Gravity.END);
                btnRow.setPadding(0, Math.round(6 * d), 0, 0);

                TextView btnTest = makeInlineAction(ctx, "Тест ▶", accent, d);
                btnTest.setOnClickListener(v -> {
                    ScenarioEngine.get().testExecuteRule(ctx, rule);
                    rebuildHolder[0].run();
                    if (onChanged != null) onChanged.run();
                });

                TextView btnEdit = makeInlineAction(ctx, "Изменить", textPrimary, d);
                btnEdit.setOnClickListener(v -> showRuleEditorDialog(ctx, rule, () -> {
                    rebuildHolder[0].run();
                    if (onChanged != null) onChanged.run();
                }));

                TextView btnDelete = makeInlineAction(ctx, "Удалить", errorColor, d);
                btnDelete.setOnClickListener(v -> {
                    ScenarioPreferences.deleteRule(ctx, rule.id);
                    ScenarioEngine.get().reloadRules(ctx, rule.id);
                    rebuildHolder[0].run();
                    if (onChanged != null) onChanged.run();
                });

                btnRow.addView(btnTest);
                btnRow.addView(btnEdit);
                btnRow.addView(btnDelete);
                card.addView(btnRow);

                listHost.addView(card);
            }
        };

        btnAdd.setOnClickListener(v -> showRuleEditorDialog(ctx, null, () -> {
            rebuildHolder[0].run();
            if (onChanged != null) onChanged.run();
        }));

        btnPresets.setOnClickListener(v -> showPresetsDialog(ctx, () -> {
            rebuildHolder[0].run();
            if (onChanged != null) onChanged.run();
        }));

        rebuildHolder[0].run();

        new AlertDialog.Builder(ctx)
                .setTitle("Сценарии (условие → действие)")
                .setView(container)
                .setPositiveButton("Закрыть", null)
                .show();
    }

    public static void showPresetsDialog(Context ctx, @Nullable Runnable onAdded) {
        if (ctx == null) return;
        List<ScenarioRule> presets = ScenarioPreferences.getBuiltInPresets();
        float d = ctx.getResources().getDisplayMetrics().density;
        int pad = Math.round(14 * d);
        int textPrimary = ContextCompat.getColor(ctx, R.color.dark_tech_text);
        int textSecondary = ContextCompat.getColor(ctx, R.color.dark_tech_text_secondary);
        int accent = ContextCompat.getColor(ctx, R.color.dark_tech_accent);
        int fieldBg = ContextCompat.getColor(ctx, R.color.settings_field_bg);
        int fieldStroke = ContextCompat.getColor(ctx, R.color.settings_field_stroke);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(pad, Math.round(10 * d), pad, pad);
        scroll.addView(list);

        AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setTitle("Готовые шаблоны сценариев")
                .setView(scroll)
                .setNegativeButton("Закрыть", null)
                .create();

        for (ScenarioRule preset : presets) {
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(Math.round(12 * d), Math.round(10 * d), Math.round(12 * d), Math.round(10 * d));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(fieldBg);
            bg.setCornerRadius(10 * d);
            bg.setStroke(Math.max(1, Math.round(1 * d)), fieldStroke);
            card.setBackground(bg);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Math.round(8 * d);
            card.setLayoutParams(lp);

            TextView tvTitle = new TextView(ctx);
            tvTitle.setText(preset.name);
            tvTitle.setTextColor(textPrimary);
            tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(tvTitle);

            TextView tvIf = new TextView(ctx);
            tvIf.setText("Если: " + preset.describeIf());
            tvIf.setTextColor(accent);
            tvIf.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            tvIf.setPadding(0, Math.round(3 * d), 0, Math.round(2 * d));
            card.addView(tvIf);

            TextView tvThen = new TextView(ctx);
            tvThen.setText("То: " + preset.describeThen());
            tvThen.setTextColor(textSecondary);
            tvThen.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            card.addView(tvThen);

            card.setOnClickListener(v -> {
                ScenarioRule added = preset.copy();
                added.id = UUID.randomUUID().toString();
                added.enabled = true;
                added.lastTriggeredAt = 0L;
                added.lastResult = "";
                ScenarioPreferences.upsertRule(ctx, added);
                ScenarioEngine.get().reloadRules(ctx, added.id);
                Toast.makeText(ctx, "Добавлен сценарий: " + added.name, Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                if (onAdded != null) onAdded.run();
            });
            list.addView(card);
        }

        dialog.show();
    }

    public static void showRuleEditorDialog(Context ctx, @Nullable ScenarioRule existing,
                                            @Nullable Runnable onSaved) {
        if (ctx == null) return;
        final ScenarioRule draft = existing != null ? existing.copy() : new ScenarioRule();

        float d = ctx.getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * d);
        int textPrimary = ContextCompat.getColor(ctx, R.color.dark_tech_text);
        int textSecondary = ContextCompat.getColor(ctx, R.color.dark_tech_text_secondary);
        int accent = ContextCompat.getColor(ctx, R.color.dark_tech_accent);
        int fieldBg = ContextCompat.getColor(ctx, R.color.settings_field_bg);
        int fieldStroke = ContextCompat.getColor(ctx, R.color.settings_field_stroke);
        int errorColor = ContextCompat.getColor(ctx, R.color.card_error);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, Math.round(10 * d), pad, pad);
        scroll.addView(root);

        TextView nameLabel = new TextView(ctx);
        nameLabel.setText("Название сценария");
        nameLabel.setTextColor(textSecondary);
        nameLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        root.addView(nameLabel);

        EditText editName = new EditText(ctx);
        editName.setText(draft.name);
        editName.setHint("Например: Зимний старт или Дождь в пути");
        editName.setTextColor(textPrimary);
        editName.setHintTextColor(textSecondary);
        editName.setSingleLine(true);
        root.addView(editName);

        // Логика условий (И / ИЛИ) + Пауза (Cooldown)
        LinearLayout metaRow = new LinearLayout(ctx);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setPadding(0, Math.round(8 * d), 0, Math.round(10 * d));

        Button btnCombine = makeActionButton(ctx, draft.combineMode.title, accent, fieldBg, fieldStroke, d);
        LinearLayout.LayoutParams lpCombine = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lpCombine.setMarginEnd(Math.round(8 * d));
        btnCombine.setLayoutParams(lpCombine);
        btnCombine.setOnClickListener(v -> {
            draft.combineMode = (draft.combineMode == CombineMode.ALL) ? CombineMode.ANY : CombineMode.ALL;
            btnCombine.setText(draft.combineMode.title);
        });

        Button btnCooldown = makeActionButton(ctx, "Пауза: " + formatCooldown(draft.cooldownSec),
                textPrimary, fieldBg, fieldStroke, d);
        LinearLayout.LayoutParams lpCool = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        btnCooldown.setLayoutParams(lpCool);
        btnCooldown.setOnClickListener(v -> {
            final int[] optionsSec = {0, 10, 30, 60, 180, 300, 600};
            String[] labels = new String[optionsSec.length];
            int checked = 0;
            for (int i = 0; i < optionsSec.length; i++) {
                labels[i] = formatCooldown(optionsSec[i]);
                if (optionsSec[i] == draft.cooldownSec) checked = i;
            }
            new AlertDialog.Builder(ctx)
                    .setTitle("Пауза между повторными запусками")
                    .setSingleChoiceItems(labels, checked, (dlg, which) -> {
                        draft.cooldownSec = optionsSec[which];
                        btnCooldown.setText("Пауза: " + formatCooldown(draft.cooldownSec));
                        dlg.dismiss();
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        });

        metaRow.addView(btnCombine);
        metaRow.addView(btnCooldown);
        root.addView(metaRow);

        // Секция УСЛОВИЯ (ЕСЛИ)
        TextView condHeader = new TextView(ctx);
        condHeader.setText("ЕСЛИ (Условия)");
        condHeader.setTextColor(accent);
        condHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        condHeader.setTypeface(Typeface.DEFAULT_BOLD);
        condHeader.setPadding(0, Math.round(4 * d), 0, Math.round(6 * d));
        root.addView(condHeader);

        LinearLayout condHost = new LinearLayout(ctx);
        condHost.setOrientation(LinearLayout.VERTICAL);
        root.addView(condHost);

        Button btnAddCond = makeActionButton(ctx, "+ Добавить условие", accent, fieldBg, fieldStroke, d);
        LinearLayout.LayoutParams lpAddCond = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpAddCond.topMargin = Math.round(4 * d);
        lpAddCond.bottomMargin = Math.round(14 * d);
        btnAddCond.setLayoutParams(lpAddCond);
        root.addView(btnAddCond);

        // Секция ДЕЙСТВИЯ (ТО)
        TextView actHeader = new TextView(ctx);
        actHeader.setText("ТО ВЫПОЛНИТЬ (Действия)");
        actHeader.setTextColor(accent);
        actHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        actHeader.setTypeface(Typeface.DEFAULT_BOLD);
        actHeader.setPadding(0, Math.round(4 * d), 0, Math.round(6 * d));
        root.addView(actHeader);

        LinearLayout actHost = new LinearLayout(ctx);
        actHost.setOrientation(LinearLayout.VERTICAL);
        root.addView(actHost);

        Button btnAddAct = makeActionButton(ctx, "+ Добавить действие", accent, fieldBg, fieldStroke, d);
        LinearLayout.LayoutParams lpAddAct = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpAddAct.topMargin = Math.round(4 * d);
        btnAddAct.setLayoutParams(lpAddAct);
        root.addView(btnAddAct);

        final Runnable[] refreshLists = new Runnable[1];
        refreshLists[0] = () -> {
            condHost.removeAllViews();
            if (draft.conditions.isEmpty()) {
                TextView tv = new TextView(ctx);
                tv.setText("Условия не добавлены");
                tv.setTextColor(textSecondary);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                tv.setPadding(0, 0, 0, Math.round(6 * d));
                condHost.addView(tv);
            } else {
                for (int i = 0; i < draft.conditions.size(); i++) {
                    final int idx = i;
                    final ScenarioCondition cond = draft.conditions.get(i);
                    View row = buildEditableItemRow(ctx, cond.describe(), textPrimary, errorColor,
                            fieldBg, fieldStroke, d,
                            () -> showConditionValuePicker(ctx, cond.type, cond.intValue, cond.endIntValue, updated -> {
                                draft.conditions.set(idx, updated);
                                refreshLists[0].run();
                            }),
                            () -> {
                                draft.conditions.remove(idx);
                                refreshLists[0].run();
                            });
                    condHost.addView(row);
                }
            }

            actHost.removeAllViews();
            if (draft.actions.isEmpty()) {
                TextView tv = new TextView(ctx);
                tv.setText("Действия не добавлены");
                tv.setTextColor(textSecondary);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                tv.setPadding(0, 0, 0, Math.round(6 * d));
                actHost.addView(tv);
            } else {
                for (int i = 0; i < draft.actions.size(); i++) {
                    final int idx = i;
                    final ScenarioAction act = draft.actions.get(i);
                    View row = buildEditableItemRow(ctx, act.describe(), textPrimary, errorColor,
                            fieldBg, fieldStroke, d,
                            () -> showActionValuePicker(ctx, act.type, act.intValue, act.stringValue,
                                    updated -> {
                                        draft.actions.set(idx, updated);
                                        refreshLists[0].run();
                                    }),
                            () -> {
                                draft.actions.remove(idx);
                                refreshLists[0].run();
                            });
                    actHost.addView(row);
                }
            }
        };

        btnAddCond.setOnClickListener(v -> showConditionTypePicker(ctx, newCond -> {
            draft.conditions.add(newCond);
            refreshLists[0].run();
        }));

        btnAddAct.setOnClickListener(v -> showActionTypePicker(ctx, newAct -> {
            draft.actions.add(newAct);
            refreshLists[0].run();
        }));

        refreshLists[0].run();

        AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setTitle(existing == null ? "Новый сценарий" : "Редактирование сценария")
                .setView(scroll)
                .setPositiveButton("Сохранить", null)
                .setNegativeButton("Отмена", null)
                .create();

        dialog.setOnShowListener(dIf -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (draft.conditions.isEmpty()) {
                Toast.makeText(ctx, "Добавьте хотя бы одно условие", Toast.LENGTH_SHORT).show();
                return;
            }
            if (draft.actions.isEmpty()) {
                Toast.makeText(ctx, "Добавьте хотя бы одно действие", Toast.LENGTH_SHORT).show();
                return;
            }
            String entered = editName.getText().toString().trim();
            draft.name = entered.isEmpty() ? draft.describeIf() : entered;
            ScenarioPreferences.upsertRule(ctx, draft);
            ScenarioEngine.get().reloadRules(ctx, draft.id);
            dialog.dismiss();
            if (onSaved != null) onSaved.run();
        }));

        dialog.show();
    }

    private interface ConditionCallback {
        void onPicked(ScenarioCondition condition);
    }

    private interface ActionCallback {
        void onPicked(ScenarioAction action);
    }

    private static void showConditionTypePicker(Context ctx, ConditionCallback cb) {
        ConditionType[] types = ConditionType.values();
        String[] labels = new String[types.length];
        for (int i = 0; i < types.length; i++) {
            labels[i] = types[i].title;
        }
        new AlertDialog.Builder(ctx)
                .setTitle("Выберите условие")
                .setItems(labels, (d, which) -> {
                    ConditionType chosen = types[which];
                    int defEnd = chosen == ConditionType.TIME_RANGE ? 1200 : -1;
                    showConditionValuePicker(ctx, chosen, chosen.defaultValue, defEnd, cb);
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private static void showConditionValuePicker(Context ctx, ConditionType type, int currentVal,
                                                 int currentEndVal, ConditionCallback cb) {
        if (type.inputKind == ValueInputKind.TIME_RANGE) {
            showTimeRangePickerDialog(ctx, type.title, currentVal, currentEndVal,
                    (startMin, endMin) -> cb.onPicked(new ScenarioCondition(type, startMin, endMin)));
        } else if (type.inputKind == ValueInputKind.OPTIONS && type.optionLabels != null) {
            int checked = 0;
            for (int i = 0; i < type.optionValues.length; i++) {
                if (type.optionValues[i] == currentVal) {
                    checked = i;
                    break;
                }
            }
            new AlertDialog.Builder(ctx)
                    .setTitle(type.title)
                    .setSingleChoiceItems(type.optionLabels, checked, (dlg, which) -> {
                        dlg.dismiss();
                        cb.onPicked(new ScenarioCondition(type, type.optionValues[which]));
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        } else {
            showNumericStepperDialog(ctx, type.title, type.min, type.max,
                    clamp(currentVal, type.min, type.max), type.unit,
                    val -> cb.onPicked(new ScenarioCondition(type, val)));
        }
    }

    private static void showActionTypePicker(Context ctx, ActionCallback cb) {
        ActionCategory[] cats = ActionCategory.values();
        String[] catLabels = new String[cats.length];
        for (int i = 0; i < cats.length; i++) {
            int count = 0;
            for (ActionType t : ActionType.values()) {
                if (t.category == cats[i]) count++;
            }
            catLabels[i] = cats[i].title + " (" + count + ")";
        }
        new AlertDialog.Builder(ctx)
                .setTitle("Категория действия")
                .setItems(catLabels, (d, which) -> showActionsInCategoryPicker(ctx, cats[which], cb))
                .setNegativeButton("Отмена", null)
                .show();
    }

    private static void showActionsInCategoryPicker(Context ctx, ActionCategory category, ActionCallback cb) {
        List<ActionType> filtered = new ArrayList<>();
        for (ActionType t : ActionType.values()) {
            if (t.category == category) {
                filtered.add(t);
            }
        }
        String[] labels = new String[filtered.size()];
        for (int i = 0; i < filtered.size(); i++) {
            labels[i] = filtered.get(i).title;
        }
        new AlertDialog.Builder(ctx)
                .setTitle(category.title)
                .setItems(labels, (d, which) -> {
                    ActionType chosen = filtered.get(which);
                    showActionValuePicker(ctx, chosen, chosen.defaultValue, "", cb);
                })
                .setNegativeButton("Назад", (d, w) -> showActionTypePicker(ctx, cb))
                .show();
    }

    private static void showActionValuePicker(Context ctx, ActionType type, int currentVal,
                                              String currentStr, ActionCallback cb) {
        if (type.inputKind == ValueInputKind.TIME_OF_DAY) {
            showAcAppointmentDialog(ctx, currentVal, val -> cb.onPicked(new ScenarioAction(type, val)));
        } else if (type.inputKind == ValueInputKind.OPTIONS && type.optionLabels != null) {
            int checked = 0;
            for (int i = 0; i < type.optionValues.length; i++) {
                if (type.optionValues[i] == currentVal) {
                    checked = i;
                    break;
                }
            }
            new AlertDialog.Builder(ctx)
                    .setTitle(type.title)
                    .setSingleChoiceItems(type.optionLabels, checked, (dlg, which) -> {
                        dlg.dismiss();
                        cb.onPicked(new ScenarioAction(type, type.optionValues[which]));
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        } else if (type.inputKind == ValueInputKind.NUMBER_RANGE) {
            showNumericStepperDialog(ctx, type.title, type.min, type.max,
                    clamp(currentVal, type.min, type.max), type.unit,
                    val -> cb.onPicked(new ScenarioAction(type, val)));
        } else if (type.inputKind == ValueInputKind.APP_PACKAGE) {
            showAppPicker(ctx, type.title, currentStr, (pkg, label) ->
                    cb.onPicked(new ScenarioAction(type, 0, pkg, label)));
        } else {
            showTextInputDialog(ctx, type.title, currentStr, text ->
                    cb.onPicked(new ScenarioAction(type, 0, text, "")));
        }
    }

    private interface TimeRangeCallback {
        void onRange(int startMin, int endMin);
    }

    private static void showTimeRangePickerDialog(Context ctx, String title, int initialStart,
                                                  int initialEnd, TimeRangeCallback cb) {
        float d = ctx.getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * d);
        int textPrimary = ContextCompat.getColor(ctx, R.color.dark_tech_text);
        int textSecondary = ContextCompat.getColor(ctx, R.color.dark_tech_text_secondary);
        int accent = ContextCompat.getColor(ctx, R.color.dark_tech_accent);
        int fieldBg = ContextCompat.getColor(ctx, R.color.settings_field_bg);
        int fieldStroke = ContextCompat.getColor(ctx, R.color.settings_field_stroke);

        final int[] startMin = {clamp(initialStart >= 0 ? initialStart : 480, 0, 1439)};
        final int[] endMin = {clamp(initialEnd >= 0 ? initialEnd : 1200, 0, 1439)};

        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, Math.round(10 * d), pad, Math.round(8 * d));

        TextView preview = new TextView(ctx);
        preview.setTextColor(accent);
        preview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        preview.setTypeface(Typeface.DEFAULT_BOLD);
        preview.setGravity(Gravity.CENTER);
        preview.setPadding(0, 0, 0, Math.round(6 * d));
        box.addView(preview);

        TextView hint = new TextView(ctx);
        hint.setText("Если окончание меньше начала (например 22:00 – 07:30), интервал действует через полночь.");
        hint.setTextColor(textSecondary);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setPadding(0, 0, 0, Math.round(12 * d));
        box.addView(hint);

        LinearLayout btnRow = new LinearLayout(ctx);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        Button btnStart = makeActionButton(ctx, "", textPrimary, fieldBg, fieldStroke, d);
        LinearLayout.LayoutParams lpS = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lpS.setMarginEnd(Math.round(8 * d));
        btnStart.setLayoutParams(lpS);
        Button btnEnd = makeActionButton(ctx, "", textPrimary, fieldBg, fieldStroke, d);
        btnEnd.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnRow.addView(btnStart);
        btnRow.addView(btnEnd);
        box.addView(btnRow);

        Runnable syncLabels = () -> {
            String sStr = ScenarioModels.formatMinutes(startMin[0]);
            String eStr = ScenarioModels.formatMinutes(endMin[0]);
            boolean overnight = endMin[0] < startMin[0];
            preview.setText(sStr + " – " + eStr + (overnight ? "  (ночной переход)" : ""));
            btnStart.setText("Начало: " + sStr);
            btnEnd.setText("Конец: " + eStr);
        };
        syncLabels.run();

        btnStart.setOnClickListener(v -> new TimePickerDialog(ctx, (tp, h, m) -> {
            startMin[0] = h * 60 + m;
            syncLabels.run();
        }, startMin[0] / 60, startMin[0] % 60, true).show());

        btnEnd.setOnClickListener(v -> new TimePickerDialog(ctx, (tp, h, m) -> {
            endMin[0] = h * 60 + m;
            syncLabels.run();
        }, endMin[0] / 60, endMin[0] % 60, true).show());

        LinearLayout quickRow = new LinearLayout(ctx);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickRow.setPadding(0, Math.round(10 * d), 0, 0);
        String[] qNames = {"Утро 07–10", "День 10–18", "Ночь 22–07"};
        int[] qStarts = {420, 600, 1320};
        int[] qEnds = {600, 1080, 420};
        for (int i = 0; i < qNames.length; i++) {
            final int qs = qStarts[i];
            final int qe = qEnds[i];
            Button qBtn = makeActionButton(ctx, qNames[i], textSecondary, fieldBg, fieldStroke, d);
            qBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < qNames.length - 1) qlp.setMarginEnd(Math.round(6 * d));
            qBtn.setLayoutParams(qlp);
            qBtn.setOnClickListener(v -> {
                startMin[0] = qs;
                endMin[0] = qe;
                syncLabels.run();
            });
            quickRow.addView(qBtn);
        }
        box.addView(quickRow);

        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("Применить", (dlg, w) -> cb.onRange(startMin[0], endMin[0]))
                .setNegativeButton("Отмена", null)
                .show();
    }

    private static void showAcAppointmentDialog(Context ctx, int currentVal, IntCallback cb) {
        final String[] options = {
                "Точное время выезда (ЧЧ:ММ)...",
                "Отложенный старт через 30 минут",
                "Отложенный старт через 1 час",
                "Отложенный старт через 2 часа",
                "Отложенный старт через 4 часа",
                "Отложенный старт через 8 часов",
                "Отключить расписание MCU"
        };
        final int[] values = {0, 2030, 2060, 2120, 2240, 2480, -1};
        int checked = 0;
        for (int i = 1; i < values.length; i++) {
            if (values[i] == currentVal) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(ctx)
                .setTitle("Отложенный климат MCU (при выкл. ГУ)")
                .setSingleChoiceItems(options, checked, (dlg, which) -> {
                    dlg.dismiss();
                    if (which == 0) {
                        int baseMin = (currentVal >= 0 && currentVal < 1440) ? currentVal : 465;
                        new TimePickerDialog(ctx, (tp, h, m) -> cb.onValue(h * 60 + m),
                                baseMin / 60, baseMin % 60, true).show();
                    } else {
                        cb.onValue(values[which]);
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private interface IntCallback {
        void onValue(int value);
    }

    private interface StringCallback {
        void onValue(String value);
    }

    private interface AppCallback {
        void onApp(String packageName, String appLabel);
    }

    private static void showNumericStepperDialog(Context ctx, String title, int min, int max,
                                                 int initial, String unit, IntCallback cb) {
        float d = ctx.getResources().getDisplayMetrics().density;
        int pad = Math.round(18 * d);
        int textPrimary = ContextCompat.getColor(ctx, R.color.dark_tech_text);
        int accent = ContextCompat.getColor(ctx, R.color.dark_tech_accent);
        int fieldBg = ContextCompat.getColor(ctx, R.color.settings_field_bg);
        int fieldStroke = ContextCompat.getColor(ctx, R.color.settings_field_stroke);

        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, Math.round(12 * d), pad, Math.round(8 * d));

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        final int[] val = {clamp(initial, min, max)};
        TextView tvVal = new TextView(ctx);
        tvVal.setText(val[0] + (unit.isEmpty() ? "" : " " + unit));
        tvVal.setTextColor(accent);
        tvVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        tvVal.setTypeface(Typeface.DEFAULT_BOLD);
        tvVal.setGravity(Gravity.CENTER);
        tvVal.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button btnMinus = makeActionButton(ctx, "−", textPrimary, fieldBg, fieldStroke, d);
        Button btnPlus = makeActionButton(ctx, "+", textPrimary, fieldBg, fieldStroke, d);

        row.addView(btnMinus);
        row.addView(tvVal);
        row.addView(btnPlus);
        box.addView(row);

        SeekBar seek = new SeekBar(ctx);
        seek.setMax(max - min);
        seek.setProgress(val[0] - min);
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        seekLp.topMargin = Math.round(14 * d);
        seek.setLayoutParams(seekLp);
        box.addView(seek);

        Runnable syncUi = () -> {
            tvVal.setText(val[0] + (unit.isEmpty() ? "" : " " + unit));
            seek.setProgress(val[0] - min);
        };

        btnMinus.setOnClickListener(v -> {
            if (val[0] > min) {
                val[0]--;
                syncUi.run();
            }
        });
        btnPlus.setOnClickListener(v -> {
            if (val[0] < max) {
                val[0]++;
                syncUi.run();
            }
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                val[0] = min + progress;
                tvVal.setText(val[0] + (unit.isEmpty() ? "" : " " + unit));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("Применить", (dIf, w) -> cb.onValue(val[0]))
                .setNegativeButton("Отмена", null)
                .show();
    }

    private static void showTextInputDialog(Context ctx, String title, String currentText, StringCallback cb) {
        float d = ctx.getResources().getDisplayMetrics().density;
        EditText input = new EditText(ctx);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setText(currentText != null ? currentText : "");
        input.setHint("Например: Внимание! Проверьте заряд батареи");
        FrameLayout wrapper = new FrameLayout(ctx);
        int pad = Math.round(18 * d);
        wrapper.setPadding(pad, Math.round(10 * d), pad, 0);
        wrapper.addView(input);

        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setView(wrapper)
                .setPositiveButton("Сохранить", (dIf, w) -> {
                    String txt = input.getText().toString().trim();
                    if (txt.isEmpty()) {
                        Toast.makeText(ctx, "Введите текст уведомления", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    cb.onValue(txt);
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private static void showAppPicker(Context ctx, String title, String currentPkg, AppCallback cb) {
        PackageManager pm = ctx.getPackageManager();
        Intent launcherIntent = new Intent(Intent.ACTION_MAIN);
        launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolveInfos = pm.queryIntentActivities(launcherIntent, 0);

        List<ResolveInfo> apps = new ArrayList<>();
        String selfPkg = ctx.getPackageName();
        for (ResolveInfo info : resolveInfos) {
            if (!selfPkg.equals(info.activityInfo.packageName)) {
                apps.add(info);
            }
        }
        apps.sort((a, b) -> a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString()));

        int checkedIndex = -1;
        for (int i = 0; i < apps.size(); i++) {
            if (apps.get(i).activityInfo.packageName.equals(currentPkg)) {
                checkedIndex = i;
                break;
            }
        }

        ArrayAdapter<ResolveInfo> adapter = new ArrayAdapter<ResolveInfo>(ctx, R.layout.item_app_choice, apps) {
            @NonNull
            @Override
            public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                View itemView = convertView;
                if (itemView == null) {
                    itemView = LayoutInflater.from(getContext()).inflate(R.layout.item_app_choice, parent, false);
                }
                ResolveInfo info = getItem(position);
                if (info != null) {
                    ((ImageView) itemView.findViewById(R.id.img_app_icon)).setImageDrawable(info.loadIcon(pm));
                    ((TextView) itemView.findViewById(R.id.text_app_name)).setText(info.loadLabel(pm));
                    ((TextView) itemView.findViewById(R.id.text_app_package)).setText(info.activityInfo.packageName);
                }
                return itemView;
            }
        };

        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setSingleChoiceItems(adapter, checkedIndex, (dialog, which) -> {
                    ResolveInfo chosen = apps.get(which);
                    String pkg = chosen.activityInfo.packageName;
                    String label = chosen.loadLabel(pm).toString();
                    dialog.dismiss();
                    cb.onApp(pkg, label);
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private static View buildEditableItemRow(Context ctx, String label, int textPrimary, int errorColor,
                                             int bgColor, int strokeColor, float d,
                                             Runnable onEdit, Runnable onDelete) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Math.round(12 * d), Math.round(8 * d), Math.round(8 * d), Math.round(8 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(8 * d);
        bg.setStroke(Math.max(1, Math.round(1 * d)), strokeColor);
        row.setBackground(bg);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = Math.round(6 * d);
        row.setLayoutParams(rowLp);

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tv.setOnClickListener(v -> onEdit.run());
        row.addView(tv);

        TextView del = new TextView(ctx);
        del.setText("✕");
        del.setTextColor(errorColor);
        del.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        del.setPadding(Math.round(10 * d), Math.round(4 * d), Math.round(8 * d), Math.round(4 * d));
        del.setOnClickListener(v -> onDelete.run());
        row.addView(del);

        return row;
    }

    private static Button makeActionButton(Context ctx, String text, int textColor,
                                           int bgColor, int strokeColor, float d) {
        Button btn = new Button(ctx);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(8 * d);
        bg.setStroke(Math.max(1, Math.round(1 * d)), strokeColor);
        btn.setBackground(bg);
        btn.setPadding(Math.round(12 * d), Math.round(6 * d), Math.round(12 * d), Math.round(6 * d));
        btn.setMinHeight(Math.round(38 * d));
        btn.setMinimumHeight(Math.round(38 * d));
        return btn;
    }

    private static TextView makeInlineAction(Context ctx, String text, int color, float d) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(Math.round(12 * d), Math.round(6 * d), Math.round(8 * d), Math.round(6 * d));
        return tv;
    }

    private static String formatCooldown(int sec) {
        if (sec <= 0) return "Без паузы";
        if (sec < 60) return sec + " с";
        int mins = sec / 60;
        return mins + " мин";
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
