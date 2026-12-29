package com.lgz.mwishell;

import android.content.Intent;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.lgz.mwishell.engine.RefreshResult;
import com.lgz.mwishell.engine.UserscriptEngine;

/**
 * The single activity of the shell: a full-window WebView for the fixed game URL
 * plus loading / error layers, the script manager and keepalive controls.
 *
 * <p>Lifecycle notes:</p>
 * <ul>
 *     <li>The WebView is created once in {@link #onCreate(Bundle)}. Screen rotation
 *     and multi-window resizes are handled through {@code configChanges}, so they
 *     do not recreate the activity or the WebView.</li>
 *     <li>{@link #onPause()} / {@link #onStop()} deliberately do nothing to the
 *     WebView or the foreground service. Going Home or switching apps must keep
 *     the page and its timers running.</li>
 *     <li>Only an explicit exit stops the service and kills the process:
 *     notification "退出" (served by {@link KeepAliveService#ACTION_EXIT}),
 *     the overflow "退出游戏" confirmation, a double back press, or a recents
 *     swipe (handled in {@link KeepAliveService#onTaskRemoved(Intent)}).</li>
 *     <li>{@link #onDestroy()} only clears view references. It is never used to
 *     stop the service. Rotation does not reach it because of configChanges.</li>
 *     <li>Notification taps and actions arrive as extras on {@link #onNewIntent(Intent)}:
 *     {@code com.lgz.mwishell.RELOAD}, {@code com.lgz.mwishell.OPEN_SCRIPTS},
 *     {@code com.lgz.mwishell.EXIT}.</li>
 *     <li>A renderer crash is handled in {@link MwiWebViewClient#onRenderProcessGone}:
 *     the crashed WebView is shut down and destroyed (engine.shutdown() first), a new
 *     WebView + UserscriptEngine are created and installed, and the game URL is loaded
 *     again. An error layer with a retry button is shown during recovery.</li>
 * </ul>
 */
public final class MainActivity extends AppCompatActivity {

    static final String TAG = "MwiMain";

    /** Fixed game URL (see docs/ARCHITECTURE.md). */
    public static final String GAME_URL =
            "https://www.milkywayidle.com/game?characterId=681769";

    /** Intent extras used by notifications and actions (contract with the runtime). */
    public static final String EXTRA_RELOAD = "com.lgz.mwishell.RELOAD";
    public static final String EXTRA_OPEN_SCRIPTS = "com.lgz.mwishell.OPEN_SCRIPTS";
    public static final String EXTRA_EXIT = "com.lgz.mwishell.EXIT";

    enum UiMode {
        /** Legacy pre-1.2.0 first-launch download state (unused: scripts are bundled). */
        FIRST_FETCH_LOADING,
        /** Built-in script seed failed and nothing is installed: retry / enter anyway. */
        FIRST_FETCH_FAILED,
        /** The game page is loading (or reloading). */
        PAGE_LOADING,
        /** The game page is displayed. */
        PAGE_READY,
        /** Error layer is shown over the WebView (page error or renderer recovery). */
        PAGE_ERROR
    }

    // Runtime collaborators (same package). Each owns one cohesive responsibility.
    final SafeAreaController safeArea = new SafeAreaController(this);
    final StartupCoordinator startup = new StartupCoordinator(this);
    final StartupPanelRenderer startupPanel = new StartupPanelRenderer(this);
    final StartupPageController startupPageController = new StartupPageController(this);
    final StartupEventRouter startupEvents = new StartupEventRouter(this);
    final WebViewHost webHost = new WebViewHost(this);
    final PageFlow pageFlow = new PageFlow(this);
    final PulldownActions pulldownActions = new PulldownActions(this);
    final ScriptManager scriptManager = new ScriptManager(this);
    final AppUpdateUi appUpdateUi = new AppUpdateUi(this);
    final SystemDialogs systemDialogs = new SystemDialogs(this);

