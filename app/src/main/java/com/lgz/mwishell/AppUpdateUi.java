package com.lgz.mwishell;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.text.format.Formatter;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.lgz.mwishell.update.ApkInstallVerifier;
import com.lgz.mwishell.update.AppUpdateController;
import com.lgz.mwishell.update.UpdateManifest;

import java.io.File;
import java.util.Locale;

/**
 * App self-update UI (1.4.0): renders the controller's phase as dialogs,
 * handles the manual check, download progress, "install unknown apps"
 * permission flow and launching the system installer. The network/IO state
 * machine lives in AppUpdateController. Extracted unchanged from MainActivity.
 */
final class AppUpdateUi {

    private static final String TAG = MainActivity.TAG;

    private final MainActivity activity;
    private AppUpdateController updateController;
    private AlertDialog updateDialog;
    private AppUpdateController.Phase updateDialogPhase;
    private long updateDialogSeq = -1L;
    private ProgressBar updateProgressBar;
    private TextView updateProgressMessage;
    private final AppUpdateController.Listener updateListener;

    AppUpdateUi(MainActivity activity) {
        this.activity = activity;
        this.updateListener = new AppUpdateController.Listener() {
            @Override
            public void onUpdateStateChanged() {
                if (activity.isAlive()) {
                    syncUpdateUi();
                }
            }

            @Override
            public void onUpdateProgress() {
                if (activity.isAlive()) {
                    updateDownloadProgressUi();
                }
            }
        };
    }

    /** onCreate wiring: fetch the controller, attach the listener, restore pending state. */
    void initController() {
        updateController = AppUpdateController.get(activity);
        updateController.setListener(updateListener);
        updateController.restorePendingIfNeeded();
    }

    /** onDestroy wiring: detach the listener and dismiss any update dialog. */
    void onDestroy() {
        if (updateController != null) {
            updateController.clearListener(updateListener);
        }
        dismissUpdateDialog();
    }

    void onCheckAppUpdateClicked() {
        AppUpdateController controller = updateController;
        if (controller == null) {
            return;
        }
        switch (controller.getPhase()) {
            case IDLE:
                controller.checkForUpdate();
                break;
            case READY_TO_INSTALL:
                if (!controller.isAwaitingInstallPermission()) {
                    showReadyToInstallDialog();
                }
                break;
            default:
                syncUpdateUi();
                break;
        }
    }

    /**
     * Resumes an install that was interrupted by the "install unknown apps" settings
     * screen. Returning from the system installer itself never relaunches it: only the
     * persisted awaiting-permission flag triggers the automatic continuation.
     */
    void handleUpdateOnResume() {
        AppUpdateController controller = updateController;
        if (controller == null
                || controller.getPhase() != AppUpdateController.Phase.READY_TO_INSTALL
                || !controller.isAwaitingInstallPermission()) {
            return;
        }
        controller.clearAwaitingInstallPermission();
        if (canRequestPackageInstalls()) {
            verifyAndLaunchInstaller();
        } else {
            activity.showMessage(activity.getString(R.string.app_update_permission_denied),
                    Snackbar.LENGTH_LONG);
        }
    }

    private boolean canRequestPackageInstalls() {
        return activity.getPackageManager().canRequestPackageInstalls();
    }

    /** Renders the controller's current phase as a dialog; one dialog at a time. */
    void syncUpdateUi() {
        if (!activity.isAlive() || updateController == null) {
            return;
        }
        AppUpdateController controller = updateController;
        switch (controller.getPhase()) {
            case IDLE:
                dismissUpdateDialog();
                break;
            case CHECKING:
                showCheckingDialog();
                break;
            case UPDATE_AVAILABLE:
                showUpdateAvailableDialog(controller.getManifest());
                break;
            case UP_TO_DATE:
                showUpToDateDialog();
                break;
            case CHECK_FAILED:
                showUpdateFailureDialog(AppUpdateController.Phase.CHECK_FAILED,
                        R.string.app_update_check_failed_title,
                        activity.getString(R.string.app_update_check_failed_message,
                                controller.getErrorMessage()));
                break;
            case DOWNLOADING:
                showDownloadProgressDialog(controller.getManifest());
                break;
            case DOWNLOAD_FAILED:
                showUpdateFailureDialog(AppUpdateController.Phase.DOWNLOAD_FAILED,
                        R.string.app_update_download_failed_title,
                        activity.getString(R.string.app_update_download_failed_message,
                                controller.getErrorMessage()));
                break;
            case INSTALL_FAILED:
                showUpdateFailureDialog(AppUpdateController.Phase.INSTALL_FAILED,
                        R.string.app_update_install_failed_title,
                        activity.getString(R.string.app_update_install_failed_message,
                                controller.getErrorMessage()));
                break;
            case READY_TO_INSTALL:
                // While the settings screen is opening or the installer was already
                // launched, do not pop the "ready" dialog again automatically.
                if (controller.isAwaitingInstallPermission() || controller.isInstallerLaunched()) {
                    dismissUpdateDialog();
                } else {
                    showReadyToInstallDialog();
                }
                break;
            default:
                break;
        }
    }

