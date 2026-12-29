package com.lgz.mwishell;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import androidx.appcompat.app.AppCompatDelegate;

import com.lgz.mwishell.engine.UserscriptEngine;
import com.lgz.mwishell.startuplog.StartupLogUploader;

import java.lang.ref.WeakReference;

/**
 * Process-wide runtime state shared by {@link MainActivity} and {@link KeepAliveService}.
 *
 * <p>It owns the current {@link UserscriptEngine} instance and the process-level
 * startup trace. The engine itself is created by the activity because it is bound
 * to a specific WebView; when the activity rebuilds its WebView after a renderer
 * crash, it replaces the engine here.</p>
 */
public final class App extends Application {

    private static final String TAG = "MwiApp";
    private static final String STARTUP_UPLOAD_TAG = "MwiStartupLog";
    /** Startup log lines share the activity tag so logcat can follow one timeline. */
    private static final String STARTUP_LOG_TAG = "MwiMain";
    private static final String PREFS_NAME = "mwi_runtime";
    private static final String PREF_NOTIFICATION_PROMPTED = "notification_prompted";

    private static App sInstance;

    private SharedPreferences prefs;
    private volatile UserscriptEngine engine;
    /** Process-level startup trace owned by the app; replaced on reload/rebuilds. */
    private volatile StartupTrace startupTrace;
    /** Receives live startup trace snapshots; null when upload is not configured. */
    private StartupLogUploader startupLogUploader;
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
     * activity for explicit reloads and renderer rebuilds.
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

    public boolean wasNotificationPrompted() {
        return prefs.getBoolean(PREF_NOTIFICATION_PROMPTED, false);
    }

    public void markNotificationPrompted() {
        prefs.edit().putBoolean(PREF_NOTIFICATION_PROMPTED, true).apply();
    }
}
