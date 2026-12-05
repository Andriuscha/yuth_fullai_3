package cn.youth996.ui.settings;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import cn.youth996.ui.R;
import cn.youth996.ui.core.FloatingWindowManager;

public class SettingsDialogFragment extends DialogFragment {

    private RadioGroup radioGroupTabs;
    private RadioButton radioBasic;
    private RadioButton radioTheme;
    private RadioButton radioCards;
    private RadioButton radioSystem;
    private RadioButton radioAbout;
    private FrameLayout contentContainer;

    private Fragment currentFragment;

    /** 打开设置前悬浮地图是否在显示（用于关闭设置后自动恢复） */
    private boolean floatMapWasShowing = false;

    /** 转去窗口自定义时，关闭设置弹窗不要自动恢复悬浮地图（由自定义面板接管） */
    private boolean suppressFloatMapResume = false;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(DialogFragment.STYLE_NO_TITLE, android.R.style.Theme_Dialog);
    }

    @Override
    public void onDismiss(@NonNull android.content.DialogInterface dialog) {
        super.onDismiss(dialog);
        // 弹窗关闭 → 恢复悬浮地图（如果打开前在显示）
        // 若正在进入窗口自定义，则跳过，避免悬浮地图盖住自定义边框/输入框
        if (!suppressFloatMapResume && getContext() != null && floatMapWasShowing) {
            FloatingWindowManager.resumeAmapFloatMap(getContext());
        }
    }

    /**
     * 打开窗口自定义时关闭设置弹窗，但不自动恢复悬浮地图。
     * 自定义面板会先隐藏悬浮窗，并在调整结束后按需要重新打开。
     */
    public void dismissForCustomize() {
        suppressFloatMapResume = true;
        dismissAllowingStateLoss();
    }

    /** 打开设置前悬浮地图是否在显示（供自定义面板判断调整后是否需要重新打开） */
    public boolean wasFloatMapShowingBeforeSettings() {
        return floatMapWasShowing;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dialog_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        initViews(view);
        setupListeners();
        updateTabTextColors();
        showContent(0);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        return dialog;
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog != null && dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                dpToPx(960),
                dpToPx(460)
            );
        }
        // 弹窗显示 → 暂停悬浮地图（避免被遮挡）
        if (getContext() != null) {
            floatMapWasShowing = FloatingWindowManager.isAmapFloatShowing();
            if (floatMapWasShowing) {
                FloatingWindowManager.pauseAmapFloatMap(getContext());
            }
        }
    }

    private void initViews(View view) {
        radioGroupTabs = view.findViewById(R.id.radio_group_tabs);
        radioBasic = view.findViewById(R.id.radio_basic);
        radioTheme = view.findViewById(R.id.radio_theme);
        radioCards = view.findViewById(R.id.radio_cards);
        radioSystem = view.findViewById(R.id.radio_system);
        radioAbout = view.findViewById(R.id.radio_about);
        contentContainer = view.findViewById(R.id.content_container);
    }

    private void setupListeners() {
        if (radioGroupTabs != null) {
            radioGroupTabs.setOnCheckedChangeListener((group, checkedId) -> {
                updateTabTextColors();
                if (checkedId == R.id.radio_basic) {
                    showContent(0);
                } else if (checkedId == R.id.radio_theme) {
                    showContent(1);
                } else if (checkedId == R.id.radio_cards) {
                    showContent(2);
                } else if (checkedId == R.id.radio_system) {
                    showContent(3);
                } else if (checkedId == R.id.radio_about) {
                    showContent(4);
                }
            });
        }
    }

    /**
     * 左侧 Tab 选中/未选中文字颜色联动。
     *
     * RadioButton 的 android:textColor 无法随 state_checked 切换，
     * 这里在 checked 变更时手动把选中项染成 @color/settings_tab_text_checked（昼夜模式不同），
     * 其他项恢复普通色，保证选中高亮完整。
     */
    private void updateTabTextColors() {
        if (getContext() == null || radioGroupTabs == null) return;
        int checkedId = radioGroupTabs.getCheckedRadioButtonId();
        int checkedColor = ContextCompat.getColor(requireContext(), R.color.settings_tab_text_checked);
        int normalColor = ContextCompat.getColor(requireContext(), R.color.settings_tab_text);
        for (int i = 0; i < radioGroupTabs.getChildCount(); i++) {
            View child = radioGroupTabs.getChildAt(i);
            if (!(child instanceof RadioButton)) continue;
            RadioButton rb = (RadioButton) child;
            rb.setTextColor(rb.getId() == checkedId ? checkedColor : normalColor);
        }
    }

    private void showContent(int index) {
        Fragment fragment;
        String tag;

        switch (index) {
            case 0:
                fragment = new SettingsBasicFragment();
                tag = "basic";
                break;
            case 1:
                fragment = new SettingsThemeFragment();
                tag = "theme";
                break;
            case 2:
                fragment = new SettingsCardsFragment();
                tag = "cards";
                break;
            case 3:
                fragment = new SettingsSystemFragment();
                tag = "system";
                break;
            case 4:
            default:
                fragment = new SettingsAboutFragment();
                tag = "about";
                break;
        }

        if (currentFragment != null && currentFragment.getTag() != null && 
            currentFragment.getTag().equals(tag)) {
            return;
        }

        FragmentTransaction transaction = getChildFragmentManager().beginTransaction();
        
        if (currentFragment != null) {
            transaction.hide(currentFragment);
        }

        Fragment existingFragment = getChildFragmentManager().findFragmentByTag(tag);
        if (existingFragment != null) {
            transaction.show(existingFragment);
            currentFragment = existingFragment;
        } else {
            transaction.add(R.id.content_container, fragment, tag);
            currentFragment = fragment;
        }

        transaction.commit();
    }

    private int dpToPx(int dp) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }
}