    View rootView;
    PulldownContainer pulldownContainer;
    FrameLayout webContainer;
    final Handler mainHandler = new Handler(Looper.getMainLooper());
    View loadingOverlay;
    ProgressBar loadingProgress;
    TextView loadingText;
    TextView startupTotalView;
    TextView startupCurrentView;
    ScrollView startupLogScroll;
    LinearLayout startupLogList;
    TextView loadingDetail;
    View loadingActions;
    MaterialButton retryFetchButton;
    MaterialButton enterAnywayButton;
    View errorOverlay;
    TextView errorTitleView;
    TextView errorDetailView;
    MaterialButton errorRetryButton;
    TextView webViewWarning;

    KeepAliveWebView webView;
    UserscriptEngine engine;
    boolean documentStartSupported = true;
    boolean rendererLost;
    Runnable errorRetryAction;

    UiMode uiMode;
    Snackbar currentSnackbar;
    boolean activityDestroying;

    // ---------------------------------------------------------------------
    // Activity lifecycle
    // ---------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Only debug builds are inspectable (QA can verify document.visibilityState
        // through chrome://inspect); release builds must not expose the bridge.
        if (BuildConfig.DEBUG) {
            WebView.setWebContentsDebuggingEnabled(true);
        }

        Intent launchIntent = getIntent();
        if (launchIntent != null && launchIntent.getBooleanExtra(EXTRA_EXIT, false)) {
            // Stale exit intent: let the service do its cleanup and end the process.
            finish();
            KeepAliveService.requestExit(this);
            return;
        }

        // 1.2.1: cold start reuses App's trace (which already contains app.init
        // from process start). A recreated activity in the same process starts a
        // fresh trace so a finished trace is never reused.
        startup.beginCreateTrace();

