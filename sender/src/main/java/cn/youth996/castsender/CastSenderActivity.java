package cn.youth996.castsender;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 投屏发送端（最小验证版）
 *
 * 使用方式：手机与车机连同一热点 -> 输入车机卡片上显示的 IP -> 开始投屏。
 */
public class CastSenderActivity extends Activity {

    private static final int REQUEST_CAPTURE = 1000;
    private static final int REQUEST_NOTIFICATION = 1001;

    private static final String PREFS_NAME = "cast_sender";
    private static final String KEY_LAST_HOST = "last_host";
    private static final String KEY_FRAME_RATE = "frame_rate";
    private static final String KEY_ASPECT = "aspect";
    private static final String KEY_FILL_MODE = "fill_mode";

    /** 可选帧率 */
    private static final int[] FRAME_RATES = {15, 24, 30, 45, 60};
    private static final String[] FRAME_RATE_LABELS = {"15 кадр/с", "24 кадр/с", "30 кадр/с", "45 кадр/с", "60 кадр/с"};

    /** 车机端画面比例，0 表示跟随手机原始比例 */
    private static final float[] ASPECT_VALUES = {0f, 16f / 9f, 4f / 3f, 1f, 21f / 9f};
    private static final String[] ASPECT_LABELS =
            {"Авто (как на телефоне)", "16:9", "4:3", "1:1", "21:9"};

    /** 车机端填充方式，与 ScreenCastSession.FILL_* 对应 */
    private static final int[] FILL_VALUES = {
            ScreenCastSession.FILL_FIT, ScreenCastSession.FILL_CROP,
            ScreenCastSession.FILL_STRETCH};
    private static final String[] FILL_LABELS =
            {"Вписать (с полями)", "Заполнить (с обрезкой)", "Растянуть на весь экран"};

    private EditText editHost;
    private Button btnStart;
    private Button btnStop;
    private Button btnScan;
    private TextView textState;
    private TextView textLocalIp;
    private Spinner spinnerFps;
    private Spinner spinnerAspect;
    private Spinner spinnerFill;

