package cn.youth996.ui.service;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.Toast;

import java.io.InputStream;
import java.util.concurrent.CopyOnWriteArrayList;

import cn.youth996.ui.carcontrol.AcCoreBridge;
import cn.youth996.ui.core.SteeringWheelKeyPreferences;
import cn.youth996.ui.telemetry.BydFidCatalog;
import cn.youth996.ui.telemetry.BydTelemetryManager;
import cn.youth996.ui.telemetry.BydVehicleSnapshot;

/**
 * Единый контроллер всплывающих окон быстрого управления (Климат и Обогрев сидений).
 * Работает как при активном рабочем столе, так и поверх сторонних приложений,
 * а также перехватывает контекстное управление с кнопок руля (треки / громкость).
 */
public final class QuickControlOverlayManager implements BydTelemetryManager.TelemetryListener {

    private static final String TAG = "QuickControlOverlay";

    public static final int CONTROL_VOLUME_UP = 1;
    public static final int CONTROL_VOLUME_DOWN = 2;
    public static final int CONTROL_MEDIA_NEXT = 3;
    public static final int CONTROL_MEDIA_PREV = 4;

    private static final int MIN_TEMP = 17;
    private static final int MAX_TEMP = 33;
    private static final long COMMAND_COOLDOWN_MS = 2_500L;
    private static final long SEAT_REPEAT_DEBOUNCE_MS = 90L;
    private static final long CLIMATE_REPEAT_DEBOUNCE_MS = 65L;

    public interface SeatStateListener {
        void onSeatHeatingChanged(int driverStage, int passengerStage);
    }

    private static QuickControlOverlayManager instance;

