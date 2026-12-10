package cn.youth996.ui.settings;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

import cn.youth996.ui.R;
import cn.youth996.ui.core.CardConfigDialogs;
import cn.youth996.ui.core.CardPreferences;
import cn.youth996.ui.core.StatusBarPreferences;
import cn.youth996.ui.telemetry.BydMetricRegistry;

public class SettingsCardsFragment extends Fragment {

    private Switch switchShowCards;
    private Switch switchCardShadow;
    private SeekBar seekbarCardHeight;
    private SeekBar seekbarCardWidthScale;
    private SeekBar seekbarCardCornerRadius;
    private SeekBar seekbarCardAlpha;
    private SeekBar seekbarStatusbarAlpha;
    private SeekBar seekbarTaskbarAlpha;
    private TextView textCardHeightValue;
    private TextView textCardWidthScaleValue;
    private TextView textCardCornerValue;
    private TextView textCardAlphaValue;
    private TextView textStatusbarAlphaValue;
    private TextView textTaskbarAlphaValue;
    private RecyclerView recyclerCardsConfig;
    private View btnResetCards;

    private CardRowAdapter adapter;
    private boolean binding;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_cards, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initViews(view);
        loadSettings();
        setupListeners();
    }

    @Override
    public void onResume() {
        super.onResume();
        loadSettings();
    }

    private void initViews(View view) {
        switchShowCards = view.findViewById(R.id.switch_show_cards);
        switchCardShadow = view.findViewById(R.id.switch_card_shadow);
        seekbarCardHeight = view.findViewById(R.id.seekbar_card_height);
        seekbarCardWidthScale = view.findViewById(R.id.seekbar_card_width_scale);
        seekbarCardCornerRadius = view.findViewById(R.id.seekbar_card_corner_radius);
        seekbarCardAlpha = view.findViewById(R.id.seekbar_card_alpha);
        seekbarStatusbarAlpha = view.findViewById(R.id.seekbar_statusbar_alpha);
        seekbarTaskbarAlpha = view.findViewById(R.id.seekbar_taskbar_alpha);
        textCardHeightValue = view.findViewById(R.id.text_card_height_value);
        textCardWidthScaleValue = view.findViewById(R.id.text_card_width_scale_value);
        textCardCornerValue = view.findViewById(R.id.text_card_corner_value);
        textCardAlphaValue = view.findViewById(R.id.text_card_alpha_value);
        textStatusbarAlphaValue = view.findViewById(R.id.text_statusbar_alpha_value);
        textTaskbarAlphaValue = view.findViewById(R.id.text_taskbar_alpha_value);
        recyclerCardsConfig = view.findViewById(R.id.recycler_cards_config);
        btnResetCards = view.findViewById(R.id.btn_reset_cards);

        if (recyclerCardsConfig != null && getContext() != null) {
            recyclerCardsConfig.setLayoutManager(new LinearLayoutManager(requireContext()));
            adapter = new CardRowAdapter(requireContext(), () -> {
                if (adapter != null) {
                    adapter.notifyDataSetChanged();
                }
            });
            recyclerCardsConfig.setAdapter(adapter);
        }
    }

    private void loadSettings() {
        if (getContext() == null) return;
        Context ctx = requireContext();
        binding = true;

        if (switchShowCards != null) {
            switchShowCards.setChecked(CardPreferences.isShowCards(ctx));
        }
        int heightDp = CardPreferences.getCardHeightDp(ctx);
        if (seekbarCardHeight != null) {
            seekbarCardHeight.setProgress(Math.max(0, heightDp - CardPreferences.MIN_HEIGHT_DP));
        }
        if (textCardHeightValue != null) {
            textCardHeightValue.setText(heightDp + " dp");
        }

        int widthScale = CardPreferences.getCardWidthScalePct(ctx);
        if (seekbarCardWidthScale != null) {
            seekbarCardWidthScale.setProgress(Math.max(0, widthScale - CardPreferences.MIN_WIDTH_SCALE));
        }
        if (textCardWidthScaleValue != null) {
            textCardWidthScaleValue.setText(widthScale + "%");
        }

        int cornerRadius = CardPreferences.getCardCornerRadiusDp(ctx);
        if (seekbarCardCornerRadius != null) {
            seekbarCardCornerRadius.setProgress(cornerRadius);
        }
        if (textCardCornerValue != null) {
            textCardCornerValue.setText(cornerRadius + " dp");
        }

        int cardAlpha = CardPreferences.getCardAlphaPct(ctx);
        if (seekbarCardAlpha != null) {
            seekbarCardAlpha.setProgress(cardAlpha);
        }
        if (textCardAlphaValue != null) {
            textCardAlphaValue.setText(cardAlpha + "%");
        }

        int statusbarAlpha = StatusBarPreferences.getStatusBarAlphaPct(ctx);
        if (seekbarStatusbarAlpha != null) {
            seekbarStatusbarAlpha.setProgress(statusbarAlpha);
        }
        if (textStatusbarAlphaValue != null) {
            textStatusbarAlphaValue.setText(statusbarAlpha + "%");
        }

        int taskbarAlpha = StatusBarPreferences.getTaskbarAlphaPct(ctx);
        if (seekbarTaskbarAlpha != null) {
            seekbarTaskbarAlpha.setProgress(taskbarAlpha);
        }
        if (textTaskbarAlphaValue != null) {
            textTaskbarAlphaValue.setText(taskbarAlpha + "%");
        }

        if (switchCardShadow != null) {
            switchCardShadow.setChecked(CardPreferences.isCardShadow(ctx));
        }

        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        binding = false;
    }

    private void setupListeners() {
        if (switchShowCards != null) {
            switchShowCards.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (binding || getContext() == null) return;
                CardPreferences.setShowCards(requireContext(), isChecked);
                CardConfigDialogs.notifyCardsAndWidgetsChanged(requireContext());
            });
        }

        if (seekbarCardHeight != null) {
            seekbarCardHeight.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    int val = CardPreferences.MIN_HEIGHT_DP + progress;
                    if (textCardHeightValue != null) {
                        textCardHeightValue.setText(val + " dp");
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {
                    if (getContext() == null) return;
                    int val = CardPreferences.MIN_HEIGHT_DP + seekBar.getProgress();
                    CardPreferences.setCardHeightDp(requireContext(), val);
                    CardConfigDialogs.notifyCardsAndWidgetsChanged(requireContext());
                    if (adapter != null) adapter.notifyDataSetChanged();
                }
            });
        }

        if (seekbarCardWidthScale != null) {
            seekbarCardWidthScale.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    int val = CardPreferences.MIN_WIDTH_SCALE + progress;
                    if (textCardWidthScaleValue != null) {
                        textCardWidthScaleValue.setText(val + "%");
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {
                    if (getContext() == null) return;
                    int val = CardPreferences.MIN_WIDTH_SCALE + seekBar.getProgress();
                    CardPreferences.setCardWidthScalePct(requireContext(), val);
                    CardConfigDialogs.notifyCardsAndWidgetsChanged(requireContext());
                    if (adapter != null) adapter.notifyDataSetChanged();
                }
            });
        }

        if (seekbarCardCornerRadius != null) {
            seekbarCardCornerRadius.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (textCardCornerValue != null) {
                        textCardCornerValue.setText(progress + " dp");
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {
                    if (getContext() == null) return;
                    CardPreferences.setCardCornerRadiusDp(requireContext(), seekBar.getProgress());
                    CardConfigDialogs.notifyCardsAndWidgetsChanged(requireContext());
                }
            });
        }

        if (seekbarCardAlpha != null) {
            seekbarCardAlpha.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (textCardAlphaValue != null) {
                        textCardAlphaValue.setText(progress + "%");
                    }
                    if (fromUser && getContext() != null) {
                        CardPreferences.setCardAlphaPct(requireContext(), progress);
                        CardConfigDialogs.notifyCardsAndWidgetsChanged(requireContext());
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {
                    if (getContext() == null) return;
                    CardPreferences.setCardAlphaPct(requireContext(), seekBar.getProgress());
                    CardConfigDialogs.notifyCardsAndWidgetsChanged(requireContext());
                }
            });
        }

        if (seekbarStatusbarAlpha != null) {
            seekbarStatusbarAlpha.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (textStatusbarAlphaValue != null) {
                        textStatusbarAlphaValue.setText(progress + "%");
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

        if (seekbarTaskbarAlpha != null) {
            seekbarTaskbarAlpha.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (textTaskbarAlphaValue != null) {
                        textTaskbarAlphaValue.setText(progress + "%");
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

        if (switchCardShadow != null) {
            switchCardShadow.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (binding || getContext() == null) return;
                CardPreferences.setCardShadow(requireContext(), isChecked);
                CardConfigDialogs.notifyCardsAndWidgetsChanged(requireContext());
            });
        }

        if (btnResetCards != null) {
            btnResetCards.setOnClickListener(v -> {
                if (getContext() == null) return;
                Context ctx = requireContext();
                CardPreferences.setCardHeightDp(ctx, CardPreferences.DEFAULT_HEIGHT_DP);
                CardPreferences.setCardWidthScalePct(ctx, CardPreferences.DEFAULT_WIDTH_SCALE);
                CardPreferences.setCardCornerRadiusDp(ctx, 16);
                CardPreferences.setCardAlphaPct(ctx, 85);
                CardPreferences.setCardShadow(ctx, true);
                StatusBarPreferences.setStatusBarAlphaPct(ctx, StatusBarPreferences.DEFAULT_BAR_ALPHA_PCT);
                StatusBarPreferences.setTaskbarAlphaPct(ctx, StatusBarPreferences.DEFAULT_BAR_ALPHA_PCT);
                for (String id : CardPreferences.ALL_CARD_IDS) {
                    CardPreferences.setCustomCardWidthDp(ctx, id, 0);
                }
                loadSettings();
                CardConfigDialogs.notifyCardsAndWidgetsChanged(ctx);
            });
        }
    }

    private static final class CardRowAdapter extends RecyclerView.Adapter<CardRowAdapter.VH> {
        private final Context ctx;
        private final Runnable onUpdated;

        CardRowAdapter(Context ctx, Runnable onUpdated) {
            this.ctx = ctx;
            this.onUpdated = onUpdated;
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_card_setting_row, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            String cardId = CardPreferences.ALL_CARD_IDS.get(position);
            holder.title.setText(CardPreferences.getCardTitle(cardId));
            holder.summary.setText(buildSummary(ctx, cardId));

            holder.toggle.setOnCheckedChangeListener(null);
            holder.toggle.setChecked(CardPreferences.isCardEnabled(ctx, cardId));
            holder.toggle.setOnCheckedChangeListener((b, isChecked) -> {
                CardPreferences.setCardEnabled(ctx, cardId, isChecked);
                CardConfigDialogs.notifyCardsAndWidgetsChanged(ctx);
                holder.summary.setText(buildSummary(ctx, cardId));
            });

            View.OnClickListener openConfig = v ->
                    CardConfigDialogs.showSingleCardConfigDialog(ctx, cardId, onUpdated);
            holder.btnConfig.setOnClickListener(openConfig);
            holder.itemView.setOnClickListener(openConfig);
        }

        @Override
        public int getItemCount() {
            return CardPreferences.ALL_CARD_IDS.size();
        }

        private static String buildSummary(Context ctx, String cardId) {
            int customW = CardPreferences.getCustomCardWidthDp(ctx, cardId);
            int effW = CardPreferences.getEffectiveCardWidthDp(ctx, cardId);
            String widthPart = customW > 0
                    ? ("Ширина: " + customW + " dp")
                    : ("Ширина: Авто (" + effW + " dp)");

            if (CardPreferences.CARD_NAV.equals(cardId)) {
                return widthPart + " · " + (CardPreferences.isNavShowShortcuts(ctx)
                        ? "кнопки Домой/Работа вкл" : "кнопки скрыты");
            }
            if (CardPreferences.CARD_MUSIC.equals(cardId)) {
                return widthPart + " · обложка: " + (CardPreferences.isMusicShowCover(ctx) ? "вкл" : "выкл")
                        + ", управление: " + (CardPreferences.isMusicShowControls(ctx) ? "вкл" : "выкл");
            }
            if (CardPreferences.CARD_VEHICLE.equals(cardId)) {
                String m1 = CardPreferences.getVehicleExtraMetric1(ctx);
                String m2 = CardPreferences.getVehicleExtraMetric2(ctx);
                int extras = (m1.isEmpty() ? 0 : 1) + (m2.isEmpty() ? 0 : 1);
                String infoPart = extras == 0 ? "только управление" : ("доп. параметров: " + extras);
                if (extras == 1) {
                    BydMetricRegistry.MetricDef def = BydMetricRegistry.find(m1.isEmpty() ? m2 : m1);
                    if (def != null) infoPart = def.shortLabel;
                }
                return widthPart + " · " + infoPart;
            }
            if (CardPreferences.CARD_TIRE.equals(cardId)) {
                String unit = CardPreferences.isTireUnitKpa(ctx) ? "кПа" : "bar";
                String temp = CardPreferences.isTireShowTemp(ctx) ? ", t°C вкл" : ", t°C выкл";
                return widthPart + " · " + unit + temp;
            }
            if (CardPreferences.CARD_TECH.equals(cardId)) {
                List<String> metrics = CardPreferences.getTechCardMetrics(ctx);
                return widthPart + " · параметров: " + metrics.size();
            }
            if (CardPreferences.CARD_APPS.equals(cardId)) {
                return widthPart + " · подписи: " + (CardPreferences.isAppsShowLabels(ctx) ? "вкл" : "выкл");
            }
            return widthPart;
        }

        static final class VH extends RecyclerView.ViewHolder {
            final TextView title;
            final TextView summary;
            final TextView btnConfig;
            final Switch toggle;

            VH(@NonNull View itemView) {
                super(itemView);
                title = itemView.findViewById(R.id.text_card_title);
                summary = itemView.findViewById(R.id.text_card_summary);
                btnConfig = itemView.findViewById(R.id.btn_card_configure);
                toggle = itemView.findViewById(R.id.switch_card_enabled);
            }
        }
    }
}
