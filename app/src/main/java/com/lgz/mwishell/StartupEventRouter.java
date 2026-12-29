package com.lgz.mwishell;

import android.os.SystemClock;
import android.util.Log;

/**
 * Routes page/script trace events (pageBoot, boot, dom-ready, index-empty,
 * index-error and per-script prepare/start/ok/error/missing-bundle) into the
 * startup trace. Extracted unchanged from MainActivity.
 */
final class StartupEventRouter {

    private final MainActivity activity;

    StartupEventRouter(MainActivity activity) {
        this.activity = activity;
    }

    void handlePageTraceEvent(String scriptId, String event, String detail) {
        StartupCoordinator startup = activity.startup;
        StartupTrace trace = startup.startupTrace;
        if (trace == null || trace.isCompleted()) {
            // Late events after completion (or after the trace was replaced) are
            // ignored safely.
            return;
        }
        String ev = event == null ? "" : event;
        String sid = scriptId == null ? "" : scriptId;
        String det = StartupCoordinator.truncateDetail(detail);
        Log.d(MainActivity.TAG, "[startup] event sid=" + sid + " event=" + ev + " detail=" + det);

        if ("pageBoot".equals(ev)) {
            StartupTrace.Step step = trace.getStep("page.inject");
            if (step == null) {
                trace.defineStep("page.inject",
                        activity.getString(R.string.startup_step_page_inject), false);
            }
            trace.startStep("page.inject");
            StartupCoordinator.logStartup("start page.inject (pageBoot)");
            activity.startupPanel.refreshStartupUi();
            return;
        }
        if ("boot".equals(ev)) {
            handlePageBootEvent(trace, det);
            return;
        }
        if ("dom-ready".equals(ev)) {
            startup.finishStartupStep(trace, "page.domready", StartupTrace.Status.DONE, null);
            PagePerf.log(activity.webView, "dom-ready", MainActivity.TAG);
            activity.startupPageController.beginStartupInteractive(trace);
            return;
        }
        if ("index-empty".equals(ev)) {
            handleIndexEmptyEvent(trace);
            return;
        }
        if ("index-error".equals(ev) || "pageBoot-error".equals(ev)) {
            String msg = det.isEmpty()
                    ? activity.getString(R.string.startup_detail_script_error_default) : det;
            startup.failStartupStep(trace, "page.inject", msg);
            return;
        }
        if (sid.isEmpty() || "-".equals(sid)) {
            // Unknown global event: ignore.
            return;
        }
        String stepId = "script:" + sid;
        if (!startup.traceScriptStepIds.contains(stepId) && trace.getStep(stepId) == null) {
            // Events from scripts that are not enabled/installed or not part of
            // this round are ignored.
            return;
        }
        handleScriptTraceEvent(trace, sid, stepId, ev, det);
    }

    private void handlePageBootEvent(StartupTrace trace, String detail) {
        StartupCoordinator startup = activity.startup;
        if (startup.traceScriptStepIds.isEmpty()) {
            // Fallback: records were unavailable when the round started.
            startup.defineScriptSteps(trace);
        }
        int count = parseBootScriptCount(detail);
        if (count < 0) {
            count = startup.traceScriptStepIds.size();
        }
        StartupTrace.Step step = trace.getStep("page.inject");
        if (step == null) {
            trace.defineStep("page.inject",
                    activity.getString(R.string.startup_step_page_inject), false);
        } else if (StartupCoordinator.isTerminal(step.status)) {
            // page.inject already reached a terminal state (e.g. index-error /
            // pageBoot-error marked it FAILED, or a previous document already
            // finished it): keep that state and do not log a misleading "done".
            return;
        }
        trace.finishStep("page.inject", StartupTrace.Status.DONE,
                activity.getString(R.string.startup_detail_inject, count));
        StartupCoordinator.logStartup("done page.inject elapsed="
                + StartupCoordinator.formatDuration(trace.getElapsedMs("page.inject"))
                + " scripts=" + count);
        activity.startupPanel.refreshStartupUi();
    }