        // Android 15 forces edge-to-edge for apps targeting 35. We opt in on older
        // versions too and apply WindowInsets padding to the root view.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setStatusBarContrastEnforced(false);
        }
        setContentView(R.layout.activity_main);

        // 1.1.4: hide only the status bar; the system navigation bar (gesture
        // pill or three-button keys) stays visible over the dark root.
        safeArea.hideSystemBars();

        safeArea.initSettings();
        rootView = findViewById(R.id.root);
        safeArea.installInsetsListener();

        bindViews();
        appUpdateUi.initController();
        // Apply the persisted settings immediately (manual values and a default
        // auto already work before the first WindowInsets callback arrives).
        safeArea.applyInitialSettings();

        startup.finishStartupStep(startup.startupTrace, "ui.init",
                StartupTrace.Status.DONE, null);
        webHost.createWebViewAndEngine();

        if (launchIntent != null && launchIntent.getBooleanExtra(EXTRA_RELOAD, false)) {
            // A fresh activity is already going to load the URL, which uses the
            // newest scripts. Just clear the update notification.
            NotificationHelper.cancelUpdateNotification(this);
        }

        // 1.2.0: the six scripts and their @require libraries are bundled in the
        // APK and seeded synchronously by the engine during construction, so a
        // first launch needs no network access. If seeding failed there is
        // nothing to download either: show the reason with retry / enter anyway.
        if (engine != null && !engine.hasInstalledScripts()) {
            pageFlow.showBuiltinSeedFailure(engine.getSeedError());
        } else {
            pageFlow.loadGameUrl();
        }

        if (engine == null) {
            rootView.post(() -> showMessage(getString(R.string.engine_init_failed),
                    Snackbar.LENGTH_LONG));
        }

        if (launchIntent != null) {
            if (launchIntent.getBooleanExtra(EXTRA_OPEN_SCRIPTS, false)) {
                rootView.post(scriptManager::showScriptsDialog);
            }
            launchIntent.removeExtra(EXTRA_RELOAD);
            launchIntent.removeExtra(EXTRA_OPEN_SCRIPTS);
            launchIntent.removeExtra(EXTRA_EXIT);
        }

        // Ask for POST_NOTIFICATIONS once on Android 13+; the foreground service
        // notification and the update notifications rely on it.
        rootView.postDelayed(systemDialogs::requestNotificationPermissionIfNeeded, 600L);
        appUpdateUi.syncUpdateUi();
    }

    private void bindViews() {
        pulldownContainer = findViewById(R.id.pulldown_container);
        // The pulldown action panel sits behind the page; a tap on its blank
        // background (not on a button) collapses it again.
        View pulldownPanel = findViewById(R.id.pulldown_panel);
        pulldownPanel.setOnClickListener(v -> pulldownActions.collapsePulldown());
        // Each action is clickable both on its 56dp round button and on its
        // labelled item container, so tapping the label works as expected.
        View.OnClickListener reloadClick = v -> pulldownActions.onPulldownReloadClicked();
        View.OnClickListener scriptsClick = v -> pulldownActions.onPulldownScriptsClicked();
        View.OnClickListener moreClick = v -> pulldownActions.onPulldownMoreClicked();
        findViewById(R.id.pulldown_item_reload).setOnClickListener(reloadClick);
        findViewById(R.id.pulldown_reload).setOnClickListener(reloadClick);
        findViewById(R.id.pulldown_item_scripts).setOnClickListener(scriptsClick);
        findViewById(R.id.pulldown_scripts).setOnClickListener(scriptsClick);
        findViewById(R.id.pulldown_item_more).setOnClickListener(moreClick);
        findViewById(R.id.pulldown_more).setOnClickListener(moreClick);

        webViewWarning = findViewById(R.id.webview_warning);
        webContainer = findViewById(R.id.web_container);
        loadingOverlay = findViewById(R.id.loading_overlay);
        loadingProgress = findViewById(R.id.loading_progress);
        loadingText = findViewById(R.id.loading_text);
        startupTotalView = findViewById(R.id.startup_total);
        startupCurrentView = findViewById(R.id.startup_current);
        startupLogScroll = findViewById(R.id.startup_log_scroll);
        startupLogList = findViewById(R.id.startup_log_list);
        loadingDetail = findViewById(R.id.loading_detail);
        loadingActions = findViewById(R.id.loading_actions);
        retryFetchButton = findViewById(R.id.retry_fetch);
        enterAnywayButton = findViewById(R.id.enter_anyway);
        errorOverlay = findViewById(R.id.error_overlay);
        errorTitleView = findViewById(R.id.error_title);
        errorDetailView = findViewById(R.id.error_detail);
        errorRetryButton = findViewById(R.id.error_retry);

        retryFetchButton.setOnClickListener(v -> pageFlow.retryBuiltinSeed());
        enterAnywayButton.setOnClickListener(v -> pageFlow.enterAnyway());
        loadingOverlay.setOnClickListener(v -> startupPanel.onStartupOverlayClicked());
        if (startupLogScroll != null) {
            startupLogScroll.setOnClickListener(v -> startupPanel.onStartupOverlayClicked());
        }
        if (startupLogList != null) {
            startupLogList.setOnClickListener(v -> startupPanel.onStartupOverlayClicked());
        }
        errorRetryButton.setOnClickListener(v -> {
            if (errorRetryAction != null) {
                errorRetryAction.run();
            }
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                pulldownActions.handleBackPressed();
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        // Started while the activity is visible, so Android 12+ foreground-service
        // start restrictions are satisfied. Re-delivering the start intent also
        // refreshes the notification after notification permission is granted.
        KeepAliveService.start(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        App.from(this).setResumedActivity(this);
        // Returning from a dialog, permission prompt or another app can bring the
        // system bars back; restore the immersive game area.
        safeArea.hideSystemBars();
        scriptManager.maybeCheckUpdatesOnForeground();
        startup.startStartupTickerIfNeeded();
        appUpdateUi.handleUpdateOnResume();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Navigation mode changes: re-assert the status-bar-hidden and
        // navigation-bar-shown state.
        safeArea.hideSystemBars();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            // Dialogs (JS alert/confirm/prompt, script manager, permission, ...)
            // and app switches make this window lose focus and the status bar may
            // re-appear. Re-assert the status-bar-hidden / navigation-bar-shown
            // state and light-icon appearance when focus returns.
            safeArea.hideSystemBars();
        }
    }

    @Override
    protected void onPause() {
        App.from(this).clearResumedActivity(this);
        // The startup log ticker only drives visible UI; stop it while paused and
        // resume it from onResume when a startup round is still in progress.
        startup.stopStartupTicker();
        super.onPause();
        // IMPORTANT: do NOT call webView.onPause(), webView.pauseTimers(), finish(),
        // or stop the foreground service here. Home / app switching / screen off
        // must leave the page (and its timers) alive. KeepAliveWebView additionally
        // pins window visibility to VISIBLE while keepVisible is true.
    }

    @Override
    public void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent == null) {
            return;
        }
        if (intent.getBooleanExtra(EXTRA_EXIT, false)) {
            pulldownActions.performExplicitExit();
            return;
        }
        if (intent.getBooleanExtra(EXTRA_RELOAD, false)) {
            NotificationHelper.cancelUpdateNotification(this);
            pageFlow.reloadGame();
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_SCRIPTS, false)) {
            scriptManager.showScriptsDialog();
        }
        // Consume the extras so a later re-delivery of the same intent does not
        // reload/open dialogs a second time.
        intent.removeExtra(EXTRA_RELOAD);
        intent.removeExtra(EXTRA_OPEN_SCRIPTS);
        intent.removeExtra(EXTRA_EXIT);
    }

    @Override
    protected void onDestroy() {
        activityDestroying = true;
        startup.onDestroy();
        App.from(this).clearResumedActivity(this);
        webHost.cancelPendingRebuild();
        safeArea.dismissSheets();
        scriptManager.dismissScriptDialogForDestroy();
        appUpdateUi.onDestroy();
        if (webView != null || engine != null) {
            // The activity-scoped page must not keep running after its activity is
            // gone (for example a system dark-mode recreation, "don't keep
            // activities", or memory reclaim while the service stays alive). Clean
            // up the old WebView/engine so App.engine never points at a stale page.
            // This is NOT an app exit: the foreground service, wake locks and
            // process are deliberately left running. The next activity creates a
            // fresh WebView + engine. Rotation never reaches onDestroy because of
            // configChanges.
            webHost.destroyWebViewAndEngine();
        }
        // IMPORTANT: never stop KeepAliveService, release its wake locks, call
        // webView.onPause()/pauseTimers() or kill the process from onDestroy.
        // Explicit exits go through KeepAliveService.exitNow().
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        systemDialogs.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    /** Called by the periodic service check while the activity is resumed. */
    void onBackgroundRefreshResult(RefreshResult result) {
        scriptManager.onBackgroundRefreshResult(result);
    }

    // ---------------------------------------------------------------------
    // Small helpers
    // ---------------------------------------------------------------------

    boolean isAlive() {
        return !activityDestroying && !isFinishing() && !isDestroyed();
    }

    int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    void showMessage(CharSequence text, int duration) {
        if (!isAlive() || rootView == null) {
            return;
        }
        if (currentSnackbar != null) {
            currentSnackbar.dismiss();
        }
        currentSnackbar = Snackbar.make(rootView, text, duration);
        currentSnackbar.show();
        applySnackbarInsets(currentSnackbar);
    }

    void showMessageWithAction(CharSequence text, int duration,
                               CharSequence actionText, View.OnClickListener action) {
        if (!isAlive() || rootView == null) {
            return;
        }
        if (currentSnackbar != null) {
            currentSnackbar.dismiss();
        }
        currentSnackbar = Snackbar.make(rootView, text, duration)
                .setAction(actionText, action);
        currentSnackbar.show();
        applySnackbarInsets(currentSnackbar);
    }

    /**
     * Snackbars attach to the activity content FrameLayout, which extends under the
     * nav bar with edge-to-edge. Push them above the system bar / keyboard inset.
     */
    void applySnackbarInsets(Snackbar snackbar) {
        if (snackbar == null || safeArea.bottomInsetPx <= 0) {
            return;
        }
        View snackbarView = snackbar.getView();
        ViewGroup.LayoutParams params = snackbarView.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
            margins.bottomMargin = Math.max(margins.bottomMargin, safeArea.bottomInsetPx);
            snackbarView.setLayoutParams(margins);
        }
    }
}
