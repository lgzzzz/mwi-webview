package com.lgz.mwishell;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.core.app.NotificationManagerCompat;

/**
 * Notification channels, ids and builders shared by the runtime and the engine.
 *
 * <p>Channel and id conventions (see ARCHITECTURE.md):</p>
 * <ul>
 *     <li>{@code mwi_keepalive}: low importance, ongoing foreground notification (id 1001)</li>
 *     <li>{@code mwi_updates}: default importance, script upgrade notification (id 1002)</li>
 *     <li>{@code mwi_scripts}: default importance, GM_notification (tagged per script)</li>
 * </ul>
 */
public final class NotificationHelper {

    private static final String TAG = "MwiNotify";

    /**
     * Silent, minimal keepalive channel (1.1.0). IMPORTANCE_MIN keeps the app
     * running as a foreground service without a sound, vibration, badge or a
     * visible status-bar icon on most devices. The old "mwi_keepalive" channel is
     * removed in {@link #ensureChannels(Context)}.
     */
    public static final String CHANNEL_KEEPALIVE = "mwi_keepalive_silent";
    /** Compatibility fallback, only created if startForeground rejects IMPORTANCE_MIN. */
    public static final String CHANNEL_KEEPALIVE_LOW = "mwi_keepalive_low";
    /** Old 1.0.x channel id; deleted so its "后台保活" name does not come back. */
    private static final String CHANNEL_KEEPALIVE_LEGACY = "mwi_keepalive";
    public static final String CHANNEL_UPDATES = "mwi_updates";
    public static final String CHANNEL_SCRIPTS = "mwi_scripts";

    /** Ongoing foreground-service notification. */
    public static final int KEEPALIVE_NOTIFICATION_ID = 1001;
    /** Script upgrade notification; never reuses the ongoing notification id. */
    public static final int UPDATE_NOTIFICATION_ID = 1002;
    /** GM_notification ids are paired with a "script:" tag so scripts never collide. */
    private static final int SCRIPT_NOTIFICATION_ID = 2100;

    private static final int REQUEST_CONTENT = 2101;
    private static final int REQUEST_UPDATE_CONTENT = 2201;
    private static final int REQUEST_UPDATE_ACTION = 2202;
    private static final int REQUEST_SCRIPT_CONTENT = 2301;

    private NotificationHelper() {
    }

    /** Creates all channels. Safe to call repeatedly and from any thread. */
    public static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        try {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager == null) {
                return;
            }

            // Drop the old 1.0.x channel (its name was "后台保活").
            try {
                manager.deleteNotificationChannel(CHANNEL_KEEPALIVE_LEGACY);
            } catch (Throwable ignored) {
            }

            // Minimal, completely silent channel for the keepalive foreground service.
            NotificationChannel keepAlive = new NotificationChannel(
                    CHANNEL_KEEPALIVE,
                    context.getString(R.string.channel_keepalive_name),
                    NotificationManager.IMPORTANCE_MIN);
            keepAlive.setDescription(context.getString(R.string.channel_keepalive_description));
            keepAlive.setShowBadge(false);
            keepAlive.enableLights(false);
            keepAlive.enableVibration(false);
            keepAlive.setSound(null, null);
            keepAlive.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            manager.createNotificationChannel(keepAlive);

            NotificationChannel updates = new NotificationChannel(
                    CHANNEL_UPDATES,
                    context.getString(R.string.channel_updates_name),
                    NotificationManager.IMPORTANCE_DEFAULT);
            updates.setDescription(context.getString(R.string.channel_updates_description));
            manager.createNotificationChannel(updates);