    private BroadcastReceiver stateReceiver;
    private boolean casting;
    private boolean scanning;
    private boolean autoScanTried;
    private CastDiscovery discovery;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_cast_sender);

        editHost = findViewById(R.id.edit_host);
        btnStart = findViewById(R.id.btn_start);
        btnStop = findViewById(R.id.btn_stop);
        btnScan = findViewById(R.id.btn_scan);
        textState = findViewById(R.id.text_state);
        textLocalIp = findViewById(R.id.text_local_ip);
        spinnerFps = findViewById(R.id.spinner_fps);
        spinnerAspect = findViewById(R.id.spinner_aspect);
        spinnerFill = findViewById(R.id.spinner_fill);

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        editHost.setText(prefs.getString(KEY_LAST_HOST, ""));
        setupSpinners(prefs);

        btnStart.setOnClickListener(v -> startCast());
        btnStop.setOnClickListener(v -> stopCast());
        btnScan.setOnClickListener(v -> startScan());
        updateButtons();
    }

    /**
     * 自动扫描车机：优先 mDNS，失败后扫描局域网端口，找到后回填 IP
     */
    private void startScan() {
        if (casting || scanning) {
            return;
        }
        scanning = true;
        updateButtons();
        textState.setText("Поиск головного устройства…");
        if (discovery != null) {
            discovery.cancel();
        }
        discovery = new CastDiscovery();
        discovery.scan(this, new CastDiscovery.Callback() {
            @Override
            public void onFound(String host, int port) {
                scanning = false;
                updateButtons();
                editHost.setText(host);
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                        .edit().putString(KEY_LAST_HOST, host).apply();
                textState.setText("Найдено ГУ: " + host + ":" + port);
            }

            @Override
            public void onNotFound() {
                scanning = false;
                updateButtons();
                textState.setText("ГУ не найдено: откройте карточку трансляции на ГУ и убедитесь, что устройства в одной сети");
            }
        });
    }

    /**
     * 初始化帧率 / 画面比例 / 显示方式选择，并持久化用户偏好
     */
    private void setupSpinners(SharedPreferences prefs) {
        bindSpinner(spinnerFps, FRAME_RATE_LABELS);
        bindSpinner(spinnerAspect, ASPECT_LABELS);
        bindSpinner(spinnerFill, FILL_LABELS);

        spinnerFps.setSelection(indexOf(FRAME_RATES, prefs.getInt(KEY_FRAME_RATE, 30)));
        spinnerAspect.setSelection(indexOf(ASPECT_VALUES, prefs.getFloat(KEY_ASPECT, 0f)));
        spinnerFill.setSelection(indexOf(FILL_VALUES,
                prefs.getInt(KEY_FILL_MODE, ScreenCastSession.FILL_FIT)));

        spinnerFps.setOnItemSelectedListener(new SimpleSelectListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, android.view.View view,
                                       int position, long id) {
                prefs.edit().putInt(KEY_FRAME_RATE, FRAME_RATES[position]).apply();
            }
        });
        spinnerAspect.setOnItemSelectedListener(new SimpleSelectListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, android.view.View view,
                                       int position, long id) {
                prefs.edit().putFloat(KEY_ASPECT, ASPECT_VALUES[position]).apply();
                applyDisplayConfigLive();
            }
        });
        spinnerFill.setOnItemSelectedListener(new SimpleSelectListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, android.view.View view,
                                       int position, long id) {
                prefs.edit().putInt(KEY_FILL_MODE, FILL_VALUES[position]).apply();
                applyDisplayConfigLive();
            }
        });
    }

    private void bindSpinner(Spinner spinner, String[] labels) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
    }

    /**
     * 投屏中修改比例/填充方式时立即通知车机，无需重连
     */
    private void applyDisplayConfigLive() {
        if (!casting) {
            return;
        }
        CastService.updateDisplayConfig(
                ASPECT_VALUES[spinnerAspect.getSelectedItemPosition()],
                FILL_VALUES[spinnerFill.getSelectedItemPosition()]);
    }

    private abstract static class SimpleSelectListener implements AdapterView.OnItemSelectedListener {
        @Override
        public void onNothingSelected(AdapterView<?> parent) {
        }
    }

    private static int indexOf(int[] values, int value) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == value) {
                return i;
            }
        }
        return 0;
    }

    private static int indexOf(float[] values, float value) {
        for (int i = 0; i < values.length; i++) {
            if (Math.abs(values[i] - value) < 0.001f) {
                return i;
            }
        }
        return 0;
    }

    private void startCast() {
        String host = normalizeHost(editHost.getText().toString());
        if (host.isEmpty()) {
            Toast.makeText(this, "Введите IP-адрес ГУ", Toast.LENGTH_SHORT).show();
            return;
        }
        // 用户可能直接粘贴了“IP:9010”，统一回填为纯地址
        editHost.setText(host);
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit().putString(KEY_LAST_HOST, host).apply();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_NOTIFICATION);
        }

        MediaProjectionManager manager =
                (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (manager == null) {
            textState.setText("Захват экрана не поддерживается системой");
            return;
        }
        startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_CAPTURE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_CAPTURE) {
            return;
        }
        if (resultCode != RESULT_OK || data == null) {
            textState.setText("Разрешение на захват экрана отменено");
            return;
        }
        String host = normalizeHost(editHost.getText().toString());
        CastService.start(this, resultCode, data, host,
                FRAME_RATES[spinnerFps.getSelectedItemPosition()],
                ASPECT_VALUES[spinnerAspect.getSelectedItemPosition()],
                FILL_VALUES[spinnerFill.getSelectedItemPosition()]);
        casting = true;
        updateButtons();
        textState.setText("Запуск трансляции…");
    }

    private void stopCast() {
        stopService(new Intent(this, CastService.class));
        casting = false;
        updateButtons();
        textState.setText("Остановлено");
    }

    private void updateButtons() {
        boolean busy = casting || scanning;
        btnStart.setEnabled(!busy);
        btnStop.setEnabled(casting);
        btnScan.setEnabled(!busy);
        editHost.setEnabled(!busy);
        // 帧率需要重建编码器，投屏中不可改；比例/填充方式支持实时调整
        spinnerFps.setEnabled(!casting);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (textLocalIp != null) {
            String ip = CastDiscovery.getLocalIp();
            textLocalIp.setText("IP телефона: " + (ip == null ? "неизвестен (подключитесь к Wi-Fi)" : ip)
                    + " (должен быть в одной сети с ГУ)");
        }
        // 首次进入且没有历史地址时自动扫描一次
        if (!autoScanTried && !casting && !scanning
                && normalizeHost(editHost.getText().toString()).isEmpty()) {
            autoScanTried = true;
            startScan();
        }
    }

    /**
     * 容忍用户粘贴 "192.168.1.2:9010"、"http://192.168.1.2/" 等写法
     */
    private static String normalizeHost(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        int scheme = s.indexOf("://");
        if (scheme >= 0) {
            s = s.substring(scheme + 3);
        }
        int slash = s.indexOf('/');
        if (slash >= 0) {
            s = s.substring(0, slash);
        }
        if (s.startsWith("[")) {
            int end = s.indexOf(']');
            return end > 0 ? s.substring(1, end) : s;
        }
        int colon = s.indexOf(':');
        if (colon > 0) {
            s = s.substring(0, colon);
        }
        return s.trim();
    }

    @Override
    protected void onStart() {
        super.onStart();
        stateReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String state = intent.getStringExtra(CastService.EXTRA_STATE);
                if (state != null) {
                    textState.setText(state);
                }
            }
        };
        IntentFilter filter = new IntentFilter(CastService.ACTION_STATE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateReceiver, filter);
        }
    }

    @Override
    protected void onStop() {
        if (stateReceiver != null) {
            unregisterReceiver(stateReceiver);
            stateReceiver = null;
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (discovery != null) {
            discovery.cancel();
            discovery = null;
        }
        super.onDestroy();
    }
}
