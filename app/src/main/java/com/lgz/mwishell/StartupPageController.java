package com.lgz.mwishell;

import android.view.View;
import android.webkit.WebView;

/**
 * Page-round startup state machine: onPageStarted / onPageFinished handling,
 * the interactive boundary, script wait fallback, completion and error
 * marking. Uses the trace state owned by {@link StartupCoordinator}.
 */
final class StartupPageController {

    private final MainActivity activity;

    StartupPageController(MainActivity activity) {
        this.activity = activity;
    }

    void handleStartupPageStarted(String url) {
        StartupCoordinator startup = activity.startup;
        StartupTrace trace = startup.startupTrace;
        if (trace == null || trace.isCompleted()) {
            return;
        }
        // The error layer owns the trace state once a page failure was shown;
        // a navigation triggered afterwards (e.g. WebView's built-in error page
        // or a retry) must not revive its failed steps. Retries start a fresh
        // trace via reloadGame()/rebuildWebViewAndLoad() before loading.
        if (activity.uiMode == MainActivity.UiMode.PAGE_ERROR
                || activity.uiMode == MainActivity.UiMode.FIRST_FETCH_FAILED) {
            return;
        }
        StartupTrace.Step loadStep = trace.getStep("page.load");
        if (loadStep != null && !StartupCoordinator.isTerminal(loadStep.status)) {
            trace.finishStep("page.load", StartupTrace.Status.DONE, null);
            StartupCoordinator.logStartup("done page.load elapsed="
                    + StartupCoordinator.formatDuration(trace.getElapsedMs("page.load")));
        }
        // A new top-level navigation starts a fresh page round inside the same trace.
        // Drop the old script wait/timeout, and reset the per-document step states so a
        // terminal state from the previous document cannot complete the new round.
        startup.cancelStartupCompletionCallbacks();
        if (trace.getStep("page.domready") == null) {
            trace.defineStep("page.domready",
                    activity.getString(R.string.startup_step_domready), false);
        }
        if (trace.getStep("page.resources") == null) {
            trace.defineStep("page.resources",
                    activity.getString(R.string.startup_step_resources), true);
        }
        trace.resetStep("page.inject");
        for (String id : startup.traceScriptStepIds) {
            trace.resetStep(id);
        }
        startup.scriptPrepareAtMs.clear();
        startup.scriptStartAtMs.clear();
        startup.scriptCompileMs.clear();
        trace.resetStep("page.domready");
        trace.resetStep("page.resources");
        trace.startStep("page.domready");
        trace.startStep("page.resources");
        StartupCoordinator.logStartup("start page.domready + page.resources");
        startup.scheduleStartupInteractiveTimeout();
        activity.startupPanel.refreshStartupUi();
        startup.startStartupTickerIfNeeded();
    }

    void handleStartupPageFinished(String url) {
        StartupCoordinator startup = activity.startup;
        StartupTrace trace = startup.startupTrace;
        if (trace == null) {
            return;
        }
        boolean pageFailed = activity.uiMode == MainActivity.UiMode.PAGE_ERROR
                || activity.uiMode == MainActivity.UiMode.FIRST_FETCH_FAILED
                || activity.uiMode == MainActivity.UiMode.FIRST_FETCH_LOADING;
        StartupTrace.Step resources = trace.getStep("page.resources");
        if (!pageFailed && resources != null
                && !StartupCoordinator.isTerminal(resources.status)) {
            trace.finishStep("page.resources", StartupTrace.Status.DONE,
                    activity.getString(R.string.startup_detail_page_loaded));
            StartupCoordinator.logStartup("done page.resources elapsed="
                    + StartupCoordinator.formatDuration(trace.getElapsedMs("page.resources"))
                    + (trace.isCompleted() ? " (late, background)" : ""));
            // The panel may still be inside its 2 s completion hold; let it show the
            // background row finished. Never hide the overlay or clear the hold here.
            if (activity.uiMode == MainActivity.UiMode.PAGE_READY
                    && startup.startupPanelHoldActive
                    && activity.loadingOverlay != null
                    && activity.loadingOverlay.getVisibility() == View.VISIBLE) {
                activity.startupPanel.refreshStartupUi();
            }
        }
        if (trace.isCompleted()) {
            // A late onPageFinished only finishes the background resource step above.
            // It must not shorten the completion hold or hide the overlay itself.
            return;
        }
        if (pageFailed) {
            // The error layer owns the trace state; onReceivedError/HTTP/SSL/crash
            // already failed the non-background steps and cancelled the timers.
            return;
        }
        // Fallback when the bootstrap's dom-ready marker was never received: a
        // completed load implies DOM parsing finished, so use onPageFinished as the
        // interactive boundary and keep the 2 s script wait contract.
        if (trace.getStep("page.domready") == null) {
            trace.defineStep("page.domready",
                    activity.getString(R.string.startup_step_domready), false);
        }
        StartupTrace.Step dom = trace.getStep("page.domready");
        if (dom != null && !StartupCoordinator.isTerminal(dom.status)) {
            trace.finishStep("page.domready", StartupTrace.Status.DONE,
                    activity.getString(R.string.startup_detail_page_loaded));
            StartupCoordinator.logStartup("done page.domready (onPageFinished fallback) elapsed="
                    + StartupCoordinator.formatDuration(trace.getElapsedMs("page.domready")));
        }
        beginStartupInteractive(trace);
    }

