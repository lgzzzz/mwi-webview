package com.lgz.mwishell;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;

/**
 * Material3 bottom sheet for the adjustable top safe area (1.1.0).
 *
 * <p>Everything is applied live: dragging the slider switches to manual mode
 * (auto off) and immediately calls back into the host, which updates the root
 * padding behind this dimmed dialog and persists the value. The automatic
 * switch follows the display's recommended height (cutout top / rounded
 * corners); "恢复自动" returns to that mode. "完成" only closes the sheet - all
 * changes were already applied and persisted.</p>
 */
public final class TopSafeAreaSheet {

    public interface Host {
        int getRecommendedTopSafeAreaDp();

        /** A value was changed by the user: apply it now and persist it. */
        void onTopSafeAreaChanged(int dp, boolean auto);

        /** The sheet was dismissed (so the host can drop its reference). */
        void onTopSafeAreaSheetDismissed();
    }

    private final BottomSheetDialog dialog;
    private final TopSafeAreaSettings settings;
    private final Host host;
    private final Slider slider;
    private final MaterialSwitch autoSwitch;
    private final TextView valueView;
    private final TextView recommendedView;
    private final View previewBand;
    private final TextView bandLabel;
    private final View previewOk;
    private final float density;

    private boolean updating;
    private boolean auto;
    private int value;
    private int recommended;
    private boolean shown;

    public TopSafeAreaSheet(AppCompatActivity activity, TopSafeAreaSettings settings, Host host) {
        this.settings = settings;
        this.host = host;
        this.density = activity.getResources().getDisplayMetrics().density;
        dialog = new BottomSheetDialog(activity);
        View content = LayoutInflater.from(activity)
                .inflate(R.layout.sheet_top_safe_area, null, false);
        dialog.setContentView(content);

        slider = content.findViewById(R.id.top_safe_slider);
        autoSwitch = content.findViewById(R.id.top_safe_auto_switch);
        valueView = content.findViewById(R.id.top_safe_value);
        recommendedView = content.findViewById(R.id.top_safe_recommended);
        previewBand = content.findViewById(R.id.top_safe_preview_band);
        bandLabel = content.findViewById(R.id.top_safe_preview_band_label);
        previewOk = content.findViewById(R.id.top_safe_preview_ok);

        slider.addOnChangeListener((s, v, fromUser) -> {
            if (updating || !fromUser) {
                return;
            }
            auto = false;
            value = TopSafeAreaSettings.clamp(Math.round(v));
            syncControls();
            applyToHost();
        });

        autoSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (updating) {
                return;
            }
            auto = checked;
            if (auto) {
                value = recommended;
            } else {
                value = TopSafeAreaSettings.clamp(Math.round(slider.getValue()));
            }
            syncControls();
            applyToHost();
        });

        content.findViewById(R.id.top_safe_restore_auto).setOnClickListener(v -> {
            auto = true;
            value = recommended;
            syncControls();
            applyToHost();
        });

        content.findViewById(R.id.top_safe_done).setOnClickListener(v -> dismiss());

        dialog.setOnDismissListener(d -> {
            if (shown) {
                shown = false;
                host.onTopSafeAreaSheetDismissed();
            }
        });
    }

    public boolean isShowing() {
        return dialog.isShowing();
    }

    public void show() {
        recommended = TopSafeAreaSettings.clamp(host.getRecommendedTopSafeAreaDp());
        auto = settings.isAuto();
        value = settings.getEffectiveDp(recommended);
        syncControls();
        dialog.show();
        shown = true;
        Window window = dialog.getWindow();
        if (window != null) {
            // Dim the game behind the sheet strongly enough that the live
            // top-safe-area change remains clearly visible above the sheet.
            window.setDimAmount(0.55f);
        }
    }

    public void dismiss() {
        try {
            dialog.dismiss();
        } catch (Throwable ignored) {
        }
    }

    private void syncControls() {
        updating = true;
        if (autoSwitch.isChecked() != auto) {
            autoSwitch.setChecked(auto);
        }
        float v = (float) TopSafeAreaSettings.clamp(value);
        if (Math.abs(slider.getValue() - v) > 0.01f) {
            slider.setValue(v);
        }
        updating = false;

        valueView.setText(valueView.getContext().getString(R.string.top_safe_value, value));
        recommendedView.setText(recommendedView.getContext()
                .getString(R.string.top_safe_recommended, recommended));

        ViewGroup.LayoutParams lp = previewBand.getLayoutParams();
        int bandPx = Math.round(value * density);
        if (lp.height != bandPx) {
            lp.height = bandPx;
            previewBand.setLayoutParams(lp);
        }
        bandLabel.setText(bandLabel.getContext()
                .getString(R.string.top_safe_preview_band, value));
        bandLabel.setVisibility(value >= 24 ? View.VISIBLE : View.INVISIBLE);
        previewOk.setVisibility(value >= recommended ? View.VISIBLE : View.INVISIBLE);
        previewOk.setAlpha(value >= recommended ? 1f : 0f);
    }

    private void applyToHost() {
        host.onTopSafeAreaChanged(TopSafeAreaSettings.clamp(value), auto);
    }
}
