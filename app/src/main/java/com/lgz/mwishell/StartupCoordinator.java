package com.lgz.mwishell;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import com.lgz.mwishell.engine.ScriptRecord;
import com.lgz.mwishell.engine.UserscriptEngine;
import com.lgz.mwishell.startuplog.StartupLogUploader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Owns the startup trace state, its timers/ticker callbacks, the trace step
 * definitions and the script-step catalog. Extracted unchanged from
 * MainActivity (1.2.1 startup log panel).
 */
final class StartupCoordinator {

    private static final String TAG = MainActivity.TAG;

    /** Startup log panel ticker interval while a startup trace is in progress. */
    static final long STARTUP_TICK_MS = 100L;
    /** After DOM ready (or the onPageFinished fallback), how long to wait for scripts. */
    static final long STARTUP_SCRIPT_WAIT_FALLBACK_MS = 2000L;
    /**
     * Hard cap for the visible startup panel: if the page has not reached a usable
     * interactive state (DOM ready + scripts, or the onPageFinished fallback) within this
     * time, finish the startup round and show the page instead of waiting for load.
     */
    static final long STARTUP_INTERACTIVE_TIMEOUT_MS = 15000L;
    /** How long the completed startup summary stays visible before auto-hiding. */
    static final long STARTUP_PANEL_HOLD_MS = 2000L;
    private static final int STARTUP_DETAIL_MAX_LEN = 160;

    private final MainActivity activity;

    // Startup trace / log panel state (1.2.1)
    final Handler startupHandler = new Handler(Looper.getMainLooper());
    StartupTrace startupTrace;
    /** Script step ids of the current page round, in display/execution order. */
    final List<String> traceScriptStepIds = new ArrayList<>();
    final Map<String, Long> scriptPrepareAtMs = new HashMap<>();
    final Map<String, Long> scriptStartAtMs = new HashMap<>();
    final Map<String, Long> scriptCompileMs = new HashMap<>();
    final Map<String, TextView> startupRowDurationViews = new HashMap<>();
    boolean startupTickerRunning;
    boolean startupAwaitingScripts;
    boolean startupCompletionShown;
    boolean startupPanelHoldActive;
    String lastStartupListSignature = "";
    /** elapsedRealtime() of the latest top-level onPageStarted (0 before it arrives). */
    long pageStartedAtMs;

    /**
     * Startup trace / log panel timer callbacks. Inlined runnables keep the
     * original callback identities used by removeCallbacks().
     */
    final Runnable startupTickerRunnable = new Runnable() {
        @Override
        public void run() {
            if (!startupTickerRunning) {
                return;
            }
            StartupTrace trace = startupTrace;
            if (!activity.isAlive() || trace == null || trace.isCompleted()) {
                stopStartupTicker();
                return;
            }
            if (!buildStartupSignature(trace).equals(lastStartupListSignature)) {
                activity.startupPanel.refreshStartupUi();
            } else {
                activity.startupPanel.updateStartupLiveTexts(trace);
            }
            if (startupTickerRunning) {
                startupHandler.postDelayed(this, STARTUP_TICK_MS);
            }
        }
    };

    final Runnable startupFallbackRunnable = new Runnable() {
        @Override
        public void run() {
            if (!activity.isAlive()) {
                return;
            }
            if (!startupAwaitingScripts) {
                return;
            }
            StartupTrace trace = startupTrace;
            if (trace == null || trace.isCompleted()) {
                return;
            }
            logStartup("script wait fallback (" + STARTUP_SCRIPT_WAIT_FALLBACK_MS
                    + " ms), completing trace");
            activity.startupPageController.completeStartupTrace();
        }
    };

