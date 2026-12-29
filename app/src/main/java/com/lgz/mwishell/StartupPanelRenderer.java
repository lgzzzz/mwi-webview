package com.lgz.mwishell;

import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Renders the startup-overlay summary, live totals, checklist rows and the
 * completion-hold dismiss behavior. Extracted unchanged from MainActivity.
 */
final class StartupPanelRenderer {

    private final MainActivity activity;

    StartupPanelRenderer(MainActivity activity) {
        this.activity = activity;
    }

    void refreshStartupUi() {
        if (activity.loadingOverlay == null) {
            return;
        }
        StartupCoordinator startup = activity.startup;
        StartupTrace trace = startup.startupTrace;
        boolean completed = trace != null && trace.isCompleted();
        long totalMs = trace == null ? 0L : trace.getTotalMs();

        if (activity.startupTotalView != null) {
            activity.startupTotalView.setText(activity.getString(R.string.startup_total_format,
                    StartupCoordinator.formatDuration(totalMs)));
        }
        if (activity.uiMode == MainActivity.UiMode.FIRST_FETCH_FAILED) {
            if (activity.loadingProgress != null) {
                activity.loadingProgress.setVisibility(View.GONE);
            }
            if (activity.loadingText != null) {
                activity.loadingText.setText(R.string.first_run_failed_title);
            }
            if (activity.startupCurrentView != null) {
                activity.startupCurrentView.setText(R.string.startup_current_failed);
            }
        } else if (activity.uiMode == MainActivity.UiMode.FIRST_FETCH_LOADING) {
            if (activity.loadingProgress != null) {
                activity.loadingProgress.setVisibility(View.VISIBLE);
            }
            if (activity.loadingText != null) {
                activity.loadingText.setText(R.string.first_run_loading);
            }
        } else if (completed) {
            if (activity.loadingProgress != null) {
                activity.loadingProgress.setVisibility(View.GONE);
            }
            if (activity.loadingText != null) {
                activity.loadingText.setText(activity.getString(R.string.startup_complete_title,
                        StartupCoordinator.formatDuration(totalMs)));
            }
            if (activity.startupCurrentView != null) {
                activity.startupCurrentView.setText(activity.getString(
                        R.string.startup_complete_current,
                        StartupCoordinator.formatDuration(totalMs)));
            }
        } else if (trace != null) {
            if (activity.uiMode == MainActivity.UiMode.PAGE_LOADING
                    || activity.uiMode == MainActivity.UiMode.PAGE_READY) {
                if (activity.loadingProgress != null) {
                    activity.loadingProgress.setVisibility(View.VISIBLE);
                }
                if (activity.loadingText != null) {
                    activity.loadingText.setText(R.string.startup_log_title);
                }
            }
            if (activity.startupCurrentView != null) {
                StartupTrace.Step current = trace.getCurrentStep();
                if (current != null) {
                    activity.startupCurrentView.setText(activity.getString(
                            R.string.startup_current_format,
                            current.label,
                            StartupCoordinator.formatDuration(trace.getElapsedMs(current.id))));
                } else {
                    activity.startupCurrentView.setText(R.string.startup_current_waiting);
                }
            }
        }
        if (trace != null) {
            rebuildStartupChecklist(trace, completed);
        } else if (activity.startupLogList != null) {
            activity.startupLogList.removeAllViews();
            startup.startupRowDurationViews.clear();
            startup.lastStartupListSignature = "";
        }
    }

