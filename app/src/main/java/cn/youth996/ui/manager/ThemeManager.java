package cn.youth996.ui.manager;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;

import java.util.Collections;
import cn.youth996.ui.R;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 主题管理类
 *
 * 功能说明：
 * 1. 管理桌面主题配置
 * 2. 存储和读取壁纸设置
 * 3. 管理主题模式和强调色
 * 4. 提供预设主题方案
 * 5. 管理图标样式偏好
 *
 * 数据持久化：
 * - 使用SharedPreferences存储主题配置
 * - 壁纸使用URI存储
 * - 主题颜色使用整数值存储
 *
 * 预设主题：
 * - 默认蓝色
 * - 清新绿色
 * - 热情红色
 * - 优雅紫色
 * - 活力橙色
 * - 科技青色
 *
 * @author Youth Desktop Team
 */
public class ThemeManager {

    // ==================== 存储键常量 ====================
    /** 存储文件名 - SharedPreferences文件名 */
    private static final String PREFS_NAME = "theme_prefs";

    /** 壁纸URI键 - 存储壁纸图片的URI */
    private static final String KEY_WALLPAPER_URI = "wallpaper_uri";

    /** 自定义壁纸列表键 - 存储已添加到壁纸列表的本地图片URI（换行分隔） */
    private static final String KEY_CUSTOM_WALLPAPERS = "custom_wallpapers";

    /** 动态壁纸URI键 - 存储视频/GIF 动态壁纸（优先于静态壁纸显示） */
    private static final String KEY_DYNAMIC_WALLPAPER = "dynamic_wallpaper_uri";

    /** 已使用过的 Bing 壁纸地址键 - 轮换使用，避免每次都是同一张 */
    private static final String KEY_BING_USED_URLS = "bing_used_urls";

    /** 壁纸自动轮播间隔键 - 单位秒，0 表示关闭 */
    private static final String KEY_WALLPAPER_ROTATE_SECONDS = "wallpaper_rotate_seconds";

    /** 旧版本壁纸自动轮播间隔键 - 单位分钟（仅用于读取时换算，不再写入） */
    private static final String KEY_WALLPAPER_ROTATE_MINUTES = "wallpaper_rotate_minutes";

    /** 内置壁纸索引键 - 存储当前选中的内置壁纸 */
    private static final String KEY_WALLPAPER_INDEX = "wallpaper_index";

    /** 壁纸变更广播 - 设置页修改壁纸后通知桌面刷新 */
    public static final String ACTION_WALLPAPER_CHANGED = "cn.youth996.ui.action.WALLPAPER_CHANGED";

    /** 内置壁纸资源路径 */
    public static final String[] BUILT_IN_WALLPAPERS = {
        "webui/wallpaper/0.jpg",
        "webui/wallpaper/0_cockpit.jpg",
        "webui/wallpaper/11.jpg",
        "webui/wallpaper/12.jpg",
        "webui/wallpaper/13.jpg",
        "webui/wallpaper/14.jpg",
        "webui/wallpaper/15.jpg",
        "webui/wallpaper/1.jpg",
        "webui/wallpaper/2.jpg",
        "webui/wallpaper/3.jpg",
        "webui/wallpaper/4.jpg",
        "webui/wallpaper/5.jpg",
        "webui/wallpaper/6.jpg",
        "webui/wallpaper/7.jpg",
        "webui/wallpaper/8.jpg",
        "webui/wallpaper/9.jpg",
        "webui/wallpaper/10.jpg"
    };

    /** 内置壁纸的 asset URI 前缀 */
    private static final String ASSET_URI_PREFIX = "file:///android_asset/";

    /**
     * 主题模式键 - 存储当前主题模式
     * 取值见 {@link ThemeMode}: LIGHT=0 / DARK=1 / AUTO=2
     */
    private static final String KEY_THEME_MODE = "theme_mode";

    /** 主题变更广播 - 设置页修改昼夜模式后通知 Activity 刷新 */
    public static final String ACTION_THEME_CHANGED = "cn.youth996.ui.action.THEME_CHANGED";