            NotificationChannel scripts = new NotificationChannel(
                    CHANNEL_SCRIPTS,
                    context.getString(R.string.channel_scripts_name),
                    NotificationManager.IMPORTANCE_DEFAULT);
            scripts.setDescription(context.getString(R.string.channel_scripts_description));
            manager.createNotificationChannel(scripts);
        } catch (Throwable t) {
            Log.w(TAG, "Unable to create notification channels", t);
        }
    }

    /** Runtime permission check for posting notifications (Android 13+ requires POST_NOTIFICATIONS). */
    private static boolean canPostNotifications(Context context) {
        if (Build.VERSION.SDK_INT >= 33) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    private static int pendingFlags() {
        return PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
    }

    private static int launchFlags() {
        return Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_CLEAR_TOP;
    }

    private static Intent openAppIntent(Context context) {
        return new Intent(context, MainActivity.class).addFlags(launchFlags());
    }

    private static Intent reloadIntent(Context context) {
        return new Intent(context, MainActivity.class)
                .addFlags(launchFlags())
                .putExtra(MainActivity.EXTRA_RELOAD, true);
    }

    private static PendingIntent getActivity(Context context, int requestCode, Intent intent) {
        return PendingIntent.getActivity(context, requestCode, intent, pendingFlags());
    }

    private static PendingIntent reloadPendingIntent(Context context, int requestCode) {
        return getActivity(context, requestCode, reloadIntent(context));
    }

    /**
     * Builds the minimal ongoing foreground-service notification: app name as
     * title, "点击返回游戏" as the only text, tapping returns to the game. There
     * are no action buttons any more (1.1.0) - the old reload/exit actions were
     * removed on the user's request. Sound/vibration/badge/lights are disabled
     * both on the channel and on the notification.
     */
    public static Notification buildKeepAliveNotification(Context context) {
        ensureChannels(context);
        return buildKeepAliveNotification(context, CHANNEL_KEEPALIVE);
    }

    /**
     * Fallback used only when startForeground rejects the IMPORTANCE_MIN channel:
     * same minimal, silent notification on an IMPORTANCE_LOW channel.
     */
    public static Notification buildKeepAliveLowNotification(Context context) {
        ensureChannels(context);
        ensureKeepAliveLowChannel(context);
        return buildKeepAliveNotification(context, CHANNEL_KEEPALIVE_LOW);
    }

    private static void ensureKeepAliveLowChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        try {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager == null) {
                return;
            }
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_KEEPALIVE_LOW,
                    context.getString(R.string.channel_keepalive_low_name),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(context.getString(R.string.channel_keepalive_description));
            channel.setShowBadge(false);
            channel.enableLights(false);
            channel.enableVibration(false);
            channel.setSound(null, null);
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            manager.createNotificationChannel(channel);
        } catch (Throwable t) {
            Log.w(TAG, "Unable to create fallback keepalive channel", t);
        }
    }

    private static Notification buildKeepAliveNotification(Context context, String channelId) {
        PendingIntent contentIntent = getActivity(context, REQUEST_CONTENT, openAppIntent(context));
        return new NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_stat_mwi)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(context.getString(R.string.keepalive_notification_text))
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }

    /** Shows (or replaces) the script-upgrade notification. Tapping it reloads the game. */
    @SuppressLint("MissingPermission")
    public static void showUpdateNotification(Context context, String text) {
        ensureChannels(context);
        if (!canPostNotifications(context)) {
            Log.i(TAG, "Notification permission not granted; skipping update notification");
            return;
        }
        String body = text == null ? "" : text;
        PendingIntent contentIntent = reloadPendingIntent(context, REQUEST_UPDATE_CONTENT);
        PendingIntent actionIntent = reloadPendingIntent(context, REQUEST_UPDATE_ACTION);
        Notification notification = new NotificationCompat.Builder(context, CHANNEL_UPDATES)
                .setSmallIcon(R.drawable.ic_stat_mwi)
                .setContentTitle(context.getString(R.string.update_notification_title))
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setOnlyAlertOnce(false)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .addAction(0, context.getString(R.string.notification_reload), actionIntent)
                .build();
        try {
            NotificationManagerCompat.from(context).notify(UPDATE_NOTIFICATION_ID, notification);
        } catch (Throwable t) {
            Log.w(TAG, "Unable to show update notification", t);
        }
    }

    /**
     * GM_notification target. Called by the engine (possibly from a background
     * thread). The signature is part of the runtime/engine contract.
     */
    @SuppressLint("MissingPermission")
    public static void showScriptNotification(Context context, String scriptId, String title, String text) {
        if (context == null) {
            return;
        }
        ensureChannels(context);
        if (!canPostNotifications(context)) {
            Log.i(TAG, "Notification permission not granted; skipping script notification");
            return;
        }
        String safeTitle = (title == null || title.isEmpty())
                ? context.getString(R.string.script_notification_default_title) : title;
        String safeText = text == null ? "" : text;
        String tag = "script:" + (scriptId == null ? "unknown" : scriptId);
        PendingIntent contentIntent = getActivity(context, REQUEST_SCRIPT_CONTENT, openAppIntent(context));
        Notification notification = new NotificationCompat.Builder(context, CHANNEL_SCRIPTS)
                .setSmallIcon(R.drawable.ic_stat_mwi)
                .setContentTitle(safeTitle)
                .setContentText(safeText)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(safeText))
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build();
        try {
            NotificationManagerCompat.from(context).notify(tag, SCRIPT_NOTIFICATION_ID, notification);
        } catch (Throwable t) {
            Log.w(TAG, "Unable to show script notification", t);
        }
    }

    public static void cancelUpdateNotification(Context context) {
        try {
            NotificationManagerCompat.from(context).cancel(UPDATE_NOTIFICATION_ID);
        } catch (Throwable t) {
            Log.w(TAG, "Unable to cancel update notification", t);
        }
    }

    public static void cancelKeepAliveNotification(Context context) {
        try {
            NotificationManagerCompat.from(context).cancel(KEEPALIVE_NOTIFICATION_ID);
        } catch (Throwable t) {
            Log.w(TAG, "Unable to cancel keepalive notification", t);
        }
    }

    /** Clears all notifications for this app; used only on an explicit user exit. */
    public static void cancelAll(Context context) {
        try {
            NotificationManagerCompat.from(context).cancelAll();
        } catch (Throwable t) {
            Log.w(TAG, "Unable to cancel notifications", t);
        }
    }
}