    void updateStartupLiveTexts(StartupTrace trace) {
        if (trace == null || trace.isCompleted()) {
            return;
        }
        StartupCoordinator startup = activity.startup;
        if (activity.startupTotalView != null) {
            activity.startupTotalView.setText(activity.getString(R.string.startup_total_format,
                    StartupCoordinator.formatDuration(trace.getTotalMs())));
        }
        if (activity.startupCurrentView != null
                && activity.uiMode != MainActivity.UiMode.FIRST_FETCH_FAILED) {
            StartupTrace.Step current = trace.getCurrentStep();
            if (current != null) {
                activity.startupCurrentView.setText(activity.getString(
                        R.string.startup_current_format,
                        current.label,
                        StartupCoordinator.formatDuration(trace.getElapsedMs(current.id))));
            } else {
                activity.startupCurrentView.setText(R.string.startup_current_waiting);
            }
        }
        for (Map.Entry<String, TextView> entry : startup.startupRowDurationViews.entrySet()) {
            StartupTrace.Step step = trace.getStep(entry.getKey());
            if (step != null && step.status == StartupTrace.Status.RUNNING) {
                entry.getValue().setText(StartupCoordinator.formatDuration(
                        trace.getElapsedMs(step.id)));
            }
        }
    }

    private void rebuildStartupChecklist(StartupTrace trace, boolean completed) {
        if (activity.startupLogList == null) {
            return;
        }
        StartupCoordinator startup = activity.startup;
        startup.lastStartupListSignature = StartupCoordinator.buildStartupSignature(trace);
        List<StartupTrace.Step> allSteps = trace.getSteps();
        List<StartupTrace.Step> ordered = new ArrayList<>(allSteps.size());
        for (StartupTrace.Step step : allSteps) {
            if (!step.background) {
                ordered.add(step);
            }
        }
        // Background steps are shown last, visually muted and labeled 后台·不阻塞.
        for (StartupTrace.Step step : allSteps) {
            if (step.background) {
                ordered.add(step);
            }
        }

        activity.startupLogList.removeAllViews();
        startup.startupRowDurationViews.clear();

        int colorOnSurface = resolveThemeColor(
                com.google.android.material.R.attr.colorOnSurface, 0xFFEDEDED);
        int colorOnSurfaceVariant = resolveThemeColor(
                com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFBDBDBD);
        int colorPrimary = resolveThemeColor(
                com.google.android.material.R.attr.colorPrimary, 0xFFD0BCFF);
        int colorError = resolveThemeColor(
                com.google.android.material.R.attr.colorError, 0xFFF2B8B5);

        StartupTrace.Step current = completed ? null : trace.getCurrentStep();
        View currentRow = null;
        for (StartupTrace.Step step : ordered) {
            boolean isCurrent = current != null && current.id.equals(step.id);
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            row.setPadding(activity.dp(2), activity.dp(5), activity.dp(2), activity.dp(5));
            if (step.background) {
                row.setAlpha(0.62f);
            }

            int symbolColor;
            int nameColor;
            int durationColor;
            if (step.background) {
                symbolColor = colorOnSurfaceVariant;
                nameColor = colorOnSurfaceVariant;
                durationColor = colorOnSurfaceVariant;
            } else {
                switch (step.status) {
                    case RUNNING:
                        symbolColor = colorPrimary;
                        nameColor = colorOnSurface;
                        durationColor = colorPrimary;
                        break;
                    case DONE:
                        symbolColor = colorPrimary;
                        nameColor = colorOnSurface;
                        durationColor = colorOnSurfaceVariant;
                        break;
                    case FAILED:
                        symbolColor = colorError;
                        nameColor = colorOnSurface;
                        durationColor = colorError;
                        break;
                    case SKIPPED:
                        symbolColor = colorOnSurfaceVariant;
                        nameColor = colorOnSurfaceVariant;
                        durationColor = colorOnSurfaceVariant;
                        break;
                    case PENDING:
                    default:
                        symbolColor = colorOnSurfaceVariant;
                        nameColor = colorOnSurfaceVariant;
                        durationColor = colorOnSurfaceVariant;
                        break;
                }
            }

            TextView symbolView = new TextView(activity);
            symbolView.setText(getStartupSymbol(step.status));
            symbolView.setTextColor(symbolColor);
            symbolView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            symbolView.setTypeface(Typeface.DEFAULT_BOLD);
            symbolView.setGravity(Gravity.CENTER);
            symbolView.setIncludeFontPadding(false);
            symbolView.setMinWidth(activity.dp(22));
            symbolView.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(symbolView);

            TextView nameView = new TextView(activity);
            String label = step.background
                    ? activity.getString(R.string.startup_background_label, step.label)
                    : step.label;
            nameView.setText(label);
            nameView.setTextColor(nameColor);
            nameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            nameView.setMaxLines(2);
            nameView.setEllipsize(TextUtils.TruncateAt.END);
            nameView.setLineSpacing(0f, 1.05f);
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            nameParams.setMarginStart(activity.dp(8));
            nameView.setLayoutParams(nameParams);
            if (isCurrent || step.status == StartupTrace.Status.RUNNING) {
                nameView.setTypeface(Typeface.DEFAULT_BOLD);
            }
            row.addView(nameView);

            TextView durationView = new TextView(activity);
            durationView.setText(startupDurationText(trace, step));
            durationView.setTextColor(durationColor);
            durationView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            durationView.setGravity(Gravity.END);
            durationView.setIncludeFontPadding(false);
            durationView.setSingleLine(true);
            LinearLayout.LayoutParams durationParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            durationParams.setMarginStart(activity.dp(10));
            durationView.setLayoutParams(durationParams);
            row.addView(durationView);

            activity.startupLogList.addView(row);
            startup.startupRowDurationViews.put(step.id, durationView);
            if (isCurrent) {
                currentRow = row;
            }
        }
        if (currentRow != null) {
            scrollStartupListTo(currentRow);
        }
    }

