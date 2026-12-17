package cn.youth996.ui.settings;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import cn.youth996.ui.R;
import cn.youth996.ui.manager.ThemeManager;

public class SettingsThemeFragment extends Fragment {

    private static final String TAG = "SettingsTheme";

    private ImageView imgCurrentWallpaper;
    private RecyclerView recyclerWallpapers;
    private RecyclerView recyclerDarkPalettes;
    private RadioGroup radioGroupThemeMode;
    private RadioButton radioLight;
    private RadioButton radioAuto;
    private RadioButton radioDark;
    private LinearLayout stepperWallpaperRotate;
    private Button btnSystemWallpapers;
    private Button btnGalleryWallpapers;
    private Button btnBingWallpaper;
    private Button btnDynamicWallpaper;

    /** Интервал автосмены обоев (сек), 0 = выкл. */
    private final int[] rotateSeconds = new int[]{0};
    private static final int ROTATE_STEP_SECONDS = 10;
    private static final int ROTATE_MAX_SECONDS = 86400;

    private ThemeManager themeManager;
    private WallpaperAdapter adapter;
    private DarkPaletteAdapter darkPaletteAdapter;
    /** Локальные обои, добавленные в список */
    private List<Uri> customWallpapers = new ArrayList<>();

    private final ActivityResultLauncher<Intent> galleryLauncher =
        registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                onGalleryPicked(result.getData().getData());
            }
        });

    /** Выбор живых обоев (видео) */
    private final ActivityResultLauncher<Intent> dynamicWallpaperLauncher =
        registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                onDynamicWallpaperPicked(result.getData().getData());
            }
        });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_theme, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        customWallpapers = getThemeManager().getCustomWallpapers();
        initViews(view);
        setupWallpaperList();
        setupDarkPaletteList();
        loadSettings();
        updateWallpaperPreview();
        setupListeners();
    }

    private ThemeManager getThemeManager() {
        if (themeManager == null) {
            themeManager = new ThemeManager(requireContext());
        }
        return themeManager;
    }

    private void initViews(View view) {
        imgCurrentWallpaper = view.findViewById(R.id.img_current_wallpaper);
        recyclerWallpapers = view.findViewById(R.id.recycler_wallpapers);
        recyclerDarkPalettes = view.findViewById(R.id.recycler_dark_palettes);
        radioGroupThemeMode = view.findViewById(R.id.radio_group_theme_mode);
        radioLight = view.findViewById(R.id.radio_light);
        radioAuto = view.findViewById(R.id.radio_auto);
        radioDark = view.findViewById(R.id.radio_dark);
        stepperWallpaperRotate = view.findViewById(R.id.stepper_wallpaper_rotate);
        btnSystemWallpapers = view.findViewById(R.id.btn_system_wallpapers);
        btnGalleryWallpapers = view.findViewById(R.id.btn_gallery_wallpapers);
        btnBingWallpaper = view.findViewById(R.id.btn_bing_wallpaper);
        btnDynamicWallpaper = view.findViewById(R.id.btn_dynamic_wallpaper);
    }

    private void setupWallpaperList() {
        if (recyclerWallpapers == null) {
            return;
        }
        recyclerWallpapers.setLayoutManager(
            new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        adapter = new WallpaperAdapter();
        recyclerWallpapers.setAdapter(adapter);
    }

    private void setupDarkPaletteList() {
        if (recyclerDarkPalettes == null) {
            return;
        }
        recyclerDarkPalettes.setLayoutManager(
                new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        darkPaletteAdapter = new DarkPaletteAdapter();
        recyclerDarkPalettes.setAdapter(darkPaletteAdapter);
    }

    /**
     * Читает и отображает сохранённый режим темы.
     *
     * По умолчанию AUTO (как в системе), чтобы при первом запуске не менять настройки системы.
     */
    private void loadSettings() {
        int mode = getThemeManager().getThemeMode();
        if (radioLight != null && radioAuto != null && radioDark != null) {
            if (mode == ThemeManager.ThemeMode.LIGHT) {
                radioLight.setChecked(true);
            } else if (mode == ThemeManager.ThemeMode.DARK) {
                radioDark.setChecked(true);
            } else {
                radioAuto.setChecked(true);
            }
        }

        rotateSeconds[0] = getThemeManager().getWallpaperRotateSeconds();
    }

    private void setupListeners() {
        if (radioGroupThemeMode != null) {
            radioGroupThemeMode.setOnCheckedChangeListener((group, checkedId) -> {
                int mode;
                if (checkedId == R.id.radio_light) {
                    mode = ThemeManager.ThemeMode.LIGHT;
                } else if (checkedId == R.id.radio_dark) {
                    mode = ThemeManager.ThemeMode.DARK;
                } else {
                    mode = ThemeManager.ThemeMode.AUTO;
                }
                ThemeManager previous = themeManager;
                getThemeManager().setThemeMode(mode);
                Toast.makeText(requireContext(), "Тема переключена", Toast.LENGTH_SHORT).show();
                if (getActivity() != null) {
                    getActivity().recreate();
                }
            });
        }

        if (btnSystemWallpapers != null) {
            btnSystemWallpapers.setOnClickListener(v -> {
                getThemeManager().clearDynamicWallpaper();
                getThemeManager().clearWallpaperUri();
                getThemeManager().setWallpaperIndex(0);
                ThemeManager.notifyWallpaperChanged(requireContext());
                Toast.makeText(requireContext(), "Обои по умолчанию восстановлены", Toast.LENGTH_SHORT).show();
            });
        }

        if (btnGalleryWallpapers != null) {
            btnGalleryWallpapers.setOnClickListener(v ->
                launchDocumentPicker(galleryLauncher, "image/*"));
        }

        if (btnBingWallpaper != null) {
            btnBingWallpaper.setOnClickListener(v -> fetchBingWallpaper());
        }

        if (btnDynamicWallpaper != null) {
            btnDynamicWallpaper.setOnClickListener(v ->
                launchDocumentPicker(dynamicWallpaperLauncher, "video/*"));
        }

        bindRotateStepper();
    }

    private void launchDocumentPicker(ActivityResultLauncher<Intent> launcher, String mimeType) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(mimeType);
        ComponentName picker = findActivityByPackage(intent, "com.byd.auto_photo");
        if (picker == null) {
            picker = findActivityByPackage(intent, "com.android.documentsui");
        }
        if (picker != null) {
            intent.setComponent(picker);
        }
        try {
            launcher.launch(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(requireContext(), "Файловый менеджер не найден", Toast.LENGTH_SHORT).show();
        }
    }

    /** Ищет входную Activity указанного пакета среди обработчиков Intent */
    @Nullable
    private ComponentName findActivityByPackage(Intent intent, String packageName) {
        List<ResolveInfo> candidates = requireContext().getPackageManager()
            .queryIntentActivities(intent, 0);
        for (ResolveInfo info : candidates) {
            if (info.activityInfo != null && packageName.equals(info.activityInfo.packageName)) {
                return new ComponentName(info.activityInfo.packageName, info.activityInfo.name);
            }
        }
        return null;
    }

    /**
     * Привязка степпера интервала автосмены обоев (в секундах, 0 = выкл.)
     * с немедленным сохранением и перезапуском таймера.
     */
    private void bindRotateStepper() {
        if (stepperWallpaperRotate == null) {
            return;
        }
        final EditText edit = stepperWallpaperRotate.findViewById(R.id.text_value);
        ImageView btnMinus = stepperWallpaperRotate.findViewById(R.id.btn_minus);
        ImageView btnPlus = stepperWallpaperRotate.findViewById(R.id.btn_plus);

        // Защита от повторного срабатывания TextWatcher при программном setText
        final boolean[] fromCode = new boolean[]{false};
        edit.setText(String.valueOf(rotateSeconds[0]));

        btnMinus.setOnClickListener(v ->
                applyRotateSeconds(rotateSeconds[0] - ROTATE_STEP_SECONDS, edit, fromCode));
        btnPlus.setOnClickListener(v ->
                applyRotateSeconds(rotateSeconds[0] + ROTATE_STEP_SECONDS, edit, fromCode));

        edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (fromCode[0] || s.length() == 0) {
                    return;
                }
                try {
                    // Не перезаписываем текст во время набора, чтобы промежуточные значения не ломали ввод
                    rotateSeconds[0] = clamp(Integer.parseInt(s.toString()));
                    saveRotateSeconds();
                } catch (NumberFormatException ignored) {
                }
            }
        });

        edit.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                // При потере фокуса ограничиваем и восстанавливаем пустое значение
                try {
                    rotateSeconds[0] = clamp(Integer.parseInt(edit.getText().toString()));
                } catch (NumberFormatException e) {
                    rotateSeconds[0] = clamp(rotateSeconds[0]);
                }
                fromCode[0] = true;
                edit.setText(String.valueOf(rotateSeconds[0]));
                fromCode[0] = false;
                saveRotateSeconds();
            }
        });
    }

    /** Устанавливает значение степпера, обновляет поле и сохраняет */
    private void applyRotateSeconds(int seconds, EditText edit, boolean[] fromCode) {
        rotateSeconds[0] = clamp(seconds);
        fromCode[0] = true;
        edit.setText(String.valueOf(rotateSeconds[0]));
        fromCode[0] = false;
        edit.setSelection(edit.getText().length());
        saveRotateSeconds();
    }

    private static int clamp(int seconds) {
        return Math.max(0, Math.min(ROTATE_MAX_SECONDS, seconds));
    }

    /** Сохраняет интервал смены обоев и перезапускает таймер на рабочем столе */
    private void saveRotateSeconds() {
        getThemeManager().setWallpaperRotateSeconds(rotateSeconds[0]);
        if (getActivity() instanceof cn.youth996.ui.core.MainActivity) {
            ((cn.youth996.ui.core.MainActivity) getActivity()).scheduleWallpaperRotation();
        }
    }

    /** Загрузка «Обоев дня» Bing: скачивание в каталог обоев, добавление и применение */
    private void fetchBingWallpaper() {
        final Context appContext = requireContext().getApplicationContext();
        final android.os.Handler mainHandler =
                new android.os.Handler(android.os.Looper.getMainLooper());
        Toast.makeText(requireContext(), "Загрузка обоев Bing…", Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            final Uri local = downloadBingWallpaper(appContext);
            mainHandler.post(() -> {
                if (!isAdded() || getContext() == null) {
                    return;
                }
                if (local == null) {
                    Toast.makeText(requireContext(), "Не удалось загрузить обои Bing, проверьте сеть",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                getThemeManager().addCustomWallpaper(local);
                customWallpapers = getThemeManager().getCustomWallpapers();
                getThemeManager().clearDynamicWallpaper();
                getThemeManager().setWallpaper(local);
                ThemeManager.notifyWallpaperChanged(requireContext());
                if (adapter != null) {
                    adapter.notifyDataSetChanged();
                }
                updateWallpaperPreview();
                Toast.makeText(requireContext(), "Обои Bing применены", Toast.LENGTH_SHORT).show();
            });
        }, "bing-wallpaper").start();
    }

    @Nullable
    private static Uri downloadBingWallpaper(Context context) {
        java.net.HttpURLConnection connection = null;
        try {
            connection = (java.net.HttpURLConnection) new java.net.URL(
                    "https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=ru-RU")
                    .openConnection();
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (connection.getResponseCode() != 200) {
                return null;
            }
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = connection.getInputStream()) {
                byte[] chunk = new byte[4096];
                int len;
                while ((len = in.read(chunk)) > 0) {
                    buffer.write(chunk, 0, len);
                }
            }
            org.json.JSONArray images =
                    new org.json.JSONObject(buffer.toString("UTF-8")).getJSONArray("images");
            if (images.length() == 0) {
                return null;
            }

            java.util.List<String> allUrls = new java.util.ArrayList<>();
            for (int i = 0; i < images.length(); i++) {
                String path = images.getJSONObject(i).getString("url");
                allUrls.add(path.startsWith("http") ? path : "https://www.bing.com" + path);
            }

            ThemeManager themeManager = new ThemeManager(context);
            java.util.Set<String> used = themeManager.getUsedBingWallpapers();
            java.util.List<String> candidates = new java.util.ArrayList<>();
            for (String url : allUrls) {
                if (!used.contains(url)) {
                    candidates.add(url);
                }
            }
            if (candidates.isEmpty()) {
                // Если последние 8 уже использовались — сбрасываем историю и начинаем заново
                themeManager.clearUsedBingWallpapers();
                candidates = allUrls;
            }

            String imageUrl = candidates.get(
                    new java.util.Random().nextInt(candidates.size()));
            Uri local = themeManager.importWallpaperFromUrl(context, imageUrl);
            if (local != null) {
                themeManager.markBingWallpaperUsed(imageUrl);
            }
            return local;
        } catch (Exception e) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * Выбор живых обоев (видео / GIF): копирование в локальную папку обоев и применение
     */
    private void onDynamicWallpaperPicked(@Nullable Uri uri) {
        if (uri == null || getContext() == null) {
            return;
        }
        final Context appContext = requireContext().getApplicationContext();
        final android.os.Handler mainHandler =
                new android.os.Handler(android.os.Looper.getMainLooper());

        // На ГУ права чтения выбранного URI действуют только внутри колбэка: открываем поток в главном потоке,
        // а копирование отдаём фоновому потоку во избежание SecurityException
        final InputStream input;
        final String mimeType;
        try {
            input = requireContext().getContentResolver().openInputStream(uri);
            mimeType = requireContext().getContentResolver().getType(uri);
        } catch (Exception e) {
            Log.w(TAG, "Ошибка открытия живых обоев: " + uri, e);
            Toast.makeText(requireContext(), "Ошибка импорта живых обоев", Toast.LENGTH_SHORT).show();
            return;
        }
        if (input == null) {
            Toast.makeText(requireContext(), "Ошибка импорта живых обоев", Toast.LENGTH_SHORT).show();
            return;
        }

        Toast.makeText(requireContext(), "Импорт живых обоев…", Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            Uri local;
            try {
                local = new ThemeManager(appContext)
                    .importDynamicWallpaper(appContext, uri, input, mimeType);
            } catch (Exception e) {
                Log.w(TAG, "Ошибка импорта живых обоев: " + uri, e);
                local = null;
            }
            final Uri localUri = local;
            mainHandler.post(() -> {
                if (!isAdded() || getContext() == null) {
                    return;
                }
                if (localUri == null) {
                    Toast.makeText(requireContext(), "Ошибка импорта живых обоев", Toast.LENGTH_SHORT).show();
                    return;
                }
                getThemeManager().setDynamicWallpaper(localUri);
                ThemeManager.notifyWallpaperChanged(requireContext());
                updateWallpaperPreview();
                Toast.makeText(requireContext(), "Живые обои применены", Toast.LENGTH_SHORT).show();
            });
        }, "dynamic-wallpaper").start();
    }

    private void onGalleryPicked(@Nullable Uri uri) {
        if (uri == null) {
            return;
        }
        Uri localUri = getThemeManager().importWallpaper(requireContext(), uri);
        if (localUri == null) {
            Toast.makeText(requireContext(), "Ошибка импорта обоев", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean added = getThemeManager().addCustomWallpaper(localUri);
        customWallpapers = getThemeManager().getCustomWallpapers();
        getThemeManager().clearDynamicWallpaper();
        getThemeManager().setWallpaper(localUri);
        ThemeManager.notifyWallpaperChanged(requireContext());
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        updateWallpaperPreview();
        Toast.makeText(requireContext(), added ? "Добавлено в список обоев" : "Обои применены",
                Toast.LENGTH_SHORT).show();
    }

    private void selectBuiltInWallpaper(int index) {
        getThemeManager().clearDynamicWallpaper();
        getThemeManager().clearWallpaperUri();
        getThemeManager().setWallpaperIndex(index);
        ThemeManager.notifyWallpaperChanged(requireContext());
        updateWallpaperPreview();
        Toast.makeText(requireContext(), "Обои изменены", Toast.LENGTH_SHORT).show();
    }

    private void showDeleteWallpaperDialog(Uri uri) {
        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setMessage("Удалить эти обои?")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Удалить", (dialog, which) -> {
                    boolean wasCurrent = getThemeManager().removeCustomWallpaper(uri);
                    customWallpapers = getThemeManager().getCustomWallpapers();
                    if (wasCurrent) {
                        ThemeManager.notifyWallpaperChanged(requireContext());
                    }
                    if (adapter != null) {
                        adapter.notifyDataSetChanged();
                    }
                    updateWallpaperPreview();
                    Toast.makeText(requireContext(), "Обои удалены", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void applyCustomWallpaper(Uri uri) {
        getThemeManager().clearDynamicWallpaper();
        getThemeManager().setWallpaper(uri);
        ThemeManager.notifyWallpaperChanged(requireContext());
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        updateWallpaperPreview();
        Toast.makeText(requireContext(), "Обои изменены", Toast.LENGTH_SHORT).show();
    }

    private void updateWallpaperPreview() {
        if (imgCurrentWallpaper == null) {
            return;
        }
        Uri dynamicUri = getThemeManager().getDynamicWallpaper();
        Uri customUri = getThemeManager().getWallpaperUri();
        Object source;
        if (dynamicUri != null) {
            source = dynamicUri;
        } else if (customUri != null) {
            source = customUri;
        } else {
            source = ThemeManager.getBuiltInWallpaperUri(getThemeManager().getWallpaperIndex());
        }

        Glide.with(this).load(source).centerCrop().into(imgCurrentWallpaper);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private class WallpaperAdapter extends RecyclerView.Adapter<WallpaperAdapter.Holder> {

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context context = parent.getContext();

            FrameLayout container = new FrameLayout(context);
            RecyclerView.LayoutParams containerParams =
                new RecyclerView.LayoutParams(dp(120), dp(68));
            containerParams.setMarginEnd(dp(12));
            container.setLayoutParams(containerParams);

            ImageView image = new ImageView(context);
            FrameLayout.LayoutParams imageParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
            image.setLayoutParams(imageParams);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setBackgroundResource(R.drawable.wallpaper_preview_background_dark);
            image.setClipToOutline(true);

            ImageView check = new ImageView(context);
            FrameLayout.LayoutParams checkParams = new FrameLayout.LayoutParams(
                dp(22), dp(22), Gravity.TOP | Gravity.END);
            checkParams.setMargins(0, dp(6), dp(6), 0);
            check.setLayoutParams(checkParams);
            check.setImageResource(R.drawable.ic_check_circle);

            container.addView(image);
            container.addView(check);

            return new Holder(container, image, check);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            int builtInCount = ThemeManager.BUILT_IN_WALLPAPERS.length;
            int addPosition = builtInCount + customWallpapers.size();

            // Карточка «Добавить локальные обои» в конце списка
            if (position == addPosition) {
                Glide.with(SettingsThemeFragment.this).clear(holder.image);
                holder.image.setPadding(dp(38), dp(24), dp(38), dp(24));
                holder.image.setScaleType(ImageView.ScaleType.CENTER);
                holder.image.setImageResource(R.drawable.ic_wallpaper_add);
                holder.check.setVisibility(View.GONE);
                holder.container.setOnLongClickListener(null);
                holder.container.setOnClickListener(v ->
                    launchDocumentPicker(galleryLauncher, "image/*"));
                return;
            }

            holder.image.setPadding(0, 0, 0, 0);
            holder.image.setScaleType(ImageView.ScaleType.CENTER_CROP);

            if (position < builtInCount) {
                // Встроенные обои
                Glide.with(SettingsThemeFragment.this)
                    .load(ThemeManager.getBuiltInWallpaperUri(position))
                    .override(dp(120), dp(68))
                    .centerCrop()
                    .into(holder.image);

                boolean selected = getThemeManager().getWallpaperUri() == null
                    && getThemeManager().getWallpaperIndex() == position;
                holder.check.setVisibility(selected ? View.VISIBLE : View.GONE);
                holder.container.setOnLongClickListener(null);

                holder.container.setOnClickListener(v -> {
                    int currentPosition = holder.getBindingAdapterPosition();
                    if (currentPosition != RecyclerView.NO_POSITION
                            && currentPosition < builtInCount) {
                        selectBuiltInWallpaper(currentPosition);
                        notifyDataSetChanged();
                    }
                });
            } else {
                // Локально добавленные обои
                int customIndex = position - builtInCount;
                if (customIndex < 0 || customIndex >= customWallpapers.size()) {
                    return;
                }
                Uri uri = customWallpapers.get(customIndex);
                Glide.with(SettingsThemeFragment.this)
                    .load(uri)
                    .override(dp(120), dp(68))
                    .centerCrop()
                    .into(holder.image);

                boolean selected = uri.equals(getThemeManager().getWallpaperUri());
                holder.check.setVisibility(selected ? View.VISIBLE : View.GONE);
                holder.container.setOnClickListener(v -> applyCustomWallpaper(uri));
                // Долгое нажатие удаляет локальные обои
                holder.container.setOnLongClickListener(v -> {
                    showDeleteWallpaperDialog(uri);
                    return true;
                });
            }
        }

        @Override
        public int getItemCount() {
            // Встроенные обои + локальные обои + кнопка добавления в конце
            return ThemeManager.BUILT_IN_WALLPAPERS.length + customWallpapers.size() + 1;
        }

        class Holder extends RecyclerView.ViewHolder {
            final FrameLayout container;
            final ImageView image;
            final ImageView check;

            Holder(FrameLayout container, ImageView image, ImageView check) {
                super(container);
                this.container = container;
                this.image = image;
                this.check = check;
            }
        }
    }

    private class DarkPaletteAdapter extends RecyclerView.Adapter<DarkPaletteAdapter.Holder> {

        private final List<ThemeManager.DarkStylePreset> presets = ThemeManager.getDarkStylePresets();

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();

            FrameLayout card = new FrameLayout(ctx);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(dp(168), dp(84));
            lp.setMarginEnd(dp(10));
            card.setLayoutParams(lp);

            LinearLayout content = new LinearLayout(ctx);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setGravity(Gravity.CENTER_VERTICAL);
            content.setPadding(dp(12), dp(10), dp(12), dp(10));
            content.setLayoutParams(new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

            View accentBar = new View(ctx);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(42), dp(4));
            barLp.bottomMargin = dp(8);
            accentBar.setLayoutParams(barLp);
            content.addView(accentBar);

            TextView title = new TextView(ctx);
            title.setTextColor(Color.WHITE);
            title.setTextSize(13f);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            content.addView(title);

            TextView sub = new TextView(ctx);
            sub.setTextColor(0xB3FFFFFF);
            sub.setTextSize(11f);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = dp(2);
            sub.setLayoutParams(subLp);
            content.addView(sub);

            ImageView check = new ImageView(ctx);
            FrameLayout.LayoutParams checkLp = new FrameLayout.LayoutParams(
                    dp(18), dp(18), Gravity.TOP | Gravity.END);
            checkLp.setMargins(0, dp(8), dp(8), 0);
            check.setLayoutParams(checkLp);
            check.setImageResource(R.drawable.ic_check_circle_white);

            card.addView(content);
            card.addView(check);
            return new Holder(card, accentBar, title, sub, check);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            ThemeManager.DarkStylePreset preset = presets.get(position);
            String activeId = ThemeManager.getDarkStyleId(requireContext());
            boolean selected = preset.id.equals(activeId);

            GradientDrawable bg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{preset.surfaceStart, preset.surfaceCenter, preset.surfaceEnd});
            bg.setCornerRadius(dp(12));
            bg.setStroke(dp(selected ? 2 : 1), selected ? preset.accentColor : preset.strokeColor);
            holder.card.setBackground(bg);

            GradientDrawable barBg = new GradientDrawable();
            barBg.setCornerRadius(dp(2));
            barBg.setColor(preset.accentColor);
            holder.accentBar.setBackground(barBg);

            holder.title.setText(preset.name);
            holder.sub.setText(preset.subtitle);
            holder.check.setColorFilter(preset.accentColor);
            holder.check.setVisibility(selected ? View.VISIBLE : View.GONE);

            holder.card.setOnClickListener(v -> {
                ThemeManager.setDarkStyleId(requireContext(), preset.id);
                if (getThemeManager().getThemeMode() == ThemeManager.ThemeMode.LIGHT && radioDark != null) {
                    radioDark.setChecked(true);
                } else {
                    cn.youth996.ui.core.CardConfigDialogs.notifyCardsAndWidgetsChanged(requireContext());
                    notifyDataSetChanged();
                    Toast.makeText(requireContext(), "Палитра: " + preset.name, Toast.LENGTH_SHORT).show();
                }
            });
        }

        @Override
        public int getItemCount() {
            return presets.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            final FrameLayout card;
            final View accentBar;
            final TextView title;
            final TextView sub;
            final ImageView check;

            Holder(FrameLayout card, View accentBar, TextView title, TextView sub, ImageView check) {
                super(card);
                this.card = card;
                this.accentBar = accentBar;
                this.title = title;
                this.sub = sub;
                this.check = check;
            }
        }
    }
}
