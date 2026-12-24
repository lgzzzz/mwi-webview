package com.lgz.mwishell;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.util.Log;

import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.lgz.mwishell.engine.RefreshResult;
import com.lgz.mwishell.engine.UserscriptEngine;

/**
 * Foreground service that keeps the game session alive in the background.
 *
 * <p>Lifecycle contract:</p>
 * <ul>
 *     <li>Started from {@link MainActivity#onStart()} while the app is visible
 *     (Android 12+ background FGS start restrictions are therefore not an issue).</li>
 *     <li>Home / switching apps / turning the screen off NEVER stops this service
 *     or the WebView. The activity does not call {@code onPause()},
 *     {@code pauseTimers()}, or {@code finish()} in those cases.</li>
 *     <li>Only an explicit user exit stops everything: the notification "退出"
 *     action, menu/double-back exit (both send {@link #ACTION_EXIT}), or the
 *     recent-tasks swipe ({@link #onTaskRemoved(Intent)}). All of these call
 *     {@link #exitNow()}, which clears notifications, releases locks, stops
 *     the service and kills the process.</li>
 *     <li>{@code START_NOT_STICKY}: after the explicit exit the system must not
 *     resurrect the service.</li>
 * </ul>
 *
 * <p>It also owns the in-process 30-minute script update check (a main-looper
 * Handler); the activity additionally throttles startup/resume checks.</p>
 */
public final class KeepAliveService extends Service {

    private static final String TAG = "MwiKeepAlive";

    public static final String ACTION_START = "com.lgz.mwishell.action.START_KEEPALIVE";
    public static final String ACTION_EXIT = "com.lgz.mwishell.action.EXIT";

    private static volatile boolean sRunning = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;

    private final Runnable periodicCheck = new Runnable() {
        @Override
        public void run() {
            if (!sRunning) {
                return;
            }
            handler.postDelayed(this, App.PERIODIC_CHECK_INTERVAL_MS);
            runScriptUpdateCheck();
        }
    };

    /** True between a successful startForeground and service teardown. */
    public static boolean isRunning() {
        return sRunning;
    }

    /** Starts (or re-delivers to) the keepalive foreground service. */
    public static void start(Context context) {
        Intent intent = new Intent(context, KeepAliveService.class).setAction(ACTION_START);
        try {
            ContextCompat.startForegroundService(context, intent);
        } catch (Throwable t) {
            Log.e(TAG, "Unable to start keepalive service", t);
        }
    }

    /** Requests the user-explicit exit path; the service stops itself and kills the process. */
    public static void requestExit(Context context) {
        Intent intent = new Intent(context, KeepAliveService.class).setAction(ACTION_EXIT);
        try {
            context.startService(intent);
        } catch (Throwable t) {
            Log.e(TAG, "Unable to deliver exit request; falling back to direct teardown", t);
            // The request came from an explicit user action, so finish the exit
            // even if the service could not be re-delivered the intent.
            try {
                context.stopService(new Intent(context, KeepAliveService.class));
            } catch (Throwable ignored) {
            }
            NotificationHelper.cancelAll(context);
            Process.killProcess(Process.myPid());
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationHelper.ensureChannels(this);
        handler.postDelayed(periodicCheck, App.PERIODIC_CHECK_INTERVAL_MS);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_EXIT.equals(intent.getAction())) {
            Log.i(TAG, "Explicit exit requested via service action");
            exitNow();
            return START_NOT_STICKY;
        }
        startForegroundNow();
        return START_NOT_STICKY;
    }

    /**
     * Set for the lifetime of this process when the IMPORTANCE_MIN silent channel
     * was rejected by startForeground; the IMPORTANCE_LOW fallback is used instead.
     */
    private static boolean sUseLowChannelFallback = false;

