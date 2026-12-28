package com.lgz.mwishell.update;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.lgz.mwishell.BuildConfig;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

/**
 * Process-wide state machine for the manual app self-update: check the remote manifest,
 * download and verify the APK, then hand it to the system installer.
 *
 * <p>All public methods are called on the main thread. Network and file IO run on one
 * background thread; results are posted back to the main thread before any state
 * changes, so {@link Phase}, {@link #getStateSeq()} and the listener callbacks are
 * main-thread only. The listener is weakly referenced and detachable from the activity.</p>
 *
 * <p>A verified APK waiting for installation is persisted in SharedPreferences (the
 * validated manifest JSON plus the "awaiting permission" / "installer launched" flags),
 * so leaving for the unknown-sources settings screen or the system installer survives
 * activity or process recreation. A pending update whose version is no longer newer
 * than {@link BuildConfig#VERSION_CODE} is discarded on startup.</p>
 */
public final class AppUpdateController {

    /** Fixed manifest endpoint (see docs/ARCHITECTURE.md). */
    public static final String MANIFEST_URL = "http://101.133.156.172:18080/mwi/update.json";

    private static final String TAG = "MwiUpdate";
    private static final String PREFS_NAME = "mwi_app_update";
    private static final String KEY_PENDING_MANIFEST = "pending_manifest_json";
    private static final String KEY_AWAITING_PERMISSION = "pending_awaiting_permission";
    private static final String KEY_INSTALLER_LAUNCHED = "pending_installer_launched";

    public enum Phase {
        /** No check or download in progress and no result awaiting acknowledgement. */
        IDLE,
        /** Requesting and validating update.json. */
        CHECKING,
        /** Remote versionCode is higher than the installed app; waiting for the user. */
        UPDATE_AVAILABLE,
        /** Remote versionCode is not higher; no downgrade is offered. */
        UP_TO_DATE,
        /** Manifest request or validation failed; retryable. */
        CHECK_FAILED,
        /** Downloading the APK with progress. */
        DOWNLOADING,
        /** Verified APK (size, SHA-256, package, versionCode, signature) is ready to install. */
        READY_TO_INSTALL,
        /** Download or its integrity checks failed; retryable. */
        DOWNLOAD_FAILED,
        /** Downloaded APK failed package/signature verification or the installer could not start. */
        INSTALL_FAILED
    }

    public interface Listener {
        /** The phase or its result data changed. Called on the main thread. */
        void onUpdateStateChanged();

        /** Download progress changed within the current DOWNLOADING state. Main thread. */
        void onUpdateProgress();
    }

    public interface InstallVerifyCallback {
        /** Called on the main thread; {@code errorMessage} is null when installation may proceed. */
        void onVerified(String errorMessage);
    }

    private static volatile AppUpdateController instance;

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioExecutor;
    private final SharedPreferences prefs;
    private final UpdateApkStore store;
    private final UpdateManifestClient manifestClient;
    private final UpdateDownloader downloader;
    private final int currentVersionCode;

    private WeakReference<Listener> listenerRef;

    // Main-thread-only state.
    private Phase phase = Phase.IDLE;
    private long stateSeq;
    private UpdateManifest manifest;
    private String errorMessage;
    private long downloadedBytes;
    private long totalBytes;
    private boolean awaitingInstallPermission;
    private boolean installerLaunched;
    private boolean verifyingInstall;
    private int generation;
    private UpdateManifestClient.FetchTask manifestTask;
    private UpdateDownloader.DownloadTask downloadTask;

    public static AppUpdateController get(Context context) {
        AppUpdateController local = instance;
        if (local == null) {
            synchronized (AppUpdateController.class) {
                local = instance;
                if (local == null) {
                    local = new AppUpdateController(context.getApplicationContext());
                    instance = local;
                }
            }
        }
        return local;
    }