    /** 强调色键 - 存储主题强调色 */
    private static final String KEY_ACCENT_COLOR = "accent_color";

    /** Выбранная цветовая палитра для тёмной темы */
    private static final String KEY_DARK_STYLE_ID = "dark_style_id";
    public static final String DEFAULT_DARK_STYLE_ID = "cyber_cyan";

    public static final int SURFACE_CARD = 0;
    public static final int SURFACE_STATUSBAR = 1;
    public static final int SURFACE_TASKBAR = 2;

    /** 图标样式键 - 存储图标样式偏好 */
    private static final String KEY_ICON_STYLE = "icon_style";

    // ==================== 成员变量 ====================
    /** 上下文对象 - 用于访问SharedPreferences */
    private Context context;

    /** 偏好设置 - SharedPreferences实例 */
    private SharedPreferences prefs;

    /**
     * 构造函数
     *
     * 初始化主题管理器,
     * 创建SharedPreferences实例
     *
     * @param context 上下文对象
     */
    public ThemeManager(Context context) {
        this.context = context;
        // 使用私有模式创建SharedPreferences
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * 设置壁纸
     *
     * 将壁纸URI保存到SharedPreferences,
     * 使用Uri的toString()方法转换为字符串存储
     *
     * @param uri 壁纸图片的URI
     */
    public void setWallpaper(Uri uri) {
        // 将URI转换为字符串并存储
        prefs.edit().putString(KEY_WALLPAPER_URI, uri.toString()).apply();
    }

    /**
     * 清除自定义壁纸
     *
     * 切换回内置壁纸时调用
     */
    public void clearWallpaperUri() {
        prefs.edit().remove(KEY_WALLPAPER_URI).apply();
    }

    /**
     * 设置内置壁纸索引
     *
     * @param index 内置壁纸列表中的下标
     */
    public void setWallpaperIndex(int index) {
        prefs.edit().putInt(KEY_WALLPAPER_INDEX, index).apply();
    }

    /**
     * 获取内置壁纸索引
     *
     * @return 当前内置壁纸下标，默认0
     */
    public int getWallpaperIndex() {
        int index = prefs.getInt(KEY_WALLPAPER_INDEX, 0);
        if (index < 0 || index >= BUILT_IN_WALLPAPERS.length) {
            return 0;
        }
        return index;
    }

    /**
     * 获取已添加到壁纸列表的本地壁纸
     *
     * @return 本地壁纸URI列表（按添加顺序）
     */
    public List<Uri> getCustomWallpapers() {
        List<Uri> list = new ArrayList<>();
        String raw = prefs.getString(KEY_CUSTOM_WALLPAPERS, null);
        if (raw == null || raw.isEmpty()) {
            return list;
        }
        for (String item : raw.split("\n")) {
            if (!item.isEmpty()) {
                list.add(Uri.parse(item));
            }
        }
        return list;
    }

    /**
     * 添加本地壁纸到壁纸列表（自动去重）
     *
     * @param uri 本地图片URI
     * @return true 表示新增成功，false 表示已存在或参数为空
     */
    public boolean addCustomWallpaper(Uri uri) {
        if (uri == null) {
            return false;
        }
        List<Uri> list = getCustomWallpapers();
        if (list.contains(uri)) {
            return false;
        }
        list.add(uri);
        saveCustomWallpapers(list);
        return true;
    }

    /**
     * 从壁纸列表中删除一张本地壁纸，同时删除本地副本文件；
     * 如果删除的是当前正在使用的壁纸，则恢复为默认壁纸。
     *
     * @param uri 本地壁纸URI
     * @return true 表示删除成功
     */
    public boolean removeCustomWallpaper(Uri uri) {
        if (uri == null) {
            return false;
        }
        List<Uri> list = getCustomWallpapers();
        if (!list.remove(uri)) {
            return false;
        }
        saveCustomWallpapers(list);

        // 删除导入时复制到壁纸目录的本地副本
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
            File file = new File(uri.getPath());
            File parent = file.getParentFile();
            if (parent != null && "wallpapers".equals(parent.getName()) && file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }

        boolean wasCurrent = uri.equals(getWallpaperUri());
        if (wasCurrent) {
            clearWallpaperUri();
            setWallpaperIndex(0);
        }
        return wasCurrent;
    }

    /** 保存本地壁纸列表 */
    private void saveCustomWallpapers(List<Uri> list) {
        StringBuilder sb = new StringBuilder();
        for (Uri item : list) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(item.toString());
        }
        prefs.edit().putString(KEY_CUSTOM_WALLPAPERS, sb.toString()).apply();
    }

