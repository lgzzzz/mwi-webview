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
 * Material3 bottom sheet for the adjustable bottom safe area (1.1.4).
 *
 * <p>The safe area is the total dark space below the game page and includes
 * the always-visible system navigation bar. The slider's lower bound is the
 * live navigation bar height (24dp gesture / 48dp three-button), so dragging
 * can never place the page underneath the navigation bar. Dragging switches
 * to manual mode, applies the value live to the activity (which also moves
 * the real root bottom padding) and persists it. Auto mode follows
 * max(navigation bar, bottom rounded corners, bottom cutout); "恢复自动"
 * returns to that mode and "完成" only closes the sheet.</p>
 */
public final class BottomSafeAreaSheet {

    public interface Host {
        int getRecommendedBottomSafeAreaDp();

        /** Current system navigation bar height in dp (rounded up). */
        int getNavigationBarMinDp();

        /** Drawing hint for the preview: three keys vs. a gesture pill. */
        boolean isThreeButtonNavigation();

        /** A value was changed by the user: apply it now and persist it. */
        void onBottomSafeAreaChanged(int dp, boolean auto);

        /** The sheet was dismissed (so the host can drop its reference). */
        void onBottomSafeAreaSheetDismissed();
    }

    private final BottomSheetDialog dialog;
    private final BottomSafeAreaSettings settings;
    private final Host host;
    private final Slider slider;
    private final MaterialSwitch autoSwitch;
    private final TextView valueView;
    private final TextView recommendedView;
    private final TextView rangeView;
    private final TextView minView;
    private final TextView bandLabel;
    private final TextView previewOk;
    private final View previewBand;
    private final View previewPill;
    private final View previewThreeKeys;
    private final float density;

    private boolean updating;
    private boolean auto;
    private int value;
    private int recommended;
    private int minNavDp;
    private boolean shown;

    public BottomSafeAreaSheet(AppCompatActivity activity, BottomSafeAreaSettings settings, Host host) {
        this.settings = settings;
        this.host = host;
        this.density = activity.getResources().getDisplayMetrics().density;
        dialog = new BottomSheetDialog(activity);
        View content = LayoutInflater.from(activity)
                .inflate(R.layout.sheet_bottom_safe_area, null, false);
        dialog.setContentView(content);

        slider = content.findViewById(R.id.bottom_safe_slider);
        autoSwitch = content.findViewById(R.id.bottom_safe_auto_switch);
        valueView = content.findViewById(R.id.bottom_safe_value);
        recommendedView = content.findViewById(R.id.bottom_safe_recommended);
        rangeView = content.findViewById(R.id.bottom_safe_range);
        minView = content.findViewById(R.id.bottom_safe_min);
        bandLabel = content.findViewById(R.id.bottom_safe_preview_band_label);
        previewOk = content.findViewById(R.id.bottom_safe_preview_ok);
        previewBand = content.findViewById(R.id.bottom_safe_preview_band);
        previewPill = content.findViewById(R.id.bottom_safe_preview_pill);
        previewThreeKeys = content.findViewById(R.id.bottom_safe_preview_three_keys);

        slider.addOnChangeListener((s, v, fromUser) -> {
            if (updating || !fromUser) {
                return;
            }
            auto = false;
            value = Math.max(minNavDp,
                    BottomSafeAreaSettings.clamp(Math.round(v)));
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
                value = Math.max(minNavDp, Math.round(slider.getValue()));
            }
            syncControls();
            applyToHost();
        });

        content.findViewById(R.id.bottom_safe_restore_auto).setOnClickListener(v -> {
            auto = true;
            value = recommended;
            syncControls();
            applyToHost();
        });

        content.findViewById(R.id.bottom_safe_done).setOnClickListener(v -> dismiss());

        dialog.setOnDismissListener(d -> {
            if (shown) {
                shown = false;
                host.onBottomSafeAreaSheetDismissed();
            }
        });
    }

    public boolean isShowing() {
        return dialog.isShowing();
    }

    public void show() {
        recommended = BottomSafeAreaSettings.clamp(host.getRecommendedBottomSafeAreaDp());
        minNavDp = Math.max(0, Math.min(BottomSafeAreaSettings.MAX_DP,
                host.getNavigationBarMinDp()));
        if (recommended < minNavDp) {
            recommended = minNavDp;
        }
        auto = settings.isAuto();
        value = settings.getEffectiveDp(recommended, minNavDp);
        if (value < minNavDp) {
            value = minNavDp;
        }
        syncControls();
        dialog.show();
        shown = true;
        Window window = dialog.getWindow();
        if (window != null) {
            // Dim the game strongly enough that live changes to the root
            // bottom padding remain visible around the sheet.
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
        if (slider.getValueFrom() != (float) minNavDp) {
            slider.setValueFrom((float) minNavDp);
        }
        if (slider.getValueTo() != (float) BottomSafeAreaSettings.MAX_DP) {
            slider.setValueTo((float) BottomSafeAreaSettings.MAX_DP);
        }
        float v = (float) Math.max(minNavDp,
                Math.min(BottomSafeAreaSettings.MAX_DP, value));
        if (Math.abs(slider.getValue() - v) > 0.01f) {
            slider.setValue(v);
        }
        updating = false;

        valueView.setText(valueView.getContext().getString(R.string.bottom_safe_value, value));
        recommendedView.setText(recommendedView.getContext()
                .getString(R.string.bottom_safe_recommended, recommended));
        rangeView.setText(rangeView.getContext()
                .getString(R.string.bottom_safe_range, minNavDp));
        minView.setText(minView.getContext()
                .getString(R.string.bottom_safe_min, minNavDp));

        ViewGroup.LayoutParams lp = previewBand.getLayoutParams();
        int bandPx = Math.round(value * density);
        if (lp.height != bandPx) {
            lp.height = bandPx;
            previewBand.setLayoutParams(lp);
        }
        bandLabel.setText(bandLabel.getContext()
                .getString(R.string.bottom_safe_preview_band, value));

        boolean three = host.isThreeButtonNavigation();
        previewPill.setVisibility(three ? View.GONE : View.VISIBLE);
        previewThreeKeys.setVisibility(three ? View.VISIBLE : View.GONE);
        previewOk.setVisibility(value >= recommended ? View.VISIBLE : View.INVISIBLE);
    }

    private void applyToHost() {
        host.onBottomSafeAreaChanged(BottomSafeAreaSettings.clamp(value), auto);
    }
}