    /**
     * The game page is usable once the document is parsed and all userscript steps of
     * this round reported (or the 2 s fallback expires). This replaces onPageFinished
     * as the startup completion boundary; onPageFinished only finishes the background
     * page.resources step afterwards.
     */
    void beginStartupInteractive(StartupTrace trace) {
        if (trace == null || trace.isCompleted()) {
            return;
        }
        if (activity.uiMode == MainActivity.UiMode.PAGE_ERROR
                || activity.uiMode == MainActivity.UiMode.FIRST_FETCH_FAILED
                || activity.uiMode == MainActivity.UiMode.FIRST_FETCH_LOADING) {
            return;
        }
        StartupCoordinator startup = activity.startup;
        if (startup.startupAwaitingScripts) {
            maybeCompleteStartup();
            return;
        }
        if (activity.uiMode == MainActivity.UiMode.PAGE_LOADING) {
            startup.startupPanelHoldActive = true;
            activity.pageFlow.setUiMode(MainActivity.UiMode.PAGE_READY);
        }
        WebView view = activity.webView;
        if (view != null) {
            WebViewHost.installAtTopProbe(view);
        }
        startup.startupAwaitingScripts = true;
        if (areAllScriptStepsTerminal(trace)) {
            completeStartupTrace();
            return;
        }
        StartupCoordinator.logStartup("interactive: waiting for script steps (fallback "
                + StartupCoordinator.STARTUP_SCRIPT_WAIT_FALLBACK_MS + " ms)");
        startup.startupHandler.removeCallbacks(startup.startupFallbackRunnable);
        startup.startupHandler.postDelayed(startup.startupFallbackRunnable,
                StartupCoordinator.STARTUP_SCRIPT_WAIT_FALLBACK_MS);
        activity.startupPanel.refreshStartupUi();
        startup.startStartupTickerIfNeeded();
    }

    private boolean areAllScriptStepsTerminal(StartupTrace trace) {
        for (String id : activity.startup.traceScriptStepIds) {
            StartupTrace.Step step = trace.getStep(id);
            if (step != null && !StartupCoordinator.isTerminal(step.status)) {
                return false;
            }
        }
        return true;
    }

    void maybeCompleteStartup() {
        StartupCoordinator startup = activity.startup;
        if (!startup.startupAwaitingScripts) {
            return;
        }
        StartupTrace trace = startup.startupTrace;
        if (trace == null || trace.isCompleted()) {
            return;
        }
        if (areAllScriptStepsTerminal(trace)) {
            completeStartupTrace();
        }
    }

