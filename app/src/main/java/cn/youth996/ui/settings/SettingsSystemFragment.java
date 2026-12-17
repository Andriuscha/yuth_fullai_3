package cn.youth996.ui.settings;

import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.Manifest;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.text.Editable;
import android.text.TextWatcher;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import cn.youth996.ui.R;
import cn.youth996.ui.adb.AdbProtocolClient;
import cn.youth996.ui.core.CardConfigDialogs;
import cn.youth996.ui.core.DesktopCardSettings;
import cn.youth996.ui.core.FloatingWindowManager;
import cn.youth996.ui.core.MainActivity;
import cn.youth996.ui.core.StatusBarPreferences;
import cn.youth996.ui.core.SteeringWheelKeyPreferences;
import cn.youth996.ui.core.TaskbarPreferences;
import cn.youth996.ui.core.TechPanelPreferences;
import cn.youth996.ui.core.TechPanelWindowManager;
import cn.youth996.ui.core.YouthAccessibilityService;
import cn.youth996.ui.receiver.BootReceiver;
import cn.youth996.ui.service.MediaNotificationListenerService;

public class SettingsSystemFragment extends Fragment {

    private static final String PREFS_NAME = "system_settings";
    private static final String KEY_SHOW_STATUSBAR = "show_statusbar";
    private static final String KEY_SHOW_NAVBAR = "show_navbar";
    private static final String KEY_KEEP_SCREEN_ON = "keep_screen_on";

    private Switch switchShowStatusbar;
    private LinearLayout layoutStatusbarCustomize;
    private TextView textStatusbarCustomStatus;
    private SeekBar seekbarSystemStatusbarAlpha;
    private TextView textSystemStatusbarAlphaValue;
    private Switch switchShowNavbar;
    private LinearLayout layoutTaskbarCustomize;
    private TextView textTaskbarCustomStatus;
    private SeekBar seekbarSystemTaskbarAlpha;
    private TextView textSystemTaskbarAlphaValue;
    private Switch switchKeepScreenOn;
    private LinearLayout layoutWakeAdbPage;
    private Switch switchAdbAuthorized;
    private TextView textAdbStatus;
    private Switch switchDefaultLauncher;
    private TextView textHomeStatus;
    private LinearLayout layoutNotificationPermission;
    private TextView textNotificationStatus;
    /** При программном обновлении переключателей пропускаем колбэк слушателя во избежание циклов */
    private boolean bindingPermissionSwitches;
    private boolean steeringAutoRestoreRequested;
    private LinearLayout layoutFloatMapApp;
    private ImageView imgFloatMapIcon;
    private TextView textFloatMapPackage;
    private Switch switchMapPipMode;
    private LinearLayout layoutMusicApp;
    private ImageView imgMusicIcon;
    private TextView textMusicPackage;
    private Switch switchMusicPipMode;
    private Switch switchOnlineLyrics;

    private RadioGroup radioGroupLayoutMode;
    private RadioButton radioLayoutTwo;
    private RadioButton radioLayoutThree;
    private LinearLayout groupThirdPip;
    private RadioGroup radioGroupThirdSource;
    private RadioButton radioThirdApp;
    private RadioButton radioThirdCast;
    private RadioButton radioThirdTech;
    private TextView textThirdCastHint;
    private LinearLayout layoutThirdPipApp;
    private ImageView imgThirdPipIcon;
    private TextView textThirdPipPackage;
    private LinearLayout layoutThirdPipSwitch;
    private Switch switchThirdPipMode;

    private Switch switchTechPanelVisible;
    private LinearLayout layoutTechPanelMetrics;
    private TextView textTechPanelMetricsSummary;
    private LinearLayout layoutTechPanelCustomize;
    private TextView textTechPanelCustomStatus;

    private LinearLayout layoutMapFloatCustomize;
    private TextView textMapFloatCustomStatus;

    private LinearLayout layoutMusicCardCustomize;
    private TextView textMusicCardCustomStatus;

    private LinearLayout layoutMapPipCustomize;
    private TextView textMapPipCustomStatus;

    private LinearLayout layoutMusicPipCustomize;
    private TextView textMusicPipCustomStatus;

    private Switch switchSteeringEnabled;
    private TextView textSteeringServiceHint;
    private LinearLayout layoutRestartProcessRecovery;
    private LinearLayout layoutSteeringAddBinding;
    private LinearLayout layoutSteeringBindingsList;

    private Switch switchScenariosEnabled;
    private TextView textScenariosSummary;
    private LinearLayout layoutScenariosManage;
    private LinearLayout layoutScenariosPresets;

