package cn.youth996.ui.core;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Потокобезопасный кэш списка установленных приложений и их иконок.
 * Загружает список через PackageManager в фоновом потоке один раз и
 * переиспользуется между MainActivity, CardManager и AppDrawerActivity.
 */
public final class AppCache {

    public interface LoadCallback {
        void onAppsLoaded(List<AppInfo> apps);
    }

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "AppCacheLoader");
        t.setDaemon(true);
        return t;
    });

    private static final Object LOCK = new Object();
    private static volatile List<AppInfo> cachedAllApps;

    private AppCache() {
    }

    public static void invalidate() {
        synchronized (LOCK) {
            cachedAllApps = null;
        }
    }

    public static void loadAsync(Context context, boolean includeSelf, LoadCallback callback) {
        if (context == null || callback == null) {
            return;
        }
        final Context appCtx = context.getApplicationContext();
        final String selfPkg = appCtx.getPackageName();

        List<AppInfo> ready = cachedAllApps;
        if (ready != null) {
            List<AppInfo> filtered = filterList(ready, includeSelf ? null : selfPkg);
            if (Looper.myLooper() == Looper.getMainLooper()) {
                callback.onAppsLoaded(filtered);
            } else {
                MAIN_HANDLER.post(() -> callback.onAppsLoaded(filtered));
            }
            return;
        }

        EXECUTOR.execute(() -> {
            List<AppInfo> loaded = ensureLoadedSync(appCtx);
            List<AppInfo> filtered = filterList(loaded, includeSelf ? null : selfPkg);
            MAIN_HANDLER.post(() -> callback.onAppsLoaded(filtered));
        });
    }

    private static List<AppInfo> ensureLoadedSync(Context appCtx) {
        synchronized (LOCK) {
            if (cachedAllApps != null) {
                return cachedAllApps;
            }
            PackageManager pm = appCtx.getPackageManager();
            Intent intent = new Intent(Intent.ACTION_MAIN, null);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolveInfos = pm.queryIntentActivities(intent, 0);

            List<AppInfo> list = new ArrayList<>(resolveInfos.size());
            for (ResolveInfo resolveInfo : resolveInfos) {
                if (resolveInfo == null || resolveInfo.activityInfo == null) {
                    continue;
                }
                AppInfo appInfo = new AppInfo();
                CharSequence rawLabel = resolveInfo.loadLabel(pm);
                appInfo.label = rawLabel != null ? rawLabel.toString() : resolveInfo.activityInfo.packageName;
                appInfo.packageName = resolveInfo.activityInfo.packageName;
                appInfo.className = resolveInfo.activityInfo.name;
                appInfo.icon = resolveInfo.loadIcon(pm);
                appInfo.intent = pm.getLaunchIntentForPackage(appInfo.packageName);
                list.add(appInfo);
            }
            Collections.sort(list, (a1, a2) -> a1.label.compareToIgnoreCase(a2.label));
            cachedAllApps = Collections.unmodifiableList(list);
            return cachedAllApps;
        }
    }

    private static List<AppInfo> filterList(List<AppInfo> source, String excludePkg) {
        if (excludePkg == null) {
            return new ArrayList<>(source);
        }
        List<AppInfo> out = new ArrayList<>(source.size());
        for (AppInfo app : source) {
            if (!excludePkg.equals(app.packageName)) {
                out.add(app);
            }
        }
        return out;
    }
}