    void completeStartupTrace() {
        StartupCoordinator startup = activity.startup;
        StartupTrace trace = startup.startupTrace;
        if (trace == null || trace.isCompleted()) {
            return;
        }
        startup.startupAwaitingScripts = false;
        startup.startupHandler.removeCallbacks(startup.startupFallbackRunnable);
        startup.startupHandler.removeCallbacks(startup.startupInteractiveTimeoutRunnable);
        startup.startupHandler.removeCallbacks(startup.startupHideRunnable);
        if (activity.uiMode == MainActivity.UiMode.PAGE_LOADING) {
            // dismissStartupOverlay() only hides the overlay in PAGE_READY; switch
            // before trace.complete() so the 2 s hold / tap-to-dismiss can run.
            startup.startupPanelHoldActive = true;
            activity.pageFlow.setUiMode(MainActivity.UiMode.PAGE_READY);
        }
        finalizeLingeringStartupSteps(trace);
        // Keep the gray "后台·不阻塞" version-check row in this round, but start it
        // only after the page is interactive (PAGE_READY above) so its network traffic
        // no longer competes with the first screen. It stays background and never
        // extends the trace total.
        activity.scriptManager.maybeCheckUpdatesOnForeground();
        trace.complete();
        startup.stopStartupTicker();
        startup.startupCompletionShown = true;
        startup.startupPanelHoldActive = true;
        StartupCoordinator.logStartup("complete total="
                + StartupCoordinator.formatDuration(trace.getTotalMs())
                + " steps=" + trace.getSteps().size());
        activity.startupPanel.refreshStartupUi();
        startup.startupHandler.postDelayed(startup.startupHideRunnable,
                StartupCoordinator.STARTUP_PANEL_HOLD_MS);
    }

    private void finalizeLingeringStartupSteps(StartupTrace trace) {
        StartupTrace.Step loadStep = trace.getStep("page.load");
        if (loadStep != null && !StartupCoordinator.isTerminal(loadStep.status)) {
            // Only reachable when the page-level timeout fires before onPageStarted.
            trace.skipStep("page.load",
                    activity.getString(R.string.startup_detail_page_timeout));
            StartupCoordinator.logStartup("skip page.load (timeout)");
        }
        StartupTrace.Step injectStep = trace.getStep("page.inject");
        if (injectStep != null && !StartupCoordinator.isTerminal(injectStep.status)) {
            trace.skipStep("page.inject",
                    activity.getString(R.string.startup_detail_inject_missing));
            StartupCoordinator.logStartup("skip page.inject (no pageBoot/boot event)");
        }
        StartupTrace.Step domStep = trace.getStep("page.domready");
        if (domStep != null && !StartupCoordinator.isTerminal(domStep.status)) {
            trace.skipStep("page.domready",
                    activity.getString(R.string.startup_detail_page_timeout));
            StartupCoordinator.logStartup("skip page.domready (timeout)");
        }
        StartupTrace.Step resStep = trace.getStep("page.resources");
        if (resStep != null && !resStep.background
                && !StartupCoordinator.isTerminal(resStep.status)) {
            trace.finishStep("page.resources", StartupTrace.Status.DONE,
                    activity.getString(R.string.startup_detail_page_loaded));
            StartupCoordinator.logStartup("finalize page.resources done");
        }
        if (resStep != null && resStep.background
                && !StartupCoordinator.isTerminal(resStep.status)) {
            StartupCoordinator.logStartup("page.resources stays background/running at completion");
        }
        for (String id : activity.startup.traceScriptStepIds) {
            StartupTrace.Step step = trace.getStep(id);
            if (step != null && !StartupCoordinator.isTerminal(step.status)) {
                trace.skipStep(id, activity.getString(R.string.startup_detail_script_timeout));
                StartupCoordinator.logStartup("skip " + id + " (timeout)");
            }
        }
    }

    /** Marks in-flight steps failed when the page error layer takes over. */
    void onStartupPageFailed(String detail) {
        StartupCoordinator startup = activity.startup;
        startup.cancelStartupCompletionCallbacks();
        startup.stopStartupTicker();
        startup.startupCompletionShown = false;
        startup.startupPanelHoldActive = false;
        StartupTrace trace = startup.startupTrace;
        if (trace != null && !trace.isCompleted()) {
            String failDetail = StartupCoordinator.truncateDetail(detail);
            if (failDetail.isEmpty()) {
                failDetail = activity.getString(R.string.startup_detail_page_failed);
            }
            for (StartupTrace.Step step : trace.getSteps()) {
                if (step.background) {
                    continue;
                }
                if (step.status == StartupTrace.Status.PENDING
                        || step.status == StartupTrace.Status.RUNNING) {
                    trace.finishStep(step.id, StartupTrace.Status.FAILED, failDetail);
                    StartupCoordinator.logStartup("fail " + step.id + " elapsed="
                            + StartupCoordinator.formatDuration(trace.getElapsedMs(step.id))
                            + " detail=" + failDetail);
                }
            }
        }
        activity.startupPanel.refreshStartupUi();
    }
}
