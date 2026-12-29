package com.lgz.mwishell;

import android.text.TextUtils;
import android.util.Log;
import android.view.View;

import com.lgz.mwishell.startuplog.StartupLogUploader;

/**
 * Page loading / reload / first-run flow and the overlay UI-mode state machine.
 * Extracted unchanged from MainActivity.
 */
final class PageFlow {

    private final MainActivity activity;

    PageFlow(MainActivity activity) {
        this.activity = activity;
    }

    void loadGameUrl() {
        if (activity.webView == null) {
            return;
        }
        activity.startup.preparePageStartupSteps();
        activity.startup.startPageLoadStep();
        setUiMode(MainActivity.UiMode.PAGE_LOADING);
        activity.webView.loadUrl(MainActivity.GAME_URL);
    }

    /**
     * Reload the game (user pressed reload, tapped the update notification, or
     * chose "重新载入" in the script manager). We never auto-reload after a
     * script update; the user explicitly triggers this.
     */
    void reloadGame() {
        // Any explicit reload also collapses a revealed action area.
        activity.pulldownActions.collapsePulldown();
        NotificationHelper.cancelUpdateNotification(activity);
        if (activity.rendererLost || activity.webView == null) {
            activity.webHost.rebuildWebViewAndLoad();
            return;
        }
        // An explicit reload starts a fresh startup trace for this page round.
        activity.startup.startNewStartupTrace(StartupLogUploader.REASON_RELOAD);
        activity.startup.preparePageStartupSteps();
        activity.startup.startPageLoadStep();
        setUiMode(MainActivity.UiMode.PAGE_LOADING);
        String current = activity.webView.getUrl();
        if (current == null || current.isEmpty() || current.startsWith("about:")) {
            activity.webView.loadUrl(MainActivity.GAME_URL);
        } else {
            activity.webView.reload();
        }
    }

    /**
     * 1.2.0: scripts are bundled in the APK and seeded by the engine when it is
     * constructed, so first launch needs no network. If the seed could not be
     * written, show the reason and offer a local retry (engine.seedBuiltins())
     * or entering the game without scripts - never download script bodies.
     */
    void retryBuiltinSeed() {
        if (activity.engine == null) {
            showBuiltinSeedFailure(activity.getString(R.string.engine_init_failed));
            return;
        }
        StartupCoordinator startup = activity.startup;
        StartupTrace trace = startup.currentStartupTrace();
        if (trace != null && !trace.isCompleted()) {
            if (trace.getStep("scripts.seed") == null) {
                StartupCoordinator.defineStartupStep(trace, "scripts.seed",
                        activity.getString(R.string.startup_step_scripts_seed), false);
            }
            trace.startStep("scripts.seed");
            StartupCoordinator.logStartup("start scripts.seed (retry)");
            activity.startupPanel.refreshStartupUi();
        }
        boolean seeded;
        try {
            seeded = activity.engine.seedBuiltins();
        } catch (Throwable t) {
            Log.w(MainActivity.TAG, "seedBuiltins failed", t);
            seeded = false;
        }
        if (seeded && activity.engine.hasInstalledScripts()) {
            if (trace != null && !trace.isCompleted()) {
                trace.finishStep("scripts.seed", StartupTrace.Status.DONE,
                        activity.getString(R.string.startup_detail_seed_ok,
                                startup.countInstalledScripts()));
                StartupCoordinator.logStartup("done scripts.seed (retry) elapsed="
                        + StartupCoordinator.formatDuration(trace.getElapsedMs("scripts.seed")));
                activity.startupPanel.refreshStartupUi();
            }
            loadGameUrl();
        } else {
            showBuiltinSeedFailure(activity.engine.getSeedError());
        }
    }