    private AppUpdateController(Context context) {
        appContext = context;
        currentVersionCode = BuildConfig.VERSION_CODE;
        prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        store = new UpdateApkStore(new File(appContext.getCacheDir(), UpdateApkStore.DIR_NAME));
        ioExecutor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "mwi-app-update");
            thread.setDaemon(true);
            return thread;
        });
        OkHttpClient baseClient = new OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build();
        OkHttpClient manifestHttpClient = baseClient.newBuilder()
                .callTimeout(30, TimeUnit.SECONDS)
                .build();
        manifestClient = new UpdateManifestClient(manifestHttpClient);
        downloader = new UpdateDownloader(baseClient);
        cleanupStaleState();
    }

    /** Drops a persisted pending update that is no longer newer than the installed app. */
    private void cleanupStaleState() {
        String json = prefs.getString(KEY_PENDING_MANIFEST, null);
        int keepVersion = -1;
        if (json != null) {
            try {
                UpdateManifest pending = UpdateManifest.parse(json, MANIFEST_URL);
                if (UpdatePolicy.isNewer(pending.getVersionCode(), currentVersionCode)) {
                    keepVersion = pending.getVersionCode();
                }
            } catch (UpdateManifestException e) {
                Log.w(TAG, "drop invalid persisted update state: " + e.getMessage());
            }
        }
        if (keepVersion > 0) {
            store.cleanupExcept(keepVersion);
        } else {
            clearPendingPrefs();
            store.clear();
        }
    }

    /** Restores a persisted verified APK into READY_TO_INSTALL after activity/process recreation. */
    public void restorePendingIfNeeded() {
        if (phase != Phase.IDLE) {
            return;
        }
        String json = prefs.getString(KEY_PENDING_MANIFEST, null);
        if (json == null) {
            return;
        }
        try {
            UpdateManifest pending = UpdateManifest.parse(json, MANIFEST_URL);
            if (!UpdatePolicy.isNewer(pending.getVersionCode(), currentVersionCode)) {
                clearPendingState();
                store.clear();
                return;
            }
            File apk = store.apkFile(pending.getVersionCode());
            if (!apk.isFile() || apk.length() != pending.getSizeBytes()) {
                clearPendingState();
                store.deleteVersion(pending.getVersionCode());
                return;
            }
            manifest = pending;
            errorMessage = null;
            downloadedBytes = pending.getSizeBytes();
            totalBytes = pending.getSizeBytes();
            awaitingInstallPermission = prefs.getBoolean(KEY_AWAITING_PERMISSION, false);
            installerLaunched = prefs.getBoolean(KEY_INSTALLER_LAUNCHED, false);
            setPhase(Phase.READY_TO_INSTALL);
        } catch (UpdateManifestException e) {
            Log.w(TAG, "drop invalid persisted update state: " + e.getMessage());
            clearPendingState();
            store.clear();
        }
    }

    // ---------------------------------------------------------------------
    // Listener
    // ---------------------------------------------------------------------

    public void setListener(Listener listener) {
        listenerRef = listener == null ? null : new WeakReference<>(listener);
    }

    public void clearListener(Listener listener) {
        Listener current = listenerRef == null ? null : listenerRef.get();
        if (listener == null || current == null || current == listener) {
            listenerRef = null;
        }
    }

    private void notifyStateChanged() {
        Listener listener = listenerRef == null ? null : listenerRef.get();
        if (listener != null) {
            listener.onUpdateStateChanged();
        }
    }

    private void notifyProgress() {
        Listener listener = listenerRef == null ? null : listenerRef.get();
        if (listener != null) {
            listener.onUpdateProgress();
        }
    }

    private void setPhase(Phase newPhase) {
        phase = newPhase;
        stateSeq++;
        notifyStateChanged();
    }

    // ---------------------------------------------------------------------
    // Check
    // ---------------------------------------------------------------------

    /** Starts a manifest check. Ignored while a check, download or install verification runs. */
    public void checkForUpdate() {
        if (phase == Phase.CHECKING || phase == Phase.DOWNLOADING || verifyingInstall) {
            return;
        }
        generation++;
        final int gen = generation;
        manifest = null;
        errorMessage = null;
        downloadedBytes = 0L;
        totalBytes = 0L;
        final UpdateManifestClient.FetchTask task = manifestClient.newTask(MANIFEST_URL);
        manifestTask = task;
        setPhase(Phase.CHECKING);
        ioExecutor.execute(() -> {
            UpdateManifest result = null;
            String failure = null;
            try {
                result = task.execute();
            } catch (UpdateException e) {
                failure = e.getMessage();
            } catch (RuntimeException e) {
                Log.w(TAG, "manifest check failed", e);
                failure = "检查更新时发生异常";
            }
            final UpdateManifest checked = result;
            final String error = failure;
            mainHandler.post(() -> {
                if (gen != generation || phase != Phase.CHECKING) {
                    return;
                }
                manifestTask = null;
                if (checked == null) {
                    manifest = null;
                    errorMessage = error == null || error.isEmpty() ? "未知错误" : error;
                    setPhase(Phase.CHECK_FAILED);
                    return;
                }
                manifest = checked;
                errorMessage = null;
                if (UpdatePolicy.isNewer(checked.getVersionCode(), currentVersionCode)) {
                    setPhase(Phase.UPDATE_AVAILABLE);
                } else {
                    setPhase(Phase.UP_TO_DATE);
                }
            });
        });
    }

    public void cancelCheck() {
        if (phase != Phase.CHECKING) {
            return;
        }
        generation++;
        if (manifestTask != null) {
            manifestTask.cancel();
            manifestTask = null;
        }
        manifest = null;
        errorMessage = null;
        setPhase(Phase.IDLE);
    }

    // ---------------------------------------------------------------------
    // Download
    // ---------------------------------------------------------------------

    /** Starts (or retries) the APK download for the current manifest. */
    public void startDownload() {
        if (phase != Phase.UPDATE_AVAILABLE && phase != Phase.DOWNLOAD_FAILED
                && phase != Phase.INSTALL_FAILED) {
            return;
        }
        if (manifest == null || verifyingInstall) {
            return;
        }
        final UpdateManifest target = manifest;
        if (!UpdatePolicy.isNewer(target.getVersionCode(), currentVersionCode)) {
            manifest = null;
            setPhase(Phase.IDLE);
            return;
        }
        generation++;
        final int gen = generation;
        clearPendingState();
        errorMessage = null;
        downloadedBytes = 0L;
        totalBytes = target.getSizeBytes();
        final UpdateDownloader.DownloadTask task =
                downloader.newTask(MANIFEST_URL, target, store);
        downloadTask = task;
        setPhase(Phase.DOWNLOADING);
        ioExecutor.execute(() -> {
            File apk = null;
            String failure = null;
            try {
                apk = task.execute((bytesRead, total) -> mainHandler.post(() -> {
                    if (gen != generation || phase != Phase.DOWNLOADING) {
                        return;
                    }
                    downloadedBytes = bytesRead;
                    totalBytes = total;
                    notifyProgress();
                }));
            } catch (UpdateException e) {
                failure = e.getMessage();
            } catch (RuntimeException e) {
                Log.w(TAG, "update download failed", e);
                failure = "下载更新时发生异常";
            }
            if (apk == null) {
                final String error = failure == null || failure.isEmpty() ? "下载失败" : failure;
                mainHandler.post(() -> {
                    if (gen != generation || phase != Phase.DOWNLOADING) {
                        return;
                    }
                    downloadTask = null;
                    errorMessage = error;
                    downloadedBytes = 0L;
                    setPhase(Phase.DOWNLOAD_FAILED);
                });
                return;
            }
            String verifyError;
            try {
                verifyError = ApkInstallVerifier.verify(appContext, apk, target, currentVersionCode);
            } catch (RuntimeException e) {
                Log.w(TAG, "apk verification failed", e);
                verifyError = "安装包校验失败";
            }
            final String error = verifyError;
            final File downloadedApk = apk;
            mainHandler.post(() -> {
                if (gen != generation || phase != Phase.DOWNLOADING) {
                    return;
                }
                downloadTask = null;
                if (error != null) {
                    store.deleteVersion(target.getVersionCode());
                    errorMessage = error;
                    setPhase(Phase.INSTALL_FAILED);
                    return;
                }
                if (!downloadedApk.isFile()) {
                    errorMessage = "安装包文件不存在，请重新下载";
                    setPhase(Phase.INSTALL_FAILED);
                    return;
                }
                persistPending(target);
                downloadedBytes = target.getSizeBytes();
                totalBytes = target.getSizeBytes();
                setPhase(Phase.READY_TO_INSTALL);
            });
        });
    }

    public void cancelDownload() {
        if (phase != Phase.DOWNLOADING) {
            return;
        }
        generation++;
        if (downloadTask != null) {
            downloadTask.cancel();
            downloadTask = null;
        }
        manifest = null;
        errorMessage = null;
        downloadedBytes = 0L;
        totalBytes = 0L;
        setPhase(Phase.IDLE);
    }

    public void retryDownload() {
        if (phase == Phase.DOWNLOAD_FAILED || phase == Phase.INSTALL_FAILED) {
            startDownload();
        }
    }

    // ---------------------------------------------------------------------
    // Install hand-off
    // ---------------------------------------------------------------------

    /**
     * Re-verifies the pending APK's size, SHA-256, package, versionCode and signature on
     * the IO thread before installation. On failure the pending package is deleted and
     * the phase becomes INSTALL_FAILED. Returns false when there is nothing to verify or
     * a verification is already running (the callback is then not invoked).
     */
    public boolean verifyPendingForInstall(InstallVerifyCallback callback) {
        if (phase != Phase.READY_TO_INSTALL || manifest == null || verifyingInstall) {
            return false;
        }
        verifyingInstall = true;
        final int gen = generation;
        final UpdateManifest target = manifest;
        ioExecutor.execute(() -> {
            String failure;
            try {
                failure = ApkInstallVerifier.verify(appContext,
                        store.apkFile(target.getVersionCode()), target, currentVersionCode);
            } catch (RuntimeException e) {
                Log.w(TAG, "pending apk verification failed", e);
                failure = "安装包校验失败";
            }
            final String error = failure;
            mainHandler.post(() -> {
                verifyingInstall = false;
                if (gen != generation || phase != Phase.READY_TO_INSTALL) {
                    callback.onVerified("更新状态已变化，请重新检查");
                    return;
                }
                if (error != null) {
                    store.deleteVersion(target.getVersionCode());
                    clearPendingState();
                    errorMessage = error;
                    setPhase(Phase.INSTALL_FAILED);
                    callback.onVerified(error);
                    return;
                }
                callback.onVerified(null);
            });
        });
        return true;
    }

    /** Remembers that the user was sent to the "install unknown apps" settings screen. */
    public void markAwaitingInstallPermission() {
        if (phase != Phase.READY_TO_INSTALL) {
            return;
        }
        awaitingInstallPermission = true;
        prefs.edit().putBoolean(KEY_AWAITING_PERMISSION, true).apply();
    }

    public void clearAwaitingInstallPermission() {
        if (!awaitingInstallPermission) {
            return;
        }
        awaitingInstallPermission = false;
        prefs.edit().putBoolean(KEY_AWAITING_PERMISSION, false).apply();
    }

    /** Persists that the system installer was launched so returning/cancelling never relaunches it. */
    public void markInstallerLaunched() {
        installerLaunched = true;
        awaitingInstallPermission = false;
        prefs.edit()
                .putBoolean(KEY_INSTALLER_LAUNCHED, true)
                .putBoolean(KEY_AWAITING_PERMISSION, false)
                .apply();
    }

    /** Records an installer launch failure and drops the unusable pending package. */
    public void reportInstallFailed(String message) {
        if (phase != Phase.READY_TO_INSTALL) {
            return;
        }
        final int versionCode = manifest == null ? -1 : manifest.getVersionCode();
        clearPendingState();
        if (versionCode > 0) {
            ioExecutor.execute(() -> store.deleteVersion(versionCode));
        }
        errorMessage = message == null || message.isEmpty() ? "无法安装更新" : message;
        setPhase(Phase.INSTALL_FAILED);
    }

    // ---------------------------------------------------------------------
    // Acknowledgement / getters
    // ---------------------------------------------------------------------

    /** Dismisses a terminal result. Pending READY_TO_INSTALL packages are kept. */
    public void acknowledge() {
        switch (phase) {
            case UPDATE_AVAILABLE:
            case UP_TO_DATE:
            case CHECK_FAILED:
                manifest = null;
                errorMessage = null;
                setPhase(Phase.IDLE);
                break;
            case DOWNLOAD_FAILED:
            case INSTALL_FAILED: {
                final int versionCode = manifest == null ? -1 : manifest.getVersionCode();
                clearPendingState();
                if (versionCode > 0) {
                    ioExecutor.execute(() -> store.deleteVersion(versionCode));
                }
                manifest = null;
                errorMessage = null;
                downloadedBytes = 0L;
                totalBytes = 0L;
                setPhase(Phase.IDLE);
                break;
            }
            default:
                break;
        }
    }

    public Phase getPhase() {
        return phase;
    }

    /** Monotonic counter incremented on every phase change. */
    public long getStateSeq() {
        return stateSeq;
    }

    public UpdateManifest getManifest() {
        return manifest;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public long getDownloadedBytes() {
        return downloadedBytes;
    }

    public long getTotalBytes() {
        return totalBytes;
    }

    public boolean isAwaitingInstallPermission() {
        return awaitingInstallPermission;
    }

    public boolean isInstallerLaunched() {
        return installerLaunched;
    }

    /** Absolute path of the verified pending APK, or null when no update is pending. */
    public File getPendingApkFile() {
        return manifest == null ? null : store.apkFile(manifest.getVersionCode());
    }

    private void persistPending(UpdateManifest target) {
        prefs.edit()
                .putString(KEY_PENDING_MANIFEST, target.toJson())
                .putBoolean(KEY_AWAITING_PERMISSION, false)
                .putBoolean(KEY_INSTALLER_LAUNCHED, false)
                .apply();
        awaitingInstallPermission = false;
        installerLaunched = false;
    }

    private void clearPendingPrefs() {
        prefs.edit()
                .remove(KEY_PENDING_MANIFEST)
                .remove(KEY_AWAITING_PERMISSION)
                .remove(KEY_INSTALLER_LAUNCHED)
                .apply();
    }

    private void clearPendingState() {
        clearPendingPrefs();
        awaitingInstallPermission = false;
        installerLaunched = false;
    }
}
