package com.lgz.mwishell;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

/**
 * App-level system dialogs and permission flows: keepalive status / battery
 * optimization, app details / notification settings, the notification runtime
 * permission, About, and the old-WebView upgrade dialog. Extracted unchanged
 * from MainActivity.
 */
final class SystemDialogs {

    private static final String TAG = MainActivity.TAG;
    private static final int REQUEST_POST_NOTIFICATIONS = 2001;

    private final MainActivity activity;
    private boolean webViewUpgradeDialogShown;

    SystemDialogs(MainActivity activity) {
        this.activity = activity;
    }

    /** Called from onRequestPermissionsResult after super. */
    void onRequestPermissionsResult(int requestCode, String[] permissions,
                                    int[] grantResults) {
        if (requestCode != REQUEST_POST_NOTIFICATIONS) {
            return;
        }
        boolean granted = grantResults != null && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        Toast.makeText(activity,
                granted ? R.string.notification_permission_granted
                        : R.string.notification_permission_denied,
                Toast.LENGTH_LONG).show();
        if (granted) {
            // Notifications posted before the permission was granted are dropped;
            // startForeground again so the ongoing notification is re-posted.
            KeepAliveService.start(activity);
        }
    }

    // ---------------------------------------------------------------------
    // Keepalive status / battery optimization / about
    // ---------------------------------------------------------------------

    private boolean isIgnoringBatteryOptimizations() {
        PowerManager powerManager = (PowerManager) activity.getSystemService(
                MainActivity.POWER_SERVICE);
        return powerManager != null
                && powerManager.isIgnoringBatteryOptimizations(activity.getPackageName());
    }

    void showKeepAliveDialog() {
        boolean running = KeepAliveService.isRunning();
        boolean ignoring = isIgnoringBatteryOptimizations();
        boolean notifications = NotificationManagerCompat.from(activity).areNotificationsEnabled();

        String message = activity.getString(R.string.keepalive_dialog_message,
                activity.getString(running ? R.string.state_running : R.string.state_not_running),
                activity.getString(running ? R.string.state_held : R.string.state_not_held),
                activity.getString(ignoring ? R.string.state_allowed : R.string.state_restricted),
                activity.getString(notifications ? R.string.state_enabled
                        : R.string.state_disabled));

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.keepalive_dialog_title)
                .setMessage(message)
                .setNegativeButton(R.string.close, null);
        if (ignoring) {
            builder.setPositiveButton(R.string.app_settings,
                    (dialog, which) -> openAppDetailsSettings());
        } else {
            builder.setPositiveButton(R.string.keepalive_battery_action,
                    (dialog, which) -> requestIgnoreBatteryOptimizations());
        }
        if (!notifications) {
            builder.setNeutralButton(R.string.notification_permission_action,
                    (dialog, which) -> requestNotificationPermissionAgain());
        }
        builder.show();
    }

    private void requestIgnoreBatteryOptimizations() {
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "Battery optimization request intent unavailable", e);
            try {
                activity.startActivity(
                        new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception e2) {
                Log.w(TAG, "Battery optimization settings unavailable", e2);
                openAppDetailsSettings();
            }
        }
    }

    private void openAppDetailsSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "Unable to open app settings", e);
            activity.showMessage(activity.getString(R.string.unable_to_open_settings),
                    Snackbar.LENGTH_LONG);
        }
    }

    void requestNotificationPermissionIfNeeded() {
        if (!activity.isAlive()) {
            return;
        }
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        App app = App.from(activity);
        if (app.wasNotificationPrompted()) {
            return;
        }
        app.markNotificationPrompted();
        ActivityCompat.requestPermissions(activity,
                new String[]{Manifest.permission.POST_NOTIFICATIONS},
                REQUEST_POST_NOTIFICATIONS);
    }

    private void requestNotificationPermissionAgain() {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(activity,
                        Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(activity,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_POST_NOTIFICATIONS);
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName());
            activity.startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "Unable to open notification settings", e);
            openAppDetailsSettings();
        }
    }

    void showAboutDialog() {
        String version = "";
        try {
            version = activity.getPackageManager()
                    .getPackageInfo(activity.getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.about_title)
                .setMessage(activity.getString(R.string.about_message, version))
                .setPositiveButton(R.string.close, null)
                .show();
    }

    void showWebViewUpgradeDialog() {
        if (webViewUpgradeDialogShown || !activity.isAlive()) {
            return;
        }
        webViewUpgradeDialogShown = true;
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.webview_upgrade_title)
                .setMessage(R.string.webview_upgrade_message)
                .setPositiveButton(R.string.webview_upgrade_positive,
                        (dialog, which) -> openWebViewUpdateStore())
                .setNegativeButton(R.string.webview_upgrade_negative, null)
                .show();
    }

    private void openWebViewUpdateStore() {
        String[] packages = new String[]{"com.google.android.webview", "com.android.webview"};
        for (String pkg : packages) {
            try {
                Intent market = new Intent(Intent.ACTION_VIEW,
                        Uri.parse("market://details?id=" + pkg));
                market.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivity(market);
                return;
            } catch (ActivityNotFoundException ignored) {
                // try the next package / web fallback
            } catch (Exception e) {
                Log.w(TAG, "Play Store intent failed", e);
            }
        }
        try {
            Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://play.google.com/store/apps/details?id=com.google.android.webview"));
            web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(web);
        } catch (Exception e) {
            Log.w(TAG, "Unable to open WebView update page", e);
            activity.showMessage(activity.getString(R.string.no_app_for_link),
                    Snackbar.LENGTH_LONG);
        }
    }
}