    private String startupDurationText(StartupTrace trace, StartupTrace.Step step) {
        if (step.status == StartupTrace.Status.PENDING) {
            return activity.getString(R.string.startup_duration_none);
        }
        return StartupCoordinator.formatDuration(trace.getElapsedMs(step.id));
    }

    private String getStartupSymbol(StartupTrace.Status status) {
        if (status == null) {
            return activity.getString(R.string.startup_symbol_pending);
        }
        switch (status) {
            case RUNNING:
                return activity.getString(R.string.startup_symbol_running);
            case DONE:
                return activity.getString(R.string.startup_symbol_done);
            case FAILED:
                return activity.getString(R.string.startup_symbol_failed);
            case SKIPPED:
                return activity.getString(R.string.startup_symbol_skipped);
            case PENDING:
            default:
                return activity.getString(R.string.startup_symbol_pending);
        }
    }

    private int resolveThemeColor(int attrRes, int fallbackColor) {
        try {
            TypedValue value = new TypedValue();
            if (activity.getTheme() != null
                    && activity.getTheme().resolveAttribute(attrRes, value, true)) {
                if (value.resourceId != 0) {
                    return ContextCompat.getColor(activity, value.resourceId);
                }
                return value.data;
            }
        } catch (Throwable ignored) {
        }
        return fallbackColor;
    }

    private void scrollStartupListTo(View row) {
        if (activity.startupLogScroll == null || row == null) {
            return;
        }
        activity.startupLogScroll.post(() -> {
            if (activity.startupLogScroll == null || row.getParent() == null) {
                return;
            }
            int viewport = activity.startupLogScroll.getHeight();
            if (viewport <= 0) {
                return;
            }
            int targetY = row.getTop() - Math.max(0, (viewport - row.getHeight()) / 2);
            activity.startupLogScroll.smoothScrollTo(0, Math.max(0, targetY));
        });
    }

    void onStartupOverlayClicked() {
        StartupCoordinator startup = activity.startup;
        if (activity.uiMode == MainActivity.UiMode.PAGE_READY
                && startup.startupPanelHoldActive
                && startup.startupCompletionShown) {
            dismissStartupOverlay();
        }
    }

    void dismissStartupOverlay() {
        StartupCoordinator startup = activity.startup;
        startup.startupHandler.removeCallbacks(startup.startupHideRunnable);
        startup.startupPanelHoldActive = false;
        startup.startupCompletionShown = false;
        startup.stopStartupTicker();
        if (activity.uiMode == MainActivity.UiMode.PAGE_READY
                && activity.loadingOverlay != null) {
            activity.loadingOverlay.setVisibility(View.GONE);
        }
        StartupCoordinator.logStartup("completion panel dismissed");
    }
}