    private void startForegroundNow() {
        int type = Build.VERSION.SDK_INT >= 34
                ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                : 0;

        if (!sUseLowChannelFallback) {
            Notification silent = NotificationHelper.buildKeepAliveNotification(this);
            try {
                ServiceCompat.startForeground(
                        this, NotificationHelper.KEEPALIVE_NOTIFICATION_ID, silent, type);
                sRunning = true;
                acquireLocks();
                return;
            } catch (Throwable t) {
                // API 35 test: IMPORTANCE_MIN works there, but if a device rejects
                // it, fall back to an IMPORTANCE_LOW channel with the same minimal,
                // silent notification. Never give up on the foreground service.
                Log.w(TAG, "startForeground with IMPORTANCE_MIN channel failed; "
                        + "retrying with IMPORTANCE_LOW fallback", t);
                sUseLowChannelFallback = true;
            }
        }

        Notification fallback = NotificationHelper.buildKeepAliveLowNotification(this);
        try {
            ServiceCompat.startForeground(
                    this, NotificationHelper.KEEPALIVE_NOTIFICATION_ID, fallback, type);
            sRunning = true;
        } catch (Throwable t) {
            Log.e(TAG, "startForeground failed with fallback channel", t);
            return;
        }
        acquireLocks();
    }

    private void acquireLocks() {
        try {
            if (wakeLock == null) {
                PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
                if (powerManager != null) {
                    wakeLock = powerManager.newWakeLock(
                            PowerManager.PARTIAL_WAKE_LOCK, "mwi:keepalive");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                // Held while the service lives; explicit exit releases it.
                wakeLock.acquire();
            }
        } catch (Throwable t) {
            Log.w(TAG, "PARTIAL_WAKE_LOCK acquire failed", t);
        }

        try {
            if (wifiLock == null) {
                WifiManager wifiManager =
                        (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                if (wifiManager != null) {
                    wifiLock = wifiManager.createWifiLock(
                            WifiManager.WIFI_MODE_FULL_HIGH_PERF, "mwi:keepalive-wifi");
                    wifiLock.setReferenceCounted(false);
                }
            }
            if (wifiLock != null && !wifiLock.isHeld()) {
                wifiLock.acquire();
            }
        } catch (Throwable t) {
            // WifiLock is an optional extra; wakelocks and the foreground service
            // already do the important work. Never fail the service because of it.
            Log.w(TAG, "WifiLock acquire failed", t);
        }
    }

    private void releaseLocks() {
        if (wakeLock != null) {
            try {
                if (wakeLock.isHeld()) {
                    wakeLock.release();
                }
            } catch (Throwable t) {
                Log.w(TAG, "PARTIAL_WAKE_LOCK release failed", t);
            }
            wakeLock = null;
        }
        if (wifiLock != null) {
            try {
                if (wifiLock.isHeld()) {
                    wifiLock.release();
                }
            } catch (Throwable t) {
                Log.w(TAG, "WifiLock release failed", t);
            }
            wifiLock = null;
        }
    }

    private void runScriptUpdateCheck() {
        App app = App.from(this);
        UserscriptEngine engine = app.getEngine();
        if (engine == null) {
            return;
        }
        app.checkForScriptUpdates(result -> {
            MainActivity activity = app.getResumedActivity();
            if (activity != null && result != null) {
                activity.onBackgroundRefreshResult(result);
            }
        });
    }

    /**
     * Called when the user removes the app from the recent-tasks screen. This is
     * an explicit user exit, so tear everything down instead of relying on the
     * activity's onDestroy (which must not decide whether the app exits).
     */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        Log.i(TAG, "Task removed from recents; stopping keepalive and process");
        super.onTaskRemoved(rootIntent);
        exitNow();
    }

    private void exitNow() {
        Log.i(TAG, "Explicit exit: cancelling notifications, releasing locks, ending process");
        sRunning = false;
        handler.removeCallbacksAndMessages(null);
        try {
            NotificationHelper.cancelAll(this);
        } catch (Throwable ignored) {
        }
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Throwable ignored) {
        }
        releaseLocks();
        try {
            stopSelf();
        } catch (Throwable ignored) {
        }
        Process.killProcess(Process.myPid());
    }

    @Override
    public void onDestroy() {
        sRunning = false;
        handler.removeCallbacksAndMessages(null);
        releaseLocks();
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Throwable ignored) {
        }
        NotificationHelper.cancelKeepAliveNotification(this);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