    private boolean isUpdateDialogShowing(AppUpdateController.Phase phase, long seq) {
        return updateDialog != null && updateDialog.isShowing()
                && updateDialogPhase == phase && updateDialogSeq == seq;
    }

    private void trackUpdateDialog(AlertDialog dialog, AppUpdateController.Phase phase, long seq) {
        updateDialog = dialog;
        updateDialogPhase = phase;
        updateDialogSeq = seq;
        dialog.setOnDismissListener(d -> {
            if (updateDialog == d) {
                updateDialog = null;
                updateDialogPhase = null;
                updateDialogSeq = -1L;
                updateProgressBar = null;
                updateProgressMessage = null;
            }
        });
        dialog.show();
    }

    /** Package-private so the installer flow can dismiss before launching. */
    void dismissUpdateDialog() {
        AlertDialog dialog = updateDialog;
        updateDialog = null;
        updateDialogPhase = null;
        updateDialogSeq = -1L;
        updateProgressBar = null;
        updateProgressMessage = null;
        if (dialog != null) {
            try {
                dialog.dismiss();
            } catch (RuntimeException ignored) {
                // The window may already be gone while the activity is being destroyed.
            }
        }
    }

    private void showCheckingDialog() {
        AppUpdateController controller = updateController;
        if (controller == null) {
            return;
        }
        long seq = controller.getStateSeq();
        if (isUpdateDialogShowing(AppUpdateController.Phase.CHECKING, seq)) {
            return;
        }
        dismissUpdateDialog();
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.app_update_checking_title)
                .setMessage(R.string.app_update_checking_message)
                .setCancelable(false)
                .setNegativeButton(R.string.app_update_cancel, (d, which) -> {
                    AppUpdateController current = updateController;
                    if (current != null) {
                        current.cancelCheck();
                    }
                })
                .create();
        trackUpdateDialog(dialog, AppUpdateController.Phase.CHECKING, seq);
    }

    private void showUpdateAvailableDialog(UpdateManifest manifest) {
        AppUpdateController controller = updateController;
        if (controller == null || manifest == null) {
            return;
        }
        long seq = controller.getStateSeq();
        if (isUpdateDialogShowing(AppUpdateController.Phase.UPDATE_AVAILABLE, seq)) {
            return;
        }
        dismissUpdateDialog();
        String message = activity.getString(R.string.app_update_available_message,
                BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE,
                manifest.getVersionName(), manifest.getVersionCode(),
                formatUpdateSize(manifest.getSizeBytes()),
                formatUpdateChangelog(manifest.getChangelog()));
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.app_update_available_title)
                .setMessage(message)
                .setPositiveButton(R.string.app_update_now, (d, which) -> {
                    AppUpdateController current = updateController;
                    if (current != null) {
                        current.startDownload();
                    }
                })
                .setNegativeButton(R.string.app_update_later, (d, which) -> {
                    AppUpdateController current = updateController;
                    if (current != null) {
                        current.acknowledge();
                    }
                })
                .setOnCancelListener(d -> {
                    AppUpdateController current = updateController;
                    if (current != null
                            && current.getPhase() == AppUpdateController.Phase.UPDATE_AVAILABLE) {
                        current.acknowledge();
                    }
                })
                .create();
        trackUpdateDialog(dialog, AppUpdateController.Phase.UPDATE_AVAILABLE, seq);
    }

    private void showUpToDateDialog() {
        AppUpdateController controller = updateController;
        if (controller == null) {
            return;
        }
        long seq = controller.getStateSeq();
        if (isUpdateDialogShowing(AppUpdateController.Phase.UP_TO_DATE, seq)) {
            return;
        }
        dismissUpdateDialog();
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.app_update_up_to_date_title)
                .setMessage(activity.getString(R.string.app_update_up_to_date_message,
                        BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
                .setPositiveButton(R.string.app_update_acknowledge, (d, which) -> {
                    AppUpdateController current = updateController;
                    if (current != null) {
                        current.acknowledge();
                    }
                })
                .setOnCancelListener(d -> {
                    AppUpdateController current = updateController;
                    if (current != null
                            && current.getPhase() == AppUpdateController.Phase.UP_TO_DATE) {
                        current.acknowledge();
                    }
                })
                .create();
        trackUpdateDialog(dialog, AppUpdateController.Phase.UP_TO_DATE, seq);
    }

    private void showUpdateFailureDialog(AppUpdateController.Phase phase, int titleRes,
                                         String message) {
        AppUpdateController controller = updateController;
        if (controller == null) {
            return;
        }
        long seq = controller.getStateSeq();
        if (isUpdateDialogShowing(phase, seq)) {
            return;
        }
        dismissUpdateDialog();
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(titleRes)
                .setMessage(message)
                .setPositiveButton(R.string.app_update_retry, (d, which) -> {
                    AppUpdateController current = updateController;
                    if (current == null) {
                        return;
                    }
                    if (phase == AppUpdateController.Phase.CHECK_FAILED) {
                        current.checkForUpdate();
                    } else {
                        current.retryDownload();
                    }
                })
                .setNegativeButton(R.string.app_update_close, (d, which) -> {
                    AppUpdateController current = updateController;
                    if (current != null) {
                        current.acknowledge();
                    }
                })
                .setOnCancelListener(d -> {
                    AppUpdateController current = updateController;
                    if (current != null) {
                        current.acknowledge();
                    }
                })
                .create();
        trackUpdateDialog(dialog, phase, seq);
    }

    private void showDownloadProgressDialog(UpdateManifest manifest) {
        AppUpdateController controller = updateController;
        if (controller == null || manifest == null) {
            return;
        }
        long seq = controller.getStateSeq();
        if (isUpdateDialogShowing(AppUpdateController.Phase.DOWNLOADING, seq)) {
            updateDownloadProgressUi();
            return;
        }
        dismissUpdateDialog();
        View view = LayoutInflater.from(activity)
                .inflate(R.layout.dialog_update_progress, null, false);
        updateProgressMessage = view.findViewById(R.id.update_download_message);
        updateProgressBar = view.findViewById(R.id.update_download_progress);
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.app_update_downloading_title)
                .setView(view)
                .setCancelable(false)
                .setNegativeButton(R.string.app_update_cancel_download, (d, which) -> {
                    AppUpdateController current = updateController;
                    if (current != null) {
                        current.cancelDownload();
                    }
                })
                .create();
        trackUpdateDialog(dialog, AppUpdateController.Phase.DOWNLOADING, seq);
        updateDownloadProgressUi();
    }

    private void updateDownloadProgressUi() {
        AppUpdateController controller = updateController;
        if (controller == null || updateDialog == null
                || updateDialogPhase != AppUpdateController.Phase.DOWNLOADING
                || controller.getPhase() != AppUpdateController.Phase.DOWNLOADING) {
            return;
        }
        if (updateProgressMessage == null || updateProgressBar == null) {
            return;
        }
        UpdateManifest manifest = controller.getManifest();
        long total = controller.getTotalBytes() > 0
                ? controller.getTotalBytes()
                : (manifest == null ? 0L : manifest.getSizeBytes());
        long downloaded = Math.max(0L, Math.min(controller.getDownloadedBytes(), total));
        int percent = total > 0 ? (int) Math.min(100L, downloaded * 100L / total) : 0;
        updateProgressBar.setProgress(percent * 10);
        if (downloaded <= 0 || manifest == null) {
            updateProgressMessage.setText(R.string.app_update_downloading_preparing);
            return;
        }
        updateProgressMessage.setText(activity.getString(R.string.app_update_downloading_progress,
                manifest.getVersionName(),
                Formatter.formatShortFileSize(activity, downloaded),
                Formatter.formatShortFileSize(activity, total),
                percent));
    }

    private void showReadyToInstallDialog() {
        AppUpdateController controller = updateController;
        if (controller == null) {
            return;
        }
        UpdateManifest manifest = controller.getManifest();
        if (manifest == null) {
            return;
        }
        long seq = controller.getStateSeq();
        if (isUpdateDialogShowing(AppUpdateController.Phase.READY_TO_INSTALL, seq)) {
            return;
        }
        dismissUpdateDialog();
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.app_update_ready_title)
                .setMessage(activity.getString(R.string.app_update_ready_message,
                        manifest.getVersionName(), manifest.getVersionCode(),
                        formatUpdateSize(manifest.getSizeBytes())))
                .setPositiveButton(R.string.app_update_install_now, (d, which) ->
                        onInstallNowClicked())
                .setNegativeButton(R.string.app_update_later, null)
                .create();
        trackUpdateDialog(dialog, AppUpdateController.Phase.READY_TO_INSTALL, seq);
    }

    private void onInstallNowClicked() {
        AppUpdateController controller = updateController;
        if (controller == null
                || controller.getPhase() != AppUpdateController.Phase.READY_TO_INSTALL) {
            return;
        }
        if (!canRequestPackageInstalls()) {
            openUnknownSourcesSettings();
            return;
        }
        verifyAndLaunchInstaller();
    }

    private void openUnknownSourcesSettings() {
        AppUpdateController controller = updateController;
        if (controller == null) {
            return;
        }
        controller.markAwaitingInstallPermission();
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Log.w(TAG, "unknown app sources settings unavailable", e);
            controller.clearAwaitingInstallPermission();
            activity.showMessage(activity.getString(R.string.app_update_settings_unavailable),
                    Snackbar.LENGTH_LONG);
        } catch (Exception e) {
            Log.w(TAG, "failed to open unknown app sources settings", e);
            controller.clearAwaitingInstallPermission();
            activity.showMessage(activity.getString(R.string.app_update_settings_unavailable),
                    Snackbar.LENGTH_LONG);
        }
    }

    /** Re-verifies the pending APK off the main thread, then launches the installer. */
    private void verifyAndLaunchInstaller() {
        AppUpdateController controller = updateController;
        if (controller == null || !activity.isAlive()) {
            return;
        }
        controller.verifyPendingForInstall(error -> {
            if (error != null || !activity.isAlive()) {
                return;
            }
            launchSystemInstaller();
        });
    }

    private void launchSystemInstaller() {
        AppUpdateController controller = updateController;
        if (controller == null || !activity.isAlive()) {
            return;
        }
        File apk = controller.getPendingApkFile();
        if (apk == null) {
            controller.reportInstallFailed(
                    activity.getString(R.string.app_update_error_missing_file));
            return;
        }
        Uri uri;
        try {
            uri = FileProvider.getUriForFile(activity,
                    BuildConfig.APPLICATION_ID + ".fileprovider", apk);
        } catch (IllegalArgumentException e) {
            Log.w(TAG, "FileProvider uri failed", e);
            controller.reportInstallFailed(
                    activity.getString(R.string.app_update_error_missing_file));
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, ApkInstallVerifier.APK_MIME_TYPE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("apk", uri));
        try {
            dismissUpdateDialog();
            controller.markInstallerLaunched();
            activity.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Log.w(TAG, "no system installer available", e);
            controller.reportInstallFailed(
                    activity.getString(R.string.app_update_no_installer));
        } catch (Exception e) {
            Log.w(TAG, "failed to launch system installer", e);
            controller.reportInstallFailed(
                    activity.getString(R.string.app_update_installer_failed,
                            e.getClass().getSimpleName()));
        }
    }

    private String formatUpdateSize(long bytes) {
        return Formatter.formatShortFileSize(activity, bytes)
                + "（" + String.format(Locale.CHINA, "%,d", bytes) + " 字节）";
    }

    private String formatUpdateChangelog(String changelog) {
        if (changelog == null || changelog.trim().isEmpty()) {
            return activity.getString(R.string.app_update_changelog_empty);
        }
        return changelog.trim();
    }
}