    public static synchronized QuickControlOverlayManager get() {
        if (instance == null) {
            instance = new QuickControlOverlayManager();
        }
        return instance;
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<SeatStateListener> seatListeners = new CopyOnWriteArrayList<>();

    private Context appContext;
    private ClimatePopup climatePopup;
    private SeatHeatingPopup seatHeatingPopup;

    // Климат
    private volatile boolean isAcOn;
    private volatile int currentTemp = 26;
    private volatile int windLevel;
    private volatile int airDirection;
    private volatile boolean isFrontDefrostOn;
    private volatile boolean isRearDefrostOn;
    private volatile long acCooldownUntil;

    // Обогрев сидений (0 = Выкл, 1 = 1 стадия, 2 = 2 стадия)
    private volatile int driverSeatStage;
    private volatile int passengerSeatStage;
    private volatile long driverCooldownUntil;
    private volatile long passengerCooldownUntil;

    private volatile boolean telemetryListenerRegistered;
    private volatile long lastPopupKeyHandledAt;

    private QuickControlOverlayManager() {
    }

    public void addSeatStateListener(SeatStateListener listener) {
        if (listener != null) {
            seatListeners.addIfAbsent(listener);
            listener.onSeatHeatingChanged(driverSeatStage, passengerSeatStage);
        }
    }

    public void removeSeatStateListener(SeatStateListener listener) {
        if (listener != null) {
            seatListeners.remove(listener);
        }
    }

    public boolean isAnySeatHeatingActive() {
        return driverSeatStage > 0 || passengerSeatStage > 0;
    }

    public int getDriverSeatStage() {
        return driverSeatStage;
    }

    public int getPassengerSeatStage() {
        return passengerSeatStage;
    }

    public void setSeatHeatingStage(Context ctx, boolean driver, int stage) {
        if (ctx != null) {
            ensureInit(ctx);
        }
        sendSeatStageCommand(driver ? SeatHeatingPopup.SEAT_DRIVER : SeatHeatingPopup.SEAT_PASSENGER, stage);
    }

    public void syncAcStateFromHost(AcCoreBridge.AcState state) {
        if (state == null) {
            return;
        }
        if (System.currentTimeMillis() < acCooldownUntil) {
            return;
        }
        if (state.power >= 0) {
            isAcOn = state.power != 0;
        }
        if (state.temp >= MIN_TEMP && state.temp <= MAX_TEMP) {
            currentTemp = state.temp;
        }
        if (state.wind >= 0) {
            windLevel = state.wind;
        }
        if (state.mode >= 0) {
            airDirection = state.mode % 8;
        }
        if (state.frontDefrost >= 0) {
            isFrontDefrostOn = state.frontDefrost != 0;
        }
        if (state.rearDefrost >= 0) {
            isRearDefrostOn = state.rearDefrost != 0;
        }
        if (climatePopup != null && climatePopup.isShown()) {
            mainHandler.post(() -> {
                if (climatePopup != null) {
                    climatePopup.refresh();
                }
            });
        }
    }

    public boolean isClimateShown() {
        return climatePopup != null && climatePopup.isShown();
    }

    public boolean isSeatHeatingShown() {
        return seatHeatingPopup != null && seatHeatingPopup.isShown();
    }

    public boolean isAnyPopupShown() {
        return isClimateShown() || isSeatHeatingShown();
    }

    public void toggleClimate(Context ctx) {
        if (ctx == null) {
            return;
        }
        ensureInit(ctx);
        mainHandler.post(() -> {
            if (isClimateShown()) {
                climatePopup.hide();
            } else {
                hideSeatHeatingInternal();
                ensureClimatePopup().show();
            }
        });
    }

    public void toggleSeatHeating(Context ctx) {
        if (ctx == null) {
            return;
        }
        ensureInit(ctx);
        mainHandler.post(() -> {
            if (isSeatHeatingShown()) {
                seatHeatingPopup.hide();
            } else {
                hideClimateInternal();
                ensureSeatHeatingPopup().show();
            }
        });
    }

    public void hideAll() {
        mainHandler.post(() -> {
            hideClimateInternal();
            hideSeatHeatingInternal();
        });
    }

    /**
     * Проверяет, перехватывается ли данная клавиша активным всплывающим окном.
     */
    public boolean isPopupControlKey(Context ctx, int keyCode) {
        if (!isAnyPopupShown()) {
            return false;
        }
        return resolvePopupControl(ctx, keyCode) != 0;
    }

    /**
     * Вызывается из YouthAccessibilityService (глобально) или из fallback Activity.dispatchKeyEvent.
     * Возвращает CONTROL_* или 0, если клавиша не относится к управлению окном.
     */
    public int resolvePopupControl(Context ctx, KeyEvent event) {
        if (event == null) {
            return 0;
        }
        return resolvePopupControl(ctx, event.getKeyCode(), event.getScanCode());
    }

    public int resolvePopupControl(Context ctx, int keyCode) {
        return resolvePopupControl(ctx, keyCode, 0);
    }

    public int resolvePopupControl(Context ctx, int keyCode, int scanCode) {
        if (SteeringWheelKeyPreferences.isVolumeUpKey(keyCode, scanCode)) {
            return CONTROL_VOLUME_UP;
        }
        if (SteeringWheelKeyPreferences.isVolumeDownKey(keyCode, scanCode)) {
            return CONTROL_VOLUME_DOWN;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) {
            return CONTROL_MEDIA_NEXT;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
            return CONTROL_MEDIA_PREV;
        }
        if (ctx != null) {
            SteeringWheelKeyPreferences.Binding binding =
                    SteeringWheelKeyPreferences.getBinding(ctx, keyCode);
            if (binding != null) {
                if (SteeringWheelKeyPreferences.ACTION_MEDIA_NEXT.equals(binding.action)) {
                    return CONTROL_MEDIA_NEXT;
                }
                if (SteeringWheelKeyPreferences.ACTION_MEDIA_PREV.equals(binding.action)) {
                    return CONTROL_MEDIA_PREV;
                }
            }
        }
        return 0;
    }

    public void handlePopupControl(Context ctx, final int control) {
        if (ctx != null) {
            ensureInit(ctx);
        }
        mainHandler.post(() -> handlePopupControlOnUi(control));
    }

    /** Fallback для MainActivity.dispatchKeyEvent, если служба спецвозможностей неактивна. */
    public boolean handleFallbackKeyEvent(Context ctx, KeyEvent event) {
        if (event == null || !isAnyPopupShown()) {
            return false;
        }
        int control = resolvePopupControl(ctx, event);
        if (control == 0) {
            return false;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (!shouldThrottlePopupDown(event.getRepeatCount())) {
                handlePopupControl(ctx, control);
            }
        }
        return true;
    }

    public boolean shouldThrottlePopupDown(int repeatCount) {
        long now = System.currentTimeMillis();
        if (isSeatHeatingShown()) {
            if (repeatCount > 0 || now - lastPopupKeyHandledAt < SEAT_REPEAT_DEBOUNCE_MS) {
                return true;
            }
        } else if (now - lastPopupKeyHandledAt < CLIMATE_REPEAT_DEBOUNCE_MS) {
            return true;
        }
        lastPopupKeyHandledAt = now;
        return false;
    }

    private void handlePopupControlOnUi(int control) {
        if (isClimateShown()) {
            Log.i(TAG, "[Климат] Команда руля control=" + control);
            switch (control) {
                case CONTROL_VOLUME_UP:
                    climatePopup.stepTemp(1);
                    break;
                case CONTROL_VOLUME_DOWN:
                    climatePopup.stepTemp(-1);
                    break;
                case CONTROL_MEDIA_NEXT:
                    climatePopup.stepWind(1);
                    break;
                case CONTROL_MEDIA_PREV:
                    climatePopup.stepWind(-1);
                    break;
                default:
                    break;
            }
        } else if (isSeatHeatingShown()) {
            Log.i(TAG, "[Обогрев] Команда руля control=" + control);
            switch (control) {
                case CONTROL_MEDIA_NEXT:
                case CONTROL_MEDIA_PREV:
                    seatHeatingPopup.switchSeatFocus();
                    break;
                case CONTROL_VOLUME_UP:
                    seatHeatingPopup.cycleSelectedSeatHeating(1);
                    break;
                case CONTROL_VOLUME_DOWN:
                    seatHeatingPopup.cycleSelectedSeatHeating(-1);
                    break;
                default:
                    break;
            }
        }
    }

    private void ensureInit(Context ctx) {
        if (appContext == null) {
            appContext = ctx.getApplicationContext();
        }
        if (!telemetryListenerRegistered) {
            telemetryListenerRegistered = true;
            BydTelemetryManager tm = BydTelemetryManager.get();
            tm.addListener(this);
            applySnapshot(tm.getSnapshot());
        }
    }

    private void hideClimateInternal() {
        if (climatePopup != null && climatePopup.isShown()) {
            climatePopup.hide();
        }
    }

    private void hideSeatHeatingInternal() {
        if (seatHeatingPopup != null && seatHeatingPopup.isShown()) {
            seatHeatingPopup.hide();
        }
    }

    private ClimatePopup ensureClimatePopup() {
        if (climatePopup == null) {
            climatePopup = new ClimatePopup(appContext, new ClimatePopup.Host() {
                @Override
                public int overlayType() {
                    return QuickControlOverlayManager.this.overlayType();
                }

                @Override
                public boolean isAcOn() {
                    return isAcOn;
                }

                @Override
                public int temp() {
                    return currentTemp;
                }

                @Override
                public int minTemp() {
                    return MIN_TEMP;
                }

                @Override
                public int maxTemp() {
                    return MAX_TEMP;
                }

                @Override
                public int wind() {
                    return windLevel;
                }

                @Override
                public int direction() {
                    return airDirection;
                }

                @Override
                public boolean frontDefrost() {
                    return isFrontDefrostOn;
                }

                @Override
                public boolean rearDefrost() {
                    return isRearDefrostOn;
                }

                @Override
                public void send(String key, int value) {
                    sendAcCommand(key, value);
                }

                @Override
                public void toast(String message) {
                    showToast(message);
                }

                @Override
                public Bitmap asset(String path) {
                    return loadAsset(path);
                }

                @Override
                public void requestRefresh() {
                    refreshAcState();
                }
            });
        }
        return climatePopup;
    }

    private SeatHeatingPopup ensureSeatHeatingPopup() {
        if (seatHeatingPopup == null) {
            seatHeatingPopup = new SeatHeatingPopup(appContext, new SeatHeatingPopup.Host() {
                @Override
                public int overlayType() {
                    return QuickControlOverlayManager.this.overlayType();
                }

                @Override
                public int driverStage() {
                    return driverSeatStage;
                }

                @Override
                public int passengerStage() {
                    return passengerSeatStage;
                }

                @Override
                public void setSeatStage(int seat, int stage) {
                    sendSeatStageCommand(seat, stage);
                }

                @Override
                public void requestRefresh() {
                    if (appContext != null) {
                        BydTelemetryManager.get().refreshSeatHeating(appContext);
                    }
                }

                @Override
                public void toast(String message) {
                    showToast(message);
                }

                @Override
                public Bitmap asset(String path) {
                    return loadAsset(path);
                }
            });
        }
        return seatHeatingPopup;
    }

    // ==================== Климат ====================

    private void refreshAcState() {
        if (appContext == null) {
            return;
        }
        AcCoreBridge.get().requestState(appContext, (success, message, state) -> {
            if (!success || state == null) {
                return;
            }
            if (System.currentTimeMillis() < acCooldownUntil) {
                return;
            }
            syncAcStateFromHost(state);
        });
    }

    private void sendAcCommand(String key, int value) {
        if (appContext == null) {
            return;
        }
        acCooldownUntil = System.currentTimeMillis() + COMMAND_COOLDOWN_MS;
        applyOptimisticAc(key, value);
        if (climatePopup != null) {
            climatePopup.refresh();
        }
        AcCoreBridge.get().setValue(appContext, key, value, (success, message, state) -> {
            if (!success) {
                showToast("Ошибка климат-контроля: " + message);
                return;
            }
            if (state != null) {
                acCooldownUntil = 0L;
                syncAcStateFromHost(state);
            } else {
                refreshAcState();
            }
        });
    }

    private void applyOptimisticAc(String key, int value) {
        switch (key) {
            case "power":
                isAcOn = value != 0;
                break;
            case "temp":
                currentTemp = value;
                break;
            case "wind":
                windLevel = value;
                break;
            case "mode":
                airDirection = value % 8;
                break;
            case "frontDefrost":
                isFrontDefrostOn = value != 0;
                break;
            case "rearDefrost":
                isRearDefrostOn = value != 0;
                break;
            default:
                break;
        }
    }

    // ==================== Обогрев сидений ====================

    private void sendSeatStageCommand(int seat, int stage) {
        if (appContext == null) {
            return;
        }
        int clamped = Math.max(0, Math.min(2, stage));
        // На BYD DiLink Setting FID 1125122068 / 1125122076: 1 = Выкл, 2 = 1 стадия, 3 = 2 стадия
        int rawValue = clamped + 1;
        long now = System.currentTimeMillis();
        BydFidCatalog.WriteKey key;
        if (seat == SeatHeatingPopup.SEAT_DRIVER) {
            driverSeatStage = clamped;
            driverCooldownUntil = now + COMMAND_COOLDOWN_MS;
            key = BydFidCatalog.WriteKey.SEAT_HEAT_DRIVER_STATE;
        } else {
            passengerSeatStage = clamped;
            passengerCooldownUntil = now + COMMAND_COOLDOWN_MS;
            key = BydFidCatalog.WriteKey.SEAT_HEAT_PASSENGER_STATE;
        }
        notifySeatListeners();

        BydTelemetryManager.get().writeCommand(appContext, key, rawValue,
                (success, status, ret, message) -> {
                    if (!success) {
                        Log.w(TAG, "Ошибка записи обогрева сиденья (" + key.name()
                                + "=" + rawValue + "): status=" + status + " msg=" + message);
                        showToast("Не удалось изменить обогрев сиденья");
                        return;
                    }
                    mainHandler.postDelayed(() -> {
                        if (appContext != null) {
                            BydTelemetryManager.get().refreshSeatHeating(appContext);
                        }
                    }, 450L);
                });
    }

    @Override
    public void onTelemetryUpdated(BydVehicleSnapshot snapshot, String changedField) {
        applySnapshot(snapshot);
    }

    private void applySnapshot(BydVehicleSnapshot s) {
        if (s == null) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean changed = false;

        if (now >= driverCooldownUntil) {
            Integer drv = decodeSeatStage(s.seatDriverState, s.seatHeatDriver);
            if (drv != null && drv != driverSeatStage) {
                driverSeatStage = drv;
                changed = true;
            }
        }
        if (now >= passengerCooldownUntil) {
            Integer psg = decodeSeatStage(s.seatPassengerState, s.seatHeatPassenger);
            if (psg != null && psg != passengerSeatStage) {
                passengerSeatStage = psg;
                changed = true;
            }
        }

        if (changed) {
            notifySeatListeners();
            mainHandler.post(() -> {
                if (seatHeatingPopup != null && seatHeatingPopup.isShown()) {
                    seatHeatingPopup.refresh();
                }
            });
        }
    }

    private static Integer decodeSeatStage(Integer settingVal, Integer acRawVal) {
        if (settingVal != null) {
            // Setting 1023: 1 = Выкл, 2 = 1 стадия, 3 = 2 стадия
            if (settingVal <= 1) return 0;
            return Math.min(2, settingVal - 1);
        }
        if (acRawVal != null) {
            if (acRawVal <= 0) return 0;
            return Math.min(2, acRawVal);
        }
        return null;
    }

    private void notifySeatListeners() {
        final int drv = driverSeatStage;
        final int psg = passengerSeatStage;
        mainHandler.post(() -> {
            for (SeatStateListener l : seatListeners) {
                l.onSeatHeatingChanged(drv, psg);
            }
        });
    }

    // ==================== Помощники ====================

    private int overlayType() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        }
        return WindowManager.LayoutParams.TYPE_PHONE;
    }

    private void showToast(String message) {
        if (appContext == null || message == null) {
            return;
        }
        mainHandler.post(() -> Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show());
    }

    private Bitmap loadAsset(String path) {
        if (appContext == null) {
            return null;
        }
        try (InputStream is = appContext.getAssets().open(path)) {
            return BitmapFactory.decodeStream(is);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка загрузки иконки: " + path);
            return null;
        }
    }
}
