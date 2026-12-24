package com.lgz.mwishell;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import androidx.appcompat.app.AppCompatDelegate;

import com.lgz.mwishell.engine.RefreshResult;
import com.lgz.mwishell.engine.ScriptRecord;
import com.lgz.mwishell.engine.UserscriptEngine;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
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
    private static final String PREFS_NAME = "mwi_runtime";
    private static final String PREF_LAST_CHECK_STARTED = "last_check_started_at";
    private static final String PREF_NOTIFICATION_PROMPTED = "notification_prompted";

    /** Startup / onResume checks are throttled to this interval. */
    public static final long FOREGROUND_CHECK_MIN_INTERVAL_MS = 10L * 60L * 1000L;
    /** The foreground service runs an in-process check on this interval. */
    public static final long PERIODIC_CHECK_INTERVAL_MS = 30L * 60L * 1000L;

    private static App sInstance;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<Consumer<RefreshResult>> pendingWaiters = new ArrayList<>();

    private SharedPreferences prefs;
    private volatile UserscriptEngine engine;
    private boolean checkInFlight;
    private long lastCheckStartedAt;
    private WeakReference<MainActivity> resumedActivity;

    @Override
    public void onCreate() {
        super.onCreate();
        // 1.1.5: the app always uses the dark (night) theme, regardless of
        // the system setting and without a user-facing theme switch. The night
        // palette lives in res/values-night (AppCompat resolves it).
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
        sInstance = this;
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        lastCheckStartedAt = prefs.getLong(PREF_LAST_CHECK_STARTED, 0L);
        NotificationHelper.ensureChannels(this);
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
        final List<Consumer<RefreshResult>> waiters = new ArrayList<>(pendingWaiters);
        pendingWaiters.clear();

        if (result != null) {
            // Keep the timestamp at completion so that startup/resume throttling
            // measures time since the last completed check.
            lastCheckStartedAt = System.currentTimeMillis();
            prefs.edit().putLong(PREF_LAST_CHECK_STARTED, lastCheckStartedAt).apply();
            if (result.updated != null && !result.updated.isEmpty()) {
                String names = describeScripts(result.updated);
                String text = getString(R.string.update_notification_content, names);
                NotificationHelper.showUpdateNotification(this, text);
                Log.i(TAG, "Script update notification shown for " + names);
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

    /**
     * Builds a readable list for engine identifiers. The engine documents
     * {@code updated}/{@code installed} as script ids or names, so accept both.
     * Must be called on the main thread.
     */
    public String describeScripts(List<String> identifiers) {
        if (identifiers == null || identifiers.isEmpty()) {
            return "";
        }
        List<ScriptRecord> records = null;
        UserscriptEngine current = engine;
        if (current != null) {
            try {
                records = current.getRecords();
            } catch (Throwable t) {
                Log.w(TAG, "getRecords failed while describing updates", t);
            }
        }
        List<String> names = new ArrayList<>();
        for (String identifier : identifiers) {
            if (identifier == null) {
                continue;
            }
            String display = identifier;
            if (records != null) {
                for (ScriptRecord record : records) {
                    if (record == null) {
                        continue;
                    }
                    if (identifier.equals(record.id) || identifier.equals(record.name)) {
                        if (!TextUtils.isEmpty(record.name)) {
                            display = record.name;
                        }
                        break;
                    }
                }
            }
            names.add(display);
        }
        if (names.size() <= 3) {
            return TextUtils.join("、", names);
        }
        return TextUtils.join("、", names.subList(0, 3)) + " 等 " + names.size() + " 个脚本";
    }
}