    void showBuiltinSeedFailure(String detail) {
        StartupCoordinator startup = activity.startup;
        StartupTrace trace = startup.startupTrace;
        if (trace != null && !trace.isCompleted()) {
            StartupTrace.Step step = trace.getStep("scripts.seed");
            if (step != null && !StartupCoordinator.isTerminal(step.status)) {
                String failDetail = StartupCoordinator.truncateDetail(detail);
                if (failDetail.isEmpty()) {
                    failDetail = activity.getString(R.string.startup_detail_seed_failed_default);
                }
                trace.finishStep("scripts.seed", StartupTrace.Status.FAILED, failDetail);
                StartupCoordinator.logStartup("fail scripts.seed elapsed="
                        + StartupCoordinator.formatDuration(trace.getElapsedMs("scripts.seed"))
                        + " detail=" + failDetail);
            }
        }
        setUiMode(MainActivity.UiMode.FIRST_FETCH_FAILED);
        StringBuilder text = new StringBuilder(
                activity.getString(R.string.first_run_failed_detail));
        if (!TextUtils.isEmpty(detail)) {
            if (detail.length() > 400) {
                detail = detail.substring(0, 400) + "…";
            }
            text.append("\n\n").append(activity.getString(R.string.first_run_error_detail, detail));
        }
        activity.loadingDetail.setText(text.toString());
        activity.startupPanel.refreshStartupUi();
    }

    void enterAnyway() {
        if (activity.uiMode != MainActivity.UiMode.FIRST_FETCH_FAILED) {
            return;
        }
        // With unusable scripts the game page must still load normally.
        loadGameUrl();
    }

    void setUiMode(MainActivity.UiMode mode) {
        activity.uiMode = mode;
        boolean loadingVisible = mode == MainActivity.UiMode.FIRST_FETCH_LOADING
                || mode == MainActivity.UiMode.FIRST_FETCH_FAILED
                || mode == MainActivity.UiMode.PAGE_LOADING
                || (mode == MainActivity.UiMode.PAGE_READY
                        && activity.startup.startupPanelHoldActive);
        activity.loadingOverlay.setVisibility(loadingVisible ? View.VISIBLE : View.GONE);
        activity.errorOverlay.setVisibility(
                mode == MainActivity.UiMode.PAGE_ERROR ? View.VISIBLE : View.GONE);

        switch (mode) {
            case FIRST_FETCH_LOADING:
                activity.loadingProgress.setVisibility(View.VISIBLE);
                activity.loadingText.setText(R.string.first_run_loading);
                activity.loadingDetail.setVisibility(View.GONE);
                activity.loadingActions.setVisibility(View.GONE);
                break;
            case FIRST_FETCH_FAILED:
                activity.loadingProgress.setVisibility(View.GONE);
                activity.loadingText.setText(R.string.first_run_failed_title);
                activity.loadingDetail.setVisibility(View.VISIBLE);
                activity.loadingActions.setVisibility(View.VISIBLE);
                activity.startup.cancelStartupCompletionCallbacks();
                activity.startup.stopStartupTicker();
                activity.startup.startupCompletionShown = false;
                activity.startup.startupPanelHoldActive = false;
                break;
            case PAGE_LOADING:
                activity.loadingProgress.setVisibility(View.VISIBLE);
                activity.loadingText.setText(R.string.startup_log_title);
                activity.loadingDetail.setVisibility(View.GONE);
                activity.loadingActions.setVisibility(View.GONE);
                activity.startup.startupCompletionShown = false;
                activity.startup.startupPanelHoldActive = false;
                activity.startup.startupHandler.removeCallbacks(
                        activity.startup.startupHideRunnable);
                activity.startupPanel.refreshStartupUi();
                activity.startup.startStartupTickerIfNeeded();
                return;
            case PAGE_READY:
                // The startup log stays visible during the short completion hold
                // (startupPanelHoldActive); it is dismissed by tap or auto-hide.
                break;
            case PAGE_ERROR:
            default:
                activity.startup.cancelStartupCompletionCallbacks();
                activity.startup.stopStartupTicker();
                activity.startup.startupCompletionShown = false;
                activity.startup.startupPanelHoldActive = false;
                break;
        }
        activity.startupPanel.refreshStartupUi();
    }

    void showPageError(int titleRes, String detail) {
        // Error layers cover the page: never allow a pulldown there.
        if (activity.pulldownContainer != null) {
            activity.pulldownContainer.setAtTop(false);
        }
        activity.errorTitleView.setText(titleRes);
        activity.errorDetailView.setText(detail);
        activity.errorRetryAction = this::reloadAfterError;
        activity.startupPageController.onStartupPageFailed(detail);
        setUiMode(MainActivity.UiMode.PAGE_ERROR);
    }

    private void reloadAfterError() {
        if (activity.rendererLost) {
            activity.webHost.rebuildWebViewAndLoad();
        } else {
            reloadGame();
        }
    }
}