    private static int parseBootScriptCount(String detail) {
        if (detail == null) {
            return -1;
        }
        int index = detail.indexOf("scripts=");
        if (index < 0) {
            return -1;
        }
        int start = index + "scripts=".length();
        int end = start;
        while (end < detail.length() && Character.isDigit(detail.charAt(end))) {
            end++;
        }
        if (end <= start) {
            return -1;
        }
        try {
            return Integer.parseInt(detail.substring(start, end));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void handleIndexEmptyEvent(StartupTrace trace) {
        StartupCoordinator startup = activity.startup;
        StartupTrace.Step inject = trace.getStep("page.inject");
        if (inject == null) {
            trace.defineStep("page.inject",
                    activity.getString(R.string.startup_step_page_inject), false);
        }
        trace.finishStep("page.inject", StartupTrace.Status.DONE,
                activity.getString(R.string.startup_detail_index_empty));
        StartupCoordinator.logStartup("done page.inject (index-empty)");
        for (String id : startup.traceScriptStepIds) {
            StartupTrace.Step step = trace.getStep(id);
            if (step != null && !StartupCoordinator.isTerminal(step.status)) {
                trace.skipStep(id, activity.getString(R.string.startup_detail_index_empty));
                StartupCoordinator.logStartup("skip " + id + " (index-empty)");
            }
        }
        activity.startupPanel.refreshStartupUi();
        activity.startupPageController.maybeCompleteStartup();
    }

    private void handleScriptTraceEvent(StartupTrace trace, String sid, String stepId,
                                        String event, String detail) {
        if (trace.getStep(stepId) == null) {
            return;
        }
        StartupCoordinator startup = activity.startup;
        long now = SystemClock.elapsedRealtime();
        switch (event) {
            case "prepare": {
                trace.startStep(stepId);
                startup.scriptPrepareAtMs.put(sid, now);
                startup.scriptStartAtMs.remove(sid);
                startup.scriptCompileMs.remove(sid);
                StartupCoordinator.logStartup("prepare " + stepId);
                activity.startupPanel.refreshStartupUi();
                break;
            }
            case "start": {
                StartupTrace.Step current = trace.getStep(stepId);
                if (current == null || StartupCoordinator.isTerminal(current.status)) {
                    break;
                }
                if (current.status == StartupTrace.Status.PENDING) {
                    // prepare was missed; start now so the row is still tracked.
                    trace.startStep(stepId);
                }
                Long prepareAt = startup.scriptPrepareAtMs.get(sid);
                long compileMs = prepareAt == null ? 0L : Math.max(0L, now - prepareAt);
                startup.scriptCompileMs.put(sid, compileMs);
                startup.scriptStartAtMs.put(sid, now);
                StartupCoordinator.logStartup("start " + stepId + " compile="
                        + StartupCoordinator.formatDuration(compileMs));
                activity.startupPanel.refreshStartupUi();
                break;
            }
            case "ok": {
                StartupTrace.Step current = trace.getStep(stepId);
                if (current == null || StartupCoordinator.isTerminal(current.status)) {
                    break;
                }
                if (current.status == StartupTrace.Status.PENDING) {
                    trace.startStep(stepId);
                }
                Long startAt = startup.scriptStartAtMs.get(sid);
                long execMs = startAt == null ? 0L : Math.max(0L, now - startAt);
                Long compileStored = startup.scriptCompileMs.get(sid);
                long compileMs = compileStored == null ? 0L : compileStored;
                String text = activity.getString(R.string.startup_detail_script_ok,
                        StartupCoordinator.formatDuration(compileMs),
                        StartupCoordinator.formatDuration(execMs));
                trace.finishStep(stepId, StartupTrace.Status.DONE, text);
                StartupCoordinator.logStartup("done " + stepId + " compile="
                        + StartupCoordinator.formatDuration(compileMs)
                        + " exec=" + StartupCoordinator.formatDuration(execMs));
                activity.startupPanel.refreshStartupUi();
                activity.startupPageController.maybeCompleteStartup();
                break;
            }
            case "error": {
                StartupTrace.Step current = trace.getStep(stepId);
                if (current == null || StartupCoordinator.isTerminal(current.status)) {
                    break;
                }
                String msg = detail.isEmpty()
                        ? activity.getString(R.string.startup_detail_script_error_default) : detail;
                trace.finishStep(stepId, StartupTrace.Status.FAILED, msg);
                StartupCoordinator.logStartup("fail " + stepId + " detail=" + msg);
                activity.startupPanel.refreshStartupUi();
                activity.startupPageController.maybeCompleteStartup();
                break;
            }
            case "missing-bundle": {
                StartupTrace.Step current = trace.getStep(stepId);
                if (current == null || StartupCoordinator.isTerminal(current.status)) {
                    break;
                }
                String msg = detail.isEmpty()
                        ? activity.getString(R.string.startup_detail_missing_bundle)
                        : activity.getString(R.string.startup_detail_missing_bundle_with_reason,
                                detail);
                trace.finishStep(stepId, StartupTrace.Status.FAILED, msg);
                StartupCoordinator.logStartup("fail " + stepId + " missing-bundle");
                activity.startupPanel.refreshStartupUi();
                activity.startupPageController.maybeCompleteStartup();
                break;
            }
            default:
                // Unknown page event: ignore.
                break;
        }
    }
}