    /**
     * 把本地选择的图片复制到应用外部存储目录（Android/data/包名/files/Pictures/wallpapers），
     * 该目录在文件管理器中可直接查看，之后壁纸列表和桌面只依赖这份本地副本，
     * 原文件删除/移动也不受影响。外部目录不可用时回退到内部私有目录。
     *
     * @param context 上下文
     * @param source  用户选择的图片URI
     * @return 本地副本的 file URI；导入失败返回 null
     */
    public Uri importWallpaper(Context context, Uri source) {
        if (source == null) {
            return null;
        }
        try (InputStream in = context.getContentResolver().openInputStream(source)) {
            return saveWallpaperStream(context, in);
        } catch (Exception e) {
            // 选择器返回的 URI 可能没有读取授权（SecurityException），统一按导入失败处理
            android.util.Log.w("ThemeManager", "Ошибка импорта обоев: " + source, e);
            return null;
        }
    }

    /**
     * 下载网络壁纸（如 Bing 每日壁纸）并保存到本地壁纸目录。
     *
     * @param context   上下文
     * @param imageUrl 图片地址
     * @return 本地副本的 file URI；下载失败返回 null
     */
    public Uri importWallpaperFromUrl(Context context, String imageUrl) {
        if (imageUrl == null || imageUrl.isEmpty()) {
            return null;
        }
        java.net.HttpURLConnection connection = null;
        try {
            connection = (java.net.HttpURLConnection) new java.net.URL(imageUrl).openConnection();
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(15000);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (connection.getResponseCode() != 200) {
                return null;
            }
            return saveWallpaperStream(context, connection.getInputStream());
        } catch (IOException e) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * 导入动态壁纸（视频 / GIF）到本地壁纸目录。
     * 保留正确扩展名，便于播放器识别格式。
     *
     * 传入的输入流必须在 ActivityResult 回调中打开：车机上选择结果 URI
     * 的读取授权只在回调期间有效，回调结束后再打开会抛 SecurityException。
     *
     * @param context  上下文
     * @param source   用户选择的视频/GIF URI
     * @param in       已打开的输入流
     * @param mimeType 选择结果 URI 的 MIME 类型，可为 null
     * @return 本地副本 file URI；导入失败返回 null
     */
    public Uri importDynamicWallpaper(Context context, Uri source, InputStream in, String mimeType) {
        if (source == null || in == null) {
            return null;
        }
        String extension = ".mp4";
        if (mimeType != null) {
            if (mimeType.contains("gif")) {
                extension = ".gif";
            } else if (mimeType.startsWith("video/")) {
                int slash = mimeType.indexOf('/');
                if (slash > 0 && slash < mimeType.length() - 1) {
                    extension = "." + mimeType.substring(slash + 1);
                }
            }
        }
        try {
            return saveWallpaperStream(context, in, extension);
        } catch (Exception e) {
            android.util.Log.w("ThemeManager", "Ошибка импорта живых обоев: " + source, e);
            return null;
        }
    }

    /** 获取当前动态壁纸（视频/GIF），未设置时返回 null */
    public Uri getDynamicWallpaper() {
        String raw = prefs.getString(KEY_DYNAMIC_WALLPAPER, null);
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        return Uri.parse(raw);
    }

    /** 设置动态壁纸（视频/GIF） */
    public void setDynamicWallpaper(Uri uri) {
        if (uri == null) {
            clearDynamicWallpaper();
            return;
        }
        prefs.edit().putString(KEY_DYNAMIC_WALLPAPER, uri.toString()).apply();
    }

    /** 清除动态壁纸，同时删除本地副本文件 */
    public void clearDynamicWallpaper() {
        Uri current = getDynamicWallpaper();
        prefs.edit().remove(KEY_DYNAMIC_WALLPAPER).apply();
        if (current != null && "file".equals(current.getScheme()) && current.getPath() != null) {
            File file = new File(current.getPath());
            File parent = file.getParentFile();
            if (parent != null && "wallpapers".equals(parent.getName()) && file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }

    /** 把输入流写入壁纸目录，返回本地 file URI */
    private Uri saveWallpaperStream(Context context, InputStream in) {
        return saveWallpaperStream(context, in, ".jpg");
    }

    /** 把输入流写入壁纸目录（指定扩展名），返回本地 file URI */
    private Uri saveWallpaperStream(Context context, InputStream in, String extension) {
        if (in == null) {
            return null;
        }
        File base = context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES);
        if (base == null) {
            base = context.getFilesDir();
        }
        File dir = new File(base, "wallpapers");
        if (!dir.exists() && !dir.mkdirs()) {
            return null;
        }
        File target = new File(dir, "wall_" + System.currentTimeMillis() + extension);
        try (InputStream input = in;
             FileOutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[8192];
            int len;
            while ((len = input.read(buffer)) > 0) {
                out.write(buffer, 0, len);
            }
        } catch (IOException e) {
            // 写入失败时清理半成品文件
            if (target.exists()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
            return null;
        }
        return Uri.fromFile(target);
    }

    /**
     * 获取壁纸自动轮播间隔
     *
     * 兼容旧版本按分钟保存的配置：读取到秒值不存在时用旧的分钟值换算。
     *
     * @return 秒数，0 表示不自动轮播
     */
    public int getWallpaperRotateSeconds() {
        int seconds = prefs.getInt(KEY_WALLPAPER_ROTATE_SECONDS, -1);
        if (seconds < 0) {
            seconds = prefs.getInt(KEY_WALLPAPER_ROTATE_MINUTES, 0) * 60;
            prefs.edit().putInt(KEY_WALLPAPER_ROTATE_SECONDS, seconds).apply();
        }
        return seconds;
    }

    /**
     * 设置壁纸自动轮播间隔
     *
     * @param seconds 秒数，0 表示关闭
     */
    public void setWallpaperRotateSeconds(int seconds) {
        prefs.edit().putInt(KEY_WALLPAPER_ROTATE_SECONDS, Math.max(0, seconds)).apply();
    }

    /** 获取已使用过的 Bing 壁纸地址集合 */
    public java.util.Set<String> getUsedBingWallpapers() {
        return new java.util.HashSet<>(
                prefs.getStringSet(KEY_BING_USED_URLS, new java.util.HashSet<>()));
    }

    /** 记录一张 Bing 壁纸已使用，后续优先切换其它图片 */
    public void markBingWallpaperUsed(String url) {
        java.util.Set<String> used = getUsedBingWallpapers();
        used.add(url);
        prefs.edit().putStringSet(KEY_BING_USED_URLS, used).apply();
    }

    /** 清空 Bing 壁纸使用记录（所有图片都轮换过一遍后重新开始） */
    public void clearUsedBingWallpapers() {
        prefs.edit().remove(KEY_BING_USED_URLS).apply();
    }

    /**
     * 获取内置壁纸的 asset URI
     *
     * @param index 内置壁纸下标
     * @return 可直接交给图片加载库使用的URI字符串
     */
    public static String getBuiltInWallpaperUri(int index) {
        if (index < 0 || index >= BUILT_IN_WALLPAPERS.length) {
            index = 0;
        }
        return ASSET_URI_PREFIX + BUILT_IN_WALLPAPERS[index];
    }

    /**
     * 通知桌面壁纸已变更
     *
     * 由设置页在修改壁纸后调用，桌面收到广播后立即刷新壁纸
     *
     * @param context 上下文对象
     */
    public static void notifyWallpaperChanged(Context context) {
        Intent intent = new Intent(ACTION_WALLPAPER_CHANGED);
        intent.setPackage(context.getPackageName());
        context.sendBroadcast(intent);
    }

    /**
     * 获取壁纸URI
     *
     * 从SharedPreferences读取壁纸URI字符串,
     * 转换为Uri对象返回
     *
     * @return 壁纸URI,如果未设置则返回null
     */
    public Uri getWallpaperUri() {
        // 读取URI字符串
        String uriString = prefs.getString(KEY_WALLPAPER_URI, null);
        // 如果不为空则转换为Uri返回
        return uriString != null ? Uri.parse(uriString) : null;
    }

    /**
     * 获取壁纸位图
     *
     * 获取壁纸URI后,
     * 打开输入流读取图片,
     * 解码为Bitmap对象
     *
     * @return 壁纸位图,如果获取失败返回null
     */
    public Bitmap getWallpaperBitmap() {
        // 获取壁纸URI
        Uri uri = getWallpaperUri();
        // 如果URI为空则返回null
        if (uri == null) {
            return null;
        }

        try {
            // 打开内容解析器获取输入流
            InputStream inputStream = context.getContentResolver().openInputStream(uri);
            // 解码为Bitmap并返回
            return BitmapFactory.decodeStream(inputStream);
        } catch (FileNotFoundException e) {
            // 文件未找到,返回null
            return null;
        }
    }

    /**
     * 设置主题模式并立即应用
     *
     * 保存偏好后同步调用 AppCompatDelegate.setDefaultNightMode，
     * 使 Activity 在 recreate 后按 values-night 自动切换配色。
     *
     * @param mode 主题模式（0-浅色, 1-深色, 2-自动）
     */
    public void setThemeMode(int mode) {
        if (mode < ThemeMode.LIGHT || mode > ThemeMode.AUTO) {
            mode = ThemeMode.AUTO;
        }
        prefs.edit().putInt(KEY_THEME_MODE, mode).apply();
        AppCompatDelegate.setDefaultNightMode(toNightMode(mode));
    }

    /**
     * 仅持久化主题模式（不立即应用）
     *
     * 一般用 {@link #setThemeMode(int)}；此方法用于需要批量保存后统一 apply 的场景。
     */
    public void persistThemeMode(int mode) {
        if (mode < ThemeMode.LIGHT || mode > ThemeMode.AUTO) {
            mode = ThemeMode.AUTO;
        }
        prefs.edit().putInt(KEY_THEME_MODE, mode).apply();
    }

    /**
     * 获取主题模式
     *
     * 从SharedPreferences读取主题模式,
     * 默认为自动跟随系统
     *
     * @return 当前主题模式常量 {@link ThemeMode}
     */
    public int getThemeMode() {
        return prefs.getInt(KEY_THEME_MODE, ThemeMode.AUTO);
    }

    /**
     * 应用已保存的昼夜模式
     *
     * 在 Application.onCreate 或首个 Activity.onCreate 早期调用，
     * 保证任何 Activity 加载 resources 前已选对 notnight/night 目录。
     * 幂等：setDefaultNightMode 仅当值变更时才触发后续 recreate。
     *
     * @param context 任意 Context
     */
    public static void applyNightMode(Context context) {
        int mode = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_THEME_MODE, ThemeMode.AUTO);
        AppCompatDelegate.setDefaultNightMode(toNightMode(mode));
    }

    /**
     * 发送主题变更广播
     *
     * 设置页修改昼夜模式后，Activity.onResume 收到广播可主动 recreate 刷新。
     */
    public static void notifyThemeChanged(Context context) {
        Intent intent = new Intent(ACTION_THEME_CHANGED);
        intent.setPackage(context.getPackageName());
        context.sendBroadcast(intent);
    }

    /** 将本类的 ThemeMode 常量映射到 AppCompatDelegate 的 NightMode 常量 */
    private static int toNightMode(int mode) {
        switch (mode) {
            case ThemeMode.LIGHT:
                return AppCompatDelegate.MODE_NIGHT_NO;
            case ThemeMode.DARK:
                return AppCompatDelegate.MODE_NIGHT_YES;
            case ThemeMode.AUTO:
            default:
                return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
    }

    /**
     * 设置强调色
     *
     * 保存主题强调色到SharedPreferences,
     * 强调色用于状态栏、按钮等主要强调元素
     *
     * @param color ARGB格式的颜色值
     */
    public void setAccentColor(int color) {
        // 保存强调色
        prefs.edit().putInt(KEY_ACCENT_COLOR, color).apply();
    }

    /**
     * 获取强调色
     *
     * 从SharedPreferences读取强调色,
     * 默认为蓝色（#2196F3）
     *
     * @return 当前强调色（ARGB格式）
     */
    public int getAccentColor() {
        // 读取强调色,默认为蓝色
        return prefs.getInt(KEY_ACCENT_COLOR, 0xFF2196F3);
    }

    /**
     * 设置图标样式
     *
     * 保存图标样式偏好,
     * 样式包括：圆角、方形、自适应
     *
     * @param style 图标样式（0-圆角,1-方形,2-自适应）
     */
    public void setIconStyle(int style) {
        // 保存图标样式
        prefs.edit().putInt(KEY_ICON_STYLE, style).apply();
    }

    /**
     * 获取图标样式
     *
     * 从SharedPreferences读取图标样式,
     * 默认为圆角样式
     *
     * @return 当前图标样式
     */
    public int getIconStyle() {
        // 读取图标样式,默认为圆角
        return prefs.getInt(KEY_ICON_STYLE, IconStyle.ROUND);
    }

    /**
     * 获取预设主题列表
     *
     * 返回系统预设的6种主题方案,
     * 每种主题包含名称、主色和背景色
     *
     * 预设主题：
     * 1. 默认蓝色 - #2196F3
     * 2. 清新绿色 - #4CAF50
     * 3. 热情红色 - #F44336
     * 4. 优雅紫色 - #9C27B0
     * 5. 活力橙色 - #FF9800
     * 6. 科技青色 - #00BCD4
     *
     * @return 预设主题列表
     */
    public List<ThemePreset> getPresetThemes() {
        // 创建预设主题列表
        List<ThemePreset> presets = new ArrayList<>();

        presets.add(new ThemePreset("Синий", 0xFF2196F3, 0xFFE3F2FD));
        presets.add(new ThemePreset("Зелёный", 0xFF4CAF50, 0xFFE8F5E9));
        presets.add(new ThemePreset("Красный", 0xFFF44336, 0xFFFFEBEE));
        presets.add(new ThemePreset("Фиолетовый", 0xFF9C27B0, 0xFFF3E5F5));
        presets.add(new ThemePreset("Оранжевый", 0xFFFF9800, 0xFFFFF3E0));
        presets.add(new ThemePreset("Бирюзовый", 0xFF00BCD4, 0xFFE0F7FA));

        // 返回预设列表
        return presets;
    }

    /**
     * 应用预设主题
     *
     * 将预设主题的颜色应用到当前主题
     *
     * @param preset 要应用的预设主题
     */
    public void applyPreset(ThemePreset preset) {
        // 设置预设的主色
        setAccentColor(preset.primaryColor);
    }

    /**
     * 预设主题数据模型
     *
     * 封装预设主题的配置信息,
     * 包括主题名称、主色和背景色
     */
    public static class ThemePreset {
        /** 主题名称 */
        public String name;

        /** 主色 - 用于状态栏、按钮等 */
        public int primaryColor;

        /** 背景色 - 用于背景和卡片 */
        public int backgroundColor;

        /**
         * 构造函数
         *
         * 创建预设主题实例
         *
         * @param name 主题名称
         * @param primaryColor 主色（ARGB格式）
         * @param backgroundColor 背景色（ARGB格式）
         */
        public ThemePreset(String name, int primaryColor, int backgroundColor) {
            this.name = name;
            this.primaryColor = primaryColor;
            this.backgroundColor = backgroundColor;
        }
    }

    /**
     * 主题模式常量
     *
     * 定义三种主题模式
     */
    public static class ThemeMode {
        /** 浅色模式 */
        public static final int LIGHT = 0;

        /** 深色模式 */
        public static final int DARK = 1;

        /** 自动模式 - 根据系统设置自动切换 */
        public static final int AUTO = 2;
    }

    /**
     * 图标样式常量
     *
     * 定义三种图标样式
     */
    public static class IconStyle {
        /** 圆角图标 */
        public static final int ROUND = 0;

        /** 方形图标 */
        public static final int SQUARE = 1;

        /** 自适应图标 - 根据系统配置自动选择 */
        public static final int ADAPTIVE = 2;
    }

    // ==================== Стильные тёмные цветовые решения ====================

    public static final class DarkStylePreset {
        public final String id;
        public final String name;
        public final String subtitle;
        public final int accentColor;
        public final int surfaceStart;
        public final int surfaceCenter;
        public final int surfaceEnd;
        public final int floatingBg;
        public final int strokeColor;
        public final int tileBg;

        DarkStylePreset(String id, String name, String subtitle,
                        int accentColor, int surfaceStart, int surfaceCenter, int surfaceEnd,
                        int floatingBg, int strokeColor, int tileBg) {
            this.id = id;
            this.name = name;
            this.subtitle = subtitle;
            this.accentColor = accentColor;
            this.surfaceStart = surfaceStart;
            this.surfaceCenter = surfaceCenter;
            this.surfaceEnd = surfaceEnd;
            this.floatingBg = floatingBg;
            this.strokeColor = strokeColor;
            this.tileBg = tileBg;
        }
    }

    private static final List<DarkStylePreset> DARK_STYLE_PRESETS;

    static {
        List<DarkStylePreset> styles = new ArrayList<>();
        styles.add(new DarkStylePreset(
                "cyber_cyan", "Кибер-циан", "Индиго + неоновый циан",
                0xFF00D4FF, 0xFF1A1A2E, 0xFF0D0D1F, 0xFF1A1A2E,
                0xE60E131B, 0x3300D4FF, 0x1A00D4FF));
        styles.add(new DarkStylePreset(
                "obsidian_platinum", "Обсидиан и платина", "Графит + холодная сталь",
                0xFFDCE6F2, 0xFF181A20, 0xFF0B0C10, 0xFF181A20,
                0xEB0E1015, 0x3DFFFFFF, 0x1ADCE6F2));
        styles.add(new DarkStylePreset(
                "emerald_night", "Изумрудная ночь", "Ночной нефрит + изумруд",
                0xFF14E89E, 0xFF0F241D, 0xFF07120E, 0xFF0F241D,
                0xE8091712, 0x3814E89E, 0x1A14E89E));
        styles.add(new DarkStylePreset(
                "amber_titanium", "Янтарный титан", "Тёмный титан + тёплый янтарь",
                0xFFFFB020, 0xFF241B13, 0xFF120D08, 0xFF241B13,
                0xE816110B, 0x3DFFAA20, 0x1AFFB020));
        styles.add(new DarkStylePreset(
                "amethyst_velvet", "Аметист и индиго", "Глубокий бархат + аметист",
                0xFFBA7BFF, 0xFF1E152E, 0xFF0F091A, 0xFF1E152E,
                0xE8130D20, 0x3DBA7BFF, 0x1ABA7BFF));
        styles.add(new DarkStylePreset(
                "carbon_ruby", "Карбоновый рубин", "Матовый уголь + рубин",
                0xFFFF4D6D, 0xFF261318, 0xFF12080B, 0xFF261318,
                0xE8170B0E, 0x3DFF4D6D, 0x1AFF4D6D));
        styles.add(new DarkStylePreset(
                "cobalt_ice", "Кобальт и лёд", "Ночной кобальт + ледяной синий",
                0xFF4D9EFF, 0xFF111E36, 0xFF080F1D, 0xFF111E36,
                0xE80A1324, 0x3D4D9EFF, 0x1A4D9EFF));
        styles.add(new DarkStylePreset(
                "moss_stealth", "Тёмный стелс", "Тактический хаки + лайм",
                0xFFA6E22E, 0xFF171E14, 0xFF0B0F09, 0xFF171E14,
                0xE80E140C, 0x38A6E22E, 0x1AA6E22E));
        DARK_STYLE_PRESETS = Collections.unmodifiableList(styles);
    }

    public static List<DarkStylePreset> getDarkStylePresets() {
        return DARK_STYLE_PRESETS;
    }

    public static DarkStylePreset findDarkStyle(String id) {
        if (id != null) {
            for (DarkStylePreset p : DARK_STYLE_PRESETS) {
                if (p.id.equals(id)) {
                    return p;
                }
            }
        }
        return DARK_STYLE_PRESETS.get(0);
    }

    public static String getDarkStyleId(Context ctx) {
        if (ctx == null) return DEFAULT_DARK_STYLE_ID;
        String id = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_DARK_STYLE_ID, DEFAULT_DARK_STYLE_ID);
        return findDarkStyle(id).id;
    }

    public static void setDarkStyleId(Context ctx, String id) {
        if (ctx == null) return;
        DarkStylePreset preset = findDarkStyle(id);
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_DARK_STYLE_ID, preset.id)
                .putInt(KEY_ACCENT_COLOR, preset.accentColor)
                .apply();
    }

    public static DarkStylePreset getActiveDarkStyle(Context ctx) {
        return findDarkStyle(getDarkStyleId(ctx));
    }

    public static boolean isNightModeActive(Context ctx) {
        if (ctx == null) return true;
        return (ctx.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    public static int getEffectiveAccentColor(Context ctx) {
        if (isNightModeActive(ctx)) {
            return getActiveDarkStyle(ctx).accentColor;
        }
        return ContextCompat.getColor(ctx, R.color.dark_tech_accent);
    }

    public static int getEffectiveCardAccentColor(Context ctx) {
        if (isNightModeActive(ctx)) {
            return getActiveDarkStyle(ctx).accentColor;
        }
        return ContextCompat.getColor(ctx, R.color.card_accent);
    }

    public static int getEffectiveStrokeColor(Context ctx) {
        if (isNightModeActive(ctx)) {
            return getActiveDarkStyle(ctx).strokeColor;
        }
        return ContextCompat.getColor(ctx, R.color.card_frame_stroke);
    }

    public static int getEffectiveFloatingBgColor(Context ctx) {
        if (isNightModeActive(ctx)) {
            return getActiveDarkStyle(ctx).floatingBg;
        }
        return ContextCompat.getColor(ctx, R.color.pip_card_bg_night);
    }

    public static int getEffectiveTileBgColor(Context ctx) {
        if (isNightModeActive(ctx)) {
            return getActiveDarkStyle(ctx).tileBg;
        }
        return ContextCompat.getColor(ctx, R.color.card_button_normal);
    }

    public static int[] getSurfaceGradientColors(Context ctx, int surfaceType) {
        if (isNightModeActive(ctx)) {
            DarkStylePreset p = getActiveDarkStyle(ctx);
            return new int[]{p.surfaceStart, p.surfaceCenter, p.surfaceEnd};
        }
        switch (surfaceType) {
            case SURFACE_STATUSBAR:
                return new int[]{
                        ContextCompat.getColor(ctx, R.color.statusbar_gradient_start_night),
                        ContextCompat.getColor(ctx, R.color.statusbar_gradient_center_night),
                        ContextCompat.getColor(ctx, R.color.statusbar_gradient_end_night)
                };
            case SURFACE_TASKBAR:
                return new int[]{
                        ContextCompat.getColor(ctx, R.color.taskbar_gradient_start_night),
                        ContextCompat.getColor(ctx, R.color.taskbar_gradient_center_night),
                        ContextCompat.getColor(ctx, R.color.taskbar_gradient_end_night)
                };
            case SURFACE_CARD:
            default:
                return new int[]{
                        ContextCompat.getColor(ctx, R.color.card_gradient_start_night),
                        ContextCompat.getColor(ctx, R.color.card_gradient_center_night),
                        ContextCompat.getColor(ctx, R.color.card_gradient_end_night)
                };
        }
    }
}
