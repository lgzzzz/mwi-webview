package com.lgz.mwishell;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;

import androidx.appcompat.app.AppCompatDelegate;

import com.lgz.mwishell.engine.AvailableUpdate;
import com.lgz.mwishell.engine.RefreshResult;
import com.lgz.mwishell.engine.UserscriptEngine;
import com.lgz.mwishell.startuplog.StartupLogUploader;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Process-wide runtime state shared by {@link MainActivity} and {@link KeepAliveService}.
 *
 * <p>It owns the current {@link UserscriptEngine} instance and serialises script
 * update checks. The engine itself is created by the activity because it is bound
 * to a specific WebView; when the activity rebuilds its WebView after a renderer
 * crash, it replaces the engine here.</p>
 */
public final class App extends Application {

    private static final String TAG = "MwiApp";
    private static final String STARTUP_UPLOAD_TAG = "MwiStartupLog";
    /** Startup log lines share the activity tag so logcat can follow one timeline. */
    private static final String STARTUP_LOG_TAG = "MwiMain";
    private static final String PREFS_NAME = "mwi_runtime";
    private static final String PREF_LAST_CHECK_STARTED = "last_check_started_at";
    private static final String PREF_NOTIFICATION_PROMPTED = "notification_prompted";
    /** Signature (script id + latest version) of the batch already reminded. */
    private static final String PREF_NOTIFIED_UPDATES = "update_notified_signature";

    /** Startup / onResume checks are throttled to this interval. */
    public static final long FOREGROUND_CHECK_MIN_INTERVAL_MS = 10L * 60L * 1000L;
    /** The foreground service runs an in-process check on this interval. */
    public static final long PERIODIC_CHECK_INTERVAL_MS = 30L * 60L * 1000L;

    private static App sInstance;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<Consumer<RefreshResult>> pendingWaiters = new ArrayList<>();

    private SharedPreferences prefs;
    private volatile UserscriptEngine engine;
    /** Process-level startup trace owned by the app; replaced on reload/rebuilds. */
    private volatile StartupTrace startupTrace;
    /** Receives live startup trace snapshots; null when upload is not configured. */
    private StartupLogUploader startupLogUploader;
    /**
     * Trace that actually initiated the in-flight script refresh. Saved at start so
     * a refresh that completes after a reload cannot be recorded on the new trace.
     */
    private volatile StartupTrace versionCheckTrace;
    private boolean checkInFlight;
    private long lastCheckStartedAt;
    private WeakReference<MainActivity> resumedActivity;

    @Override
    public void onCreate() {
        super.onCreate();
        // 1.2.1: startup trace starts as early as possible in the process lifecycle.
        long startupBeginMs = SystemClock.elapsedRealtime();
        long startupBeginWallMs = System.currentTimeMillis();
        final StartupTrace trace = new StartupTrace(startupBeginMs);
        startupTrace = trace;
        startupLogUploader = createStartupLogUploader();
        if (startupLogUploader != null) {
            startupLogUploader.track(trace, StartupLogUploader.REASON_COLD_START,
                    startupBeginWallMs);
        }
        trace.defineStep("app.init", getString(R.string.startup_step_app_init), false);
        trace.startStep("app.init");
        Log.i(STARTUP_LOG_TAG, "[startup] start app.init");
        // 1.1.5: the app always uses the dark (night) theme, regardless of
        // the system setting and without a user-facing theme switch. The night
        // palette lives in res/values-night (AppCompat resolves it).
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
        sInstance = this;
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        lastCheckStartedAt = prefs.getLong(PREF_LAST_CHECK_STARTED, 0L);
        NotificationHelper.ensureChannels(this);
        trace.finishStep("app.init", StartupTrace.Status.DONE,
                getString(R.string.startup_detail_app_init));
        Log.i(STARTUP_LOG_TAG,
                "[startup] app.init done " + trace.getElapsedMs("app.init") + " ms");
    }

    private StartupLogUploader createStartupLogUploader() {
        if (!StartupLogUploader.isConfigured(BuildConfig.STARTUP_LOG_UPLOAD_URL,
                BuildConfig.STARTUP_LOG_UPLOAD_TOKEN)) {
            Log.i(TAG, "startup log upload disabled (log.properties not configured)");
            return null;
        }
        try {
            StartupLogUploader.DeviceInfo device = new StartupLogUploader.DeviceInfo(
                    Build.MANUFACTURER, Build.MODEL, Build.VERSION.RELEASE, Build.VERSION.SDK_INT);
            return new StartupLogUploader(BuildConfig.STARTUP_LOG_UPLOAD_URL,
                    BuildConfig.STARTUP_LOG_UPLOAD_TOKEN,
                    BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, device,
                    message -> Log.w(STARTUP_UPLOAD_TAG, message));
        } catch (RuntimeException e) {
            Log.w(TAG, "startup log upload disabled: " + e.getClass().getSimpleName());
            return null;
        }
    }

