package cn.youth996.castsender;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Автопоиск ГУ в сети:
 *   1) Сначала через mDNS (NSD) ищет службу _youthcast._tcp, зарегистрированную ГУ;
 *   2) Если не найдено — параллельно сканирует порт трансляции в текущей подсети /24.
 */
final class CastDiscovery {

    private static final String TAG = "CastDiscovery";
    private static final String SERVICE_TYPE = "_youthcast._tcp";
    /** Таймаут ожидания mDNS перед переходом к сканированию портов */
    private static final long NSD_TIMEOUT_MS = 2500;
    /** Общий таймаут сканирования */
    private static final long TOTAL_TIMEOUT_MS = 8000;
    private static final int CONNECT_TIMEOUT_MS = 250;
    private static final int SCAN_THREADS = 32;

    interface Callback {
        void onFound(String host, int port);

        void onNotFound();
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean finished = new AtomicBoolean();
    private Callback callback;

    private NsdManager nsdManager;
    private NsdManager.DiscoveryListener discoveryListener;
    private ExecutorService executor;
    private boolean resolving;

    void scan(Context context, Callback callback) {
        this.callback = callback;
        startNsd(context.getApplicationContext());
        main.postDelayed(() -> {
            if (!finished.get()) {
                startTcpScan();
            }
        }, NSD_TIMEOUT_MS);
        main.postDelayed(() -> finish(), TOTAL_TIMEOUT_MS);
    }

    /**
     * Вызывается при уничтожении Activity во избежание утечки колбэка
     */
    void cancel() {
        callback = null;
        finish();
    }

    // ==================== mDNS ====================

    private void startNsd(Context context) {
        nsdManager = (NsdManager) context.getSystemService(Context.NSD_SERVICE);
        if (nsdManager == null) {
            return;
        }
        discoveryListener = new NsdManager.DiscoveryListener() {
            @Override
            public void onDiscoveryStarted(String serviceType) {
            }

            @Override
            public void onServiceFound(NsdServiceInfo serviceInfo) {
                resolve(serviceInfo);
            }

            @Override
            public void onServiceLost(NsdServiceInfo serviceInfo) {
            }

            @Override
            public void onDiscoveryStopped(String serviceType) {
            }

            @Override
            public void onStartDiscoveryFailed(String serviceType, int errorCode) {
                Log.w(TAG, "Ошибка запуска поиска mDNS: " + errorCode);
            }

            @Override
            public void onStopDiscoveryFailed(String serviceType, int errorCode) {
            }
        };
        try {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener);
        } catch (Exception e) {
            Log.w(TAG, "Не удалось запустить поиск mDNS: " + e.getMessage());
        }
    }

    private void resolve(NsdServiceInfo serviceInfo) {
        NsdManager manager = nsdManager;
        if (finished.get() || manager == null) {
            return;
        }
        synchronized (this) {
            // Разрешаем только один запрос resolve одновременно
            if (resolving) {
                return;
            }
            resolving = true;
        }
        try {
            manager.resolveService(serviceInfo, new NsdManager.ResolveListener() {
                @Override
                public void onResolveFailed(NsdServiceInfo info, int errorCode) {
                    Log.w(TAG, "Ошибка определения адреса ГУ: " + errorCode);
                    synchronized (CastDiscovery.this) {
                        resolving = false;
                    }
                }

                @Override
                public void onServiceResolved(NsdServiceInfo info) {
                    InetAddress address = info.getHost();
                    if (address != null) {
                        found(address.getHostAddress(), info.getPort());
                    } else {
                        synchronized (CastDiscovery.this) {
                            resolving = false;
                        }
                    }
                }
            });
        } catch (Exception e) {
            synchronized (this) {
                resolving = false;
            }
        }
    }

    // ==================== Сканирование портов ====================

    private void startTcpScan() {
        String localIp = getLocalIp();
        if (localIp == null) {
            return;
        }
        int dot = localIp.lastIndexOf('.');
        if (dot <= 0) {
            return;
        }
        String prefix = localIp.substring(0, dot + 1);
        executor = Executors.newFixedThreadPool(SCAN_THREADS);
        for (int i = 1; i <= 254 && !finished.get(); i++) {
            final String host = prefix + i;
            if (host.equals(localIp)) {
                continue;
            }
            executor.execute(() -> {
                if (finished.get()) {
                    return;
                }
                Socket socket = new Socket();
                try {
                    socket.connect(new InetSocketAddress(host, ScreenCastSession.PORT),
                            CONNECT_TIMEOUT_MS);
                    found(host, ScreenCastSession.PORT);
                } catch (Exception ignored) {
                } finally {
                    try {
                        socket.close();
                    } catch (Exception ignored) {
                    }
                }
            });
        }
        executor.shutdown();
    }

    // ==================== Результат ====================

    private void found(String host, int port) {
        if (host == null || !finished.compareAndSet(false, true)) {
            return;
        }
        Log.i(TAG, "Найдено ГУ: " + host + ":" + port);
        cleanup();
        main.post(() -> {
            Callback cb = callback;
            if (cb != null) {
                cb.onFound(host, port);
            }
        });
    }

    private void finish() {
        if (!finished.compareAndSet(false, true)) {
            return;
        }
        cleanup();
        main.post(() -> {
            Callback cb = callback;
            if (cb != null) {
                cb.onNotFound();
            }
        });
    }

    private void cleanup() {
        NsdManager manager = nsdManager;
        NsdManager.DiscoveryListener listener = discoveryListener;
        nsdManager = null;
        discoveryListener = null;
        if (manager != null && listener != null) {
            try {
                manager.stopServiceDiscovery(listener);
            } catch (Exception ignored) {
            }
        }
        ExecutorService pool = executor;
        executor = null;
        if (pool != null) {
            pool.shutdownNow();
        }
    }

    // ==================== Сетевые утилиты ====================

    /**
     * Возвращает локальный IPv4-адрес (приоритет Wi-Fi / точки доступа) или null
     */
    static String getLocalIp() {
        String fallback = null;
        try {
            for (NetworkInterface nif
                    : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp() || nif.isLoopback()) {
                    continue;
                }
                String name = nif.getName();
                boolean preferred = name.startsWith("wlan") || name.startsWith("ap")
                        || name.startsWith("eth");
                for (InetAddress address : Collections.list(nif.getInetAddresses())) {
                    if (!(address instanceof Inet4Address) || address.isLoopbackAddress()) {
                        continue;
                    }
                    String ip = address.getHostAddress();
                    if (ip == null || ip.startsWith("169.254")) {
                        continue;
                    }
                    if (preferred) {
                        return ip;
                    }
                    if (fallback == null) {
                        fallback = ip;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }
}
