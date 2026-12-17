package cn.youth996.ui.settings;

import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import cn.youth996.ui.R;

public class SettingsAboutFragment extends Fragment {

    private TextView textVersion;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_about, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        textVersion = view.findViewById(R.id.text_version);
        setupVersion();
    }

    private void setupVersion() {
        if (textVersion == null) return;
        try {
            if (getContext() != null) {
                String packageName = requireContext().getPackageName();
                PackageInfo packageInfo =
                        requireContext().getPackageManager().getPackageInfo(packageName, 0);
                textVersion.setText("Версия " + packageInfo.versionName);
                return;
            }
        } catch (Exception ignored) {
        }
        textVersion.setText("Версия 1.0.0");
    }
}