    public static App from(Context context) {
        Context appContext = context.getApplicationContext();
        if (appContext instanceof App) {
            return (App) appContext;
        }
        if (sInstance != null) {
            return sInstance;
        }
        throw new IllegalStateException("MwiShell App is not initialized");
    }

    public UserscriptEngine getEngine() {
        return engine;
    }

    public void setEngine(UserscriptEngine newEngine) {
        engine = newEngine;
    }

    /** Current process-level startup trace (read-only snapshot access). */
    public StartupTrace getStartupTrace() {
        return startupTrace;
    }

    /**
     * Starts a fresh startup trace from "now" and makes it current. Used by the
     * activity for explicit reloads and renderer rebuilds. An in-flight version
     * check keeps its reference to the old trace and will not touch the new one.
     */
    public synchronized StartupTrace restartStartupTrace(String reason) {
        long startedAtMs = SystemClock.elapsedRealtime();
        long startedAtEpochMs = System.currentTimeMillis();
        StartupTrace trace = new StartupTrace(startedAtMs);
        startupTrace = trace;
        StartupLogUploader uploader = startupLogUploader;
        if (uploader != null) {
            uploader.track(trace, reason, startedAtEpochMs);
        }
        Log.i(STARTUP_LOG_TAG, "[startup] new trace started at " + trace.getStartedAtMs());
        return trace;
    }

    /** Backwards-compatible entry point; starts a new session with the generic reason. */
    public synchronized StartupTrace restartStartupTrace() {
        return restartStartupTrace(StartupLogUploader.REASON_RESTART);
    }

    public void setResumedActivity(MainActivity activity) {
        resumedActivity = new WeakReference<>(activity);
    }

    public void clearResumedActivity(MainActivity activity) {
        MainActivity current = resumedActivity == null ? null : resumedActivity.get();
        if (current == activity) {
            resumedActivity = null;
        }
    }

    public MainActivity getResumedActivity() {
        return resumedActivity == null ? null : resumedActivity.get();
    }

    public long getLastCheckStartedAt() {
        return lastCheckStartedAt;
    }

    public boolean isForegroundCheckDue() {
        return System.currentTimeMillis() - lastCheckStartedAt >= FOREGROUND_CHECK_MIN_INTERVAL_MS;
    }

    public boolean isCheckInFlight() {
        return checkInFlight;
    }

    public boolean wasNotificationPrompted() {
        return prefs.getBoolean(PREF_NOTIFICATION_PROMPTED, false);
    }

    public void markNotificationPrompted() {
        prefs.edit().putBoolean(PREF_NOTIFICATION_PROMPTED, true).apply();
    }