    private SharedPreferences prefs;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_system, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        if (getContext() != null) {
            prefs = requireContext().getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE);
        }

        initViews(view);
        if (prefs != null) {
            loadSettings();
        }
        setupListeners();
    }

    private void initViews(View view) {
        switchShowStatusbar = view.findViewById(R.id.switch_show_statusbar);
        layoutStatusbarCustomize = view.findViewById(R.id.layout_statusbar_customize);
        textStatusbarCustomStatus = view.findViewById(R.id.text_statusbar_custom_status);
        seekbarSystemStatusbarAlpha = view.findViewById(R.id.seekbar_system_statusbar_alpha);
        textSystemStatusbarAlphaValue = view.findViewById(R.id.text_system_statusbar_alpha_value);
        switchShowNavbar = view.findViewById(R.id.switch_show_navbar);
        layoutTaskbarCustomize = view.findViewById(R.id.layout_taskbar_customize);
        textTaskbarCustomStatus = view.findViewById(R.id.text_taskbar_custom_status);
        seekbarSystemTaskbarAlpha = view.findViewById(R.id.seekbar_system_taskbar_alpha);
        textSystemTaskbarAlphaValue = view.findViewById(R.id.text_system_taskbar_alpha_value);
        switchKeepScreenOn = view.findViewById(R.id.switch_keep_screen_on);
        layoutWakeAdbPage = view.findViewById(R.id.layout_wake_adb_page);
        switchAdbAuthorized = view.findViewById(R.id.switch_adb_authorized);
        textAdbStatus = view.findViewById(R.id.text_adb_status);
        switchDefaultLauncher = view.findViewById(R.id.switch_default_launcher);
        textHomeStatus = view.findViewById(R.id.text_home_status);
        layoutNotificationPermission = view.findViewById(R.id.layout_notification_permission);
        textNotificationStatus = view.findViewById(R.id.text_notification_status);
        layoutFloatMapApp = view.findViewById(R.id.layout_float_map_app);
        imgFloatMapIcon = view.findViewById(R.id.img_float_map_icon);
        textFloatMapPackage = view.findViewById(R.id.text_float_map_package);
        switchMapPipMode = view.findViewById(R.id.switch_map_pip_mode);
        layoutMusicApp = view.findViewById(R.id.layout_music_app);
        imgMusicIcon = view.findViewById(R.id.img_music_icon);
        textMusicPackage = view.findViewById(R.id.text_music_package);
        switchMusicPipMode = view.findViewById(R.id.switch_music_pip_mode);
        switchOnlineLyrics = view.findViewById(R.id.switch_online_lyrics);

        radioGroupLayoutMode = view.findViewById(R.id.radio_group_layout_mode);
        radioLayoutTwo = view.findViewById(R.id.radio_layout_two);
        radioLayoutThree = view.findViewById(R.id.radio_layout_three);
        groupThirdPip = view.findViewById(R.id.group_third_pip);
        radioGroupThirdSource = view.findViewById(R.id.radio_group_third_source);
        radioThirdApp = view.findViewById(R.id.radio_third_app);
        radioThirdCast = view.findViewById(R.id.radio_third_cast);
        radioThirdTech = view.findViewById(R.id.radio_third_tech);
        textThirdCastHint = view.findViewById(R.id.text_third_cast_hint);
        layoutThirdPipApp = view.findViewById(R.id.layout_third_pip_app);
        imgThirdPipIcon = view.findViewById(R.id.img_third_pip_icon);
        textThirdPipPackage = view.findViewById(R.id.text_third_pip_package);
        layoutThirdPipSwitch = view.findViewById(R.id.layout_third_pip_switch);
        switchThirdPipMode = view.findViewById(R.id.switch_third_pip_mode);

        switchTechPanelVisible = view.findViewById(R.id.switch_tech_panel_visible);
        layoutTechPanelMetrics = view.findViewById(R.id.layout_tech_panel_metrics);
        textTechPanelMetricsSummary = view.findViewById(R.id.text_tech_panel_metrics_summary);
        layoutTechPanelCustomize = view.findViewById(R.id.layout_tech_panel_customize);
        textTechPanelCustomStatus = view.findViewById(R.id.text_tech_panel_custom_status);

        layoutMapFloatCustomize = view.findViewById(R.id.layout_map_float_customize);
        textMapFloatCustomStatus = view.findViewById(R.id.text_map_float_custom_status);

        layoutMusicCardCustomize = view.findViewById(R.id.layout_music_card_customize);
        textMusicCardCustomStatus = view.findViewById(R.id.text_music_card_custom_status);

        layoutMapPipCustomize = view.findViewById(R.id.layout_map_pip_customize);
        textMapPipCustomStatus = view.findViewById(R.id.text_map_pip_custom_status);

        layoutMusicPipCustomize = view.findViewById(R.id.layout_music_pip_customize);
        textMusicPipCustomStatus = view.findViewById(R.id.text_music_pip_custom_status);

        switchSteeringEnabled = view.findViewById(R.id.switch_steering_enabled);
        textSteeringServiceHint = view.findViewById(R.id.text_steering_service_hint);
        layoutRestartProcessRecovery = view.findViewById(R.id.layout_restart_process_recovery);
        layoutSteeringAddBinding = view.findViewById(R.id.layout_steering_add_binding);
        layoutSteeringBindingsList = view.findViewById(R.id.layout_steering_bindings_list);

        switchScenariosEnabled = view.findViewById(R.id.switch_scenarios_enabled);
        textScenariosSummary = view.findViewById(R.id.text_scenarios_summary);
        layoutScenariosManage = view.findViewById(R.id.layout_scenarios_manage);
        layoutScenariosPresets = view.findViewById(R.id.layout_scenarios_presets);
    }

    private void loadSettings() {
        if (prefs == null) return;

        boolean showStatusbar = prefs.getBoolean(KEY_SHOW_STATUSBAR, true);
        boolean showNavbar = prefs.getBoolean(KEY_SHOW_NAVBAR, true);
        boolean keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false);

        if (switchShowStatusbar != null) switchShowStatusbar.setChecked(showStatusbar);
        if (switchShowNavbar != null) switchShowNavbar.setChecked(showNavbar);
        if (switchKeepScreenOn != null) switchKeepScreenOn.setChecked(keepScreenOn);
        if (switchMapPipMode != null && getContext() != null) {
            switchMapPipMode.setChecked(FloatingWindowManager.isMapPipMode(requireContext()));
        }
        if (switchMusicPipMode != null && getContext() != null) {
            switchMusicPipMode.setChecked(DesktopCardSettings.isMusicPipMode(requireContext()));
        }
        if (switchOnlineLyrics != null && getContext() != null) {
            switchOnlineLyrics.setChecked(DesktopCardSettings.isOnlineLyricsEnabled(requireContext()));
        }

        refreshFloatMapApp();
        refreshMusicApp();

        int layoutMode = DesktopCardSettings.getLayoutMode(requireContext());
        if (radioLayoutTwo != null) {
            radioLayoutTwo.setChecked(layoutMode == DesktopCardSettings.LAYOUT_TWO_COLUMN);
        }
        if (radioLayoutThree != null) {
            radioLayoutThree.setChecked(layoutMode == DesktopCardSettings.LAYOUT_THREE_COLUMN);
        }
        if (switchThirdPipMode != null) {
            switchThirdPipMode.setChecked(DesktopCardSettings.isThirdPipMode(requireContext()));
        }
        int thirdSource = DesktopCardSettings.getThirdColumnSource(requireContext());
        if (radioThirdApp != null) {
            radioThirdApp.setChecked(thirdSource == DesktopCardSettings.THIRD_SOURCE_APP);
        }
        if (radioThirdCast != null) {
            radioThirdCast.setChecked(thirdSource == DesktopCardSettings.THIRD_SOURCE_CAST);
        }
        if (radioThirdTech != null) {
            radioThirdTech.setChecked(thirdSource == DesktopCardSettings.THIRD_SOURCE_TECH);
        }
        if (switchTechPanelVisible != null && getContext() != null) {
            switchTechPanelVisible.setChecked(TechPanelPreferences.isVisible(requireContext()));
        }
        updateThirdSourceUi(thirdSource);
        updateLayoutModeUi(layoutMode);
        refreshThirdPipApp();
        refreshMapFloatCustomizeStatus();
        refreshMusicCardCustomizeStatus();
        refreshMapPipCustomizeStatus();
        refreshMusicPipCustomizeStatus();
        refreshTechPanelStatus();
        refreshStatusbarCustomStatus();
        refreshTaskbarCustomStatus();
        refreshBarAlphaSeekbars();
        updatePipCustomizeVisibility();
        refreshSteeringWheelSection();
        refreshScenariosSection();
    }

    private void refreshStatusbarCustomStatus() {
        if (getContext() == null || textStatusbarCustomStatus == null) return;
        textStatusbarCustomStatus.setText(
                StatusBarPreferences.getSummaryText(requireContext()));
    }

    private void refreshTaskbarCustomStatus() {
        if (getContext() == null || textTaskbarCustomStatus == null) return;
        textTaskbarCustomStatus.setText(
                TaskbarPreferences.getSummaryText(requireContext()));
    }

    private void refreshBarAlphaSeekbars() {
        if (getContext() == null) return;
        Context ctx = requireContext();
        int sbAlpha = StatusBarPreferences.getStatusBarAlphaPct(ctx);
        if (seekbarSystemStatusbarAlpha != null) {
            seekbarSystemStatusbarAlpha.setProgress(sbAlpha);
        }
        if (textSystemStatusbarAlphaValue != null) {
            textSystemStatusbarAlphaValue.setText(sbAlpha + "%");
        }
        int tbAlpha = StatusBarPreferences.getTaskbarAlphaPct(ctx);
        if (seekbarSystemTaskbarAlpha != null) {
            seekbarSystemTaskbarAlpha.setProgress(tbAlpha);
        }
        if (textSystemTaskbarAlphaValue != null) {
            textSystemTaskbarAlphaValue.setText(tbAlpha + "%");
        }
    }

    /**
     * Взаимоисключающий показ кнопок настройки: обычного окна или режима PiP.
     * При включённом PiP показываем настройку PiP, иначе — настройку плавающей карты/карточки музыки.
     */
    private void updatePipCustomizeVisibility() {
        boolean mapPip = switchMapPipMode != null && switchMapPipMode.isChecked();
        boolean musicPip = switchMusicPipMode != null && switchMusicPipMode.isChecked();
        if (layoutMapPipCustomize != null) {
            layoutMapPipCustomize.setVisibility(mapPip ? View.VISIBLE : View.GONE);
        }
        if (layoutMapFloatCustomize != null) {
            layoutMapFloatCustomize.setVisibility(mapPip ? View.GONE : View.VISIBLE);
        }
        if (layoutMusicPipCustomize != null) {
            layoutMusicPipCustomize.setVisibility(musicPip ? View.VISIBLE : View.GONE);
        }
        if (layoutMusicCardCustomize != null) {
            layoutMusicCardCustomize.setVisibility(musicPip ? View.GONE : View.VISIBLE);
        }
    }

    /**
     * Показ/скрытие опций, относящихся только к 3-колонному макету
     */
    private void updateLayoutModeUi(int layoutMode) {
        if (groupThirdPip != null) {
            groupThirdPip.setVisibility(layoutMode == DesktopCardSettings.LAYOUT_THREE_COLUMN
                    ? View.VISIBLE : View.GONE);
        }
    }

    /**
     * Переключение 3-й колонки: при выборе «Трансляция экрана» скрываем выбор приложения и PiP, показываем подсказку IP
     */
    private void updateThirdSourceUi(int source) {
        boolean isApp = source == DesktopCardSettings.THIRD_SOURCE_APP;
        boolean cast = source == DesktopCardSettings.THIRD_SOURCE_CAST;
        boolean tech = source == DesktopCardSettings.THIRD_SOURCE_TECH;
        if (layoutThirdPipApp != null) {
            layoutThirdPipApp.setVisibility(isApp ? View.VISIBLE : View.GONE);
        }
        if (layoutThirdPipSwitch != null) {
            layoutThirdPipSwitch.setVisibility(isApp ? View.VISIBLE : View.GONE);
        }
        if (textThirdCastHint != null) {
            textThirdCastHint.setVisibility((cast || tech) ? View.VISIBLE : View.GONE);
            if (cast) {
                textThirdCastHint.setText("Подключите телефон и головное устройство к одной точке доступа, затем запустите трансляцию с телефона на "
                        + cn.youth996.ui.core.CastReceiverManager.getLocalIp() + ":"
                        + cn.youth996.ui.core.CastReceiverManager.PORT
                        + " (через приложение OceanCast)");
            } else if (tech) {
                textThirdCastHint.setText("В 3-й колонке отображается окно техпанели BYD. Выбрать выводимые параметры и настроить размер можно в разделе «Окно техпанели BYD» ниже или кнопкой «Поля» в самом окне.");
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        // При первом показе и после возврата из системных настроек обновляем реальное состояние разрешений
        refreshPermissionSwitches();
        refreshSteeringWheelSection();
        refreshStatusbarCustomStatus();
        refreshTaskbarCustomStatus();
        refreshBarAlphaSeekbars();
        refreshScenariosSection();
    }

    @Override
    public void onDestroyView() {
        YouthAccessibilityService.stopLearnMode();
        super.onDestroyView();
    }

    /**
     * Синхронизация реального статуса переключателей ADB-авторизации и лаунчера по умолчанию
     */
    private void refreshPermissionSwitches() {
        if (getContext() == null) return;

        boolean adbAuthorized = isAdbAuthorized();
        if (adbAuthorized) {
            // Как только подтверждено полное действие прав — запоминаем состояние для восстановления после перезагрузки
            cn.youth996.ui.adb.AdbAuthorizationKeeper.setEnabled(requireContext(), true);
        }
        bindingPermissionSwitches = true;
        if (switchAdbAuthorized != null) {
            switchAdbAuthorized.setChecked(adbAuthorized);
        }
        if (textAdbStatus != null) {
            textAdbStatus.setText(adbAuthorized
                    ? "Разрешено: доступ к уведомлениям, спец. возможностям и др. активен"
                    : "Не разрешено — включите переключатель для автонастройки");
        }

        boolean defaultLauncher = isDefaultLauncher();
        if (switchDefaultLauncher != null) {
            switchDefaultLauncher.setChecked(defaultLauncher);
        }
        if (textHomeStatus != null) {
            textHomeStatus.setText(defaultLauncher
                    ? "Установлен как рабочий стол по умолчанию"
                    : "Не установлен — включите переключатель и выберите OceanLauncher");
        }

        // Доступ к уведомлениям: в эмуляторе/обычном Android можно включить вручную в системных настройках;
        // на ГУ обычно включается через ADB — здесь показываем статус и кнопку открытия настроек
        boolean notificationEnabled = isNotificationListenerEnabled();
        if (textNotificationStatus != null) {
            textNotificationStatus.setText(notificationEnabled
                    ? "Включено"
                    : "Выключено — нажмите для настройки (на ГУ можно выдать через ADB)");
        }
        bindingPermissionSwitches = false;
    }

    /** Проверяет, включён ли слушатель уведомлений */
    private boolean isNotificationListenerEnabled() {
        if (getContext() == null) {
            return false;
        }
        try {
            String flat = android.provider.Settings.Secure.getString(
                    requireContext().getContentResolver(),
                    "enabled_notification_listeners");
            return flat != null && flat.contains(requireContext().getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    /** Открывает системный экран настройки доступа к уведомлениям */
    private void openNotificationListenerSettings() {
        if (getContext() == null) {
            return;
        }
        try {
            Intent intent = new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(requireContext(),
                    "Не удалось открыть настройки — включите «Доступ к уведомлениям» вручную", Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Действуют ли все необходимые права ADB (запись настроек, оверлей, статистика, уведомления, Accessibility)
     */
    private boolean isAdbAuthorized() {
        if (getContext() == null) return false;
        Context context = requireContext();
        try {
            if (!Settings.System.canWrite(context)) {
                return false;
            }
            if (context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                    != PackageManager.PERMISSION_GRANTED) {
                return false;
            }

            AppOpsManager appOps = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps != null) {
                int uid = Process.myUid();
                String pkg = context.getPackageName();
                if (appOps.checkOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, pkg)
                        != AppOpsManager.MODE_ALLOWED) {
                    return false;
                }
                if (appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, uid, pkg)
                        != AppOpsManager.MODE_ALLOWED) {
                    return false;
                }
            }

            String listeners = Settings.Secure.getString(context.getContentResolver(),
                    "enabled_notification_listeners");
            if (listeners == null || !listeners.contains(context.getPackageName())) {
                return false;
            }

            String accessibility = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return accessibility != null
                    && accessibility.contains(context.getPackageName() + "/")
                    && accessibility.contains("YouthAccessibilityService");
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Является ли приложение лаунчером по умолчанию (HOME).
     *
     * На Android 10+ это управляется RoleManager — сначала проверяем роль;
     * только при недоступности переходим к разбору HOME Intent.
     */
    private boolean isDefaultLauncher() {
        if (getContext() == null) return false;
        Context context = requireContext();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                android.app.role.RoleManager roleManager =
                        (android.app.role.RoleManager) context.getSystemService(Context.ROLE_SERVICE);
                if (roleManager != null && roleManager.isRoleAvailable(
                        android.app.role.RoleManager.ROLE_HOME)) {
                    return roleManager.isRoleHeld(android.app.role.RoleManager.ROLE_HOME);
                }
            }
        } catch (Exception e) {
            android.util.Log.w("SettingsSystemFragment", "Ошибка проверки роли HOME: " + e.getMessage());
        }
        try {
            Intent homeIntent = new Intent(Intent.ACTION_MAIN);
            homeIntent.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo resolveInfo = context.getPackageManager()
                    .resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY);
            return resolveInfo != null
                    && resolveInfo.activityInfo != null
                    && context.getPackageName().equals(resolveInfo.activityInfo.packageName);
        } catch (Exception e) {
            return false;
        }
    }

    private void confirmRevokeAdbAuthorized() {
        if (getContext() == null) return;
        new android.app.AlertDialog.Builder(requireContext())
                .setTitle("Отключить доступ по ADB")
                .setMessage("Будут отозваны специальные разрешения (доступ к уведомлениям, спец. возможности, поверх окон и др.), выданные через ADB. "
                        + "Режим PiP и управление уведомлениями могут перестать работать.\n\nОтключить?")
                .setPositiveButton("Отозвать", (dialog, which) -> revokeAdbAuthorized())
                .setNegativeButton("Отмена", (dialog, which) -> refreshPermissionSwitches())
                .setOnCancelListener(dialog -> refreshPermissionSwitches())
                .show();
    }

    private void revokeAdbAuthorized() {
        if (getContext() == null) return;
        // Сначала очищаем флаг авторизации, чтобы наблюдатель настроек не вернул права обратно
        cn.youth996.ui.adb.AdbAuthorizationKeeper.setEnabled(requireContext(), false);
        String packageName = requireContext().getPackageName();
        new AdbProtocolClient(requireContext(), "127.0.0.1", 5555)
                .revokePermissions(packageName, new AdbProtocolClient.AdbCallback() {
                    @Override
                    public void onConnectionSuccess() {}

                    @Override
                    public void onConnectionFailed(String error) {
                        if (getActivity() == null) return;
                        requireActivity().runOnUiThread(() -> {
                            showResultDialog("Ошибка отзыва",
                                    "Не удалось подключиться к локальному ADB (127.0.0.1:5555):\n" + error
                                            + "\n\nУбедитесь, что на ГУ включена отладка по ADB.");
                        });
                    }

                    @Override
                    public void onCommandExecuted(boolean success, String output) {
                        if (getActivity() == null) return;
                        saveAdbNotificationAuthorized(requireContext(), false);
                        saveAdbAccessibilityAuthorized(requireContext(), false);
                        cn.youth996.ui.adb.AdbAuthorizationKeeper
                                .setEnabled(requireContext(), false);
                        requireActivity().runOnUiThread(() ->
                                showResultDialog("Отзыв выполнен", output));
                    }

                    @Override
                    public void onPermissionGranted() {}
                });
    }

    private void showResultDialog(String title, String message) {
        if (getContext() == null) return;
        new android.app.AlertDialog.Builder(requireContext())
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("ОК", (dialog, which) -> refreshPermissionSwitches())
                .setOnCancelListener(dialog -> refreshPermissionSwitches())
                .show();
    }

    private void confirmSwitchAwayFromHome() {
        if (getContext() == null) return;
        new android.app.AlertDialog.Builder(requireContext())
                .setTitle("Сменить рабочий стол по умолчанию")
                .setMessage("Рабочий стол по умолчанию меняется в системных настройках. Откройте настройки и выберите другой лаунчер.")
                .setPositiveButton("Настройки", (dialog, which) -> openHomeSettings())
                .setNegativeButton("Отмена", (dialog, which) -> refreshPermissionSwitches())
                .setOnCancelListener(dialog -> refreshPermissionSwitches())
                .show();
    }

    /**
     * Открытие страницы переключателя ADB на ГУ BYD.
     * <p>
     * Эта системная страница не экспортирована и при открытии проверяет IS_VERIFY в shared_prefs.
     * Последовательность: запись IS_VERIFY=1 -> завершение процесса dev-инструментов -> запуск ->
     * клик через Accessibility по пункту «LOG控制/测试工具», далее пользователь включает переключатель сам.
     */
    private void wakeAdbPage() {
        if (getContext() == null) return;
        final Context context = requireContext();
        Toast.makeText(context, "Открытие настроек ADB…", Toast.LENGTH_SHORT).show();

        writeDevToolsVerifyFlag(context);

        new Thread(() -> {
            killDevToolsProcessIfAdbReady(context);
            try {
                Thread.sleep(300);
            } catch (InterruptedException ignored) {
            }
            if (getActivity() != null) {
                getActivity().runOnUiThread(() -> openDevToolsAndGuide(context));
            }
        }).start();
    }

    /** Запись флага проверки в сервис аккаунта BYD для пропуска сканирования QR-кода */
    private void writeDevToolsVerifyFlag(Context context) {
        try {
            Intent save = new Intent("byd.intent.action.SAVE_FILE");
            save.setPackage("com.byd.accountservice");
            save.putExtra("file_path", "/data/data/com.byd.byddevelopmenttools/shared_prefs/");
            save.putExtra("file_name", "com.byd.byddevelopmenttools.xml");
            save.putExtra("str_value", "<map><int name=\"IS_VERIFY\" value=\"1\" /></map>");
            context.sendBroadcast(save);
        } catch (Exception e) {
            Log.w("SettingsSystemFragment", "Не удалось записать флаг проверки DevTools: " + e.getMessage());
        }
    }

    /** При доступном локальном ADB убивает старый процесс dev-инструментов, чтобы он не читал кэш SharedPreferences */
    private void killDevToolsProcessIfAdbReady(Context context) {
        boolean reachable = false;
        try (java.net.Socket probe = new java.net.Socket()) {
            probe.connect(new java.net.InetSocketAddress("127.0.0.1", 5555), 400);
            reachable = true;
        } catch (Exception ignored) {
        }
        if (!reachable) return;

        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        try {
            new AdbProtocolClient(context, "127.0.0.1", 5555).executeShellCommands(
                    new String[]{"am kill com.byd.byddevelopmenttools"},
                    new AdbProtocolClient.AdbCallback() {
                        @Override
                        public void onConnectionSuccess() {
                        }

                        @Override
                        public void onConnectionFailed(String error) {
                            latch.countDown();
                        }

                        @Override
                        public void onCommandExecuted(boolean success, String output) {
                            latch.countDown();
                        }

                        @Override
                        public void onPermissionGranted() {
                        }
                    });
            latch.await(1200, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            Log.w("SettingsSystemFragment", "Не удалось завершить процесс DevTools: " + e.getMessage());
        }
    }

    private void openDevToolsAndGuide(Context context) {
        try {
            Intent devTools = new Intent("android.byd.intent.action.BYD_DEVELOPMENT_TOOLS");
            devTools.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(devTools);
        } catch (Exception e) {
            Log.w("SettingsSystemFragment", "Не удалось открыть DevTools: " + e.getMessage());
            dialAdbVerifyCode();
            return;
        }
        autoNavigateToAdbSwitch();
    }

    /** Открытие страницы «LOG控制/测试工具» через Accessibility; дальнейшие переключатели нажимает пользователь */
    private void autoNavigateToAdbSwitch() {
        final YouthAccessibilityService service = YouthAccessibilityService.getInstance();
        if (service == null) {
            if (getContext() != null) {
                Toast.makeText(requireContext(), "Нажмите «LOG控制/测试工具» для перехода к настройкам ADB",
                        Toast.LENGTH_LONG).show();
            }
            return;
        }
        new Thread(() -> {
            try {
                Thread.sleep(600);
                if (service.hasNodeText("LOG控制开关")) return;
                if (!clickByText(service, "LOG控制/测试工具", 16)) {
                    Log.w("SettingsSystemFragment", "Спец. возможности: не найден пункт DevTools");
                }
            } catch (InterruptedException ignored) {
            }
        }).start();
    }

    private boolean clickByText(YouthAccessibilityService service, String text, int attempts)
            throws InterruptedException {
        for (int i = 0; i < attempts; i++) {
            if (service.findAndClickNodeByText(text)) return true;
            Thread.sleep(300);
        }
        return false;
    }

    private void dialAdbVerifyCode() {
        try {
            Intent dial = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:*#91532547#*"));
            dial.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(dial);
        } catch (Exception e) {
            if (getContext() != null) {
                Toast.makeText(requireContext(), "Не поддерживается на этой модели авто — откройте DevTools вручную",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private void openHomeSettings() {
        if (getContext() == null) return;
        try {
            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
            } catch (Exception ignored) {
                Toast.makeText(requireContext(), "Не удалось открыть настройки — задайте рабочий стол вручную",
                        Toast.LENGTH_SHORT).show();
            }
        }
    }

    /**
     * Переключатели строки состояния и нижней панели управляют и столом, и глобальным оверлеем:
     * сохраняем состояние и синхронизируем службу GlobalBarService.
     */
    private void applyBarSwitch(boolean isChecked, String key) {
        if (prefs == null || getContext() == null) {
            return;
        }
        prefs.edit().putBoolean(key, isChecked).apply();
        cn.youth996.ui.service.GlobalBarService.sync(requireContext());
        if (isChecked && !Settings.canDrawOverlays(requireContext())) {
            Toast.makeText(requireContext(), "Включено; без разрешения «Поверх других окон» панель не отобразится в других приложениях",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void setupListeners() {
        if (switchShowStatusbar != null) {
            switchShowStatusbar.setOnCheckedChangeListener((buttonView, isChecked) ->
                    applyBarSwitch(isChecked, KEY_SHOW_STATUSBAR));
        }

        if (layoutStatusbarCustomize != null) {
            layoutStatusbarCustomize.setOnClickListener(v -> {
                if (getContext() == null) return;
                CardConfigDialogs.showStatusBarConfigDialog(requireContext(), () -> {
                    refreshStatusbarCustomStatus();
                    refreshBarAlphaSeekbars();
                });
            });
        }

        if (seekbarSystemStatusbarAlpha != null) {
            seekbarSystemStatusbarAlpha.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (textSystemStatusbarAlphaValue != null) {
                        textSystemStatusbarAlphaValue.setText(progress + "%");
                    }
                    if (fromUser && getContext() != null) {
                        StatusBarPreferences.setStatusBarAlphaPct(requireContext(), progress);
                        CardConfigDialogs.notifyCardsAndWidgetsChanged(requireContext());
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {
                    if (getContext() == null) return;
                    StatusBarPreferences.setStatusBarAlphaPct(requireContext(), seekBar.getProgress());
                    CardConfigDialogs.notifyCardsAndWidgetsChanged(requireContext());
                }
            });
        }

        if (layoutWakeAdbPage != null) {
            layoutWakeAdbPage.setOnClickListener(v -> wakeAdbPage());
        }

        if (layoutNotificationPermission != null) {
            layoutNotificationPermission.setOnClickListener(v -> openNotificationListenerSettings());
        }

        if (switchShowNavbar != null) {
            switchShowNavbar.setOnCheckedChangeListener((buttonView, isChecked) ->
                    applyBarSwitch(isChecked, KEY_SHOW_NAVBAR));
        }

        if (layoutTaskbarCustomize != null) {
            layoutTaskbarCustomize.setOnClickListener(v -> {
                if (getContext() == null) return;
                CardConfigDialogs.showTaskbarConfigDialog(requireContext(), this::refreshTaskbarCustomStatus);
            });
        }

        if (seekbarSystemTaskbarAlpha != null) {
            seekbarSystemTaskbarAlpha.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (textSystemTaskbarAlphaValue != null) {
                        textSystemTaskbarAlphaValue.setText(progress + "%");
                    }
                    if (fromUser && getContext() != null) {
                        StatusBarPreferences.setTaskbarAlphaPct(requireContext(), progress);
                        CardConfigDialogs.notifyCardsAndWidgetsChanged(requireContext());
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {
                    if (getContext() == null) return;
                    StatusBarPreferences.setTaskbarAlphaPct(requireContext(), seekBar.getProgress());
                    CardConfigDialogs.notifyCardsAndWidgetsChanged(requireContext());
                }
            });
        }

        if (switchKeepScreenOn != null) {
            switchKeepScreenOn.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (prefs != null) {
                    prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, isChecked).apply();
                }
            });
        }

        if (switchAdbAuthorized != null) {
            switchAdbAuthorized.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (bindingPermissionSwitches || getContext() == null) return;
                if (isChecked) {
                    if (isAdbAuthorized()) return;
                    // Тихая авторизация: подключаемся и выдаём права, всё пишем только в лог
                    executeAdbGrant();
                } else {
                    confirmRevokeAdbAuthorized();
                }
            });
        }

        if (switchDefaultLauncher != null) {
            switchDefaultLauncher.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (bindingPermissionSwitches || getContext() == null) return;
                if (isChecked) {
                    if (!isDefaultLauncher()) {
                        setAsHomeLauncher();
                    }
                } else {
                    if (isDefaultLauncher()) {
                        confirmSwitchAwayFromHome();
                    }
                }
            });
        }

        if (layoutFloatMapApp != null) {
            layoutFloatMapApp.setOnClickListener(v -> showMapAppPickerDialog());
        }

        if (layoutMusicApp != null) {
            layoutMusicApp.setOnClickListener(v -> showMusicAppPickerDialog());
        }

        if (switchMusicPipMode != null) {
            switchMusicPipMode.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (getContext() == null) return;
                DesktopCardSettings.setMusicPipMode(requireContext(), isChecked);
                updatePipCustomizeVisibility();
                applyCardPipSettings();
                if (isChecked && DesktopCardSettings.getMusicPackage(requireContext()).isEmpty()) {
                    Toast.makeText(requireContext(), "Сначала выберите музыкальное приложение по умолчанию",
                            Toast.LENGTH_SHORT).show();
                }
            });
        }

        if (switchOnlineLyrics != null) {
            switchOnlineLyrics.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (getContext() == null) return;
                DesktopCardSettings.setOnlineLyricsEnabled(requireContext(), isChecked);
                if (isChecked) {
                    // После включения сразу запрашиваем текст для текущего трека
                    MediaNotificationListenerService service =
                            MediaNotificationListenerService.getInstance();
                    if (service != null) {
                        service.requestOnlineLyricsRefresh();
                    }
                }
            });
        }

        if (switchMapPipMode != null) {
            switchMapPipMode.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (getContext() == null) return;
                FloatingWindowManager.setMapPipMode(requireContext(), isChecked);
                updatePipCustomizeVisibility();
                // При смене режима сначала закрываем плавающее окно, затем применяем режим PiP
                if (FloatingWindowManager.isAmapFloatShowing()) {
                    FloatingWindowManager.hideAmapFloatMap(requireContext());
                }
                applyCardPipSettings();
            });
        }

        if (radioGroupLayoutMode != null) {
            radioGroupLayoutMode.setOnCheckedChangeListener((group, checkedId) -> {
                if (getContext() == null) return;
                if (checkedId != R.id.radio_layout_two && checkedId != R.id.radio_layout_three) {
                    return;
                }
                int mode = checkedId == R.id.radio_layout_three
                        ? DesktopCardSettings.LAYOUT_THREE_COLUMN
                        : DesktopCardSettings.LAYOUT_TWO_COLUMN;
                updateLayoutModeUi(mode);
                if (DesktopCardSettings.getLayoutMode(requireContext()) != mode) {
                    DesktopCardSettings.setLayoutMode(requireContext(), mode);
                    applyCardPipSettings();
                }
            });
        }

        if (radioGroupThirdSource != null) {
            radioGroupThirdSource.setOnCheckedChangeListener((group, checkedId) -> {
                if (getContext() == null) return;
                int source;
                if (checkedId == R.id.radio_third_cast) {
                    source = DesktopCardSettings.THIRD_SOURCE_CAST;
                } else if (checkedId == R.id.radio_third_tech) {
                    source = DesktopCardSettings.THIRD_SOURCE_TECH;
                } else if (checkedId == R.id.radio_third_app) {
                    source = DesktopCardSettings.THIRD_SOURCE_APP;
                } else {
                    return;
                }
                updateThirdSourceUi(source);
                if (DesktopCardSettings.getThirdColumnSource(requireContext()) != source) {
                    DesktopCardSettings.setThirdColumnSource(requireContext(), source);
                    if (source == DesktopCardSettings.THIRD_SOURCE_TECH) {
                        TechPanelPreferences.setVisible(requireContext(), true);
                        if (switchTechPanelVisible != null) {
                            switchTechPanelVisible.setChecked(true);
                        }
                    }
                    applyCardPipSettings();
                }
            });
        }

        if (switchTechPanelVisible != null) {
            switchTechPanelVisible.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (getContext() == null) return;
                TechPanelPreferences.setVisible(requireContext(), isChecked);
                MainActivity activity = mainActivity();
                if (activity != null) {
                    activity.applyTechPanelCustomizeLive();
                }
            });
        }

        if (layoutTechPanelMetrics != null) {
            layoutTechPanelMetrics.setOnClickListener(v -> {
                if (getContext() == null) return;
                CardConfigDialogs.showMetricMultiPickerDialog(
                        requireContext(),
                        "Параметры техпанели BYD",
                        TechPanelPreferences.getSelectedMetrics(requireContext()),
                        0,
                        TechPanelPreferences.DEFAULT_METRICS,
                        selected -> {
                            TechPanelPreferences.setSelectedMetrics(requireContext(), selected);
                            refreshTechPanelStatus();
                            TechPanelWindowManager.get().rebuildTilesAndBind();
                        });
            });
        }

        if (layoutTechPanelCustomize != null) {
            layoutTechPanelCustomize.setOnClickListener(v -> showTechPanelCustomizeDialog());
        }

        if (layoutThirdPipApp != null) {
            layoutThirdPipApp.setOnClickListener(v -> showThirdPipAppPickerDialog());
        }

        if (switchThirdPipMode != null) {
            switchThirdPipMode.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (getContext() == null) return;
                if (isChecked && DesktopCardSettings.getThirdPipPackage(requireContext()).isEmpty()) {
                    buttonView.setChecked(false);
                    showThirdPipAppPickerDialog();
                    return;
                }
                DesktopCardSettings.setThirdPipMode(requireContext(), isChecked);
                applyCardPipSettings();
            });
        }

        if (layoutMapFloatCustomize != null) {
            layoutMapFloatCustomize.setOnClickListener(v -> showMapFloatCustomizeDialog());
        }

        if (layoutMusicCardCustomize != null) {
            layoutMusicCardCustomize.setOnClickListener(v -> showMusicCardCustomizeDialog());
        }

        if (layoutMapPipCustomize != null) {
            layoutMapPipCustomize.setOnClickListener(v -> showPipCustomizeDialog(true));
        }

        if (layoutMusicPipCustomize != null) {
            layoutMusicPipCustomize.setOnClickListener(v -> showPipCustomizeDialog(false));
        }

        if (switchSteeringEnabled != null) {
            switchSteeringEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (bindingPermissionSwitches || getContext() == null) return;
                SteeringWheelKeyPreferences.setEnabled(requireContext(), isChecked);
                refreshSteeringWheelSection();
            });
        }

        if (layoutRestartProcessRecovery != null) {
            layoutRestartProcessRecovery.setOnClickListener(v -> triggerManualProcessRestartRecovery());
        }

        if (layoutSteeringAddBinding != null) {
            layoutSteeringAddBinding.setOnClickListener(v -> showSteeringLearnDialog());
        }

        if (switchScenariosEnabled != null) {
            switchScenariosEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (bindingPermissionSwitches || getContext() == null) return;
                cn.youth996.ui.scenarios.ScenarioPreferences.setEngineEnabled(requireContext(), isChecked);
                cn.youth996.ui.scenarios.ScenarioEngine.get().reloadRules(requireContext(), null);
                refreshScenariosSection();
            });
        }

        if (layoutScenariosManage != null) {
            layoutScenariosManage.setOnClickListener(v -> {
                if (getContext() == null) return;
                cn.youth996.ui.scenarios.ScenarioDialogs.showScenariosDialog(
                        requireContext(), this::refreshScenariosSection);
            });
        }

        if (layoutScenariosPresets != null) {
            layoutScenariosPresets.setOnClickListener(v -> {
                if (getContext() == null) return;
                cn.youth996.ui.scenarios.ScenarioDialogs.showPresetsDialog(
                        requireContext(), this::refreshScenariosSection);
            });
        }
    }

    private void refreshScenariosSection() {
        if (getContext() == null) return;
        Context ctx = requireContext();
        bindingPermissionSwitches = true;
        if (switchScenariosEnabled != null) {
            switchScenariosEnabled.setChecked(
                    cn.youth996.ui.scenarios.ScenarioPreferences.isEngineEnabled(ctx));
        }
        bindingPermissionSwitches = false;
        if (textScenariosSummary != null) {
            textScenariosSummary.setText(
                    cn.youth996.ui.scenarios.ScenarioPreferences.getSummaryText(ctx));
        }
    }

    private void triggerManualProcessRestartRecovery() {
        if (getContext() == null) return;
        final Context appContext = requireContext().getApplicationContext();
        Toast.makeText(requireContext(),
                "Перезапуск процесса через ADB для восстановления спецвозможностей…",
                Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            boolean sent = cn.youth996.ui.adb.AdbAuthorizationKeeper
                    .triggerDetachedForceStopRecovery(appContext, true);
            if (!sent && getActivity() != null) {
                getActivity().runOnUiThread(() -> Toast.makeText(appContext,
                        "Не удалось подключиться к ADB (127.0.0.1:5555). Включите отладку по ADB.",
                        Toast.LENGTH_LONG).show());
            }
        }, "ManualAccProcessRestart").start();
    }

    /**
     * Уведомляем рабочий стол о применении новых настроек PiP для музыки и карты
     */
    private void applyCardPipSettings() {
        if (getActivity() instanceof cn.youth996.ui.core.MainActivity) {
            ((cn.youth996.ui.core.MainActivity) getActivity()).applyCardPipWindows();
        }
    }

    /**
     * Отображает выбранное приложение плавающей карты (иконка + пакет)
     */
    private void refreshFloatMapApp() {
        if (getContext() == null || textFloatMapPackage == null) return;

        String mapPackage = FloatingWindowManager.getMapPackage(requireContext());
        textFloatMapPackage.setText(mapPackage);

        if (imgFloatMapIcon != null) {
            try {
                PackageManager pm = requireContext().getPackageManager();
                imgFloatMapIcon.setImageDrawable(pm.getApplicationIcon(mapPackage));
            } catch (Exception e) {
                imgFloatMapIcon.setImageDrawable(null);
            }
        }
    }

    /**
     * Отображает выбранный музыкальный плеер по умолчанию (иконка + пакет)
     */
    private void refreshMusicApp() {
        if (getContext() == null || textMusicPackage == null) return;

        String musicPackage = DesktopCardSettings.getMusicPackage(requireContext());
        textMusicPackage.setText(musicPackage.isEmpty() ? "Не выбрано" : musicPackage);

        if (imgMusicIcon != null) {
            if (musicPackage.isEmpty()) {
                imgMusicIcon.setImageDrawable(null);
                return;
            }
            try {
                PackageManager pm = requireContext().getPackageManager();
                imgMusicIcon.setImageDrawable(pm.getApplicationIcon(musicPackage));
            } catch (Exception e) {
                imgMusicIcon.setImageDrawable(null);
            }
        }
    }

    private interface OnAppSelectedListener {
        void onAppSelected(String packageName);
    }

    /**
     * Диалог выбора установленного приложения для навигации / плавающей карты
     */
    private void showMapAppPickerDialog() {
        showAppPickerDialog("Выберите карту по умолчанию",
                FloatingWindowManager.getMapPackage(requireContext()),
                packageName -> {
                    FloatingWindowManager.setMapPackage(requireContext(), packageName);
                    refreshFloatMapApp();
                    // При включённом PiP карты сразу переключаемся на новое приложение
                    applyCardPipSettings();
                    Toast.makeText(requireContext(), "Карта по умолчанию: " + packageName,
                            Toast.LENGTH_SHORT).show();
                });
    }

    /**
     * Диалог выбора установленного приложения музыкального плеера
     */
    private void showMusicAppPickerDialog() {
        showAppPickerDialog("Выберите музыку по умолчанию",
                DesktopCardSettings.getMusicPackage(requireContext()),
                packageName -> {
                    DesktopCardSettings.setMusicPackage(requireContext(), packageName);
                    refreshMusicApp();
                    // При включённом PiP музыки сразу переключаемся на новое приложение
                    applyCardPipSettings();
                    Toast.makeText(requireContext(), "Музыка по умолчанию: " + packageName,
                            Toast.LENGTH_SHORT).show();
                });
    }

    /**
     * Диалог выбора приложения для 3-й колонки (центрального окна PiP)
     */
    private void showThirdPipAppPickerDialog() {
        showAppPickerDialog("Выберите приложение для средней панели (PiP)",
                DesktopCardSettings.getThirdPipPackage(requireContext()),
                packageName -> {
                    DesktopCardSettings.setThirdPipPackage(requireContext(), packageName);
                    DesktopCardSettings.setThirdPipMode(requireContext(), true);
                    if (switchThirdPipMode != null) {
                        switchThirdPipMode.setChecked(true);
                    }
                    refreshThirdPipApp();
                    applyCardPipSettings();
                });
    }

    /**
     * Отображает выбранное приложение 3-й колонки (иконка + название)
     */
    private void refreshThirdPipApp() {
        if (getContext() == null || textThirdPipPackage == null) return;

        String packageName = DesktopCardSettings.getThirdPipPackage(requireContext());
        if (packageName.isEmpty()) {
            textThirdPipPackage.setText("Не выбрано");
            if (imgThirdPipIcon != null) {
                imgThirdPipIcon.setImageDrawable(null);
            }
            return;
        }
        try {
            PackageManager pm = requireContext().getPackageManager();
            android.content.pm.ApplicationInfo info = pm.getApplicationInfo(packageName, 0);
            textThirdPipPackage.setText(pm.getApplicationLabel(info));
            if (imgThirdPipIcon != null) {
                imgThirdPipIcon.setImageDrawable(pm.getApplicationIcon(info));
            }
        } catch (Exception e) {
            textThirdPipPackage.setText(packageName);
            if (imgThirdPipIcon != null) {
                imgThirdPipIcon.setImageDrawable(null);
            }
        }
    }

    /**
     * Универсальный диалог выбора приложения
     */
    private void showAppPickerDialog(String title, String currentPackage,
                                     OnAppSelectedListener listener) {
        if (getContext() == null) return;

        PackageManager pm = requireContext().getPackageManager();
        Intent launcherIntent = new Intent(Intent.ACTION_MAIN);
        launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        java.util.List<android.content.pm.ResolveInfo> resolveInfos = pm.queryIntentActivities(launcherIntent, 0);

        java.util.List<android.content.pm.ResolveInfo> apps = new java.util.ArrayList<>();
        for (android.content.pm.ResolveInfo info : resolveInfos) {
            // Исключаем сами себя
            if (!info.activityInfo.packageName.equals(requireContext().getPackageName())) {
                apps.add(info);
            }
        }
        apps.sort((a, b) -> a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString()));

        int checkedIndex = -1;
        for (int i = 0; i < apps.size(); i++) {
            if (apps.get(i).activityInfo.packageName.equals(currentPackage)) {
                checkedIndex = i;
                break;
            }
        }

        android.widget.ArrayAdapter<android.content.pm.ResolveInfo> adapter =
            new android.widget.ArrayAdapter<android.content.pm.ResolveInfo>(requireContext(), R.layout.item_app_choice, apps) {
                @NonNull
                @Override
                public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                    View itemView = convertView;
                    if (itemView == null) {
                        itemView = LayoutInflater.from(getContext()).inflate(R.layout.item_app_choice, parent, false);
                    }
                    android.content.pm.ResolveInfo info = getItem(position);
                    if (info != null) {
                        ((ImageView) itemView.findViewById(R.id.img_app_icon)).setImageDrawable(info.loadIcon(pm));
                        ((TextView) itemView.findViewById(R.id.text_app_name)).setText(info.loadLabel(pm));
                        ((TextView) itemView.findViewById(R.id.text_app_package)).setText(info.activityInfo.packageName);
                    }
                    return itemView;
                }
            };

        new android.app.AlertDialog.Builder(requireContext())
            .setTitle(title)
            .setSingleChoiceItems(adapter, checkedIndex, (dialog, which) -> {
                String packageName = apps.get(which).activityInfo.packageName;
                listener.onAppSelected(packageName);
                dialog.dismiss();
            })
            .setNegativeButton("Отмена", null)
            .show();
    }

    /**
     * Тихая авторизация: подключение к локальному ADB и выдача прав без всплывающих окон;
     * ошибки только пишутся в лог, а переключатель возвращается к реальному состоянию.
     */
    private void executeAdbGrant() {
        if (getContext() == null) return;

        String packageName = requireContext().getPackageName();
        Log.i("SettingsSystemFragment", "Начало тихой авторизации ADB");
        AdbProtocolClient adbClient = new AdbProtocolClient(requireContext(), "127.0.0.1", 5555);
        adbClient.connectAndGrantPermission(packageName, new AdbProtocolClient.AdbCallback() {
            @Override
            public void onConnectionSuccess() {
                Log.i("SettingsSystemFragment", "ADB подключён, выдача разрешений");
            }

            @Override
            public void onConnectionFailed(String error) {
                Log.e("SettingsSystemFragment", "Ошибка подключения ADB: " + error);
                if (getActivity() == null) return;
                Context ctx = requireContext().getApplicationContext();
                if (cn.youth996.ui.adb.AdbAuthorizationKeeper.hasWriteSecureSettings(ctx)) {
                    new Thread(() -> {
                        cn.youth996.ui.adb.AdbAuthorizationKeeper.setEnabled(ctx, true);
                        cn.youth996.ui.adb.AdbAuthorizationKeeper.ensureNotificationListener(ctx);
                        cn.youth996.ui.adb.AdbAuthorizationKeeper.ensureAccessibility(ctx);
                        cn.youth996.ui.adb.AdbAuthorizationKeeper.forceRebindAccessibilityComponent(ctx, false);
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(() -> {
                                refreshPermissionSwitches();
                                refreshSteeringWheelSection();
                            });
                        }
                    }, "FallbackAccRestore").start();
                    return;
                }
                requireActivity().runOnUiThread(() -> {
                    Toast.makeText(requireContext(),
                            "Не удалось подключиться к ADB (127.0.0.1:5555). Включите отладку по ADB или разрешите службу в настройках.",
                            Toast.LENGTH_LONG).show();
                    refreshPermissionSwitches();
                });
            }

            @Override
            public void onCommandExecuted(boolean success, String output) {
                Log.i("SettingsSystemFragment", "Результат выдачи прав ADB success=" + success + "\n" + output);
                if (getActivity() == null) return;
                if (!success) {
                    requireActivity().runOnUiThread(() -> refreshPermissionSwitches());
                }
            }

            @Override
            public void onPermissionGranted() {
                Log.i("SettingsSystemFragment", "Авторизация ADB завершена");
                if (getActivity() == null) return;
                requireActivity().runOnUiThread(() -> {
                    // Сохраняем флаг ADB для автовосстановления прав и служб после перезагрузки
                    saveAdbNotificationAuthorized(requireContext(), true);
                    saveAdbAccessibilityAuthorized(requireContext(), true);
                    cn.youth996.ui.adb.AdbAuthorizationKeeper
                            .setEnabled(requireContext(), true);

                    refreshPermissionSwitches();

                    android.os.Handler mainHandler = new android.os.Handler(requireContext().getMainLooper());
                    mainHandler.postDelayed(() -> {
                        restartMusicListening();
                    }, 2000);
                });
            }
        });
    }

    // ==================== Настройка окна плавающей карты ====================

    /** Подпись строки «Настройка окна плавающей карты» (значения или «По умолчанию») */
    private void refreshMapFloatCustomizeStatus() {
        if (getContext() == null || textMapFloatCustomStatus == null) return;
        if (cn.youth996.ui.core.FloatingWindowManager.isMapCustomizeEnabled(requireContext())) {
            cn.youth996.ui.core.FloatingWindowManager.MapCustomize c =
                    cn.youth996.ui.core.FloatingWindowManager.getMapCustomize(requireContext());
            textMapFloatCustomStatus.setText("Вкл.: top=" + c.topDp + "dp  left=" + c.leftDp
                    + "dp  " + c.widthDp + "x" + c.heightDp + "dp");
        } else {
            textMapFloatCustomStatus.setText("Откл.: позиция по умолчанию, нажмите для настройки");
        }
    }

    // ==================== Настройка окна музыкальной карточки ====================

    /** Подпись строки «Настройка окна музыкальной карточки» */
    private void refreshMusicCardCustomizeStatus() {
        if (getContext() == null || textMusicCardCustomStatus == null) return;
        if (cn.youth996.ui.core.FloatingWindowManager.isMusicCustomizeEnabled(requireContext())) {
            cn.youth996.ui.core.FloatingWindowManager.MapCustomize c =
                    cn.youth996.ui.core.FloatingWindowManager.getMusicCustomize(requireContext());
            textMusicCardCustomStatus.setText("Вкл.: top=" + c.topDp + "dp  left=" + c.leftDp
                    + "dp  " + c.widthDp + "x" + c.heightDp + "dp");
        } else {
            textMusicCardCustomStatus.setText("Откл.: позиция по умолчанию (справа от карты)");
        }
    }

    /**
     * Диалог настройки окна музыкальной карточки.
     * Использует общую разметку и логику диалога настройки карты с другими источниками и значениями по умолчанию.
     */
    private void showMusicCardCustomizeDialog() {
        if (getContext() == null) return;
        final Context ctx = requireContext();
        final MainActivity activity = mainActivity();
        LayoutInflater inflater = LayoutInflater.from(ctx);
        View dialogView = inflater.inflate(R.layout.dialog_map_pip_customize, null);

        final boolean wasEnabled = FloatingWindowManager.isMusicCustomizeEnabled(ctx);
        final FloatingWindowManager.MapCustomize oldValue = FloatingWindowManager.getMusicCustomize(ctx);
        // Во время настроек плавающая карта была приостановлена — запоминаем состояние для восстановления после
        final boolean restoreFloatMap = floatMapWasShowingBeforeSettings();
        final boolean[] confirmed = {false};

        FloatingWindowManager.MapCustomize current = wasEnabled
                ? oldValue
                : FloatingWindowManager.getDefaultMusicCustomize(ctx);

        float density = ctx.getResources().getDisplayMetrics().density;
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        int screenWDp = Math.round(screenW / density);
        int screenHDp = Math.round(screenH / density);

        // Верхний предел left: «ширина экрана - мин. ширина (150dp) - 8dp» для возможности прижатия к правому краю
        int maxLeftForMusic = Math.max(200, screenWDp - 150 - 8);
        int maxTopForMusic = Math.max(200, screenHDp - 80 - 8);

        final int[] values = new int[] {
                clamp(current.topDp, 0, maxTopForMusic),
                clamp(current.leftDp, 8, maxLeftForMusic),
                clamp(current.widthDp, 150, 2000),
                clamp(current.heightDp, 80, 2000),
                clamp(current.cornerDp, 0, 60)
        };

        int[] step = new int[] { 2, 2, 2, 2, 2 };
        int[] min = new int[] { 0, 8, 150, 80, 0 };
        int[] max = new int[] { maxTopForMusic, maxLeftForMusic, 2000, 2000, 60 };
        int[] ids = new int[] {
                R.id.stepper_top, R.id.stepper_left, R.id.stepper_width,
                R.id.stepper_height, R.id.stepper_corner
        };

        final View musicCard = activity != null
                ? activity.findViewById(R.id.music_player_card) : null;

        // Координаты карточки музыки заданы относительно контейнера стола, а рамка использует экранные координаты;
        // сохраняем смещение и размеры контейнера для точного совпадения рамки с реальной карточкой.
        final int[] parentBox = new int[4];
        parentBox[2] = ctx.getResources().getDisplayMetrics().widthPixels;
        parentBox[3] = ctx.getResources().getDisplayMetrics().heightPixels;
        if (musicCard != null && musicCard.getParent() instanceof View) {
            View parent = (View) musicCard.getParent();
            int[] loc = new int[2];
            parent.getLocationOnScreen(loc);
            parentBox[0] = loc[0];
            parentBox[1] = loc[1];
            parentBox[2] = parent.getWidth();
            parentBox[3] = parent.getHeight();
        }

        // Калибруем смещение по реальным экранным координатам карточки как якорю,
        // чтобы при открытии панели рамка точно совпадала с карточкой и далее двигалась синхронно.
        final int[] baseValues = values.clone();
        final int[] baseFormula = FloatingWindowManager.getMusicCardRect(ctx, toCustomize(baseValues));
        baseFormula[0] += parentBox[0];
        baseFormula[1] += parentBox[1];
        int dx = 0, dy = 0, dw = 0, dh = 0;
        if (musicCard != null && musicCard.getWidth() > 0 && musicCard.getHeight() > 0) {
            int[] loc = new int[2];
            musicCard.getLocationOnScreen(loc);
            dx = loc[0] - baseFormula[0];
            dy = loc[1] - baseFormula[1];
            dw = musicCard.getWidth() - baseFormula[2];
            dh = musicCard.getHeight() - baseFormula[3];
        }
        final int offsetX = dx, offsetY = dy, offsetW = dw, offsetH = dh;

        // Фон карточки прозрачный, видимая область втянута внутрь на 16dp padding,
        // поэтому сжимаем рамку на отступы для точного совпадения с видимым прямоугольником.
        final int padLeft = musicCard != null ? musicCard.getPaddingLeft() : 0;
        final int padTop = musicCard != null ? musicCard.getPaddingTop() : 0;
        final int padRight = musicCard != null ? musicCard.getPaddingRight() : 0;
        final int padBottom = musicCard != null ? musicCard.getPaddingBottom() : 0;

        // Рамка заменяет реальную карточку: при настройке двигаем только рамку
        final BorderOverlay overlay = createBorderOverlayDialog(dialogView, "Настройка окна музыкальной карточки");
        final float densityForBorder = ctx.getResources().getDisplayMetrics().density;
        Runnable applyLive = () -> {
            int[] rect = FloatingWindowManager.getMusicCardRect(ctx, toCustomize(values));
            // Переводим в экранные координаты с калибровочным смещением
            rect[0] += parentBox[0] + offsetX;
            rect[1] += parentBox[1] + offsetY;
            rect[2] = Math.max(1, rect[2] + offsetW);
            rect[3] = Math.max(1, rect[3] + offsetH);
            // Сжимаем до реально видимой области карточки (без padding)
            rect[0] += padLeft;
            rect[1] += padTop;
            rect[2] = Math.max(1, rect[2] - padLeft - padRight);
            rect[3] = Math.max(1, rect[3] - padTop - padBottom);
            // Пересечение с видимой областью родительского контейнера (карточка обрезается границами стола)
            if (parentBox[2] > 0 && parentBox[3] > 0) {
                int left = Math.max(rect[0], parentBox[0]);
                int top = Math.max(rect[1], parentBox[1]);
                int right = Math.min(rect[0] + rect[2], parentBox[0] + parentBox[2]);
                int bottom = Math.min(rect[1] + rect[3], parentBox[1] + parentBox[3]);
                rect[0] = left;
                rect[1] = top;
                rect[2] = Math.max(1, right - left);
                rect[3] = Math.max(1, bottom - top);
            }
            overlay.updateBorder(rect, values[4], densityForBorder);
        };

        for (int i = 0; i < ids.length; i++) {
            LinearLayout stepper = dialogView.findViewById(ids[i]);
            bindStepperEditText(stepper, values, i, step[i], min[i], max[i], applyLive);
        }

        // На время настройки скрываем реальную карточку, оставляя только рамку
        final int previousVisibility = musicCard != null
                ? musicCard.getVisibility() : View.VISIBLE;
        if (musicCard != null) {
            musicCard.setVisibility(View.INVISIBLE);
        }

        dismissSettingsDialog();
        applyLive.run();

        overlay.dialog.setOnDismissListener(d -> {
            if (!confirmed[0]) {
                // Отмена: возвращаем прежнюю конфигурацию и восстанавливаем карточку на столе
                FloatingWindowManager.setMusicCustomize(ctx,
                        new FloatingWindowManager.MapCustomize(wasEnabled,
                                oldValue.topDp, oldValue.leftDp, oldValue.widthDp,
                                oldValue.heightDp, oldValue.cornerDp));
                if (activity != null) {
                    activity.restoreDesktopWindowsAfterCustomize();
                    activity.applyMusicCardCustomize();
                }
                if (musicCard != null) {
                    musicCard.setVisibility(previousVisibility);
                }
            }
            if (restoreFloatMap) {
                FloatingWindowManager.showAmapFloatMap(ctx);
            }
            refreshMusicCardCustomizeStatus();
        });

        dialogView.findViewById(R.id.btn_cancel).setOnClickListener(v -> overlay.dialog.dismiss());

        dialogView.findViewById(R.id.btn_reset).setOnClickListener(v -> {
            FloatingWindowManager.MapCustomize def =
                    FloatingWindowManager.getDefaultMusicCustomize(ctx);
            values[0] = clamp(def.topDp, 0, maxTopForMusic);
            values[1] = clamp(def.leftDp, 8, maxLeftForMusic);
            values[2] = clamp(def.widthDp, 150, 2000);
            values[3] = clamp(def.heightDp, 80, 2000);
            values[4] = clamp(def.cornerDp, 0, 60);
            // Синхронизируем отображение всех степперов (setText вызывает TextWatcher, это идемпотентно)
            for (int i = 0; i < ids.length; i++) {
                LinearLayout stepper = dialogView.findViewById(ids[i]);
                EditText edit = stepper.findViewById(R.id.text_value);
                edit.setText(String.valueOf(values[i]));
            }
            applyLive.run();
        });

        dialogView.findViewById(R.id.btn_ok).setOnClickListener(v -> {
            confirmed[0] = true;
            FloatingWindowManager.setMusicCustomize(ctx, toCustomize(values));
            if (activity != null) {
                if (previousVisibility == View.VISIBLE) {
                    // Если до настройки отображалась — открываем заново с новыми параметрами
                    activity.applyMusicCardCustomizeLive();
                } else if (musicCard != null) {
                    // Если до настройки была скрыта — оставляем скрытой
                    musicCard.setVisibility(previousVisibility);
                }
            }
            refreshMusicCardCustomizeStatus();
            overlay.dialog.dismiss();
        });
    }

    private void refreshTechPanelStatus() {
        if (getContext() == null) return;
        Context ctx = requireContext();
        if (textTechPanelMetricsSummary != null) {
            int count = TechPanelPreferences.getSelectedMetrics(ctx).size();
            textTechPanelMetricsSummary.setText("Выбрано параметров: " + count);
        }
        if (textTechPanelCustomStatus != null) {
            if (TechPanelPreferences.isCustomizeEnabled(ctx)) {
                FloatingWindowManager.MapCustomize c = TechPanelPreferences.getCustomize(ctx);
                textTechPanelCustomStatus.setText("Вкл.: top=" + c.topDp + "dp  left=" + c.leftDp
                        + "dp  " + c.widthDp + "x" + c.heightDp + "dp");
            } else {
                textTechPanelCustomStatus.setText("По умолчанию: перетаскивается за заголовок и угол");
            }
        }
    }

    private void showTechPanelCustomizeDialog() {
        if (getContext() == null) return;
        final Context ctx = requireContext();
        final MainActivity activity = mainActivity();
        LayoutInflater inflater = LayoutInflater.from(ctx);
        View dialogView = inflater.inflate(R.layout.dialog_map_pip_customize, null);

        final boolean wasShowing = TechPanelWindowManager.get().isShowing();
        final boolean wasEnabled = TechPanelPreferences.isCustomizeEnabled(ctx);
        final FloatingWindowManager.MapCustomize oldValue = TechPanelPreferences.getCustomize(ctx);
        final boolean restoreFloatMap = floatMapWasShowingBeforeSettings();
        final boolean[] confirmed = {false};

        FloatingWindowManager.MapCustomize current = wasEnabled
                ? oldValue
                : TechPanelPreferences.getDefaultCustomize(ctx);

        float density = ctx.getResources().getDisplayMetrics().density;
        int screenWDp = Math.round(ctx.getResources().getDisplayMetrics().widthPixels / density);
        int screenHDp = Math.round(ctx.getResources().getDisplayMetrics().heightPixels / density);

        int maxLeft = Math.max(200, screenWDp - TechPanelPreferences.MIN_WIDTH_DP - 8);
        int maxTop = Math.max(200, screenHDp - TechPanelPreferences.MIN_HEIGHT_DP - 8);

        final int[] values = new int[] {
                clamp(current.topDp, 0, maxTop),
                clamp(current.leftDp, 0, maxLeft),
                clamp(current.widthDp, TechPanelPreferences.MIN_WIDTH_DP, 2000),
                clamp(current.heightDp, TechPanelPreferences.MIN_HEIGHT_DP, 2000),
                clamp(current.cornerDp, 0, 60)
        };

        int[] step = new int[] { 4, 4, 4, 4, 2 };
        int[] min = new int[] { 0, 0, TechPanelPreferences.MIN_WIDTH_DP, TechPanelPreferences.MIN_HEIGHT_DP, 0 };
        int[] max = new int[] { maxTop, maxLeft, 2000, 2000, 60 };
        int[] ids = new int[] {
                R.id.stepper_top, R.id.stepper_left, R.id.stepper_width,
                R.id.stepper_height, R.id.stepper_corner
        };

        final int[] containerBox = new int[] {
                0, 0,
                ctx.getResources().getDisplayMetrics().widthPixels,
                ctx.getResources().getDisplayMetrics().heightPixels
        };
        if (activity != null) {
            View container = activity.findViewById(R.id.desktop_container);
            if (container != null && container.getWidth() > 0 && container.getHeight() > 0) {
                int[] loc = new int[2];
                container.getLocationOnScreen(loc);
                containerBox[0] = loc[0];
                containerBox[1] = loc[1];
                containerBox[2] = container.getWidth();
                containerBox[3] = container.getHeight();
            }
        }

        final BorderOverlay overlay = createBorderOverlayDialog(dialogView, "Окно техпанели BYD");
        final float densityForBorder = density;
        Runnable applyLive = () -> {
            int[] rect = TechPanelPreferences.getWindowRectPx(ctx,
                    containerBox[2], containerBox[3], toCustomize(values));
            rect[0] += containerBox[0];
            rect[1] += containerBox[1];
            overlay.updateBorder(rect, values[4], densityForBorder);
        };

        for (int i = 0; i < ids.length; i++) {
            LinearLayout stepper = dialogView.findViewById(ids[i]);
            bindStepperEditText(stepper, values, i, step[i], min[i], max[i], applyLive);
        }

        if (wasShowing) {
            TechPanelWindowManager.get().hide();
        }

        dismissSettingsDialog();
        applyLive.run();

        overlay.dialog.setOnDismissListener(d -> {
            if (!confirmed[0]) {
                TechPanelPreferences.setCustomize(ctx,
                        new FloatingWindowManager.MapCustomize(wasEnabled,
                                oldValue.topDp, oldValue.leftDp, oldValue.widthDp,
                                oldValue.heightDp, oldValue.cornerDp));
                if (activity != null) {
                    activity.applyTechPanelCustomizeLive();
                }
            }
            if (restoreFloatMap) {
                FloatingWindowManager.showAmapFloatMap(ctx);
            }
            refreshTechPanelStatus();
        });

        dialogView.findViewById(R.id.btn_cancel).setOnClickListener(v -> overlay.dialog.dismiss());

        dialogView.findViewById(R.id.btn_reset).setOnClickListener(v -> {
            FloatingWindowManager.MapCustomize def = TechPanelPreferences.getDefaultCustomize(ctx);
            values[0] = clamp(def.topDp, 0, maxTop);
            values[1] = clamp(def.leftDp, 0, maxLeft);
            values[2] = clamp(def.widthDp, TechPanelPreferences.MIN_WIDTH_DP, 2000);
            values[3] = clamp(def.heightDp, TechPanelPreferences.MIN_HEIGHT_DP, 2000);
            values[4] = clamp(def.cornerDp, 0, 60);
            for (int i = 0; i < ids.length; i++) {
                LinearLayout stepper = dialogView.findViewById(ids[i]);
                EditText edit = stepper.findViewById(R.id.text_value);
                edit.setText(String.valueOf(values[i]));
            }
            applyLive.run();
        });

        dialogView.findViewById(R.id.btn_ok).setOnClickListener(v -> {
            confirmed[0] = true;
            TechPanelPreferences.setCustomize(ctx, toCustomize(values));
            TechPanelPreferences.setVisible(ctx, true);
            if (switchTechPanelVisible != null) {
                switchTechPanelVisible.setChecked(true);
            }
            if (activity != null) {
                activity.applyTechPanelCustomizeLive();
            }
            refreshTechPanelStatus();
            overlay.dialog.dismiss();
        });
    }

    // ==================== Настройка окон PiP (карта / музыка) ====================

    /** Подпись строки «Настройка окна PiP карты» */
    private void refreshMapPipCustomizeStatus() {
        if (getContext() == null || textMapPipCustomStatus == null) return;
        if (cn.youth996.ui.core.FloatingWindowManager.isMapPipCustomizeEnabled(requireContext())) {
            cn.youth996.ui.core.FloatingWindowManager.MapCustomize c =
                    cn.youth996.ui.core.FloatingWindowManager.getMapPipCustomize(requireContext());
            textMapPipCustomStatus.setText("Вкл.: left=" + c.leftDp + "dp  top=" + c.topDp
                    + "dp  " + c.widthDp + "x" + c.heightDp + "dp");
        } else {
            textMapPipCustomStatus.setText("Откл.: позиция и размер по умолчанию, нажмите для настройки");
        }
    }

    /** Подпись строки «Настройка окна PiP музыки» */
    private void refreshMusicPipCustomizeStatus() {
        if (getContext() == null || textMusicPipCustomStatus == null) return;
        if (cn.youth996.ui.core.FloatingWindowManager.isMusicPipCustomizeEnabled(requireContext())) {
            cn.youth996.ui.core.FloatingWindowManager.MapCustomize c =
                    cn.youth996.ui.core.FloatingWindowManager.getMusicPipCustomize(requireContext());
            textMusicPipCustomStatus.setText("Вкл.: left=" + c.leftDp + "dp  top=" + c.topDp
                    + "dp  " + c.widthDp + "x" + c.heightDp + "dp");
        } else {
            textMusicPipCustomStatus.setText("Откл.: позиция и размер по умолчанию, нажмите для настройки");
        }
    }

    /**
     * Диалог настройки окна PiP (общий для карты и музыки).
     * Во время настройки реальное окно PiP скрывается и заменяется контурной рамкой;
     * после ОК/Отмены окно открывается с актуальными параметрами (если было открыто ранее).
     */
    private void showPipCustomizeDialog(boolean map) {
        if (getContext() == null) return;
        final Context ctx = requireContext();
        final MainActivity activity = mainActivity();
        LayoutInflater inflater = LayoutInflater.from(ctx);
        View dialogView = inflater.inflate(R.layout.dialog_map_pip_customize, null);

        View cornerRow = dialogView.findViewById(R.id.row_corner);
        if (cornerRow != null) {
            cornerRow.setVisibility(View.GONE);
        }

        final String pipPackage = map
                ? FloatingWindowManager.getMapPackage(ctx)
                : DesktopCardSettings.getMusicPackage(ctx);
        final boolean wasShowing = pipPackage != null && !pipPackage.isEmpty()
                && cn.youth996.ui.core.PipDisplayManager.get().isShowing(pipPackage);

        final boolean wasEnabled = map
                ? FloatingWindowManager.isMapPipCustomizeEnabled(ctx)
                : FloatingWindowManager.isMusicPipCustomizeEnabled(ctx);
        final FloatingWindowManager.MapCustomize oldValue = map
                ? FloatingWindowManager.getMapPipCustomize(ctx)
                : FloatingWindowManager.getMusicPipCustomize(ctx);
        // Во время настроек плавающая карта была приостановлена — запоминаем состояние для восстановления после
        final boolean restoreFloatMap = floatMapWasShowingBeforeSettings();
        final boolean[] confirmed = {false};

        FloatingWindowManager.MapCustomize current;
        if (wasEnabled) {
            current = oldValue;
        } else {
            current = map
                    ? FloatingWindowManager.getDefaultMapPipCustomize(ctx)
                    : FloatingWindowManager.getDefaultMusicPipCustomize(ctx);
        }

        float density = ctx.getResources().getDisplayMetrics().density;
        int screenWDp = Math.round(
                ctx.getResources().getDisplayMetrics().widthPixels / density);
        int screenHDp = Math.round(
                ctx.getResources().getDisplayMetrics().heightPixels / density);

        int minWidth = map ? 200 : 150;
        int minHeight = map ? 150 : 80;
        int maxLeft = Math.max(200, screenWDp - minWidth - 8);
        int maxTop = Math.max(200, screenHDp - minHeight - 8);

        final int[] values = new int[] {
                clamp(current.topDp, 0, maxTop),
                clamp(current.leftDp, 0, maxLeft),
                clamp(current.widthDp, minWidth, 2000),
                clamp(current.heightDp, minHeight, 2000),
                16
        };

        int[] step = new int[] { 2, 2, 2, 2 };
        int[] min = new int[] { 0, 0, minWidth, minHeight };
        int[] max = new int[] { maxTop, maxLeft, 2000, 2000 };
        int[] ids = new int[] {
                R.id.stepper_top, R.id.stepper_left, R.id.stepper_width, R.id.stepper_height
        };

        // Карточка PiP вложена в контент Activity — берём его начало координат и размеры для обрезки
        final int[] contentBox = new int[] {
                0, 0,
                ctx.getResources().getDisplayMetrics().widthPixels,
                ctx.getResources().getDisplayMetrics().heightPixels
        };
        if (activity != null) {
            View content = activity.findViewById(android.R.id.content);
            if (content != null) {
                int[] loc = new int[2];
                content.getLocationOnScreen(loc);
                contentBox[0] = loc[0];
                contentBox[1] = loc[1];
                contentBox[2] = content.getWidth();
                contentBox[3] = content.getHeight();
            }
        }

        final BorderOverlay overlay = createBorderOverlayDialog(dialogView,
                map ? "Настройка окна карты (PiP)" : "Настройка окна музыки (PiP)");
        final float densityForBorder = density;

        // Рамка заменяет реальное окно PiP: обновляем только рамку
        Runnable applyLive = () -> {
            int[] rect = FloatingWindowManager.getPipRect(ctx, toCustomize(values));
            rect[0] += contentBox[0];
            rect[1] += contentBox[1];
            if (contentBox[2] > 0 && contentBox[3] > 0) {
                int left = Math.max(rect[0], contentBox[0]);
                int top = Math.max(rect[1], contentBox[1]);
                int right = Math.min(rect[0] + rect[2], contentBox[0] + contentBox[2]);
                int bottom = Math.min(rect[1] + rect[3], contentBox[1] + contentBox[3]);
                rect[0] = left;
                rect[1] = top;
                rect[2] = Math.max(1, right - left);
                rect[3] = Math.max(1, bottom - top);
            }
            overlay.updateBorder(rect, 16, densityForBorder);
        };

        for (int i = 0; i < ids.length; i++) {
            LinearLayout stepper = dialogView.findViewById(ids[i]);
            bindStepperEditText(stepper, values, i, step[i], min[i], max[i], applyLive);
        }

        // На время настройки скрываем реальное окно PiP
        if (wasShowing) {
            cn.youth996.ui.core.PipDisplayManager.get().hide(pipPackage);
        }

        dismissSettingsDialog();
        applyLive.run();

        overlay.dialog.setOnDismissListener(d -> {
            if (!confirmed[0]) {
                // Отмена: восстанавливаем прежнюю конфигурацию
                FloatingWindowManager.MapCustomize restore =
                        new FloatingWindowManager.MapCustomize(wasEnabled,
                                oldValue.topDp, oldValue.leftDp, oldValue.widthDp,
                                oldValue.heightDp, oldValue.cornerDp);
                if (map) {
                    FloatingWindowManager.setMapPipCustomize(ctx, restore);
                } else {
                    FloatingWindowManager.setMusicPipCustomize(ctx, restore);
                }
            }
            reopenPipWindow(activity, ctx, map, wasShowing, pipPackage);
            if (restoreFloatMap) {
                FloatingWindowManager.showAmapFloatMap(ctx);
            }
            refreshMapPipCustomizeStatus();
            refreshMusicPipCustomizeStatus();
        });

        dialogView.findViewById(R.id.btn_cancel).setOnClickListener(v -> overlay.dialog.dismiss());

        dialogView.findViewById(R.id.btn_reset).setOnClickListener(v -> {
            FloatingWindowManager.MapCustomize def = map
                    ? FloatingWindowManager.getDefaultMapPipCustomize(ctx)
                    : FloatingWindowManager.getDefaultMusicPipCustomize(ctx);
            values[0] = clamp(def.topDp, 0, maxTop);
            values[1] = clamp(def.leftDp, 0, maxLeft);
            values[2] = clamp(def.widthDp, minWidth, 2000);
            values[3] = clamp(def.heightDp, minHeight, 2000);
            for (int i = 0; i < ids.length; i++) {
                LinearLayout stepper = dialogView.findViewById(ids[i]);
                EditText edit = stepper.findViewById(R.id.text_value);
                edit.setText(String.valueOf(values[i]));
            }
            applyLive.run();
        });

        dialogView.findViewById(R.id.btn_ok).setOnClickListener(v -> {
            confirmed[0] = true;
            FloatingWindowManager.MapCustomize value = toCustomize(values);
            if (map) {
                FloatingWindowManager.setMapPipCustomize(ctx, value);
                refreshMapPipCustomizeStatus();
            } else {
                FloatingWindowManager.setMusicPipCustomize(ctx, value);
                refreshMusicPipCustomizeStatus();
            }
            overlay.dialog.dismiss();
        });
    }

    /**
     * После завершения настройки переоткрывает окно PiP по новым параметрам (если оно было открыто).
     */
    private void reopenPipWindow(MainActivity activity, Context ctx, boolean map,
                                 boolean wasShowing, String pipPackage) {
        if (activity == null || !wasShowing || pipPackage == null || pipPackage.isEmpty()) {
            return;
        }
        FloatingWindowManager.MapCustomize c = map
                ? FloatingWindowManager.getMapPipCustomize(ctx)
                : FloatingWindowManager.getMusicPipCustomize(ctx);
        int[] rect = FloatingWindowManager.getPipRect(ctx, c);
        cn.youth996.ui.core.PipDisplayManager.get()
                .show(activity, pipPackage, rect[0], rect[1], rect[2], rect[3]);
        activity.restoreDesktopWindowsAfterCustomize();
    }

    /**
     * Диалог настройки окна плавающей карты.
     * Скрывает реальную плавающую карту на время настройки и показывает точную рамку;
     * элементы управления размещены внутри рамки, чтобы не перекрывались картой.
     */
    private void showMapFloatCustomizeDialog() {
        if (getContext() == null) return;
        final Context ctx = requireContext();
        final MainActivity activity = mainActivity();
        LayoutInflater inflater = LayoutInflater.from(ctx);
        View dialogView = inflater.inflate(R.layout.dialog_map_pip_customize, null);

        final boolean wasEnabled = FloatingWindowManager.isMapCustomizeEnabled(ctx);
        // При открытии настроек плавающая карта ставится на паузу; учитываем исходную видимость,
        // Учитываем состояние карты до открытия настроек, чтобы не забыть вернуть её после окончания
        final boolean wasShowing = floatMapWasShowingBeforeSettings()
                || FloatingWindowManager.isAmapFloatShowing();
        final FloatingWindowManager.MapCustomize oldValue = FloatingWindowManager.getMapCustomize(ctx);
        final boolean[] confirmed = {false};

        // --- Текущие редактируемые значения (dp) ---
        FloatingWindowManager.MapCustomize current = wasEnabled
                ? oldValue
                : FloatingWindowManager.getDefaultCustomize(ctx);

        // Максимумы left/top считаются от ширины экрана (для большой панели мин. 200x150dp)
        int screenWMap = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenHMap = ctx.getResources().getDisplayMetrics().heightPixels;
        int densityMap = (int) ctx.getResources().getDisplayMetrics().density;
        int maxLeftForMap = Math.max(200, Math.round(screenWMap / (float) densityMap) - 200 - 8);
        int maxTopForMap = Math.max(200, Math.round(screenHMap / (float) densityMap) - 150 - 8);

        final int[] values = new int[] {
                clamp(current.topDp, 8, maxTopForMap),
                clamp(current.leftDp, 8, maxLeftForMap),
                clamp(current.widthDp, 200, 2000),
                clamp(current.heightDp, 150, 1200),
                clamp(current.cornerDp, 0, 60)
        };

        // --- Привязка 5 степперов (+/- и прямой ввод цифр) ---
        int[] step = new int[] { 2, 2, 2, 2, 2 };
        int[] min = new int[] { 8, 8, 200, 150, 0 };
        int[] max = new int[] { maxTopForMap, maxLeftForMap, 2000, 1200, 60 };
        int[] ids = new int[] {
                R.id.stepper_top, R.id.stepper_left, R.id.stepper_width,
                R.id.stepper_height, R.id.stepper_corner
        };

        // Рамка заменяет реальную карту: при изменении двигаем только рамку
        final BorderOverlay overlay = createBorderOverlayDialog(dialogView, "Настройка плавающего окна карты");
        final float densityForBorder = ctx.getResources().getDisplayMetrics().density;
        Runnable applyLive = () -> overlay.updateBorder(
                FloatingWindowManager.getMapFloatRect(ctx, toCustomize(values)),
                values[4], densityForBorder);

        for (int i = 0; i < ids.length; i++) {
            LinearLayout stepper = dialogView.findViewById(ids[i]);
            bindStepperEditText(stepper, values, i, step[i], min[i], max[i], applyLive);
        }

        // На время настройки скрываем плавающую карту, оставляя контурную рамку
        if (FloatingWindowManager.isAmapFloatShowing()) {
            FloatingWindowManager.hideAmapFloatMap(ctx);
        }

        dismissSettingsDialog();
        applyLive.run();

        overlay.dialog.setOnDismissListener(d -> {
            if (!confirmed[0]) {
                // Отмена: восстанавливаем прежнюю конфигурацию и открываем карту, если она была видна
                FloatingWindowManager.setMapCustomize(ctx,
                        new FloatingWindowManager.MapCustomize(wasEnabled,
                                oldValue.topDp, oldValue.leftDp, oldValue.widthDp,
                                oldValue.heightDp, oldValue.cornerDp));
                if (wasShowing) {
                    FloatingWindowManager.showAmapFloatMap(ctx);
                }
            }
            refreshMapFloatCustomizeStatus();
        });

        dialogView.findViewById(R.id.btn_cancel).setOnClickListener(v -> overlay.dialog.dismiss());

        // --- Нижние кнопки ---
        dialogView.findViewById(R.id.btn_reset).setOnClickListener(v -> {
            FloatingWindowManager.MapCustomize def =
                    FloatingWindowManager.getDefaultCustomize(ctx);
            values[0] = clamp(def.topDp, 8, maxTopForMap);
            values[1] = clamp(def.leftDp, 8, maxLeftForMap);
            values[2] = clamp(def.widthDp, 200, 2000);
            values[3] = clamp(def.heightDp, 150, 1200);
            values[4] = clamp(def.cornerDp, 0, 60);
            // Синхронизируем отображение всех степперов
            for (int i = 0; i < ids.length; i++) {
                LinearLayout stepper = dialogView.findViewById(ids[i]);
                EditText edit = stepper.findViewById(R.id.text_value);
                edit.setText(String.valueOf(values[i]));
            }
            applyLive.run();
        });

        dialogView.findViewById(R.id.btn_ok).setOnClickListener(v -> {
            confirmed[0] = true;
            FloatingWindowManager.setMapCustomize(ctx, toCustomize(values));
            refreshMapFloatCustomizeStatus();
            // Переоткрываем только если отображалась до настройки
            if (activity != null && wasShowing) {
                activity.applyMapFloatCustomizeLive();
            }
            overlay.dialog.dismiss();
        });
    }

    /**
     * Рамочная панель настройки:
     * полноэкранный прозрачный диалог с рамкой в точном месте и размере карты/карточки музыки,
     * элементы управления находятся внутри рамки и не перекрываются другими окнами.
     * При фокусе поля ввода системная клавиатура открывается поверх диалога.
     */
    private static final class BorderOverlay {
        android.app.Dialog dialog;
        FrameLayout borderFrame;
        View panel;

        /** Обновляет рамку по пиксельному прямоугольнику и скруглению */
        void updateBorder(int[] rect, int cornerDp, float density) {
            ViewGroup.LayoutParams raw = borderFrame.getLayoutParams();
            if (raw instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) raw;
                lp.width = Math.max(1, rect[2]);
                lp.height = Math.max(1, rect[3]);
                lp.leftMargin = rect[0];
                lp.topMargin = rect[1];
                borderFrame.setLayoutParams(lp);
            }
            // Ограничиваем ширину панели внутри рамки для удобства в сверхшироких окнах
            if (panel != null) {
                int innerAvailable = rect[2] - Math.round(24 * density);
                int panelWidth = Math.max(1,
                        Math.min(innerAvailable, Math.round(360 * density)));
                ViewGroup.LayoutParams panelLp = panel.getLayoutParams();
                if (panelLp != null) {
                    panelLp.width = panelWidth;
                    panel.setLayoutParams(panelLp);
                }
            }
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setColor(0x14FFFFFF);
            bg.setStroke(Math.max(2, Math.round(2 * density)), 0xFF00BCD4);
            bg.setCornerRadius(Math.max(0, cornerDp) * density);
            borderFrame.setBackground(bg);
        }
    }

    /**
     * Создаёт рамочный диалог настройки: полноэкранное прозрачное окно + рамка + встроенная панель.
     * Начальные размер/позиция 1px, затем обновляются вызовом {@link BorderOverlay#updateBorder}.
     */
    private BorderOverlay createBorderOverlayDialog(View panel, String title) {
        final Context ctx = requireContext();
        final float density = ctx.getResources().getDisplayMetrics().density;

        BorderOverlay overlay = new BorderOverlay();
        overlay.dialog = new android.app.Dialog(ctx, android.R.style.Theme_Translucent_NoTitleBar);

        FrameLayout root = new FrameLayout(ctx);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        overlay.dialog.setContentView(root);

        FrameLayout borderFrame = new FrameLayout(ctx);
        borderFrame.setClipChildren(false);
        overlay.borderFrame = borderFrame;
        root.addView(borderFrame, new FrameLayout.LayoutParams(1, 1));

        // Панель размещается внутри рамки со скроллом при переполнении
        ScrollView scroll = new ScrollView(ctx);
        scroll.setFillViewport(false);
        int innerPad = Math.round(12 * density);
        scroll.setPadding(innerPad, innerPad, innerPad, innerPad);
        scroll.setClipToPadding(false);
        borderFrame.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView titleView = panel.findViewById(R.id.text_customize_title);
        if (titleView != null) titleView.setText(title);
        // Сама рамка заменяет реальное окно, макет-превью больше не нужен
        View preview = panel.findViewById(R.id.preview_container);
        if (preview != null) preview.setVisibility(View.GONE);
        scroll.addView(panel, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        overlay.panel = panel;

        overlay.dialog.setCanceledOnTouchOutside(true);
        overlay.dialog.show();

        android.view.Window window = overlay.dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            // Полноэкранный режим с отрисовкой под строкой состояния для точного совпадения координат
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            window.getDecorView().setPadding(0, 0, 0, 0);
            // При появлении клавиатуры сдвигаем содержимое вверх, чтобы не перекрывать поля ввода
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED);

            android.view.WindowManager.LayoutParams lp = window.getAttributes();
            lp.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
            lp.x = 0;
            lp.y = 0;
            lp.width = android.view.WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = android.view.WindowManager.LayoutParams.MATCH_PARENT;
            window.setAttributes(lp);
            window.setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    android.view.WindowManager.LayoutParams.MATCH_PARENT);
        }
        return overlay;
    }

    /** Закрытие текущего диалога настроек для доступа к реальным окнам на столе без автовосстановления карты */
    private void dismissSettingsDialog() {
        if (getParentFragment() instanceof SettingsDialogFragment) {
            ((SettingsDialogFragment) getParentFragment()).dismissForCustomize();
        }
    }

    /** Была ли видна плавающая карта до открытия настроек */
    private boolean floatMapWasShowingBeforeSettings() {
        return getParentFragment() instanceof SettingsDialogFragment
                && ((SettingsDialogFragment) getParentFragment())
                        .wasFloatMapShowingBeforeSettings();
    }

    private MainActivity mainActivity() {
        return getActivity() instanceof MainActivity ? (MainActivity) getActivity() : null;
    }

    private static FloatingWindowManager.MapCustomize toCustomize(int[] values) {
        return new FloatingWindowManager.MapCustomize(true,
                values[0], values[1], values[2], values[3], values[4]);
    }

    private static int clamp(int v, int min, int max) {
        if (v < min) return min;
        if (v > max) return max;
        return v;
    }

    /**
     * Привязка степпера (layout_map_custom_stepper.xml).
     * Двусторонняя связь EditText и кнопок +/-:
     *   - Ввод -> обновление values[index] и вызов onChanged
     *   - Кнопки -> изменение values[index] -> обновление EditText (с защитой от цикла)
     *   - Потеря фокуса -> ограничение в [min, max]
     *
     * @param stepper   разметка степпера (btn_minus / text_value / btn_plus)
     * @param values    массив значений (изменяется на месте)
     * @param index     индекс в массиве для этого степпера
     * @param step      шаг кнопок +/-
     * @param min       минимально допустимое значение
     * @param max       максимально допустимое значение
     * @param onChanged колбэк при изменении значения
     */
    private static void bindStepperEditText(LinearLayout stepper,
                                            final int[] values, final int index,
                                            final int step, final int min, final int max,
                                            final Runnable onChanged) {
        final EditText edit = stepper.findViewById(R.id.text_value);
        ImageView btnMinus = stepper.findViewById(R.id.btn_minus);
        ImageView btnPlus = stepper.findViewById(R.id.btn_plus);

        // Флаг защиты от срабатывания TextWatcher при программной установке текста
        final boolean[] editingFromCode = new boolean[]{false};

        // Начальное значение
        edit.setText(String.valueOf(values[index]));

        btnMinus.setOnClickListener(v -> {
            values[index] = clamp(values[index] - step, min, max);
            editingFromCode[0] = true;
            edit.setText(String.valueOf(values[index]));
            editingFromCode[0] = false;
            edit.setSelection(edit.getText().length());
            onChanged.run();
        });
        btnPlus.setOnClickListener(v -> {
            values[index] = clamp(values[index] + step, min, max);
            editingFromCode[0] = true;
            edit.setText(String.valueOf(values[index]));
            editingFromCode[0] = false;
            edit.setSelection(edit.getText().length());
            onChanged.run();
        });

        edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (editingFromCode[0]) return;
                if (s.length() == 0) return; // Разрешаем временно пустое поле (дополнится при потере фокуса)
                try {
                    int parsed = Integer.parseInt(s.toString());
                    // Во время ввода не перезаписываем текст, чтобы промежуточные цифры (7, 71)
                    // не обрезались минимумом и не мешали набору 200..2000.
                    values[index] = clamp(parsed, min, max);
                    onChanged.run();
                } catch (NumberFormatException ignored) {
                }
            }
        });

        edit.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                // При потере фокуса ограничиваем диапазоном и заполняем пустое значение
                try {
                    int parsed = Integer.parseInt(edit.getText().toString());
                    values[index] = clamp(parsed, min, max);
                } catch (NumberFormatException e) {
                    values[index] = clamp(values[index], min, max);
                }
                editingFromCode[0] = true;
                edit.setText(String.valueOf(values[index]));
                editingFromCode[0] = false;
            }
        });
    }

    /**
     * Перезапуск слушателя музыки
     * Вызывается после выдачи прав ADB
     */
    private void restartMusicListening() {
        try {
            android.util.Log.i("SettingsSystemFragment", "═══════════════════════════════════════════════════════════");
            android.util.Log.i("SettingsSystemFragment", "[Перезапуск музыки] Перезапуск прослушивания музыки...");
            android.util.Log.i("SettingsSystemFragment", "═══════════════════════════════════════════════════════════");
            
            BootReceiver.requestNotificationListenerSetup(requireContext());
            
            android.os.Handler mainHandler = new android.os.Handler(requireContext().getMainLooper());
            mainHandler.postDelayed(() -> {
                try {
                    android.app.Activity activity = requireActivity();
                    if (activity instanceof cn.youth996.ui.core.MainActivity) {
                        cn.youth996.ui.core.MainActivity mainActivity = (cn.youth996.ui.core.MainActivity) activity;
                        mainActivity.restartMusicMonitoring();
                        android.util.Log.i("SettingsSystemFragment", "[Перезапуск музыки] Прослушивание музыки перезапущено");
                    } else {
                        android.util.Log.w("SettingsSystemFragment", "[Перезапуск музыки] Активный экран не MainActivity");
                    }
                } catch (Exception e) {
                    android.util.Log.e("SettingsSystemFragment", "[Перезапуск музыки] Ошибка перезапуска: " + e.getMessage());
                }
            }, 2000);
            
        } catch (Exception e) {
            android.util.Log.e("SettingsSystemFragment", "[Перезапуск музыки] Ошибка: " + e.getMessage());
        }
    }

    /**
     * Назначение лаунчером по умолчанию: сначала через локальный ADB, иначе открываем системные настройки
     */
    private void setAsHomeLauncher() {
        if (getContext() == null) return;
        // Псевдоним рабочего стола по умолчанию disabled (для обхода блокировки установщика BYD),
        // поэтому перед назначением включаем alias, иначе RoleManager/Intent его не найдёт.
        cn.youth996.ui.YouthApp.ensureHomeAliasEnabled(requireContext());
        String packageName = requireContext().getPackageName();
        String component = packageName + "/" + cn.youth996.ui.YouthApp.HOME_ALIAS;

        new AdbProtocolClient(requireContext(), "127.0.0.1", 5555)
                .executeShellCommands(new String[]{
                                // На Android 10+ лаунчер по умолчанию управляется ролью HOME
                                "cmd role add-role-holder --user 0 android.app.role.HOME " + packageName,
                                // Старый способ для совместимости: установка HOME Activity по умолчанию
                                "cmd package set-home-activity --user 0 " + component
                        },
                        new AdbProtocolClient.AdbCallback() {
                            @Override
                            public void onConnectionSuccess() {}

                            @Override
                            public void onConnectionFailed(String error) {
                                if (getActivity() == null) return;
                                requireActivity().runOnUiThread(this::stillNotDefaultHome);
                            }

                            @Override
                            public void onCommandExecuted(boolean success, String output) {
                                if (getActivity() == null) return;
                                requireActivity().runOnUiThread(this::stillNotDefaultHome);
                            }

                            private void stillNotDefaultHome() {
                                new android.os.Handler(requireContext().getMainLooper())
                                        .postDelayed(() -> {
                                            boolean ok = isDefaultLauncher();
                                            android.util.Log.i("SettingsSystemFragment",
                                                    "Результат установки рабочего стола по умолчанию: " + ok);
                                            if (ok) {
                                                refreshPermissionSwitches();
                                            } else {
                                                openHomeSettings();
                                            }
                                        }, 1200);
                            }

                            @Override
                            public void onPermissionGranted() {}
                        });
    }
    
    /**
     * Сохраняет флаг авторизации слушателя уведомлений через ADB
     * Используется для восстановления доступа к уведомлениям после перезагрузки
     */
    private void saveAdbNotificationAuthorized(Context context, boolean authorized) {
        if (context == null) return;
        try {
            SharedPreferences prefs = context.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE);
            prefs.edit().putBoolean("adb_notification_authorized", authorized).apply();
            android.util.Log.i("SettingsSystemFragment", "Сохранена отметка ADB-доступа к уведомлениям: " + authorized);
        } catch (Exception e) {
            android.util.Log.e("SettingsSystemFragment", "Ошибка сохранения отметки ADB-доступа к уведомлениям: " + e.getMessage());
        }
    }
    
    /**
     * Сохраняет флаг авторизации службы Accessibility через ADB
     * Используется для восстановления службы Accessibility после перезагрузки
     */
    private void saveAdbAccessibilityAuthorized(Context context, boolean authorized) {
        if (context == null) return;
        try {
            SharedPreferences prefs = context.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE);
            prefs.edit().putBoolean("adb_accessibility_authorized", authorized).apply();
            android.util.Log.i("SettingsSystemFragment", "Сохранена отметка ADB-доступа к спец. возможностям: " + authorized);
        } catch (Exception e) {
            android.util.Log.e("SettingsSystemFragment", "Ошибка сохранения отметки ADB-доступа к спец. возможностям: " + e.getMessage());
        }
    }

    // ==================== Переназначение кнопок руля ====================

    private void refreshSteeringWheelSection() {
        if (getContext() == null) return;
        Context ctx = requireContext();

        bindingPermissionSwitches = true;
        if (switchSteeringEnabled != null) {
            switchSteeringEnabled.setChecked(SteeringWheelKeyPreferences.isEnabled(ctx));
        }
        bindingPermissionSwitches = false;

        if (textSteeringServiceHint != null) {
            boolean serviceUp = YouthAccessibilityService.isServiceEnabled();
            if (!serviceUp) {
                if (!steeringAutoRestoreRequested
                        && !cn.youth996.ui.adb.AdbAuthorizationKeeper.isUserDisabled(ctx)
                        && cn.youth996.ui.adb.AdbAuthorizationKeeper.hasWriteSecureSettings(ctx)) {
                    steeringAutoRestoreRequested = true;
                    cn.youth996.ui.adb.AdbAuthorizationKeeper.ensureAccessibilityOnResume(ctx);
                    textSteeringServiceHint.postDelayed(() -> {
                        if (isAdded()) {
                            refreshSteeringWheelSection();
                        }
                    }, 1200L);
                }
                textSteeringServiceHint.setText(
                        "Служба спец. возможностей не запущена — включите «Доступ ADB» выше или нажмите здесь для открытия настроек");
                textSteeringServiceHint.setTextColor(ContextCompat.getColor(ctx, R.color.card_warning));
                textSteeringServiceHint.setOnClickListener(v -> {
                    try {
                        Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(ctx, "Откройте Настройки → Спец. возможности", Toast.LENGTH_SHORT).show();
                    }
                });
            } else if (SteeringWheelKeyPreferences.isBydMateSteeringServiceEnabled(ctx)) {
                textSteeringServiceHint.setOnClickListener(null);
                textSteeringServiceHint.setClickable(false);
                textSteeringServiceHint.setText(
                        "Служба активна. Включён BYDMate — не назначайте здесь те же кнопки");
                textSteeringServiceHint.setTextColor(ContextCompat.getColor(ctx, R.color.dark_tech_text_secondary));
            } else {
                textSteeringServiceHint.setOnClickListener(null);
                textSteeringServiceHint.setClickable(false);
                textSteeringServiceHint.setText(
                        "Служба спец. возможностей активна — перехват готов");
                textSteeringServiceHint.setTextColor(ContextCompat.getColor(ctx, R.color.dark_tech_accent));
            }
        }

        if (layoutSteeringBindingsList == null) return;
        layoutSteeringBindingsList.removeAllViews();

        java.util.List<SteeringWheelKeyPreferences.Binding> list =
                SteeringWheelKeyPreferences.getAllBindings(ctx);
        float density = ctx.getResources().getDisplayMetrics().density;
        if (list.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("Назначений пока нет — нажмите «Добавить / обучить кнопку»");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            empty.setTextColor(ContextCompat.getColor(ctx, R.color.dark_tech_text_secondary));
            empty.setPadding(0, Math.round(6 * density), 0, Math.round(8 * density));
            layoutSteeringBindingsList.addView(empty);
            return;
        }

        for (int i = 0; i < list.size(); i++) {
            final SteeringWheelKeyPreferences.Binding item = list.get(i);

            View divider = new View(ctx);
            LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 1);
            divider.setLayoutParams(divLp);
            divider.setBackgroundColor(ContextCompat.getColor(ctx, R.color.settings_divider));
            layoutSteeringBindingsList.addView(divider);

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            int padV = Math.round(10 * density);
            row.setPadding(0, padV, 0, padV);
            android.content.res.TypedArray ta = ctx.obtainStyledAttributes(
                    new int[]{android.R.attr.selectableItemBackground});
            row.setBackground(ta.getDrawable(0));
            ta.recycle();
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> showSteeringActionPickerDialog(item.keyCode));

            LinearLayout texts = new LinearLayout(ctx);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView title = new TextView(ctx);
            title.setText(SteeringWheelKeyPreferences.getKeyDisplayName(item.keyCode)
                    + " (код " + item.keyCode + ")");
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            title.setTextColor(ContextCompat.getColor(ctx, R.color.dark_tech_text));
            title.setTypeface(null, android.graphics.Typeface.BOLD);

            TextView sub = new TextView(ctx);
            sub.setText(SteeringWheelKeyPreferences.formatBindingSummary(item));
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            sub.setTextColor(ContextCompat.getColor(ctx, R.color.dark_tech_accent));
            sub.setPadding(0, Math.round(2 * density), 0, 0);

            texts.addView(title);
            texts.addView(sub);

            TextView btnDelete = new TextView(ctx);
            btnDelete.setText("Удалить");
            btnDelete.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            btnDelete.setTextColor(ContextCompat.getColor(ctx, R.color.card_error));
            int delPadH = Math.round(12 * density);
            int delPadV = Math.round(6 * density);
            btnDelete.setPadding(delPadH, delPadV, delPadH, delPadV);
            btnDelete.setOnClickListener(v -> {
                SteeringWheelKeyPreferences.removeBinding(ctx, item.keyCode);
                refreshSteeringWheelSection();
            });

            row.addView(texts);
            row.addView(btnDelete);
            layoutSteeringBindingsList.addView(row);
        }
    }

    private void showSteeringLearnDialog() {
        if (getContext() == null) return;
        Context ctx = requireContext();
        float density = ctx.getResources().getDisplayMetrics().density;

        TextView msg = new TextView(ctx);
        int padH = Math.round(24 * density);
        int padV = Math.round(16 * density);
        msg.setPadding(padH, padV, padH, padV);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        if (YouthAccessibilityService.isServiceEnabled()) {
            msg.setTextColor(ContextCompat.getColor(ctx, R.color.dark_tech_text));
            msg.setText("Нажмите нужную кнопку на руле автомобиля...\n\n"
                    + "Приложение определит её код (KeyEvent) без запуска штатного действия.");
        } else {
            msg.setTextColor(ContextCompat.getColor(ctx, R.color.card_warning));
            msg.setText("Служба спец. возможностей сейчас не активна — автоопределение с руля не сработает, пока не включён «Доступ ADB».\n\n"
                    + "Вы можете выбрать известный код BYD вручную.");
        }

        AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setTitle("Обучение кнопки руля")
                .setView(msg)
                .setNeutralButton("Выбрать код вручную", (d, w) -> {
                    YouthAccessibilityService.stopLearnMode();
                    showManualKeyCodeDialog();
                })
                .setNegativeButton("Отмена", null)
                .create();

        YouthAccessibilityService.startLearnMode((keyCode, assignable, displayName) -> {
            if (getContext() == null || !dialog.isShowing()) {
                return;
            }
            if (!assignable) {
                msg.setTextColor(ContextCompat.getColor(requireContext(), R.color.card_error));
                msg.setText("Кнопка «" + displayName + "» (код " + keyCode + ") защищена системой "
                        + "и не может быть переназначена.\n\nНажмите другую кнопку на руле.");
                return;
            }
            YouthAccessibilityService.stopLearnMode();
            dialog.dismiss();
            showSteeringActionPickerDialog(keyCode);
        });

        dialog.setOnDismissListener(d -> YouthAccessibilityService.stopLearnMode());
        dialog.show();
    }

    private void showManualKeyCodeDialog() {
        if (getContext() == null) return;
        Context ctx = requireContext();
        final int[] presets = SteeringWheelKeyPreferences.KNOWN_PRESET_KEYCODES;
        String[] labels = new String[presets.length + 1];
        for (int i = 0; i < presets.length; i++) {
            labels[i] = SteeringWheelKeyPreferences.getKeyDisplayName(presets[i])
                    + " (код " + presets[i] + ")";
        }
        labels[presets.length] = "Ввести числовой код вручную...";

        new AlertDialog.Builder(ctx)
                .setTitle("Выберите кнопку руля")
                .setItems(labels, (d, which) -> {
                    if (which < presets.length) {
                        showSteeringActionPickerDialog(presets[which]);
                    } else {
                        showCustomKeyCodeInputDialog();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showCustomKeyCodeInputDialog() {
        if (getContext() == null) return;
        Context ctx = requireContext();
        float density = ctx.getResources().getDisplayMetrics().density;
        final EditText input = new EditText(ctx);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setHint("Например, 351");
        int pad = Math.round(20 * density);
        FrameLayout wrapper = new FrameLayout(ctx);
        wrapper.setPadding(pad, Math.round(8 * density), pad, 0);
        wrapper.addView(input);

        new AlertDialog.Builder(ctx)
                .setTitle("Введите keyCode кнопки")
                .setView(wrapper)
                .setPositiveButton("Далее", (d, w) -> {
                    String raw = input.getText().toString().trim();
                    int code;
                    try {
                        code = Integer.parseInt(raw);
                    } catch (NumberFormatException e) {
                        Toast.makeText(ctx, "Введите корректное число", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!SteeringWheelKeyPreferences.isAssignableKeyCode(code)) {
                        Toast.makeText(ctx, "Код " + code + " защищён или недопустим", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    showSteeringActionPickerDialog(code);
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showSteeringActionPickerDialog(final int keyCode) {
        if (getContext() == null) return;
        final Context ctx = requireContext();
        final java.util.List<SteeringWheelKeyPreferences.ActionOption> options =
                SteeringWheelKeyPreferences.getActionOptions();
        final SteeringWheelKeyPreferences.Binding existing =
                SteeringWheelKeyPreferences.getBinding(ctx, keyCode);

        String[] items = new String[options.size()];
        int checked = -1;
        for (int i = 0; i < options.size(); i++) {
            items[i] = options.get(i).title;
            if (existing != null && options.get(i).id.equals(existing.action)) {
                checked = i;
            }
        }

        new AlertDialog.Builder(ctx)
                .setTitle(SteeringWheelKeyPreferences.getKeyDisplayName(keyCode) + " (код " + keyCode + ")")
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    final SteeringWheelKeyPreferences.ActionOption chosen = options.get(which);
                    dialog.dismiss();
                    if (chosen.requiresApp) {
                        String currentPkg = existing != null ? existing.packageName : "";
                        showAppPickerDialog(chosen.title, currentPkg, pkg -> {
                            String appLabel = resolveAppLabel(ctx, pkg);
                            SteeringWheelKeyPreferences.putBinding(ctx,
                                    new SteeringWheelKeyPreferences.Binding(
                                            keyCode, chosen.id, pkg, appLabel));
                            refreshSteeringWheelSection();
                            Toast.makeText(ctx, "Назначено: " + chosen.title + " (" + appLabel + ")",
                                    Toast.LENGTH_SHORT).show();
                        });
                    } else {
                        SteeringWheelKeyPreferences.putBinding(ctx,
                                new SteeringWheelKeyPreferences.Binding(
                                        keyCode, chosen.id, "", ""));
                        refreshSteeringWheelSection();
                        Toast.makeText(ctx, "Назначено: " + chosen.title,
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private String resolveAppLabel(Context ctx, String packageName) {
        try {
            PackageManager pm = ctx.getPackageManager();
            android.content.pm.ApplicationInfo info = pm.getApplicationInfo(packageName, 0);
            CharSequence label = pm.getApplicationLabel(info);
            if (label != null && label.length() > 0) {
                return label.toString();
            }
        } catch (Exception ignored) {
        }
        return packageName;
    }
}
