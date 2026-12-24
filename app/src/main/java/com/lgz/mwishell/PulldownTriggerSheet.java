package com.lgz.mwishell;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.slider.Slider;

/**
 * Material3 bottom sheet for the configurable top-edge pull-down trigger zone
 * (1.1.4). The preview shows a full-width top band whose height tracks the
 * slider (24-240dp, scaled into the preview card). Every drag applies and
 * persists immediately via the host; "恢复默认" returns to 96dp; "完成" only
 * closes the sheet.
 */
public final class PulldownTriggerSheet {

    public interface Host {
        /** A new trigger-zone height was chosen: apply it now and persist. */
        void onPulldownTriggerChanged(int dp);

        /** The sheet was dismissed (so the host can drop its reference). */
        void onPulldownTriggerSheetDismissed();
    }

    /** Preview card height in dp; also the maximum visual band height. */
    private static final float PREVIEW_CARD_DP = 140f;
    /** Minimum visual band height in dp so the label always fits. */
    private static final float PREVIEW_BAND_MIN_DP = 24f;

    private final BottomSheetDialog dialog;
    private final PulldownTriggerSettings settings;
    private final Host host;
    private final Slider slider;
    private final TextView valueView;
    private final TextView bandLabel;
    private final View previewBand;
    private final float density;

    private boolean updating;
    private int value;
    private boolean shown;

    public PulldownTriggerSheet(AppCompatActivity activity, PulldownTriggerSettings settings,
                                Host host) {
        this.settings = settings;
        this.host = host;
        this.density = activity.getResources().getDisplayMetrics().density;
        dialog = new BottomSheetDialog(activity);
        View content = LayoutInflater.from(activity)
                .inflate(R.layout.sheet_pulldown_trigger, null, false);
        dialog.setContentView(content);

        slider = content.findViewById(R.id.pulldown_trigger_slider);
        valueView = content.findViewById(R.id.pulldown_trigger_value);
        bandLabel = content.findViewById(R.id.pulldown_trigger_preview_band_label);
        previewBand = content.findViewById(R.id.pulldown_trigger_preview_band);

        slider.addOnChangeListener((s, v, fromUser) -> {
            if (updating || !fromUser) {
                return;
            }
            value = PulldownTriggerSettings.clamp(Math.round(v));
            syncControls();
            host.onPulldownTriggerChanged(value);
        });

        content.findViewById(R.id.pulldown_trigger_restore_default)
                .setOnClickListener(v -> {
                    value = PulldownTriggerSettings.DEFAULT_DP;
                    syncControls();
                    host.onPulldownTriggerChanged(value);
                });

        content.findViewById(R.id.pulldown_trigger_done).setOnClickListener(v -> dismiss());

        dialog.setOnDismissListener(d -> {
            if (shown) {
                shown = false;
                host.onPulldownTriggerSheetDismissed();
            }
        });
    }

    public boolean isShowing() {
        return dialog.isShowing();
    }

    public void show() {
        value = settings.getHeightDp();
        syncControls();
        dialog.show();
        shown = true;
        Window window = dialog.getWindow();
        if (window != null) {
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
        float v = (float) PulldownTriggerSettings.clamp(value);
        if (Math.abs(slider.getValue() - v) > 0.01f) {
            slider.setValue(v);
        }
        updating = false;

        valueView.setText(valueView.getContext()
                .getString(R.string.pulldown_trigger_value, value));
        bandLabel.setText(bandLabel.getContext()
                .getString(R.string.pulldown_trigger_preview_band, value));

        // Scale the 24-240dp range into a preview band of 24-140dp so the
        // full range stays visible inside the fixed-height preview card.
        float frac = (value - PulldownTriggerSettings.MIN_DP)
                / (float) (PulldownTriggerSettings.MAX_DP - PulldownTriggerSettings.MIN_DP);
        frac = Math.max(0f, Math.min(1f, frac));
        int minPx = Math.round(PREVIEW_BAND_MIN_DP * density);
        int maxPx = Math.round(PREVIEW_CARD_DP * density);
        int bandPx = minPx + Math.round((maxPx - minPx) * frac);
        ViewGroup.LayoutParams lp = previewBand.getLayoutParams();
        if (lp.height != bandPx) {
            lp.height = bandPx;
            previewBand.setLayoutParams(lp);
        }
    }
}