    /**
     * Starts (or joins) a script refresh. The engine does network and disk work
     * off the main thread and always answers on the main thread.
     *
     * <p>If another check is already running the callback is queued and invoked
     * with the same result. Callbacks may receive {@code null} when the engine
     * threw instead of producing a result (should not happen in normal use).</p>
     *
     * @return true when this call started the check, false when it joined an
     *         existing one or the engine is not available.
     */
    public boolean checkForScriptUpdates(Consumer<RefreshResult> callback) {
        final UserscriptEngine current = engine;
        if (current == null) {
            return false;
        }
        if (callback != null) {
            pendingWaiters.add(callback);
        }
        if (checkInFlight) {
            return false;
        }
        checkInFlight = true;
        lastCheckStartedAt = System.currentTimeMillis();
        prefs.edit().putLong(PREF_LAST_CHECK_STARTED, lastCheckStartedAt).apply();
        Log.i(TAG, "Script refresh started");
        // 1.2.1: record the background version check only on a not-yet-completed
        // current trace. Never let the network check block or extend the startup
        // total (background steps are excluded by StartupTrace).
        final StartupTrace trace = startupTrace;
        if (trace != null && !trace.isCompleted()) {
            trace.defineStep("bg.version_check",
                    getString(R.string.startup_step_version_check), true);
            trace.startStep("bg.version_check");
            versionCheckTrace = trace;
            Log.i(STARTUP_LOG_TAG, "[startup] bg.version_check started");
        } else {
            versionCheckTrace = null;
        }
        try {
            current.refresh(true, result -> {
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    finishRefresh(result);
                } else {
                    mainHandler.post(() -> finishRefresh(result));
                }
            });
        } catch (Throwable t) {
            Log.e(TAG, "UserscriptEngine.refresh threw", t);
            if (Looper.myLooper() == Looper.getMainLooper()) {
                finishRefresh(null);
            } else {
                mainHandler.post(() -> finishRefresh(null));
            }
        }
        return true;
    }

    private void finishRefresh(RefreshResult result) {
        checkInFlight = false;
        final StartupTrace trace = versionCheckTrace;
        versionCheckTrace = null;
        // Finish the step on the trace that actually started the check. A completed
        // trace allows background steps to finish (its frozen total is unchanged);
        // a restarted trace keeps its old reference and is never confused with the
        // new current trace.
        if (trace != null) {
            if (result == null) {
                trace.finishStep("bg.version_check", StartupTrace.Status.FAILED,
                        getString(R.string.startup_version_check_detail_failed));
                Log.i(STARTUP_LOG_TAG, "[startup] bg.version_check failed");
            } else {
                int updateCount = result.availableUpdates == null
                        ? 0 : result.availableUpdates.size();
                int errorCount = result.errors == null ? 0 : result.errors.size();
                String detail;
                if (updateCount > 0 && errorCount > 0) {
                    detail = getString(R.string.startup_version_check_detail_mixed,
                            updateCount, errorCount);
                } else if (updateCount > 0) {
                    detail = getString(R.string.startup_version_check_detail_updates,
                            updateCount);
                } else if (errorCount > 0) {
                    detail = getString(R.string.startup_version_check_detail_errors,
                            errorCount);
                } else {
                    detail = getString(R.string.startup_version_check_detail_up_to_date);
                }
                trace.finishStep("bg.version_check", StartupTrace.Status.DONE, detail);
                Log.i(STARTUP_LOG_TAG, "[startup] bg.version_check done " + detail
                        + " elapsed=" + trace.getElapsedMs("bg.version_check") + " ms");
            }
        }
        final List<Consumer<RefreshResult>> waiters = new ArrayList<>(pendingWaiters);
        pendingWaiters.clear();

        if (result != null) {
            // Keep the timestamp at completion so that startup/resume throttling
            // measures time since the last completed check.
            lastCheckStartedAt = System.currentTimeMillis();
            prefs.edit().putLong(PREF_LAST_CHECK_STARTED, lastCheckStartedAt).apply();
            // 1.2.0: scripts are bundled in the APK. A refresh only checks the
            // source metadata and never downloads or applies anything, so
            // result.updated is always empty and must not trigger a reload.
            // A newer remote version is only *reminded*: one system
            // notification per distinct (script id + latest version) batch.
            List<AvailableUpdate> updates = result.availableUpdates == null
                    ? Collections.<AvailableUpdate>emptyList() : result.availableUpdates;
            String signature = buildUpdateSignature(updates);
            String previous = prefs.getString(PREF_NOTIFIED_UPDATES, "");
            if (!signature.isEmpty()) {
                if (!signature.equals(previous)) {
                    String names = describeAvailableUpdates(updates);
                    String text = getString(R.string.update_notification_content, names);
                    boolean posted = NotificationHelper.showUpdateNotification(this, text);
                    if (posted) {
                        // Only remember the batch once it was really shown: if
                        // the notification permission was granted later, the
                        // next check should still be able to remind the user.
                        prefs.edit().putString(PREF_NOTIFIED_UPDATES, signature).apply();
                        Log.i(TAG, "Script update reminder shown for " + names);
                    } else {
                        Log.i(TAG, "Script update reminder not posted; will retry next check");
                    }
                } else {
                    Log.d(TAG, "Script update reminder already shown for this batch; skipping");
                }
            } else if (!previous.isEmpty()) {
                // Nothing newer any more (e.g. a newer app bundle caught up):
                // clear the reminder and let a future batch notify again.
                prefs.edit().putString(PREF_NOTIFIED_UPDATES, "").apply();
                NotificationHelper.cancelUpdateNotification(this);
                Log.i(TAG, "No available script updates; cleared reminder state");
            }
        }

        for (Consumer<RefreshResult> waiter : waiters) {
            try {
                waiter.accept(result);
            } catch (Throwable t) {
                Log.e(TAG, "Refresh callback failed", t);
            }
        }
    }

    /** Stable, order-independent signature of the available-update batch. */
    private static String buildUpdateSignature(List<AvailableUpdate> updates) {
        if (updates == null || updates.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        for (AvailableUpdate update : updates) {
            if (update == null) {
                continue;
            }
            parts.add((update.id == null ? "" : update.id) + "@"
                    + (update.latestVersion == null ? "" : update.latestVersion));
        }
        Collections.sort(parts);
        return TextUtils.join("|", parts);
    }

    /**
     * Builds the readable reminder text for the available updates, e.g.
     * {@code "MWITools 26.4.25 → 26.4.26、Sunny's MWI 增强 2.0.19 → 2.0.20"}.
     */
    public String describeAvailableUpdates(List<AvailableUpdate> updates) {
        if (updates == null || updates.isEmpty()) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (AvailableUpdate update : updates) {
            if (update == null) {
                continue;
            }
            String display = !TextUtils.isEmpty(update.name) ? update.name
                    : (update.id == null ? "?" : update.id);
            if (!TextUtils.isEmpty(update.currentVersion) && !TextUtils.isEmpty(update.latestVersion)) {
                display = display + " " + update.currentVersion + " → " + update.latestVersion;
            } else if (!TextUtils.isEmpty(update.latestVersion)) {
                display = display + " " + update.latestVersion;
            }
            names.add(display);
        }
        if (names.size() <= 3) {
            return TextUtils.join("、", names);
        }
        return TextUtils.join("、", names.subList(0, 3)) + " 等 " + names.size() + " 个脚本";
    }
}