    /**
     * Safety net: never keep the startup panel pinned to the page for the full load
     * event wait. Finishes the round as-is (unfinished page/script steps become SKIPPED),
     * leaves the background page.resources step to a late onPageFinished, and shows the
     * page. It never shows the error layer; real page errors cancel this callback.
     */
    final Runnable startupInteractiveTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            if (!activity.isAlive()) {
                return;
            }
            StartupTrace trace = startupTrace;
            if (trace == null || trace.isCompleted()) {
                return;
            }
            if (activity.uiMode == MainActivity.UiMode.PAGE_ERROR
                    || activity.uiMode == MainActivity.UiMode.FIRST_FETCH_FAILED
                    || activity.uiMode == MainActivity.UiMode.FIRST_FETCH_LOADING) {
                return;
            }
            logStartup("interactive timeout (" + STARTUP_INTERACTIVE_TIMEOUT_MS
                    + " ms) afterPageStart="
                    + formatPageElapsed(elapsedSincePageStartMs()));
            PagePerf.log(activity.webView, "timeout", TAG);
            activity.startupPageController.completeStartupTrace();
        }
    };

    final Runnable startupHideRunnable = new Runnable() {
        @Override
        public void run() {
            if (!startupCompletionShown || !activity.isAlive()) {
                return;
            }
            activity.startupPanel.dismissStartupOverlay();
        }
    };

    StartupCoordinator(MainActivity activity) {
        this.activity = activity;
    }

    /** Stops the startup timers and drops every pending startup callback. */
    void onDestroy() {
        stopStartupTicker();
        startupHandler.removeCallbacksAndMessages(null);
    }

    /**
     * 1.2.1: cold start reuses App's trace (which already contains app.init from
     * process start). A recreated activity in the same process starts a fresh
     * trace so a finished trace is never reused.
     */
    void beginCreateTrace() {
        App startupApp = App.from(activity);
        StartupTrace trace = startupApp.getStartupTrace();
        if (trace == null || trace.isCompleted()) {
            trace = startupApp.restartStartupTrace(
                    StartupLogUploader.REASON_ACTIVITY_RECREATED);
        }
        if (trace == null) {
            trace = new StartupTrace();
        }
        startupTrace = trace;
        trace.defineStep("ui.init", activity.getString(R.string.startup_step_ui_init), false);
        trace.startStep("ui.init");
        logStartup("start ui.init");
    }

    static void logStartup(String message) {
        Log.i(TAG, "[startup] " + message);
    }

    static String formatDuration(long ms) {
        if (ms < 0L) {
            ms = 0L;
        }
        if (ms < 1000L) {
            return ms + " ms";
        }
        return String.format(Locale.ROOT, "%.2f s", ms / 1000.0);
    }

    /** Time since the latest main-frame onPageStarted, or -1 when page loading hasn't started. */
    long elapsedSincePageStartMs() {
        long started = pageStartedAtMs;
        if (started <= 0L) {
            return -1L;
        }
        return Math.max(0L, SystemClock.elapsedRealtime() - started);
    }

    static String formatPageElapsed(long ms) {
        return ms < 0L ? "n/a" : formatDuration(ms);
    }

    static String truncateDetail(String detail) {
        if (detail == null) {
            return "";
        }
        String text = detail.trim().replace('\n', ' ').replace('\r', ' ');
        if (text.length() > STARTUP_DETAIL_MAX_LEN) {
            return text.substring(0, STARTUP_DETAIL_MAX_LEN) + "…";
        }
        return text;
    }

    static boolean isTerminal(StartupTrace.Status status) {
        return status == StartupTrace.Status.DONE
                || status == StartupTrace.Status.FAILED
                || status == StartupTrace.Status.SKIPPED;
    }

    static boolean isTerminal(StartupTrace.Step step) {
        return step != null && isTerminal(step.status);
    }

    StartupTrace currentStartupTrace() {
        StartupTrace trace = startupTrace;
        if (trace == null) {
            App app = App.from(activity);
            trace = app.getStartupTrace();
            if (trace == null) {
                trace = app.restartStartupTrace(StartupLogUploader.REASON_RESTART);
            }
            if (trace == null) {
                trace = new StartupTrace();
            }
            startupTrace = trace;
        }
        return trace;
    }

    /** Starts a fresh trace (reload / renderer rebuild) and detaches old callbacks. */
    StartupTrace startNewStartupTrace(String reason) {
        cancelStartupCompletionCallbacks();
        stopStartupTicker();
        startupAwaitingScripts = false;
        startupCompletionShown = false;
        startupPanelHoldActive = false;
        traceScriptStepIds.clear();
        scriptPrepareAtMs.clear();
        scriptStartAtMs.clear();
        scriptCompileMs.clear();
        startupRowDurationViews.clear();
        lastStartupListSignature = "";
        StartupTrace trace = null;
        try {
            trace = App.from(activity).restartStartupTrace(reason);
        } catch (Throwable t) {
            Log.w(TAG, "restartStartupTrace failed", t);
        }
        if (trace == null) {
            trace = new StartupTrace();
        }
        startupTrace = trace;
        // Re-register on the existing engine so page events are tagged with the
        // new trace; events already queued for an older trace are dropped.
        installPageTraceListener(activity.engine, trace);
        logStartup("new trace started");
        return trace;
    }

    void installPageTraceListener(UserscriptEngine target, StartupTrace trace) {
        if (target == null || trace == null) {
            return;
        }
        try {
            // Called on WebView's JavaBridge thread: post to the main thread
            // immediately and only touch UI/trace state there.
            target.setPageTraceListener((scriptId, event, detail) ->
                    activity.mainHandler.post(() -> {
                        if (trace != startupTrace) {
                            return;
                        }
                        if (activity.activityDestroying || activity.isFinishing()
                                || activity.isDestroyed()) {
                            return;
                        }
                        activity.startupEvents.handlePageTraceEvent(scriptId, event, detail);
                    }));
        } catch (Throwable t) {
            Log.w(TAG, "setPageTraceListener failed", t);
        }
    }

    void cancelStartupCompletionCallbacks() {
        startupAwaitingScripts = false;
        startupHandler.removeCallbacks(startupFallbackRunnable);
        startupHandler.removeCallbacks(startupInteractiveTimeoutRunnable);
        startupHandler.removeCallbacks(startupHideRunnable);
    }

    /** (Re)starts the page-level interactive cap for the current startup round. */
    void scheduleStartupInteractiveTimeout() {
        startupHandler.removeCallbacks(startupInteractiveTimeoutRunnable);
        StartupTrace trace = startupTrace;
        if (trace == null || trace.isCompleted()) {
            return;
        }
        startupHandler.postDelayed(startupInteractiveTimeoutRunnable,
                STARTUP_INTERACTIVE_TIMEOUT_MS);
    }

    void startStartupTickerIfNeeded() {
        StartupTrace trace = startupTrace;
        if (trace == null || trace.isCompleted()) {
            return;
        }
        boolean loadingActive = activity.uiMode == MainActivity.UiMode.PAGE_LOADING
                || (activity.uiMode == MainActivity.UiMode.PAGE_READY && startupPanelHoldActive);
        if (!loadingActive) {
            return;
        }
        if (activity.loadingOverlay == null
                || activity.loadingOverlay.getVisibility() != View.VISIBLE) {
            return;
        }
        if (startupTickerRunning) {
            return;
        }
        startupTickerRunning = true;
        startupHandler.removeCallbacks(startupTickerRunnable);
        startupHandler.postDelayed(startupTickerRunnable, STARTUP_TICK_MS);
    }

    void stopStartupTicker() {
        startupTickerRunning = false;
        startupHandler.removeCallbacks(startupTickerRunnable);
    }

    static void defineStartupStep(StartupTrace trace, String id, String label,
                                  boolean background) {
        if (trace != null) {
            trace.defineStep(id, label, background);
        }
    }

    void finishStartupStep(StartupTrace trace, String id, StartupTrace.Status status,
                           String detail) {
        if (trace == null || trace.isCompleted()) {
            return;
        }
        StartupTrace.Step step = trace.getStep(id);
        if (step == null) {
            return;
        }
        trace.finishStep(id, status, detail);
        StartupTrace.Step after = trace.getStep(id);
        logStartup("finish " + id + " status=" + (after == null ? status : after.status)
                + " elapsed=" + formatDuration(trace.getElapsedMs(id))
                + (TextUtils.isEmpty(detail) ? "" : " detail=" + detail));
        activity.startupPanel.refreshStartupUi();
    }

    void failStartupStep(StartupTrace trace, String id, String detail) {
        if (trace == null || trace.isCompleted()) {
            return;
        }
        StartupTrace.Step step = trace.getStep(id);
        if (step == null || isTerminal(step.status)) {
            return;
        }
        trace.finishStep(id, StartupTrace.Status.FAILED, detail);
        logStartup("fail " + id + " elapsed=" + formatDuration(trace.getElapsedMs(id))
                + (TextUtils.isEmpty(detail) ? "" : " detail=" + detail));
        activity.startupPanel.refreshStartupUi();
    }

    void skipStartupStep(StartupTrace trace, String id, String detail) {
        if (trace == null || trace.isCompleted()) {
            return;
        }
        StartupTrace.Step step = trace.getStep(id);
        if (step == null || isTerminal(step.status)) {
            return;
        }
        trace.skipStep(id, detail);
        logStartup("skip " + id + (TextUtils.isEmpty(detail) ? "" : " detail=" + detail));
        activity.startupPanel.refreshStartupUi();
    }

    void preparePageStartupSteps() {
        StartupTrace trace = startupTrace;
        if (trace == null || trace.isCompleted()) {
            trace = startNewStartupTrace(StartupLogUploader.REASON_RESTART);
        }
        cancelStartupCompletionCallbacks();
        stopStartupTicker();
        startupCompletionShown = false;
        startupPanelHoldActive = false;
        traceScriptStepIds.clear();
        scriptPrepareAtMs.clear();
        scriptStartAtMs.clear();
        scriptCompileMs.clear();

        defineStartupStep(trace, "page.load",
                activity.getString(R.string.startup_step_page_load), false);
        defineStartupStep(trace, "page.inject",
                activity.getString(R.string.startup_step_page_inject), false);
        defineScriptSteps(trace);
        defineStartupStep(trace, "page.domready",
                activity.getString(R.string.startup_step_domready), false);
        // Background from the start: onPageFinished finishes it whenever the page's
        // load event completes, but it never blocks startup completion or the panel.
        defineStartupStep(trace, "page.resources",
                activity.getString(R.string.startup_step_resources), true);
    }

    void startPageLoadStep() {
        StartupTrace trace = currentStartupTrace();
        if (trace.getStep("page.load") == null) {
            trace.defineStep("page.load",
                    activity.getString(R.string.startup_step_page_load), false);
        }
        if (trace.isCompleted()) {
            return;
        }
        // A new load starts now; onPageStarted will pin the real page start time.
        pageStartedAtMs = 0L;
        trace.startStep("page.load");
        logStartup("start page.load");
        activity.startupPanel.refreshStartupUi();
        scheduleStartupInteractiveTimeout();
    }

    List<ScriptRecord> loadScriptRecords() {
        UserscriptEngine current = activity.engine;
        if (current == null) {
            return null;
        }
        try {
            return current.getRecords();
        } catch (Throwable t) {
            Log.w(TAG, "getRecords failed for startup trace", t);
            return null;
        }
    }

    boolean engineHasInstalledScripts(UserscriptEngine target) {
        if (target == null) {
            return false;
        }
        try {
            return target.hasInstalledScripts();
        } catch (Throwable t) {
            Log.w(TAG, "hasInstalledScripts failed", t);
            return false;
        }
    }

    String engineSeedError(UserscriptEngine target) {
        if (target == null) {
            return null;
        }
        try {
            return target.getSeedError();
        } catch (Throwable t) {
            Log.w(TAG, "getSeedError failed", t);
            return null;
        }
    }

    int countInstalledScripts() {
        List<ScriptRecord> records = loadScriptRecords();
        if (records == null) {
            return 0;
        }
        int count = 0;
        for (ScriptRecord record : records) {
            if (record != null && record.installed) {
                count++;
            }
        }
        return count;
    }

    void defineScriptSteps(StartupTrace trace) {
        if (trace == null) {
            return;
        }
        List<ScriptRecord> records = loadScriptRecords();
        if (records == null || records.isEmpty()) {
            return;
        }
        List<ScriptRecord> ordered = new ArrayList<>();
        for (ScriptRecord record : records) {
            if (record != null && record.enabled && record.installed
                    && !TextUtils.isEmpty(record.id)) {
                ordered.add(record);
            }
        }
        // Stable sort: runAt groups in execution order (document-start first,
        // document-idle last), engine.getRecords() catalog order within a group.
        Collections.sort(ordered, (a, b) ->
                Integer.compare(runAtPriority(a.runAt), runAtPriority(b.runAt)));
        for (ScriptRecord record : ordered) {
            String stepId = "script:" + record.id;
            if (traceScriptStepIds.contains(stepId)) {
                continue;
            }
            String name = TextUtils.isEmpty(record.name) ? record.id : record.name;
            String label = TextUtils.isEmpty(record.version)
                    ? name
                    : activity.getString(R.string.startup_script_label, name, record.version);
            trace.defineStep(stepId, label, false);
            traceScriptStepIds.add(stepId);
        }
    }

    static int runAtPriority(String runAt) {
        String value = runAt == null ? "" : runAt.trim().toLowerCase(Locale.ROOT);
        switch (value) {
            case "document-start":
                return 0;
            case "document-body":
                return 1;
            case "document-end":
                return 2;
            case "document-idle":
            default:
                return 3;
        }
    }

    static String buildStartupSignature(StartupTrace trace) {
        List<StartupTrace.Step> steps = trace.getSteps();
        StringBuilder builder = new StringBuilder(steps.size() * 24);
        for (StartupTrace.Step step : steps) {
            builder.append(step.id).append(':').append(step.status.ordinal())
                    .append(':').append(step.background ? '1' : '0').append(';');
        }
        return builder.toString();
    }
}
