package com.lgz.mwishell;

import android.Manifest;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.RoundedCorner;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;

import com.lgz.mwishell.engine.MenuCommand;
import com.lgz.mwishell.engine.AvailableUpdate;
import com.lgz.mwishell.engine.RefreshResult;
import com.lgz.mwishell.engine.ScriptRecord;
import com.lgz.mwishell.engine.UserscriptEngine;
import com.lgz.mwishell.startuplog.StartupLogUploader;
import com.lgz.mwishell.update.ApkInstallVerifier;
import com.lgz.mwishell.update.AppUpdateController;
import com.lgz.mwishell.update.UpdateManifest;

import java.io.File;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
 *     <li>A renderer crash is handled in {@code onRenderProcessGone}: the crashed
 *     WebView is shut down and destroyed (engine.shutdown() first), a new WebView
 *     + UserscriptEngine are created and installed, and the game URL is loaded
 *     again. An error layer with a retry button is shown during recovery.</li>
 * </ul>
 */
public final class MainActivity extends AppCompatActivity
        implements TopSafeAreaSheet.Host, BottomSafeAreaSheet.Host,
        PulldownTriggerSheet.Host {

    private static final String TAG = "MwiMain";

    /** Fixed game URL (see docs/ARCHITECTURE.md). */
    public static final String GAME_URL =
            "https://www.milkywayidle.com/game?characterId=681769";

    /** Intent extras used by notifications and actions (contract with the runtime). */
    public static final String EXTRA_RELOAD = "com.lgz.mwishell.RELOAD";
    public static final String EXTRA_OPEN_SCRIPTS = "com.lgz.mwishell.OPEN_SCRIPTS";
    public static final String EXTRA_EXIT = "com.lgz.mwishell.EXIT";

    private static final int REQUEST_POST_NOTIFICATIONS = 2001;
    private static final long DOUBLE_BACK_EXIT_INTERVAL_MS = 2000L;
    private static final long RENDERER_REBUILD_DELAY_MS = 800L;
    /** Startup log panel ticker interval while a startup trace is in progress. */
    private static final long STARTUP_TICK_MS = 100L;
    /** After DOM ready (or the onPageFinished fallback), how long to wait for scripts. */
    private static final long STARTUP_SCRIPT_WAIT_FALLBACK_MS = 2000L;
    /**
     * Hard cap for the visible startup panel: if the page has not reached a usable
     * interactive state (DOM ready + scripts, or the onPageFinished fallback) within this
     * time, finish the startup round and show the page instead of waiting for load.
     */
    private static final long STARTUP_INTERACTIVE_TIMEOUT_MS = 15000L;
    /** How long the completed startup summary stays visible before auto-hiding. */
    private static final long STARTUP_PANEL_HOLD_MS = 2000L;
    private static final int STARTUP_DETAIL_MAX_LEN = 160;

    private enum UiMode {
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

    /** Runtime-only JS bridge name for the at-top scroll probe. */
    private static final String JS_BRIDGE_NAME = "__mwiShellRuntime";

    /**
     * Injected after each top-level page load. It reports whether the page can
     * still scroll upward and is currently at its top. MWI scrolls an inner div
     * (not the window), so at-top is decided from:
     *  - window / scrollingElement scroll position,
     *  - the last element seen scrolling (capture-phase scroll listener),
     *  - scrollable ancestors of elements under the viewport's centre, and
     *  - a periodic slow scan of large visible scroll containers.
     * It always calls __mwiShellRuntime.setAtTop (no "changed" gate) because
     * onPageStarted resets the Java state and a surviving probe must re-report
     * the current value. Runtime-owned: it never touches the userscript engine.
     */
    private static final String AT_TOP_PROBE_JS =
                    "(function(){"
                    + "if(window!==window.top)return;"
                    + "var w=window;"
                    + "try{"
                    + "if(w.__mwiShellAtTopProbeRun){w.__mwiShellAtTopProbeRun();return;}"
                    + "var activeScroller=null;"
                    + "function isEl(n){return !!n&&n.nodeType===1;}"
                    + "function isScrollable(e){"
                    + "if(!isEl(e))return false;"
                    + "try{"
                    + "if(e.scrollHeight<=e.clientHeight+1)return false;"
                    + "var oy=w.getComputedStyle(e).overflowY;"
                    + "return oy==='auto'||oy==='scroll'||oy==='overlay';"
                    + "}catch(err){return false;}"
                    + "}"
                    + "function chainScrolledAt(x,y){"
                    + "var el=null;"
                    + "try{el=document.elementFromPoint(x,y);}catch(err){el=null;}"
                    + "while(isEl(el)){"
                    + "try{if(el.scrollTop>0.5&&isScrollable(el))return true;}catch(err){}"
                    + "el=el.parentElement;"
                    + "}"
                    + "return false;"
                    + "}"
                    + "function anyLargeScrollerScrolled(){"
                    + "try{"
                    + "var all=document.body?document.body.querySelectorAll('*'):[];"
                    + "var minH=w.innerHeight*0.35;"
                    + "for(var i=0;i<all.length;i++){"
                    + "var e=all[i];"
                    + "if(e.scrollTop>0.5&&e.clientHeight>=minH){"
                    + "var r=e.getBoundingClientRect();"
                    + "if(r.width>1&&r.height>1&&r.bottom>0&&r.top<w.innerHeight)return true;"
                    + "}"
                    + "}"
                    + "}catch(err){}"
                    + "return false;"
                    + "}"
                    + "function computeAtTop(deep){"
                    + "try{"
                    + "var se=document.scrollingElement||document.documentElement;"
                    + "var y=Math.max(w.scrollY||0,w.pageYOffset||0,se?(se.scrollTop||0):0);"
                    + "if(y>0.5)return false;"
                    + "}catch(err){}"
                    + "try{"
                    + "if(isEl(activeScroller)&&activeScroller.isConnected!==false&&activeScroller.scrollTop>0.5&&isScrollable(activeScroller))return false;"
                    + "}catch(err){}"
                    + "try{"
                    + "var cw=Math.max(1,w.innerWidth),ch=Math.max(1,w.innerHeight);"
                    + "if(chainScrolledAt(cw/2,ch*0.5)||chainScrolledAt(cw/2,ch*0.35)||chainScrolledAt(cw/2,ch*0.65))return false;"
                    + "}catch(err){}"
                    + "if(deep&&anyLargeScrollerScrolled())return false;"
                    + "return true;"
                    + "}"
                    + "function report(deep){"
                    + "var atTop=computeAtTop(deep===true);"
                    + "try{"
                    + "if(w.__mwiShellRuntime&&w.__mwiShellRuntime.setAtTop)w.__mwiShellRuntime.setAtTop(!!atTop);"
                    + "}catch(err){}"
                    + "}"
                    + "document.addEventListener('scroll',function(ev){"
                    + "var t=ev.target;"
                    + "if(isEl(t)){activeScroller=t;}"
                    + "else if(t===document||t===w){activeScroller=null;}"
                    + "report(false);"
                    + "},true);"
                    + "w.addEventListener('resize',function(){report(true);},true);"
                    + "w.addEventListener('pageshow',function(){report(true);});"
                    + "document.addEventListener('visibilitychange',function(){report(true);});"
                    + "w.setInterval(function(){report(true);},800);"
                    + "w.__mwiShellAtTopProbeRun=function(){report(true);};"
                    + "report(true);"
                    + "}catch(e){}"
                    + "})();";

    private View rootView;
    private PulldownContainer pulldownContainer;
    private FrameLayout webContainer;
    private TopSafeAreaSettings topSafeAreaSettings;
    /** Auto value recommended by the current display cutout / rounded corners. */
    private int recommendedTopSafeDp;
    /** Currently applied top safe area padding in dp (0-120). */
    private int currentTopSafeDp;
    private BottomSafeAreaSettings bottomSafeAreaSettings;
    /** Auto bottom safe area (navigation bar / bottom rounded corners / cutout). */
    private int recommendedBottomSafeDp;
    /** Currently effective bottom safe area in dp, never below the nav bar. */
    private int currentBottomSafeDp;
    /** Live system navigation bar height in dp (rounded up). */
    private int navBarMinDp;
    /** Raw insets kept so live safe-area edits recompute bottom padding. */
    private int imeBottomPx;
    private int cutoutBottomPx;
    private int navBarHeightPx;
    private int insetLeftPx;
    private int insetRightPx;
    private int bottomInsetPx;
    private TopSafeAreaSheet topSafeSheet;
    private BottomSafeAreaSheet bottomSafeSheet;
    private PulldownTriggerSettings pulldownTriggerSettings;
    private PulldownTriggerSheet pulldownTriggerSheet;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final RuntimeJsBridge runtimeJsBridge = new RuntimeJsBridge();
    private View loadingOverlay;
    private ProgressBar loadingProgress;
    private TextView loadingText;
    private TextView startupTotalView;
    private TextView startupCurrentView;
    private ScrollView startupLogScroll;
    private LinearLayout startupLogList;
    private TextView loadingDetail;
    private View loadingActions;
    private MaterialButton retryFetchButton;
    private MaterialButton enterAnywayButton;
    private View errorOverlay;
    private TextView errorTitleView;
    private TextView errorDetailView;
    private MaterialButton errorRetryButton;
    private TextView webViewWarning;

    private KeepAliveWebView webView;
    private UserscriptEngine engine;
    private boolean documentStartSupported = true;
    private boolean rendererLost;
    private boolean webViewUpgradeDialogShown;
    private Runnable errorRetryAction;

    private Dialog scriptDialog;
    private LinearLayout scriptRowsContainer;
    private TextView scriptSummaryView;
    private TextView scriptStatusView;
    private boolean scriptsChangedPendingReload;
    /** Latest version available per script id, from the last refresh result. */
    private final Map<String, String> availableUpdateVersions = new HashMap<>();

    // App self-update UI state (1.4.0); the network/IO state machine lives in AppUpdateController.
    private AppUpdateController updateController;
    private AlertDialog updateDialog;
    private AppUpdateController.Phase updateDialogPhase;
    private long updateDialogSeq = -1L;
    private ProgressBar updateProgressBar;
    private TextView updateProgressMessage;
    private final AppUpdateController.Listener updateListener =
            new AppUpdateController.Listener() {
                @Override
                public void onUpdateStateChanged() {
                    if (isAlive()) {
                        syncUpdateUi();
                    }
                }

                @Override
                public void onUpdateProgress() {
                    if (isAlive()) {
                        updateDownloadProgressUi();
                    }
                }
            };

    private UiMode uiMode;
    private long lastBackPressedAt;
    private Snackbar currentSnackbar;
    private boolean activityDestroying;

    // Startup trace / log panel state (1.2.1)
    private final Handler startupHandler = new Handler(Looper.getMainLooper());
    private StartupTrace startupTrace;
    /** Script step ids of the current page round, in display/execution order. */
    private final List<String> traceScriptStepIds = new ArrayList<>();
    private final Map<String, Long> scriptPrepareAtMs = new HashMap<>();
    private final Map<String, Long> scriptStartAtMs = new HashMap<>();
    private final Map<String, Long> scriptCompileMs = new HashMap<>();
    private final Map<String, TextView> startupRowDurationViews = new HashMap<>();
    private boolean startupTickerRunning;
    private boolean startupAwaitingScripts;
    private boolean startupCompletionShown;
    private boolean startupPanelHoldActive;
    private String lastStartupListSignature = "";
    /** elapsedRealtime() of the latest top-level onPageStarted (0 before it arrives). */
    private long pageStartedAtMs;

    private final Runnable rebuildRunnable = new Runnable() {
        @Override
        public void run() {
            rebuildWebViewAndLoad();
        }
    };

    private final Runnable startupTickerRunnable = new Runnable() {
        @Override
        public void run() {
            if (!startupTickerRunning) {
                return;
            }
            StartupTrace trace = startupTrace;
            if (!isAlive() || trace == null || trace.isCompleted()) {
                stopStartupTicker();
                return;
            }
            if (!buildStartupSignature(trace).equals(lastStartupListSignature)) {
                refreshStartupUi();
            } else {
                updateStartupLiveTexts(trace);
            }
            if (startupTickerRunning) {
                startupHandler.postDelayed(this, STARTUP_TICK_MS);
            }
        }
    };

    private final Runnable startupFallbackRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isAlive()) {
                return;
            }
            if (!startupAwaitingScripts) {
                return;
            }
            StartupTrace trace = startupTrace;
            if (trace == null || trace.isCompleted()) {
                return;
            }
            logStartup("script wait fallback (" + STARTUP_SCRIPT_WAIT_FALLBACK_MS
                    + " ms), completing trace");
            completeStartupTrace();
        }
    };

    /**
     * Safety net: never keep the startup panel pinned to the page for the full load
     * event wait. Finishes the round as-is (unfinished page/script steps become SKIPPED),
     * leaves the background page.resources step to a late onPageFinished, and shows the
     * page. It never shows the error layer; real page errors cancel this callback.
     */
    private final Runnable startupInteractiveTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isAlive()) {
                return;
            }
            StartupTrace trace = startupTrace;
            if (trace == null || trace.isCompleted()) {
                return;
            }
            if (uiMode == UiMode.PAGE_ERROR || uiMode == UiMode.FIRST_FETCH_FAILED
                    || uiMode == UiMode.FIRST_FETCH_LOADING) {
                return;
            }
            logStartup("interactive timeout (" + STARTUP_INTERACTIVE_TIMEOUT_MS
                    + " ms) afterPageStart="
                    + formatPageElapsed(elapsedSincePageStartMs()));
            PagePerf.log(webView, "timeout", TAG);
            completeStartupTrace();
        }
    };

    private final Runnable startupHideRunnable = new Runnable() {
        @Override
        public void run() {
            if (!startupCompletionShown || !isAlive()) {
                return;
            }
            dismissStartupOverlay();
        }
    };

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
        App startupApp = App.from(this);
        StartupTrace trace = startupApp.getStartupTrace();
        if (trace == null || trace.isCompleted()) {
            trace = startupApp.restartStartupTrace(
                    StartupLogUploader.REASON_ACTIVITY_RECREATED);
        }
        if (trace == null) {
            trace = new StartupTrace();
        }
        startupTrace = trace;
        trace.defineStep("ui.init", getString(R.string.startup_step_ui_init), false);
        trace.startStep("ui.init");
        logStartup("start ui.init");

        // Android 15 forces edge-to-edge for apps targeting 35. We opt in on older
        // versions too and apply WindowInsets padding to the root view.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setStatusBarContrastEnforced(false);
        }
        setContentView(R.layout.activity_main);

        // 1.1.4: hide only the status bar; the system navigation bar (gesture
        // pill or three-button keys) stays visible over the dark root.
        hideSystemBars();

        topSafeAreaSettings = new TopSafeAreaSettings(this);
        bottomSafeAreaSettings = new BottomSafeAreaSettings(this);
        pulldownTriggerSettings = new PulldownTriggerSettings(this);
        rootView = findViewById(R.id.root);
        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
            // Status bar hidden; system navigation bar always shown (1.1.4).
            // Top padding is ONLY the adjustable top safe area S (default auto
            // = max(displayCutout.top, top rounded corner) in dp, capped 120).
            // Left/right keep the cutout's safe area (landscape hole).
            // Bottom padding = max(ime.bottom, bottom safe area px, cutout.bottom);
            // the bottom safe area itself is at least the live nav bar height
            // (auto = max(nav bar, bottom rounded corners, bottom cutout)).
            Insets cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
            int navPx = nav.bottom;
            if (navPx <= 0) {
                // IME animation / moment of lost focus can report a 0 visible
                // inset even though this app never hides the navigation bar.
                navPx = insets.getInsetsIgnoringVisibility(
                        WindowInsetsCompat.Type.navigationBars()).bottom;
            }
            int roundedBottomPx = readBottomRoundedCornerPx(insets);
            float density = getResources().getDisplayMetrics().density;
            insetLeftPx = cutout.left;
            insetRightPx = cutout.right;
            imeBottomPx = ime.bottom;
            cutoutBottomPx = cutout.bottom;
            navBarHeightPx = navPx;
            navBarMinDp = Math.min(BottomSafeAreaSettings.MAX_DP,
                    (int) Math.ceil(navPx / density));
            int bottomNeedPx = Math.max(navPx,
                    Math.max(roundedBottomPx, cutout.bottom));
            recommendedBottomSafeDp = BottomSafeAreaSettings.clamp(
                    (int) Math.ceil(bottomNeedPx / density));
            currentBottomSafeDp = bottomSafeAreaSettings.getEffectiveDp(
                    recommendedBottomSafeDp, navBarMinDp);
            recommendedTopSafeDp = computeRecommendedTopSafeAreaDp(insets, cutout.top);
            applyTopSafeArea(topSafeAreaSettings.getEffectiveDp(recommendedTopSafeDp));
            return insets;
        });
        ViewCompat.requestApplyInsets(rootView);

        bindViews();
        updateController = AppUpdateController.get(this);
        updateController.setListener(updateListener);
        updateController.restorePendingIfNeeded();
        // Apply the persisted settings immediately (manual values and a default
        // auto already work before the first WindowInsets callback arrives).
        applyTopSafeArea(topSafeAreaSettings.getEffectiveDp(recommendedTopSafeDp));
        applyBottomSafeArea(bottomSafeAreaSettings.getEffectiveDp(
                recommendedBottomSafeDp, navBarMinDp));
        if (pulldownContainer != null) {
            pulldownContainer.setTriggerZoneHeightDp(pulldownTriggerSettings.getHeightDp());
        }

        finishStartupStep(startupTrace, "ui.init", StartupTrace.Status.DONE, null);
        createWebViewAndEngine();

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
            showBuiltinSeedFailure(engine.getSeedError());
        } else {
            loadGameUrl();
        }

        if (engine == null) {
            rootView.post(() -> showMessage(getString(R.string.engine_init_failed),
                    Snackbar.LENGTH_LONG));
        }

        if (launchIntent != null) {
            if (launchIntent.getBooleanExtra(EXTRA_OPEN_SCRIPTS, false)) {
                rootView.post(this::showScriptsDialog);
            }
            launchIntent.removeExtra(EXTRA_RELOAD);
            launchIntent.removeExtra(EXTRA_OPEN_SCRIPTS);
            launchIntent.removeExtra(EXTRA_EXIT);
        }

        // Ask for POST_NOTIFICATIONS once on Android 13+; the foreground service
        // notification and the update notifications rely on it.
        rootView.postDelayed(this::requestNotificationPermissionIfNeeded, 600L);
        syncUpdateUi();
    }

    private void bindViews() {
        pulldownContainer = findViewById(R.id.pulldown_container);
        // The pulldown action panel sits behind the page; a tap on its blank
        // background (not on a button) collapses it again.
        View pulldownPanel = findViewById(R.id.pulldown_panel);
        pulldownPanel.setOnClickListener(v -> collapsePulldown());
        // Each action is clickable both on its 56dp round button and on its
        // labelled item container, so tapping the label works as expected.
        View.OnClickListener reloadClick = v -> onPulldownReloadClicked();
        View.OnClickListener scriptsClick = v -> onPulldownScriptsClicked();
        View.OnClickListener moreClick = v -> onPulldownMoreClicked();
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

        retryFetchButton.setOnClickListener(v -> retryBuiltinSeed());
        enterAnywayButton.setOnClickListener(v -> enterAnyway());
        loadingOverlay.setOnClickListener(v -> onStartupOverlayClicked());
        if (startupLogScroll != null) {
            startupLogScroll.setOnClickListener(v -> onStartupOverlayClicked());
        }
        if (startupLogList != null) {
            startupLogList.setOnClickListener(v -> onStartupOverlayClicked());
        }
        errorRetryButton.setOnClickListener(v -> {
            if (errorRetryAction != null) {
                errorRetryAction.run();
            }
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBackPressed();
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
        hideSystemBars();
        maybeCheckUpdatesOnForeground();
        startStartupTickerIfNeeded();
        handleUpdateOnResume();
    }

    /**
     * Hides only the status bar; the system navigation bar (gesture pill or
     * three-button keys) is deliberately kept visible at all times since
     * 1.1.4. Both bars use light icons because the window sits on the app's
     * dark #0B1730 background. Edge swipes can transiently reveal the status
     * bar; the navigation bar keeps handling Back / Home / Recents. The IME is
     * never hidden here.
     */
    private void hideSystemBars() {
        Window window = getWindow();
        if (window == null) {
            return;
        }
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(window, window.getDecorView());
        if (controller == null) {
            return;
        }
        controller.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(WindowInsetsCompat.Type.statusBars());
        controller.show(WindowInsetsCompat.Type.navigationBars());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Navigation mode changes: re-assert the status-bar-hidden and
        // navigation-bar-shown state.
        hideSystemBars();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            // Dialogs (JS alert/confirm/prompt, script manager, permission, ...)
            // and app switches make this window lose focus and the status bar may
            // re-appear. Re-assert the status-bar-hidden / navigation-bar-shown
            // state and light-icon appearance when focus returns.
            hideSystemBars();
        }
    }

    @Override
    protected void onPause() {
        App.from(this).clearResumedActivity(this);
        // The startup log ticker only drives visible UI; stop it while paused and
        // resume it from onResume when a startup round is still in progress.
        stopStartupTicker();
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
            performExplicitExit();
            return;
        }
        if (intent.getBooleanExtra(EXTRA_RELOAD, false)) {
            NotificationHelper.cancelUpdateNotification(this);
            reloadGame();
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_SCRIPTS, false)) {
            showScriptsDialog();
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
        stopStartupTicker();
        startupHandler.removeCallbacksAndMessages(null);
        App.from(this).clearResumedActivity(this);
        if (rootView != null) {
            rootView.removeCallbacks(rebuildRunnable);
        }
        if (topSafeSheet != null) {
            topSafeSheet.dismiss();
            topSafeSheet = null;
        }
        if (bottomSafeSheet != null) {
            bottomSafeSheet.dismiss();
            bottomSafeSheet = null;
        }
        if (pulldownTriggerSheet != null) {
            pulldownTriggerSheet.dismiss();
            pulldownTriggerSheet = null;
        }
        if (scriptDialog != null) {
            try {
                scriptDialog.dismiss();
            } catch (Throwable ignored) {
            }
            scriptDialog = null;
        }
        if (updateController != null) {
            updateController.clearListener(updateListener);
        }
        dismissUpdateDialog();
        if (webView != null || engine != null) {
            // The activity-scoped page must not keep running after its activity is
            // gone (for example a system dark-mode recreation, "don't keep
            // activities", or memory reclaim while the service stays alive). Clean
            // up the old WebView/engine so App.engine never points at a stale page.
            // This is NOT an app exit: the foreground service, wake locks and
            // process are deliberately left running. The next activity creates a
            // fresh WebView + engine. Rotation never reaches onDestroy because of
            // configChanges.
            destroyWebViewAndEngine();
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
        if (requestCode != REQUEST_POST_NOTIFICATIONS) {
            return;
        }
        boolean granted = grantResults != null && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        Toast.makeText(this,
                granted ? R.string.notification_permission_granted
                        : R.string.notification_permission_denied,
                Toast.LENGTH_LONG).show();
        if (granted) {
            // Notifications posted before the permission was granted are dropped;
            // startForeground again so the ongoing notification is re-posted.
            KeepAliveService.start(this);
        }
    }

    // ---------------------------------------------------------------------
    // WebView / UserscriptEngine setup and recovery
    // ---------------------------------------------------------------------

    private void createWebViewAndEngine() {
        StartupTrace trace = startupTrace;
        if (trace == null || trace.isCompleted()) {
            trace = startNewStartupTrace(StartupLogUploader.REASON_RESTART);
        }

        defineStartupStep(trace, "webview.create",
                getString(R.string.startup_step_webview_create), false);
        trace.startStep("webview.create");
        logStartup("start webview.create");
        refreshStartupUi();

        KeepAliveWebView view = new KeepAliveWebView(this);
        view.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TypedValue background = new TypedValue();
        if (getTheme().resolveAttribute(
                com.google.android.material.R.attr.colorSurface, background, true)) {
            view.setBackgroundColor(background.data);
        } else {
            view.setBackgroundColor(Color.TRANSPARENT);
        }
        configureWebView(view);
        // Runtime-owned tiny bridge for the at-top scroll probe. Registered
        // before any loadUrl; the engine separately registers __mwiShellHost.
        view.addJavascriptInterface(runtimeJsBridge, JS_BRIDGE_NAME);
        webContainer.addView(view, 0);
        webView = view;
        view.setKeepVisible(true);
        documentStartSupported = true;
        trace.finishStep("webview.create", StartupTrace.Status.DONE, null);
        logStartup("done webview.create elapsed="
                + formatDuration(trace.getElapsedMs("webview.create")));
        refreshStartupUi();

        defineStartupStep(trace, "scripts.seed",
                getString(R.string.startup_step_scripts_seed), false);
        defineStartupStep(trace, "scripts.install",
                getString(R.string.startup_step_scripts_install), false);
        trace.startStep("scripts.seed");
        logStartup("start scripts.seed");
        refreshStartupUi();

        try {
            engine = new UserscriptEngine(getApplicationContext(), view);
            installPageTraceListener(engine, trace);
            boolean seededOk = engineHasInstalledScripts(engine);
            if (seededOk) {
                int installedCount = countInstalledScripts();
                trace.finishStep("scripts.seed", StartupTrace.Status.DONE,
                        getString(R.string.startup_detail_seed_ok, installedCount));
                logStartup("done scripts.seed elapsed="
                        + formatDuration(trace.getElapsedMs("scripts.seed"))
                        + " installed=" + installedCount);
            } else {
                String seedError = engineSeedError(engine);
                if (TextUtils.isEmpty(seedError)) {
                    seedError = getString(R.string.startup_detail_seed_failed_default);
                }
                trace.finishStep("scripts.seed", StartupTrace.Status.FAILED,
                        truncateDetail(seedError));
                logStartup("fail scripts.seed elapsed="
                        + formatDuration(trace.getElapsedMs("scripts.seed"))
                        + " detail=" + truncateDetail(seedError));
            }
            refreshStartupUi();

            trace.startStep("scripts.install");
            logStartup("start scripts.install");
            refreshStartupUi();
            // install() must run before the first loadUrl: it registers the
            // @JavascriptInterface bridge and the document-start bootstrap.
            documentStartSupported = engine.install();
            trace.finishStep("scripts.install", StartupTrace.Status.DONE,
                    documentStartSupported
                            ? getString(R.string.startup_detail_install_ok)
                            : getString(R.string.startup_detail_install_fallback));
            logStartup("done scripts.install elapsed="
                    + formatDuration(trace.getElapsedMs("scripts.install"))
                    + " documentStart=" + documentStartSupported);
            refreshStartupUi();
        } catch (Throwable t) {
            Log.e(TAG, "UserscriptEngine initialization failed", t);
            documentStartSupported = false;
            if (engine != null) {
                StartupTrace.Step seedStep = trace.getStep("scripts.seed");
                if (seedStep != null && !isTerminal(seedStep.status)) {
                    trace.finishStep("scripts.seed", StartupTrace.Status.FAILED,
                            truncateDetail(t.getMessage() != null
                                    ? t.getMessage()
                                    : getString(R.string.startup_detail_install_failed)));
                    logStartup("fail scripts.seed elapsed="
                            + formatDuration(trace.getElapsedMs("scripts.seed")));
                }
                finishStartupStep(trace, "scripts.install", StartupTrace.Status.FAILED,
                        truncateDetail(t.getMessage() != null
                                ? t.getMessage()
                                : getString(R.string.startup_detail_install_failed)));
                try {
                    engine.shutdown();
                } catch (Throwable ignored) {
                }
                engine = null;
            } else {
                finishStartupStep(trace, "scripts.seed", StartupTrace.Status.FAILED,
                        truncateDetail(t.getMessage() != null
                                ? t.getMessage()
                                : getString(R.string.startup_detail_install_failed)));
                skipStartupStep(trace, "scripts.install",
                        getString(R.string.startup_detail_install_failed));
            }
        }
        App.from(this).setEngine(engine);

        if (engine != null && !documentStartSupported) {
            webViewWarning.setVisibility(View.VISIBLE);
            rootView.post(this::showWebViewUpgradeDialog);
        } else {
            webViewWarning.setVisibility(View.GONE);
        }
    }

    private void configureWebView(KeepAliveWebView view) {
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        // Popups: window.open / target=_blank is routed in onCreateWindow.
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        // Security: no file/content access, no mixed content, no universal file access.
        applyWebSecuritySettings(settings);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setDefaultTextEncodingName("utf-8");
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        view.setOverScrollMode(View.OVER_SCROLL_NEVER);
        view.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        view.setWebViewClient(new MwiWebViewClient());
        view.setWebChromeClient(new MwiChromeClient());
    }

    /** Security settings shared by the main WebView and transient popup WebViews. */
    private static void applyWebSecuritySettings(WebSettings settings) {
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    }

    /** Tear down the current WebView + engine (before a rebuild or activity teardown). */
    private void destroyWebViewAndEngine() {
        if (pulldownContainer != null) {
            pulldownContainer.setAtTop(false);
        }
        UserscriptEngine oldEngine = engine;
        engine = null;
        App app = App.from(this);
        if (app.getEngine() == oldEngine) {
            app.setEngine(null);
        }
        if (oldEngine != null) {
            try {
                oldEngine.setPageTraceListener(null);
            } catch (Throwable ignored) {
            }
            try {
                // Clears bridge command state and removes the JS interface from
                // the old WebView; no static state is shared with the new engine.
                oldEngine.shutdown();
            } catch (Throwable t) {
                Log.w(TAG, "engine.shutdown failed", t);
            }
        }
        KeepAliveWebView oldView = webView;
        webView = null;
        if (oldView != null) {
            oldView.setKeepVisible(false);
            try {
                ViewParent parent = oldView.getParent();
                if (parent instanceof ViewGroup) {
                    ((ViewGroup) parent).removeView(oldView);
                }
            } catch (Throwable t) {
                Log.w(TAG, "Unable to remove old WebView", t);
            }
            try {
                oldView.setWebChromeClient(null);
            } catch (Throwable ignored) {
            }
            try {
                oldView.setWebViewClient(new WebViewClient());
            } catch (Throwable ignored) {
            }
            try {
                oldView.destroy();
            } catch (Throwable t) {
                Log.w(TAG, "Unable to destroy old WebView", t);
            }
        }
    }

    /**
     * Rebuilds the WebView and the engine after the renderer process was lost,
     * then loads the game URL again. The crashed WebView is removed and destroyed
     * so the old page cannot keep running in the background.
     */
    private void rebuildWebViewAndLoad() {
        if (rootView != null) {
            rootView.removeCallbacks(rebuildRunnable);
        }
        if (!isAlive()) {
            return;
        }
        Log.i(TAG, "Rebuilding WebView and UserscriptEngine");
        dismissScriptDialogQuietly();
        destroyWebViewAndEngine();
        startNewStartupTrace(StartupLogUploader.REASON_RENDERER_REBUILD);
        createWebViewAndEngine();
        rendererLost = false;
        loadGameUrl();
    }

    private void handleRendererGone(boolean didCrash) {
        Log.e(TAG, "Renderer process gone (didCrash=" + didCrash + "); scheduling rebuild");
        rendererLost = true;
        errorTitleView.setText(R.string.renderer_crashed_title);
        errorDetailView.setText(R.string.renderer_crashed_detail);
        errorRetryAction = this::rebuildWebViewAndLoad;
        onStartupPageFailed(getString(R.string.startup_detail_renderer_crashed));
        setUiMode(UiMode.PAGE_ERROR);
        if (rootView != null) {
            rootView.removeCallbacks(rebuildRunnable);
            // Briefly show the error layer (with "重试") before auto-recovering.
            rootView.postDelayed(rebuildRunnable, RENDERER_REBUILD_DELAY_MS);
        }
    }

    // ---------------------------------------------------------------------
    // Loading / reload / first-run flow
    // ---------------------------------------------------------------------

    private void loadGameUrl() {
        if (webView == null) {
            return;
        }
        preparePageStartupSteps();
        startPageLoadStep();
        setUiMode(UiMode.PAGE_LOADING);
        webView.loadUrl(GAME_URL);
    }

    /**
     * Reload the game (user pressed reload, tapped the update notification, or
     * chose "重新载入" in the script manager). We never auto-reload after a
     * script update; the user explicitly triggers this.
     */
    private void reloadGame() {
        // Any explicit reload also collapses a revealed action area.
        collapsePulldown();
        NotificationHelper.cancelUpdateNotification(this);
        if (rendererLost || webView == null) {
            rebuildWebViewAndLoad();
            return;
        }
        // An explicit reload starts a fresh startup trace for this page round.
        startNewStartupTrace(StartupLogUploader.REASON_RELOAD);
        preparePageStartupSteps();
        startPageLoadStep();
        setUiMode(UiMode.PAGE_LOADING);
        String current = webView.getUrl();
        if (current == null || current.isEmpty() || current.startsWith("about:")) {
            webView.loadUrl(GAME_URL);
        } else {
            webView.reload();
        }
    }

    /**
     * 1.2.0: scripts are bundled in the APK and seeded by the engine when it is
     * constructed, so first launch needs no network. If the seed could not be
     * written, show the reason and offer a local retry (engine.seedBuiltins())
     * or entering the game without scripts - never download script bodies.
     */
    private void retryBuiltinSeed() {
        if (engine == null) {
            showBuiltinSeedFailure(getString(R.string.engine_init_failed));
            return;
        }
        StartupTrace trace = currentStartupTrace();
        if (trace != null && !trace.isCompleted()) {
            if (trace.getStep("scripts.seed") == null) {
                defineStartupStep(trace, "scripts.seed",
                        getString(R.string.startup_step_scripts_seed), false);
            }
            trace.startStep("scripts.seed");
            logStartup("start scripts.seed (retry)");
            refreshStartupUi();
        }
        boolean seeded;
        try {
            seeded = engine.seedBuiltins();
        } catch (Throwable t) {
            Log.w(TAG, "seedBuiltins failed", t);
            seeded = false;
        }
        if (seeded && engine.hasInstalledScripts()) {
            if (trace != null && !trace.isCompleted()) {
                trace.finishStep("scripts.seed", StartupTrace.Status.DONE,
                        getString(R.string.startup_detail_seed_ok,
                                countInstalledScripts()));
                logStartup("done scripts.seed (retry) elapsed="
                        + formatDuration(trace.getElapsedMs("scripts.seed")));
                refreshStartupUi();
            }
            loadGameUrl();
        } else {
            showBuiltinSeedFailure(engine.getSeedError());
        }
    }

    private void showBuiltinSeedFailure(String detail) {
        StartupTrace trace = startupTrace;
        if (trace != null && !trace.isCompleted()) {
            StartupTrace.Step step = trace.getStep("scripts.seed");
            if (step != null && !isTerminal(step.status)) {
                String failDetail = truncateDetail(detail);
                if (failDetail.isEmpty()) {
                    failDetail = getString(R.string.startup_detail_seed_failed_default);
                }
                trace.finishStep("scripts.seed", StartupTrace.Status.FAILED, failDetail);
                logStartup("fail scripts.seed elapsed="
                        + formatDuration(trace.getElapsedMs("scripts.seed"))
                        + " detail=" + failDetail);
            }
        }
        setUiMode(UiMode.FIRST_FETCH_FAILED);
        StringBuilder text = new StringBuilder(getString(R.string.first_run_failed_detail));
        if (!TextUtils.isEmpty(detail)) {
            if (detail.length() > 400) {
                detail = detail.substring(0, 400) + "…";
            }
            text.append("\n\n").append(getString(R.string.first_run_error_detail, detail));
        }
        loadingDetail.setText(text.toString());
        refreshStartupUi();
    }

    private void enterAnyway() {
        if (uiMode != UiMode.FIRST_FETCH_FAILED) {
            return;
        }
        // With unusable scripts the game page must still load normally.
        loadGameUrl();
    }

    private void setUiMode(UiMode mode) {
        uiMode = mode;
        boolean loadingVisible = mode == UiMode.FIRST_FETCH_LOADING
                || mode == UiMode.FIRST_FETCH_FAILED
                || mode == UiMode.PAGE_LOADING
                || (mode == UiMode.PAGE_READY && startupPanelHoldActive);
        loadingOverlay.setVisibility(loadingVisible ? View.VISIBLE : View.GONE);
        errorOverlay.setVisibility(mode == UiMode.PAGE_ERROR ? View.VISIBLE : View.GONE);

        switch (mode) {
            case FIRST_FETCH_LOADING:
                loadingProgress.setVisibility(View.VISIBLE);
                loadingText.setText(R.string.first_run_loading);
                loadingDetail.setVisibility(View.GONE);
                loadingActions.setVisibility(View.GONE);
                break;
            case FIRST_FETCH_FAILED:
                loadingProgress.setVisibility(View.GONE);
                loadingText.setText(R.string.first_run_failed_title);
                loadingDetail.setVisibility(View.VISIBLE);
                loadingActions.setVisibility(View.VISIBLE);
                cancelStartupCompletionCallbacks();
                stopStartupTicker();
                startupCompletionShown = false;
                startupPanelHoldActive = false;
                break;
            case PAGE_LOADING:
                loadingProgress.setVisibility(View.VISIBLE);
                loadingText.setText(R.string.startup_log_title);
                loadingDetail.setVisibility(View.GONE);
                loadingActions.setVisibility(View.GONE);
                startupCompletionShown = false;
                startupPanelHoldActive = false;
                startupHandler.removeCallbacks(startupHideRunnable);
                refreshStartupUi();
                startStartupTickerIfNeeded();
                return;
            case PAGE_READY:
                // The startup log stays visible during the short completion hold
                // (startupPanelHoldActive); it is dismissed by tap or auto-hide.
                break;
            case PAGE_ERROR:
            default:
                cancelStartupCompletionCallbacks();
                stopStartupTicker();
                startupCompletionShown = false;
                startupPanelHoldActive = false;
                break;
        }
        refreshStartupUi();
    }

    private void showPageError(int titleRes, String detail) {
        // Error layers cover the page: never allow a pulldown there.
        if (pulldownContainer != null) {
            pulldownContainer.setAtTop(false);
        }
        errorTitleView.setText(titleRes);
        errorDetailView.setText(detail);
        errorRetryAction = this::reloadAfterError;
        onStartupPageFailed(detail);
        setUiMode(UiMode.PAGE_ERROR);
    }

    private void reloadAfterError() {
        if (rendererLost) {
            rebuildWebViewAndLoad();
        } else {
            reloadGame();
        }
    }

    // ---------------------------------------------------------------------
    // Startup trace / log panel (1.2.1)
    // ---------------------------------------------------------------------

    private void logStartup(String message) {
        Log.i(TAG, "[startup] " + message);
    }

    private static String formatDuration(long ms) {
        if (ms < 0L) {
            ms = 0L;
        }
        if (ms < 1000L) {
            return ms + " ms";
        }
        return String.format(Locale.ROOT, "%.2f s", ms / 1000.0);
    }

    /** Time since the latest main-frame onPageStarted, or -1 when page loading hasn't started. */
    private long elapsedSincePageStartMs() {
        long started = pageStartedAtMs;
        if (started <= 0L) {
            return -1L;
        }
        return Math.max(0L, SystemClock.elapsedRealtime() - started);
    }

    private static String formatPageElapsed(long ms) {
        return ms < 0L ? "n/a" : formatDuration(ms);
    }

    private static String truncateDetail(String detail) {
        if (detail == null) {
            return "";
        }
        String text = detail.trim().replace('\n', ' ').replace('\r', ' ');
        if (text.length() > STARTUP_DETAIL_MAX_LEN) {
            return text.substring(0, STARTUP_DETAIL_MAX_LEN) + "…";
        }
        return text;
    }

    private static boolean isTerminal(StartupTrace.Status status) {
        return status == StartupTrace.Status.DONE
                || status == StartupTrace.Status.FAILED
                || status == StartupTrace.Status.SKIPPED;
    }

    private static boolean isTerminal(StartupTrace.Step step) {
        return step != null && isTerminal(step.status);
    }

    private StartupTrace currentStartupTrace() {
        StartupTrace trace = startupTrace;
        if (trace == null) {
            App app = App.from(this);
            trace = app.getStartupTrace();
            if (trace == null) {
                trace = app.restartStartupTrace(StartupLogUploader.REASON_RESTART);
            }
            if (trace == null) {
                trace = new StartupTrace();
            }
            startupTrace = trace;
        }
        return trace;
    }

    /** Starts a fresh trace (reload / renderer rebuild) and detaches old callbacks. */
    private StartupTrace startNewStartupTrace(String reason) {
        cancelStartupCompletionCallbacks();
        stopStartupTicker();
        startupAwaitingScripts = false;
        startupCompletionShown = false;
        startupPanelHoldActive = false;
        traceScriptStepIds.clear();
        scriptPrepareAtMs.clear();
        scriptStartAtMs.clear();
        scriptCompileMs.clear();
        startupRowDurationViews.clear();
        lastStartupListSignature = "";
        StartupTrace trace = null;
        try {
            trace = App.from(this).restartStartupTrace(reason);
        } catch (Throwable t) {
            Log.w(TAG, "restartStartupTrace failed", t);
        }
        if (trace == null) {
            trace = new StartupTrace();
        }
        startupTrace = trace;
        // Re-register on the existing engine so page events are tagged with the
        // new trace; events already queued for an older trace are dropped.
        installPageTraceListener(engine, trace);
        logStartup("new trace started");
        return trace;
    }

    private void installPageTraceListener(UserscriptEngine target, StartupTrace trace) {
        if (target == null || trace == null) {
            return;
        }
        try {
            // Called on WebView's JavaBridge thread: post to the main thread
            // immediately and only touch UI/trace state there.
            target.setPageTraceListener((scriptId, event, detail) ->
                    mainHandler.post(() -> {
                        if (trace != startupTrace) {
                            return;
                        }
                        if (activityDestroying || isFinishing() || isDestroyed()) {
                            return;
                        }
                        handlePageTraceEvent(scriptId, event, detail);
                    }));
        } catch (Throwable t) {
            Log.w(TAG, "setPageTraceListener failed", t);
        }
    }

    private void cancelStartupCompletionCallbacks() {
        startupAwaitingScripts = false;
        startupHandler.removeCallbacks(startupFallbackRunnable);
        startupHandler.removeCallbacks(startupInteractiveTimeoutRunnable);
        startupHandler.removeCallbacks(startupHideRunnable);
    }

    /** (Re)starts the page-level interactive cap for the current startup round. */
    private void scheduleStartupInteractiveTimeout() {
        startupHandler.removeCallbacks(startupInteractiveTimeoutRunnable);
        StartupTrace trace = startupTrace;
        if (trace == null || trace.isCompleted()) {
            return;
        }
        startupHandler.postDelayed(startupInteractiveTimeoutRunnable,
                STARTUP_INTERACTIVE_TIMEOUT_MS);
    }

    private void startStartupTickerIfNeeded() {
        StartupTrace trace = startupTrace;
        if (trace == null || trace.isCompleted()) {
            return;
        }
        boolean loadingActive = uiMode == UiMode.PAGE_LOADING
                || (uiMode == UiMode.PAGE_READY && startupPanelHoldActive);
        if (!loadingActive) {
            return;
        }
        if (loadingOverlay == null || loadingOverlay.getVisibility() != View.VISIBLE) {
            return;
        }
        if (startupTickerRunning) {
            return;
        }
        startupTickerRunning = true;
        startupHandler.removeCallbacks(startupTickerRunnable);
        startupHandler.postDelayed(startupTickerRunnable, STARTUP_TICK_MS);
    }

    private void stopStartupTicker() {
        startupTickerRunning = false;
        startupHandler.removeCallbacks(startupTickerRunnable);
    }

    private static void defineStartupStep(StartupTrace trace, String id, String label,
                                          boolean background) {
        if (trace != null) {
            trace.defineStep(id, label, background);
        }
    }

    private void finishStartupStep(StartupTrace trace, String id, StartupTrace.Status status,
                                   String detail) {
        if (trace == null || trace.isCompleted()) {
            return;
        }
        StartupTrace.Step step = trace.getStep(id);
        if (step == null) {
            return;
        }
        trace.finishStep(id, status, detail);
        StartupTrace.Step after = trace.getStep(id);
        logStartup("finish " + id + " status=" + (after == null ? status : after.status)
                + " elapsed=" + formatDuration(trace.getElapsedMs(id))
                + (TextUtils.isEmpty(detail) ? "" : " detail=" + detail));
        refreshStartupUi();
    }

    private void failStartupStep(StartupTrace trace, String id, String detail) {
        if (trace == null || trace.isCompleted()) {
            return;
        }
        StartupTrace.Step step = trace.getStep(id);
        if (step == null || isTerminal(step.status)) {
            return;
        }
        trace.finishStep(id, StartupTrace.Status.FAILED, detail);
        logStartup("fail " + id + " elapsed=" + formatDuration(trace.getElapsedMs(id))
                + (TextUtils.isEmpty(detail) ? "" : " detail=" + detail));
        refreshStartupUi();
    }

    private void skipStartupStep(StartupTrace trace, String id, String detail) {
        if (trace == null || trace.isCompleted()) {
            return;
        }
        StartupTrace.Step step = trace.getStep(id);
        if (step == null || isTerminal(step.status)) {
            return;
        }
        trace.skipStep(id, detail);
        logStartup("skip " + id + (TextUtils.isEmpty(detail) ? "" : " detail=" + detail));
        refreshStartupUi();
    }

    private void preparePageStartupSteps() {
        StartupTrace trace = startupTrace;
        if (trace == null || trace.isCompleted()) {
            trace = startNewStartupTrace(StartupLogUploader.REASON_RESTART);
        }
        cancelStartupCompletionCallbacks();
        stopStartupTicker();
        startupCompletionShown = false;
        startupPanelHoldActive = false;
        traceScriptStepIds.clear();
        scriptPrepareAtMs.clear();
        scriptStartAtMs.clear();
        scriptCompileMs.clear();

        defineStartupStep(trace, "page.load",
                getString(R.string.startup_step_page_load), false);
        defineStartupStep(trace, "page.inject",
                getString(R.string.startup_step_page_inject), false);
        defineScriptSteps(trace);
        defineStartupStep(trace, "page.domready",
                getString(R.string.startup_step_domready), false);
        // Background from the start: onPageFinished finishes it whenever the page's
        // load event completes, but it never blocks startup completion or the panel.
        defineStartupStep(trace, "page.resources",
                getString(R.string.startup_step_resources), true);
    }

    private void startPageLoadStep() {
        StartupTrace trace = currentStartupTrace();
        if (trace.getStep("page.load") == null) {
            trace.defineStep("page.load",
                    getString(R.string.startup_step_page_load), false);
        }
        if (trace.isCompleted()) {
            return;
        }
        // A new load starts now; onPageStarted will pin the real page start time.
        pageStartedAtMs = 0L;
        trace.startStep("page.load");
        logStartup("start page.load");
        refreshStartupUi();
        scheduleStartupInteractiveTimeout();
    }

    private List<ScriptRecord> loadScriptRecords() {
        UserscriptEngine current = engine;
        if (current == null) {
            return null;
        }
        try {
            return current.getRecords();
        } catch (Throwable t) {
            Log.w(TAG, "getRecords failed for startup trace", t);
            return null;
        }
    }

    private boolean engineHasInstalledScripts(UserscriptEngine target) {
        if (target == null) {
            return false;
        }
        try {
            return target.hasInstalledScripts();
        } catch (Throwable t) {
            Log.w(TAG, "hasInstalledScripts failed", t);
            return false;
        }
    }

    private String engineSeedError(UserscriptEngine target) {
        if (target == null) {
            return null;
        }
        try {
            return target.getSeedError();
        } catch (Throwable t) {
            Log.w(TAG, "getSeedError failed", t);
            return null;
        }
    }

    private int countInstalledScripts() {
        List<ScriptRecord> records = loadScriptRecords();
        if (records == null) {
            return 0;
        }
        int count = 0;
        for (ScriptRecord record : records) {
            if (record != null && record.installed) {
                count++;
            }
        }
        return count;
    }

    private void defineScriptSteps(StartupTrace trace) {
        if (trace == null) {
            return;
        }
        List<ScriptRecord> records = loadScriptRecords();
        if (records == null || records.isEmpty()) {
            return;
        }
        List<ScriptRecord> ordered = new ArrayList<>();
        for (ScriptRecord record : records) {
            if (record != null && record.enabled && record.installed
                    && !TextUtils.isEmpty(record.id)) {
                ordered.add(record);
            }
        }
        // Stable sort: runAt groups in execution order (document-start first,
        // document-idle last), engine.getRecords() catalog order within a group.
        Collections.sort(ordered, (a, b) ->
                Integer.compare(runAtPriority(a.runAt), runAtPriority(b.runAt)));
        for (ScriptRecord record : ordered) {
            String stepId = "script:" + record.id;
            if (traceScriptStepIds.contains(stepId)) {
                continue;
            }
            String name = TextUtils.isEmpty(record.name) ? record.id : record.name;
            String label = TextUtils.isEmpty(record.version)
                    ? name : getString(R.string.startup_script_label, name, record.version);
            trace.defineStep(stepId, label, false);
            traceScriptStepIds.add(stepId);
        }
    }

    private static int runAtPriority(String runAt) {
        String value = runAt == null ? "" : runAt.trim().toLowerCase(Locale.ROOT);
        switch (value) {
            case "document-start":
                return 0;
            case "document-body":
                return 1;
            case "document-end":
                return 2;
            case "document-idle":
            default:
                return 3;
        }
    }

    private void handleStartupPageStarted(String url) {
        StartupTrace trace = startupTrace;
        if (trace == null || trace.isCompleted()) {
            return;
        }
        // The error layer owns the trace state once a page failure was shown;
        // a navigation triggered afterwards (e.g. WebView's built-in error page
        // or a retry) must not revive its failed steps. Retries start a fresh
        // trace via reloadGame()/rebuildWebViewAndLoad() before loading.
        if (uiMode == UiMode.PAGE_ERROR || uiMode == UiMode.FIRST_FETCH_FAILED) {
            return;
        }
        StartupTrace.Step loadStep = trace.getStep("page.load");
        if (loadStep != null && !isTerminal(loadStep.status)) {
            trace.finishStep("page.load", StartupTrace.Status.DONE, null);
            logStartup("done page.load elapsed="
                    + formatDuration(trace.getElapsedMs("page.load")));
        }
        // A new top-level navigation starts a fresh page round inside the same trace.
        // Drop the old script wait/timeout, and reset the per-document step states so a
        // terminal state from the previous document cannot complete the new round.
        cancelStartupCompletionCallbacks();
        if (trace.getStep("page.domready") == null) {
            trace.defineStep("page.domready",
                    getString(R.string.startup_step_domready), false);
        }
        if (trace.getStep("page.resources") == null) {
            trace.defineStep("page.resources",
                    getString(R.string.startup_step_resources), true);
        }
        trace.resetStep("page.inject");
        for (String id : traceScriptStepIds) {
            trace.resetStep(id);
        }
        scriptPrepareAtMs.clear();
        scriptStartAtMs.clear();
        scriptCompileMs.clear();
        trace.resetStep("page.domready");
        trace.resetStep("page.resources");
        trace.startStep("page.domready");
        trace.startStep("page.resources");
        logStartup("start page.domready + page.resources");
        scheduleStartupInteractiveTimeout();
        refreshStartupUi();
        startStartupTickerIfNeeded();
    }

    private void handleStartupPageFinished(String url) {
        StartupTrace trace = startupTrace;
        if (trace == null) {
            return;
        }
        boolean pageFailed = uiMode == UiMode.PAGE_ERROR
                || uiMode == UiMode.FIRST_FETCH_FAILED
                || uiMode == UiMode.FIRST_FETCH_LOADING;
        StartupTrace.Step resources = trace.getStep("page.resources");
        if (!pageFailed && resources != null && !isTerminal(resources.status)) {
            trace.finishStep("page.resources", StartupTrace.Status.DONE,
                    getString(R.string.startup_detail_page_loaded));
            logStartup("done page.resources elapsed="
                    + formatDuration(trace.getElapsedMs("page.resources"))
                    + (trace.isCompleted() ? " (late, background)" : ""));
            // The panel may still be inside its 2 s completion hold; let it show the
            // background row finished. Never hide the overlay or clear the hold here.
            if (uiMode == UiMode.PAGE_READY && startupPanelHoldActive
                    && loadingOverlay != null
                    && loadingOverlay.getVisibility() == View.VISIBLE) {
                refreshStartupUi();
            }
        }
        if (trace.isCompleted()) {
            // A late onPageFinished only finishes the background resource step above.
            // It must not shorten the completion hold or hide the overlay itself.
            return;
        }
        if (pageFailed) {
            // The error layer owns the trace state; onReceivedError/HTTP/SSL/crash
            // already failed the non-background steps and cancelled the timers.
            return;
        }
        // Fallback when the bootstrap's dom-ready marker was never received: a
        // completed load implies DOM parsing finished, so use onPageFinished as the
        // interactive boundary and keep the 2 s script wait contract.
        if (trace.getStep("page.domready") == null) {
            trace.defineStep("page.domready",
                    getString(R.string.startup_step_domready), false);
        }
        StartupTrace.Step dom = trace.getStep("page.domready");
        if (dom != null && !isTerminal(dom.status)) {
            trace.finishStep("page.domready", StartupTrace.Status.DONE,
                    getString(R.string.startup_detail_page_loaded));
            logStartup("done page.domready (onPageFinished fallback) elapsed="
                    + formatDuration(trace.getElapsedMs("page.domready")));
        }
        beginStartupInteractive(trace);
    }

    /**
     * The game page is usable once the document is parsed and all userscript steps of
     * this round reported (or the 2 s fallback expires). This replaces onPageFinished
     * as the startup completion boundary; onPageFinished only finishes the background
     * page.resources step afterwards.
     */
    private void beginStartupInteractive(StartupTrace trace) {
        if (trace == null || trace.isCompleted()) {
            return;
        }
        if (uiMode == UiMode.PAGE_ERROR || uiMode == UiMode.FIRST_FETCH_FAILED
                || uiMode == UiMode.FIRST_FETCH_LOADING) {
            return;
        }
        if (startupAwaitingScripts) {
            maybeCompleteStartup();
            return;
        }
        if (uiMode == UiMode.PAGE_LOADING) {
            startupPanelHoldActive = true;
            setUiMode(UiMode.PAGE_READY);
        }
        WebView view = webView;
        if (view != null) {
            installAtTopProbe(view);
        }
        startupAwaitingScripts = true;
        if (areAllScriptStepsTerminal(trace)) {
            completeStartupTrace();
            return;
        }
        logStartup("interactive: waiting for script steps (fallback "
                + STARTUP_SCRIPT_WAIT_FALLBACK_MS + " ms)");
        startupHandler.removeCallbacks(startupFallbackRunnable);
        startupHandler.postDelayed(startupFallbackRunnable,
                STARTUP_SCRIPT_WAIT_FALLBACK_MS);
        refreshStartupUi();
        startStartupTickerIfNeeded();
    }

    private boolean areAllScriptStepsTerminal(StartupTrace trace) {
        for (String id : traceScriptStepIds) {
            StartupTrace.Step step = trace.getStep(id);
            if (step != null && !isTerminal(step.status)) {
                return false;
            }
        }
        return true;
    }

    private void maybeCompleteStartup() {
        if (!startupAwaitingScripts) {
            return;
        }
        StartupTrace trace = startupTrace;
        if (trace == null || trace.isCompleted()) {
            return;
        }
        if (areAllScriptStepsTerminal(trace)) {
            completeStartupTrace();
        }
    }

    private void completeStartupTrace() {
        StartupTrace trace = startupTrace;
        if (trace == null || trace.isCompleted()) {
            return;
        }
        startupAwaitingScripts = false;
        startupHandler.removeCallbacks(startupFallbackRunnable);
        startupHandler.removeCallbacks(startupInteractiveTimeoutRunnable);
        startupHandler.removeCallbacks(startupHideRunnable);
        if (uiMode == UiMode.PAGE_LOADING) {
            // dismissStartupOverlay() only hides the overlay in PAGE_READY; switch
            // before trace.complete() so the 2 s hold / tap-to-dismiss can run.
            startupPanelHoldActive = true;
            setUiMode(UiMode.PAGE_READY);
        }
        finalizeLingeringStartupSteps(trace);
        // Keep the gray "后台·不阻塞" version-check row in this round, but start it
        // only after the page is interactive (PAGE_READY above) so its network traffic
        // no longer competes with the first screen. It stays background and never
        // extends the trace total.
        maybeCheckUpdatesOnForeground();
        trace.complete();
        stopStartupTicker();
        startupCompletionShown = true;
        startupPanelHoldActive = true;
        logStartup("complete total=" + formatDuration(trace.getTotalMs())
                + " steps=" + trace.getSteps().size());
        refreshStartupUi();
        startupHandler.postDelayed(startupHideRunnable, STARTUP_PANEL_HOLD_MS);
    }

    private void finalizeLingeringStartupSteps(StartupTrace trace) {
        StartupTrace.Step loadStep = trace.getStep("page.load");
        if (loadStep != null && !isTerminal(loadStep.status)) {
            // Only reachable when the page-level timeout fires before onPageStarted.
            trace.skipStep("page.load", getString(R.string.startup_detail_page_timeout));
            logStartup("skip page.load (timeout)");
        }
        StartupTrace.Step injectStep = trace.getStep("page.inject");
        if (injectStep != null && !isTerminal(injectStep.status)) {
            trace.skipStep("page.inject",
                    getString(R.string.startup_detail_inject_missing));
            logStartup("skip page.inject (no pageBoot/boot event)");
        }
        StartupTrace.Step domStep = trace.getStep("page.domready");
        if (domStep != null && !isTerminal(domStep.status)) {
            trace.skipStep("page.domready",
                    getString(R.string.startup_detail_page_timeout));
            logStartup("skip page.domready (timeout)");
        }
        StartupTrace.Step resStep = trace.getStep("page.resources");
        if (resStep != null && !resStep.background && !isTerminal(resStep.status)) {
            trace.finishStep("page.resources", StartupTrace.Status.DONE,
                    getString(R.string.startup_detail_page_loaded));
            logStartup("finalize page.resources done");
        }
        if (resStep != null && resStep.background && !isTerminal(resStep.status)) {
            logStartup("page.resources stays background/running at completion");
        }
        for (String id : traceScriptStepIds) {
            StartupTrace.Step step = trace.getStep(id);
            if (step != null && !isTerminal(step.status)) {
                trace.skipStep(id, getString(R.string.startup_detail_script_timeout));
                logStartup("skip " + id + " (timeout)");
            }
        }
    }

    private void onStartupOverlayClicked() {
        if (uiMode == UiMode.PAGE_READY && startupPanelHoldActive
                && startupCompletionShown) {
            dismissStartupOverlay();
        }
    }

    private void dismissStartupOverlay() {
        startupHandler.removeCallbacks(startupHideRunnable);
        startupPanelHoldActive = false;
        startupCompletionShown = false;
        stopStartupTicker();
        if (uiMode == UiMode.PAGE_READY && loadingOverlay != null) {
            loadingOverlay.setVisibility(View.GONE);
        }
        logStartup("completion panel dismissed");
    }

    /** Marks in-flight steps failed when the page error layer takes over. */
    private void onStartupPageFailed(String detail) {
        cancelStartupCompletionCallbacks();
        stopStartupTicker();
        startupCompletionShown = false;
        startupPanelHoldActive = false;
        StartupTrace trace = startupTrace;
        if (trace != null && !trace.isCompleted()) {
            String failDetail = truncateDetail(detail);
            if (failDetail.isEmpty()) {
                failDetail = getString(R.string.startup_detail_page_failed);
            }
            for (StartupTrace.Step step : trace.getSteps()) {
                if (step.background) {
                    continue;
                }
                if (step.status == StartupTrace.Status.PENDING
                        || step.status == StartupTrace.Status.RUNNING) {
                    trace.finishStep(step.id, StartupTrace.Status.FAILED, failDetail);
                    logStartup("fail " + step.id + " elapsed="
                            + formatDuration(trace.getElapsedMs(step.id))
                            + " detail=" + failDetail);
                }
            }
        }
        refreshStartupUi();
    }

    private void handlePageTraceEvent(String scriptId, String event, String detail) {
        StartupTrace trace = startupTrace;
        if (trace == null || trace.isCompleted()) {
            // Late events after completion (or after the trace was replaced) are
            // ignored safely.
            return;
        }
        String ev = event == null ? "" : event;
        String sid = scriptId == null ? "" : scriptId;
        String det = truncateDetail(detail);
        Log.d(TAG, "[startup] event sid=" + sid + " event=" + ev + " detail=" + det);

        if ("pageBoot".equals(ev)) {
            StartupTrace.Step step = trace.getStep("page.inject");
            if (step == null) {
                trace.defineStep("page.inject",
                        getString(R.string.startup_step_page_inject), false);
            }
            trace.startStep("page.inject");
            logStartup("start page.inject (pageBoot)");
            refreshStartupUi();
            return;
        }
        if ("boot".equals(ev)) {
            handlePageBootEvent(trace, det);
            return;
        }
        if ("dom-ready".equals(ev)) {
            finishStartupStep(trace, "page.domready", StartupTrace.Status.DONE, null);
            PagePerf.log(webView, "dom-ready", TAG);
            beginStartupInteractive(trace);
            return;
        }
        if ("index-empty".equals(ev)) {
            handleIndexEmptyEvent(trace);
            return;
        }
        if ("index-error".equals(ev) || "pageBoot-error".equals(ev)) {
            String msg = det.isEmpty()
                    ? getString(R.string.startup_detail_script_error_default) : det;
            failStartupStep(trace, "page.inject", msg);
            return;
        }
        if (sid.isEmpty() || "-".equals(sid)) {
            // Unknown global event: ignore.
            return;
        }
        String stepId = "script:" + sid;
        if (!traceScriptStepIds.contains(stepId) && trace.getStep(stepId) == null) {
            // Events from scripts that are not enabled/installed or not part of
            // this round are ignored.
            return;
        }
        handleScriptTraceEvent(trace, sid, stepId, ev, det);
    }

    private void handlePageBootEvent(StartupTrace trace, String detail) {
        if (traceScriptStepIds.isEmpty()) {
            // Fallback: records were unavailable when the round started.
            defineScriptSteps(trace);
        }
        int count = parseBootScriptCount(detail);
        if (count < 0) {
            count = traceScriptStepIds.size();
        }
        StartupTrace.Step step = trace.getStep("page.inject");
        if (step == null) {
            trace.defineStep("page.inject",
                    getString(R.string.startup_step_page_inject), false);
        } else if (isTerminal(step.status)) {
            // page.inject already reached a terminal state (e.g. index-error /
            // pageBoot-error marked it FAILED, or a previous document already
            // finished it): keep that state and do not log a misleading "done".
            return;
        }
        trace.finishStep("page.inject", StartupTrace.Status.DONE,
                getString(R.string.startup_detail_inject, count));
        logStartup("done page.inject elapsed="
                + formatDuration(trace.getElapsedMs("page.inject"))
                + " scripts=" + count);
        refreshStartupUi();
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
        StartupTrace.Step inject = trace.getStep("page.inject");
        if (inject == null) {
            trace.defineStep("page.inject",
                    getString(R.string.startup_step_page_inject), false);
        }
        trace.finishStep("page.inject", StartupTrace.Status.DONE,
                getString(R.string.startup_detail_index_empty));
        logStartup("done page.inject (index-empty)");
        for (String id : traceScriptStepIds) {
            StartupTrace.Step step = trace.getStep(id);
            if (step != null && !isTerminal(step.status)) {
                trace.skipStep(id, getString(R.string.startup_detail_index_empty));
                logStartup("skip " + id + " (index-empty)");
            }
        }
        refreshStartupUi();
        maybeCompleteStartup();
    }

    private void handleScriptTraceEvent(StartupTrace trace, String sid, String stepId,
                                        String event, String detail) {
        if (trace.getStep(stepId) == null) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        switch (event) {
            case "prepare": {
                trace.startStep(stepId);
                scriptPrepareAtMs.put(sid, now);
                scriptStartAtMs.remove(sid);
                scriptCompileMs.remove(sid);
                logStartup("prepare " + stepId);
                refreshStartupUi();
                break;
            }
            case "start": {
                StartupTrace.Step current = trace.getStep(stepId);
                if (current == null || isTerminal(current.status)) {
                    break;
                }
                if (current.status == StartupTrace.Status.PENDING) {
                    // prepare was missed; start now so the row is still tracked.
                    trace.startStep(stepId);
                }
                Long prepareAt = scriptPrepareAtMs.get(sid);
                long compileMs = prepareAt == null ? 0L : Math.max(0L, now - prepareAt);
                scriptCompileMs.put(sid, compileMs);
                scriptStartAtMs.put(sid, now);
                logStartup("start " + stepId + " compile=" + formatDuration(compileMs));
                refreshStartupUi();
                break;
            }
            case "ok": {
                StartupTrace.Step current = trace.getStep(stepId);
                if (current == null || isTerminal(current.status)) {
                    break;
                }
                if (current.status == StartupTrace.Status.PENDING) {
                    trace.startStep(stepId);
                }
                Long startAt = scriptStartAtMs.get(sid);
                long execMs = startAt == null ? 0L : Math.max(0L, now - startAt);
                Long compileStored = scriptCompileMs.get(sid);
                long compileMs = compileStored == null ? 0L : compileStored;
                String text = getString(R.string.startup_detail_script_ok,
                        formatDuration(compileMs), formatDuration(execMs));
                trace.finishStep(stepId, StartupTrace.Status.DONE, text);
                logStartup("done " + stepId + " compile=" + formatDuration(compileMs)
                        + " exec=" + formatDuration(execMs));
                refreshStartupUi();
                maybeCompleteStartup();
                break;
            }
            case "error": {
                StartupTrace.Step current = trace.getStep(stepId);
                if (current == null || isTerminal(current.status)) {
                    break;
                }
                String msg = detail.isEmpty()
                        ? getString(R.string.startup_detail_script_error_default) : detail;
                trace.finishStep(stepId, StartupTrace.Status.FAILED, msg);
                logStartup("fail " + stepId + " detail=" + msg);
                refreshStartupUi();
                maybeCompleteStartup();
                break;
            }
            case "missing-bundle": {
                StartupTrace.Step current = trace.getStep(stepId);
                if (current == null || isTerminal(current.status)) {
                    break;
                }
                String msg = detail.isEmpty()
                        ? getString(R.string.startup_detail_missing_bundle)
                        : getString(R.string.startup_detail_missing_bundle_with_reason,
                                detail);
                trace.finishStep(stepId, StartupTrace.Status.FAILED, msg);
                logStartup("fail " + stepId + " missing-bundle");
                refreshStartupUi();
                maybeCompleteStartup();
                break;
            }
            default:
                // Unknown page event: ignore.
                break;
        }
    }

    private static String buildStartupSignature(StartupTrace trace) {
        List<StartupTrace.Step> steps = trace.getSteps();
        StringBuilder builder = new StringBuilder(steps.size() * 24);
        for (StartupTrace.Step step : steps) {
            builder.append(step.id).append(':').append(step.status.ordinal())
                    .append(':').append(step.background ? '1' : '0').append(';');
        }
        return builder.toString();
    }

    private void refreshStartupUi() {
        if (loadingOverlay == null) {
            return;
        }
        StartupTrace trace = startupTrace;
        boolean completed = trace != null && trace.isCompleted();
        long totalMs = trace == null ? 0L : trace.getTotalMs();

        if (startupTotalView != null) {
            startupTotalView.setText(getString(R.string.startup_total_format,
                    formatDuration(totalMs)));
        }
        if (uiMode == UiMode.FIRST_FETCH_FAILED) {
            if (loadingProgress != null) {
                loadingProgress.setVisibility(View.GONE);
            }
            if (loadingText != null) {
                loadingText.setText(R.string.first_run_failed_title);
            }
            if (startupCurrentView != null) {
                startupCurrentView.setText(R.string.startup_current_failed);
            }
        } else if (uiMode == UiMode.FIRST_FETCH_LOADING) {
            if (loadingProgress != null) {
                loadingProgress.setVisibility(View.VISIBLE);
            }
            if (loadingText != null) {
                loadingText.setText(R.string.first_run_loading);
            }
        } else if (completed) {
            if (loadingProgress != null) {
                loadingProgress.setVisibility(View.GONE);
            }
            if (loadingText != null) {
                loadingText.setText(getString(R.string.startup_complete_title,
                        formatDuration(totalMs)));
            }
            if (startupCurrentView != null) {
                startupCurrentView.setText(getString(R.string.startup_complete_current,
                        formatDuration(totalMs)));
            }
        } else if (trace != null) {
            if (uiMode == UiMode.PAGE_LOADING || uiMode == UiMode.PAGE_READY) {
                if (loadingProgress != null) {
                    loadingProgress.setVisibility(View.VISIBLE);
                }
                if (loadingText != null) {
                    loadingText.setText(R.string.startup_log_title);
                }
            }
            if (startupCurrentView != null) {
                StartupTrace.Step current = trace.getCurrentStep();
                if (current != null) {
                    startupCurrentView.setText(getString(R.string.startup_current_format,
                            current.label,
                            formatDuration(trace.getElapsedMs(current.id))));
                } else {
                    startupCurrentView.setText(R.string.startup_current_waiting);
                }
            }
        }
        if (trace != null) {
            rebuildStartupChecklist(trace, completed);
        } else if (startupLogList != null) {
            startupLogList.removeAllViews();
            startupRowDurationViews.clear();
            lastStartupListSignature = "";
        }
    }

    private void updateStartupLiveTexts(StartupTrace trace) {
        if (trace == null || trace.isCompleted()) {
            return;
        }
        if (startupTotalView != null) {
            startupTotalView.setText(getString(R.string.startup_total_format,
                    formatDuration(trace.getTotalMs())));
        }
        if (startupCurrentView != null && uiMode != UiMode.FIRST_FETCH_FAILED) {
            StartupTrace.Step current = trace.getCurrentStep();
            if (current != null) {
                startupCurrentView.setText(getString(R.string.startup_current_format,
                        current.label,
                        formatDuration(trace.getElapsedMs(current.id))));
            } else {
                startupCurrentView.setText(R.string.startup_current_waiting);
            }
        }
        for (Map.Entry<String, TextView> entry : startupRowDurationViews.entrySet()) {
            StartupTrace.Step step = trace.getStep(entry.getKey());
            if (step != null && step.status == StartupTrace.Status.RUNNING) {
                entry.getValue().setText(formatDuration(trace.getElapsedMs(step.id)));
            }
        }
    }

    private void rebuildStartupChecklist(StartupTrace trace, boolean completed) {
        if (startupLogList == null) {
            return;
        }
        lastStartupListSignature = buildStartupSignature(trace);
        List<StartupTrace.Step> allSteps = trace.getSteps();
        List<StartupTrace.Step> ordered = new ArrayList<>(allSteps.size());
        for (StartupTrace.Step step : allSteps) {
            if (!step.background) {
                ordered.add(step);
            }
        }
        // Background steps are shown last, visually muted and labeled 后台·不阻塞.
        for (StartupTrace.Step step : allSteps) {
            if (step.background) {
                ordered.add(step);
            }
        }

        startupLogList.removeAllViews();
        startupRowDurationViews.clear();

        int colorOnSurface = resolveThemeColor(
                com.google.android.material.R.attr.colorOnSurface, 0xFFEDEDED);
        int colorOnSurfaceVariant = resolveThemeColor(
                com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFBDBDBD);
        int colorPrimary = resolveThemeColor(
                com.google.android.material.R.attr.colorPrimary, 0xFFD0BCFF);
        int colorError = resolveThemeColor(
                com.google.android.material.R.attr.colorError, 0xFFF2B8B5);

        StartupTrace.Step current = completed ? null : trace.getCurrentStep();
        View currentRow = null;
        for (StartupTrace.Step step : ordered) {
            boolean isCurrent = current != null && current.id.equals(step.id);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            row.setPadding(dp(2), dp(5), dp(2), dp(5));
            if (step.background) {
                row.setAlpha(0.62f);
            }

            int symbolColor;
            int nameColor;
            int durationColor;
            if (step.background) {
                symbolColor = colorOnSurfaceVariant;
                nameColor = colorOnSurfaceVariant;
                durationColor = colorOnSurfaceVariant;
            } else {
                switch (step.status) {
                    case RUNNING:
                        symbolColor = colorPrimary;
                        nameColor = colorOnSurface;
                        durationColor = colorPrimary;
                        break;
                    case DONE:
                        symbolColor = colorPrimary;
                        nameColor = colorOnSurface;
                        durationColor = colorOnSurfaceVariant;
                        break;
                    case FAILED:
                        symbolColor = colorError;
                        nameColor = colorOnSurface;
                        durationColor = colorError;
                        break;
                    case SKIPPED:
                        symbolColor = colorOnSurfaceVariant;
                        nameColor = colorOnSurfaceVariant;
                        durationColor = colorOnSurfaceVariant;
                        break;
                    case PENDING:
                    default:
                        symbolColor = colorOnSurfaceVariant;
                        nameColor = colorOnSurfaceVariant;
                        durationColor = colorOnSurfaceVariant;
                        break;
                }
            }

            TextView symbolView = new TextView(this);
            symbolView.setText(getStartupSymbol(step.status));
            symbolView.setTextColor(symbolColor);
            symbolView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            symbolView.setTypeface(Typeface.DEFAULT_BOLD);
            symbolView.setGravity(Gravity.CENTER);
            symbolView.setIncludeFontPadding(false);
            symbolView.setMinWidth(dp(22));
            symbolView.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(symbolView);

            TextView nameView = new TextView(this);
            String label = step.background
                    ? getString(R.string.startup_background_label, step.label)
                    : step.label;
            nameView.setText(label);
            nameView.setTextColor(nameColor);
            nameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            nameView.setMaxLines(2);
            nameView.setEllipsize(TextUtils.TruncateAt.END);
            nameView.setLineSpacing(0f, 1.05f);
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            nameParams.setMarginStart(dp(8));
            nameView.setLayoutParams(nameParams);
            if (isCurrent || step.status == StartupTrace.Status.RUNNING) {
                nameView.setTypeface(Typeface.DEFAULT_BOLD);
            }
            row.addView(nameView);

            TextView durationView = new TextView(this);
            durationView.setText(startupDurationText(trace, step));
            durationView.setTextColor(durationColor);
            durationView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            durationView.setGravity(Gravity.END);
            durationView.setIncludeFontPadding(false);
            durationView.setSingleLine(true);
            LinearLayout.LayoutParams durationParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            durationParams.setMarginStart(dp(10));
            durationView.setLayoutParams(durationParams);
            row.addView(durationView);

            startupLogList.addView(row);
            startupRowDurationViews.put(step.id, durationView);
            if (isCurrent) {
                currentRow = row;
            }
        }
        if (currentRow != null) {
            scrollStartupListTo(currentRow);
        }
    }

    private String startupDurationText(StartupTrace trace, StartupTrace.Step step) {
        if (step.status == StartupTrace.Status.PENDING) {
            return getString(R.string.startup_duration_none);
        }
        return formatDuration(trace.getElapsedMs(step.id));
    }

    private String getStartupSymbol(StartupTrace.Status status) {
        if (status == null) {
            return getString(R.string.startup_symbol_pending);
        }
        switch (status) {
            case RUNNING:
                return getString(R.string.startup_symbol_running);
            case DONE:
                return getString(R.string.startup_symbol_done);
            case FAILED:
                return getString(R.string.startup_symbol_failed);
            case SKIPPED:
                return getString(R.string.startup_symbol_skipped);
            case PENDING:
            default:
                return getString(R.string.startup_symbol_pending);
        }
    }

    private int resolveThemeColor(int attrRes, int fallbackColor) {
        try {
            TypedValue value = new TypedValue();
            if (getTheme() != null && getTheme().resolveAttribute(attrRes, value, true)) {
                if (value.resourceId != 0) {
                    return ContextCompat.getColor(this, value.resourceId);
                }
                return value.data;
            }
        } catch (Throwable ignored) {
        }
        return fallbackColor;
    }

    private void scrollStartupListTo(View row) {
        if (startupLogScroll == null || row == null) {
            return;
        }
        startupLogScroll.post(() -> {
            if (startupLogScroll == null || row.getParent() == null) {
                return;
            }
            int viewport = startupLogScroll.getHeight();
            if (viewport <= 0) {
                return;
            }
            int targetY = row.getTop() - Math.max(0, (viewport - row.getHeight()) / 2);
            startupLogScroll.smoothScrollTo(0, Math.max(0, targetY));
        });
    }

    // ---------------------------------------------------------------------
    // WebViewClient / WebChromeClient
    // ---------------------------------------------------------------------

    private static boolean isGameHost(String host) {
        if (host == null) {
            return false;
        }
        String normalized = host.toLowerCase(Locale.ROOT);
        return normalized.equals("milkywayidle.com")
                || normalized.endsWith(".milkywayidle.com")
                || normalized.equals("milkywayidlecn.com")
                || normalized.endsWith(".milkywayidlecn.com");
    }

    private void openExternally(Uri uri) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "No activity can open external URL: " + uri, e);
            Toast.makeText(this, R.string.no_app_for_link, Toast.LENGTH_SHORT).show();
        }
    }

    private final class MwiWebViewClient extends WebViewClient {

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            super.onPageStarted(view, url, favicon);
            if (view != webView) {
                return;
            }
            pageStartedAtMs = SystemClock.elapsedRealtime();
            // New document: the old scroll position no longer applies. Keep the
            // pulldown disabled until the probe reports the new page's state.
            if (pulldownContainer != null) {
                pulldownContainer.setAtTop(false);
            }
            handleStartupPageStarted(url);
            if (!documentStartSupported && engine != null) {
                try {
                    // Old Android System WebView: inject on every top-frame start
                    // instead of using addDocumentStartJavaScript.
                    engine.injectFallback();
                } catch (Throwable t) {
                    Log.e(TAG, "injectFallback failed", t);
                }
            }
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            if (view != webView) {
                return;
            }
            logStartup("onPageFinished afterPageStart="
                    + formatPageElapsed(elapsedSincePageStartMs()));
            // Only finishes the background page.resources step (and, when the
            // bootstrap dom-ready marker never arrived, acts as the DOM-ready
            // fallback). It never switches to PAGE_READY on its own, never waits for
            // scripts here, and never hides a PAGE_ERROR overlay.
            handleStartupPageFinished(url);
            PagePerf.log(view, "onPageFinished", TAG);
            installAtTopProbe(view);
            installNoTextSelection(view);
        }

        @Override
        public void onPageCommitVisible(WebView view, String url) {
            super.onPageCommitVisible(view, url);
            if (view != webView) {
                return;
            }
            logStartup("onPageCommitVisible afterPageStart="
                    + formatPageElapsed(elapsedSincePageStartMs()));
            // The startup panel may be dismissed before onPageFinished once DOM ready
            // + scripts finish, so the at-top probe must be present from the first
            // visual commit (it is idempotent; onPageFinished re-runs it).
            installAtTopProbe(view);
            // 1.1.6: install the no-text-selection style/listeners as early as
            // the first visual commit; onPageFinished re-runs the idempotent
            // script for good measure.
            installNoTextSelection(view);
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            if (view != webView || request == null || request.getUrl() == null) {
                return false;
            }
            Uri uri = request.getUrl();
            String scheme = uri.getScheme();
            if (scheme != null) {
                scheme = scheme.toLowerCase(Locale.ROOT);
            }
            if ("http".equals(scheme) || "https".equals(scheme)) {
                if (!request.isForMainFrame()) {
                    // Do not send iframe/sub-resource navigations to the browser.
                    return false;
                }
                if (isGameHost(uri.getHost())) {
                    return false; // stay inside the WebView
                }
                openExternally(uri);
                return true;
            }
            if ("about".equals(scheme) || "blob".equals(scheme)
                    || "data".equals(scheme) || "javascript".equals(scheme)) {
                return false;
            }
            if (request.isForMainFrame()) {
                openExternally(uri);
            }
            return true;
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request,
                                    WebResourceError error) {
            if (view != webView || request == null || !request.isForMainFrame()) {
                return;
            }
            Uri uri = request.getUrl();
            if (uri == null) {
                return;
            }
            String scheme = uri.getScheme();
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                return;
            }
            CharSequence descriptionChars = error == null ? null : error.getDescription();
            String description = descriptionChars == null ? "" : descriptionChars.toString();
            if (description.contains("ERR_ABORTED")) {
                Log.w(TAG, "Ignoring aborted main-frame load");
                return;
            }
            int code = error == null ? 0 : error.getErrorCode();
            showPageError(R.string.page_error_title,
                    getString(R.string.page_error_detail, description, code));
        }

        @Override
        public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                        WebResourceResponse errorResponse) {
            if (view != webView || request == null || !request.isForMainFrame()) {
                return;
            }
            int status = errorResponse == null ? 0 : errorResponse.getStatusCode();
            if (status >= 400) {
                showPageError(R.string.page_error_title,
                        getString(R.string.http_error_detail, status));
            }
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            // Never call handler.proceed(): cancel the insecure connection.
            handler.cancel();
            if (view == webView) {
                showPageError(R.string.ssl_error_title, getString(R.string.ssl_error_detail));
            }
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            boolean didCrash = detail != null && detail.didCrash();
            Log.e(TAG, "onRenderProcessGone didCrash=" + didCrash);
            if (view != webView) {
                if (view != null) {
                    try {
                        view.destroy();
                    } catch (Throwable ignored) {
                    }
                }
                return true;
            }
            handleRendererGone(didCrash);
            return true;
        }
    }

    private final class MwiChromeClient extends WebChromeClient {

        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture,
                                      Message resultMsg) {
            if (view != webView || resultMsg == null) {
                return false;
            }
            // Popups (window.open / target=_blank) are created off-screen and
            // their URL is routed to the main WebView (same-site) or the system
            // browser (external).
            final WebView popup = new WebView(MainActivity.this);
            popup.setAlpha(0f);
            webContainer.addView(popup, new FrameLayout.LayoutParams(1, 1));
            WebSettings popupSettings = popup.getSettings();
            popupSettings.setJavaScriptEnabled(true);
            popupSettings.setDomStorageEnabled(true);
            popupSettings.setSupportMultipleWindows(false);
            // Apply the same file/content/mixed-content restrictions as the main view.
            applyWebSecuritySettings(popupSettings);
            popup.setWebViewClient(new WebViewClient() {
                private boolean routed;

                private void route(Uri uri) {
                    if (routed || uri == null) {
                        return;
                    }
                    routed = true;
                    routePopupUrl(uri);
                    popup.post(() -> removeAndDestroyPopup(popup));
                }

                @Override
                public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                    if (request != null) {
                        route(request.getUrl());
                    }
                    return true;
                }

                @Override
                public void onPageStarted(WebView v, String url, Bitmap favicon) {
                    if (url == null || "about:blank".equals(url)) {
                        return;
                    }
                    route(Uri.parse(url));
                }
            });
            WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
            transport.setWebView(popup);
            resultMsg.sendToTarget();
            return true;
        }

        @Override
        public void onCloseWindow(WebView window) {
            if (window != null && window != webView) {
                removeAndDestroyPopup(window);
            }
        }

        private void removeAndDestroyPopup(WebView popup) {
            if (popup == null) {
                return;
            }
            try {
                ViewParent parent = popup.getParent();
                if (parent instanceof ViewGroup) {
                    ((ViewGroup) parent).removeView(popup);
                }
            } catch (Throwable ignored) {
            }
            try {
                popup.destroy();
            } catch (Throwable ignored) {
            }
        }

        private void routePopupUrl(Uri uri) {
            String scheme = uri.getScheme();
            if (scheme != null) {
                scheme = scheme.toLowerCase(Locale.ROOT);
            }
            if (("http".equals(scheme) || "https".equals(scheme))
                    && isGameHost(uri.getHost())) {
                if (webView != null) {
                    webView.loadUrl(uri.toString());
                }
                return;
            }
            if ("about".equals(scheme) || "blob".equals(scheme)
                    || "data".equals(scheme) || "javascript".equals(scheme)) {
                return;
            }
            openExternally(uri);
        }

        @Override
        public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
            if (!isAlive()) {
                result.confirm();
                return true;
            }
            String text = message == null ? "" : message;
            MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(MainActivity.this)
                    .setTitle(R.string.js_dialog_title)
                    .setMessage(text)
                    .setPositiveButton(android.R.string.ok, (dialog, which) -> result.confirm())
                    .setOnCancelListener(dialog -> result.confirm());
            AlertDialog dialog = builder.create();
            dialog.setCanceledOnTouchOutside(true);
            dialog.show();
            return true;
        }

        @Override
        public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
            if (!isAlive()) {
                result.cancel();
                return true;
            }
            String text = message == null ? "" : message;
            MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(MainActivity.this)
                    .setTitle(R.string.js_dialog_title)
                    .setMessage(text)
                    .setPositiveButton(android.R.string.ok, (dialog, which) -> result.confirm())
                    .setNegativeButton(android.R.string.cancel, (dialog, which) -> result.cancel())
                    .setOnCancelListener(dialog -> result.cancel());
            AlertDialog dialog = builder.create();
            dialog.setCanceledOnTouchOutside(false);
            dialog.show();
            return true;
        }

        @Override
        public boolean onJsPrompt(WebView view, String url, String message, String defaultValue,
                                  JsPromptResult result) {
            if (!isAlive()) {
                result.cancel();
                return true;
            }
            View promptView = LayoutInflater.from(MainActivity.this)
                    .inflate(R.layout.dialog_js_prompt, null);
            TextView promptMessage = promptView.findViewById(R.id.prompt_message);
            if (TextUtils.isEmpty(message)) {
                promptMessage.setVisibility(View.GONE);
            } else {
                promptMessage.setVisibility(View.VISIBLE);
                promptMessage.setText(message);
            }
            final TextInputEditText input = promptView.findViewById(R.id.prompt_input);
            input.setText(defaultValue == null ? "" : defaultValue);
            input.setSelection(input.getText() == null ? 0 : input.getText().length());

            MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(MainActivity.this)
                    .setTitle(R.string.js_prompt_title)
                    .setView(promptView)
                    .setPositiveButton(android.R.string.ok,
                            (dialog, which) -> result.confirm(input.getText().toString()))
                    .setNegativeButton(android.R.string.cancel,
                            (dialog, which) -> result.cancel())
                    .setOnCancelListener(dialog -> result.cancel());
            AlertDialog dialog = builder.create();
            dialog.setCanceledOnTouchOutside(false);
            dialog.setOnShowListener(d -> {
                input.requestFocus();
                Window dialogWindow = dialog.getWindow();
                if (dialogWindow != null) {
                    dialogWindow.setSoftInputMode(
                            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
                }
            });
            dialog.show();
            return true;
        }

        @Override
        public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
            if (consoleMessage == null) {
                return true;
            }
            String message = consoleMessage.message();
            String line = consoleMessage.sourceId() + ":" + consoleMessage.lineNumber();
            if (consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                Log.e(TAG, "[console] " + message + " (" + line + ")");
            } else {
                Log.d(TAG, "[console] " + message + " (" + line + ")");
            }
            return true;
        }

        @Override
        public void onPermissionRequest(PermissionRequest request) {
            // The game does not need camera/microphone/etc.
            if (request != null) {
                request.deny();
            }
        }

        @Override
        public void onGeolocationPermissionsShowPrompt(
                String origin, GeolocationPermissions.Callback callback) {
            if (callback != null) {
                callback.invoke(origin, false, false);
            }
        }
    }

    // ---------------------------------------------------------------------
    // Pulldown action area and the "更多" menu
    // ---------------------------------------------------------------------

    private void installAtTopProbe(WebView view) {
        try {
            view.evaluateJavascript(AT_TOP_PROBE_JS, null);
        } catch (Throwable t) {
            Log.w(TAG, "at-top probe injection failed", t);
        }
    }

    /**
     * 1.1.6: disables long-press text selection/copy and the link/image context
     * menu on the game page while keeping inputs/textarea/contenteditable fully
     * editable (and their system selection/paste UI available).
     */
    private void installNoTextSelection(WebView view) {
        try {
            view.evaluateJavascript(NoTextSelectionGuard.INJECTION_JS, null);
        } catch (Throwable t) {
            Log.w(TAG, "long-press guard injection failed", t);
        }
    }

    private void collapsePulldown() {
        if (pulldownContainer != null) {
            pulldownContainer.collapse();
        }
    }

    private void onPulldownReloadClicked() {
        collapsePulldown();
        reloadGame();
    }

    private void onPulldownScriptsClicked() {
        collapsePulldown();
        showScriptsDialog();
    }

    private void onPulldownMoreClicked() {
        // The same three actions live only in the pull-down action area now;
        // "更多" opens the nine-item menu anchored to its round button.
        View anchor = findViewById(R.id.pulldown_more);
        if (anchor == null) {
            return;
        }
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenuInflater().inflate(R.menu.menu_main, popup.getMenu());
        popup.setOnMenuItemClickListener(this::onMoreMenuItemClick);
        popup.show();
    }

    /**
     * Shared handler for the nine "更多" menu items: 检查脚本更新 / 检查应用更新 /
     * 脚本菜单 / 保活状态与电池优化 / 顶部安全区 / 底部安全区 / 下拉触发区 /
     * 退出游戏 / 关于. Selecting any action collapses the action area first
     * (点击动作执行并收起).
     */
    private boolean onMoreMenuItemClick(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_check_updates) {
            collapsePulldown();
            checkUpdatesManually();
            return true;
        }
        if (id == R.id.action_check_app_update) {
            collapsePulldown();
            onCheckAppUpdateClicked();
            return true;
        }
        if (id == R.id.action_script_menu) {
            collapsePulldown();
            showScriptMenuDialog();
            return true;
        }
        if (id == R.id.action_keepalive) {
            collapsePulldown();
            showKeepAliveDialog();
            return true;
        }
        if (id == R.id.action_top_safe_area) {
            collapsePulldown();
            showTopSafeAreaSheet();
            return true;
        }
        if (id == R.id.action_bottom_safe_area) {
            collapsePulldown();
            showBottomSafeAreaSheet();
            return true;
        }
        if (id == R.id.action_pulldown_trigger) {
            collapsePulldown();
            showPulldownTriggerSheet();
            return true;
        }
        if (id == R.id.action_exit) {
            collapsePulldown();
            showExitConfirmDialog();
            return true;
        }
        if (id == R.id.action_about) {
            collapsePulldown();
            showAboutDialog();
            return true;
        }
        return false;
    }

    private void handleBackPressed() {
        if (pulldownContainer != null && pulldownContainer.isExpanded()) {
            // While the pulldown action area is open, Back only collapses it;
            // it must never count towards the double-back explicit exit. The
            // next Back press starts fresh.
            pulldownContainer.collapse();
            lastBackPressedAt = 0;
            return;
        }
        if (scriptDialog != null && scriptDialog.isShowing()) {
            scriptDialog.dismiss();
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (lastBackPressedAt > 0
                && now - lastBackPressedAt <= DOUBLE_BACK_EXIT_INTERVAL_MS) {
            lastBackPressedAt = 0;
            performExplicitExit();
            return;
        }
        lastBackPressedAt = now;
        showMessage(getString(R.string.back_press_exit_hint), Snackbar.LENGTH_SHORT);
    }

    /**
     * User explicitly asked to quit (double back, menu exit, stale exit intent).
     * Turn off page-visibility pinning and let the keepalive service do the
     * actual teardown (stop foreground, release locks, cancel notifications,
     * kill the process).
     */
    private void performExplicitExit() {
        if (webView != null) {
            webView.setKeepVisible(false);
        }
        KeepAliveService.requestExit(this);
    }

    private void showExitConfirmDialog() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.exit_confirm_title)
                .setMessage(R.string.exit_confirm_message)
                .setPositiveButton(R.string.exit_confirm_positive,
                        (dialog, which) -> performExplicitExit())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ---------------------------------------------------------------------
    // Script update results
    // ---------------------------------------------------------------------

    private static int count(List<String> list) {
        return list == null ? 0 : list.size();
    }

    private void maybeCheckUpdatesOnForeground() {
        if (engine == null || rendererLost) {
            return;
        }
        if (uiMode == UiMode.FIRST_FETCH_LOADING || uiMode == UiMode.FIRST_FETCH_FAILED
                || uiMode == UiMode.PAGE_LOADING) {
            return;
        }
        App app = App.from(this);
        if (app.isCheckInFlight() || !app.isForegroundCheckDue()) {
            return;
        }
        // Startup / onResume check, throttled by App to 10 minutes. Updates never
        // reload the WebView automatically: the result only notifies the user.
        app.checkForScriptUpdates(result -> onScriptRefreshResult(result, false));
    }

    /** Called by the periodic service check while the activity is resumed. */
    void onBackgroundRefreshResult(RefreshResult result) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            if (rootView != null) {
                rootView.post(() -> onBackgroundRefreshResult(result));
            }
            return;
        }
        if (!isAlive()) {
            return;
        }
        onScriptRefreshResult(result, false);
    }

    /**
     * Common result handler for the periodic, startup, manual and script-manager
     * version checks (1.2.0). A check only reads source metadata: nothing is
     * downloaded or applied, so there is never a "重新载入" action here. A newer
     * version is only a reminder; App.finishRefresh() posts (and dedupes) the
     * system notification for background checks.
     */
    private void onScriptRefreshResult(RefreshResult result, boolean manual) {
        if (!isAlive()) {
            return;
        }
        boolean dialogOpen = scriptDialog != null && scriptDialog.isShowing();
        if (result == null) {
            if (dialogOpen) {
                if (scriptStatusView != null) {
                    scriptStatusView.setText(R.string.scripts_check_incomplete);
                }
            } else if (manual) {
                showMessage(getString(R.string.scripts_check_incomplete), Snackbar.LENGTH_LONG);
            }
            return;
        }
        int updates = result.availableUpdates == null ? 0 : result.availableUpdates.size();
        int errors = count(result.errors);
        rememberAvailableUpdates(result.availableUpdates);
        if (dialogOpen) {
            renderScriptDialog();
            if (scriptStatusView != null) {
                scriptStatusView.setText(buildRefreshResultStatus(updates, errors));
            }
            return;
        }
        if (manual) {
            if (updates > 0) {
                showMessage(buildRefreshResultStatus(updates, errors), Snackbar.LENGTH_LONG);
            } else if (errors > 0) {
                showMessageWithAction(getString(R.string.scripts_check_errors, errors),
                        Snackbar.LENGTH_LONG,
                        getString(R.string.view_scripts), v -> showScriptsDialog());
            } else {
                showMessage(getString(R.string.scripts_status_up_to_date), Snackbar.LENGTH_SHORT);
            }
        } else if (errors > 0) {
            // Automatic checks: a new-version reminder is handled once per batch
            // as a system notification (App.finishRefresh); only errors surface
            // in-app so repeated checks do not keep interrupting the user.
            showMessageWithAction(getString(R.string.scripts_check_errors, errors),
                    Snackbar.LENGTH_LONG,
                    getString(R.string.view_scripts), v -> showScriptsDialog());
        }
    }

    /** Stores the latest available version per script id for the dialog rows. */
    private void rememberAvailableUpdates(List<AvailableUpdate> updates) {
        availableUpdateVersions.clear();
        if (updates == null) {
            return;
        }
        for (AvailableUpdate update : updates) {
            if (update != null && update.id != null && update.latestVersion != null) {
                availableUpdateVersions.put(update.id, update.latestVersion);
            }
        }
    }

    /**
     * @param updates number of scripts with a newer version available
     * @param errors  number of scripts whose check failed
     */
    private String buildRefreshResultStatus(int updates, int errors) {
        if (updates == 0) {
            return errors > 0
                    ? getString(R.string.scripts_check_errors, errors)
                    : getString(R.string.scripts_status_up_to_date);
        }
        if (errors > 0) {
            return getString(R.string.scripts_status_mixed, updates, errors);
        }
        return getString(R.string.scripts_status_updates_found, updates);
    }

    private void checkUpdatesManually() {
        if (engine == null) {
            showMessage(getString(R.string.engine_init_failed), Snackbar.LENGTH_LONG);
            return;
        }
        Toast.makeText(this, R.string.checking_updates, Toast.LENGTH_SHORT).show();
        App app = App.from(this);
        boolean started = app.checkForScriptUpdates(result -> onScriptRefreshResult(result, true));
        if (!started && !app.isCheckInFlight()) {
            showMessage(getString(R.string.scripts_check_failed_to_start), Snackbar.LENGTH_LONG);
        }
    }

    // ---------------------------------------------------------------------
    // Script manager dialog
    // ---------------------------------------------------------------------

    private void showScriptsDialog() {
        if (engine == null) {
            showMessage(getString(R.string.engine_init_failed), Snackbar.LENGTH_LONG);
            return;
        }
        if (scriptDialog != null && scriptDialog.isShowing()) {
            renderScriptDialog();
            return;
        }
        View content = getLayoutInflater().inflate(R.layout.dialog_scripts, null);
        scriptRowsContainer = content.findViewById(R.id.scripts_container);
        scriptSummaryView = content.findViewById(R.id.scripts_summary);
        scriptStatusView = content.findViewById(R.id.scripts_status);
        scriptsChangedPendingReload = false;

        // A custom dialog (not MaterialAlertDialog): AlertDialogLayout caps the
        // whole custom panel when space runs out (small screens / large font
        // scales / navigation bars), which used to clip the fixed-height list
        // viewport so the last rows could never be scrolled into view. Here the
        // window height is bounded explicitly and the NestedScrollView uses
        // 0dp + weight=1, so the list gets exactly the space left between the
        // header/status above and the pinned action row below.
        final Dialog dialog = new Dialog(this, R.style.Theme_MwiShell_Dialog);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(content);
        dialog.setCanceledOnTouchOutside(true);
        scriptDialog = dialog;

        // Three equal-width, equal-gap action buttons (no ButtonBarLayout).
        content.findViewById(R.id.scripts_btn_reload).setOnClickListener(v -> {
            // Reload applies all pending enable/disable changes.
            scriptsChangedPendingReload = false;
            dialog.dismiss();
            reloadGame();
        });
        content.findViewById(R.id.scripts_btn_close).setOnClickListener(v -> dialog.dismiss());
        content.findViewById(R.id.scripts_btn_check_update)
                .setOnClickListener(v -> checkUpdatesFromScriptDialog());

        dialog.setOnShowListener(d -> {
            Window window = dialog.getWindow();
            if (window != null) {
                DisplayMetrics metrics = getResources().getDisplayMetrics();
                int screenW = metrics.widthPixels;
                int screenH = metrics.heightPixels;
                // Keep the dialog and its pinned buttons above the always
                // visible system navigation bar.
                int usableH = Math.max(dp(320), screenH - Math.max(navBarHeightPx, 0));
                int dialogW = Math.min(screenW - dp(24), dp(600));
                int dialogH = Math.min(usableH - dp(16), (int) (usableH * 0.86f));
                WindowManager.LayoutParams lp = window.getAttributes();
                lp.width = Math.max(dp(240), dialogW);
                lp.height = Math.max(dp(320), dialogH);
                lp.gravity = Gravity.CENTER;
                window.setAttributes(lp);
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }
            renderScriptDialog();
            if (scriptStatusView != null && App.from(this).isCheckInFlight()) {
                scriptStatusView.setText(R.string.scripts_checking);
            }
        });

        dialog.setOnDismissListener(d -> {
            boolean showReloadHint = scriptsChangedPendingReload;
            scriptsChangedPendingReload = false;
            scriptDialog = null;
            scriptRowsContainer = null;
            scriptSummaryView = null;
            scriptStatusView = null;
            if (showReloadHint && isAlive()) {
                showMessageWithAction(getString(R.string.scripts_reload_after_toggle),
                        Snackbar.LENGTH_LONG,
                        getString(R.string.action_reload), v -> reloadGame());
            }
        });

        dialog.show();
    }

    private void checkUpdatesFromScriptDialog() {
        if (engine == null) {
            return;
        }
        if (scriptStatusView != null) {
            scriptStatusView.setText(R.string.scripts_checking);
        }
        App app = App.from(this);
        boolean started = app.checkForScriptUpdates(result -> onScriptRefreshResult(result, true));
        if (!started && !app.isCheckInFlight()) {
            if (scriptStatusView != null) {
                scriptStatusView.setText(R.string.scripts_check_failed_to_start);
            }
        }
    }

    private void renderScriptDialog() {
        if (engine == null || scriptDialog == null || scriptRowsContainer == null) {
            return;
        }
        List<ScriptRecord> records;
        try {
            records = engine.getRecords();
        } catch (Throwable t) {
            Log.w(TAG, "getRecords failed", t);
            records = null;
        }
        scriptRowsContainer.removeAllViews();
        int total = 0;
        int enabled = 0;
        int installed = 0;
        if (records != null) {
            LayoutInflater inflater = getLayoutInflater();
            for (ScriptRecord record : records) {
                if (record == null) {
                    continue;
                }
                total++;
                if (record.enabled) {
                    enabled++;
                }
                if (record.installed) {
                    installed++;
                }
                View row = inflater.inflate(R.layout.item_script, scriptRowsContainer, false);
                bindScriptRow(row, record);
                scriptRowsContainer.addView(row);
            }
        }
        if (total == 0) {
            TextView empty = new TextView(this);
            empty.setText(R.string.scripts_empty);
            empty.setPadding(0, dp(16), 0, dp(16));
            scriptRowsContainer.addView(empty);
        }
        if (scriptSummaryView != null) {
            scriptSummaryView.setText(getString(
                    R.string.scripts_summary, enabled, total, installed));
        }
    }

    private void bindScriptRow(View row, final ScriptRecord record) {
        TextView nameView = row.findViewById(R.id.script_name);
        TextView metaView = row.findViewById(R.id.script_meta);
        TextView sourceView = row.findViewById(R.id.script_source);
        TextView lastCheckedView = row.findViewById(R.id.script_last_checked);
        TextView updateAvailableView = row.findViewById(R.id.script_update_available);
        TextView errorView = row.findViewById(R.id.script_error);
        TextView noticeView = row.findViewById(R.id.script_notice);
        MaterialSwitch enabledSwitch = row.findViewById(R.id.script_switch);

        String displayName = TextUtils.isEmpty(record.name) ? record.id : record.name;
        nameView.setText(displayName == null ? "" : displayName);

        String version = TextUtils.isEmpty(record.version) ? "—" : record.version;
        String meta = getString(R.string.script_version_format, version);
        if (!TextUtils.isEmpty(record.author)) {
            meta = meta + " · " + record.author;
        }
        metaView.setText(meta);

        // 1.2.0: version check result only - show the newer version when known;
        // there is no download/apply action here.
        String latest = record.id == null ? null : availableUpdateVersions.get(record.id);
        if (updateAvailableView != null) {
            if (!TextUtils.isEmpty(latest) && !latest.equals(record.version)) {
                updateAvailableView.setVisibility(View.VISIBLE);
                updateAvailableView.setText(getString(
                        R.string.script_update_available_format, version, latest));
            } else {
                updateAvailableView.setVisibility(View.GONE);
            }
        }

        String source = record.updateUrl;
        if (TextUtils.isEmpty(source)) {
            source = record.downloadUrl;
        }
        sourceView.setText(TextUtils.isEmpty(source)
                ? getString(R.string.script_source_unknown)
                : getString(R.string.script_source_format, source));

        if (record.lastCheckedAt > 0L) {
            String time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(new Date(record.lastCheckedAt));
            lastCheckedView.setText(getString(R.string.script_last_checked_format, time));
        } else {
            lastCheckedView.setText(R.string.script_last_checked_never);
        }

        if (!TextUtils.isEmpty(record.error)) {
            errorView.setVisibility(View.VISIBLE);
            errorView.setText(getString(R.string.script_error_format, record.error));
        } else {
            errorView.setVisibility(View.GONE);
        }

        if (!TextUtils.isEmpty(record.notice)) {
            noticeView.setVisibility(View.VISIBLE);
            noticeView.setText(record.notice);
        } else {
            noticeView.setVisibility(View.GONE);
        }

        enabledSwitch.setChecked(record.enabled);
        enabledSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            try {
                if (engine != null) {
                    engine.setEnabled(record.id, isChecked);
                }
            } catch (Throwable t) {
                Log.w(TAG, "setEnabled failed", t);
            }
            scriptsChangedPendingReload = true;
            updateScriptSummaryOnly();
            if (scriptStatusView != null) {
                scriptStatusView.setText(R.string.scripts_toggle_hint);
            }
        });
        // Defensive: tapping anywhere on the row (name/description) toggles the
        // same switch, so the control is not limited to the small switch thumb.
        // The MaterialSwitch still handles its own taps directly.
        row.setOnClickListener(v -> enabledSwitch.toggle());
        row.setClickable(true);
        row.setFocusable(true);
    }

    private void updateScriptSummaryOnly() {
        if (engine == null || scriptSummaryView == null) {
            return;
        }
        List<ScriptRecord> records;
        try {
            records = engine.getRecords();
        } catch (Throwable t) {
            return;
        }
        int total = 0;
        int enabled = 0;
        int installed = 0;
        if (records != null) {
            for (ScriptRecord record : records) {
                if (record == null) {
                    continue;
                }
                total++;
                if (record.enabled) {
                    enabled++;
                }
                if (record.installed) {
                    installed++;
                }
            }
        }
        scriptSummaryView.setText(getString(R.string.scripts_summary, enabled, total, installed));
    }

    private void dismissScriptDialogQuietly() {
        scriptsChangedPendingReload = false;
        if (scriptDialog != null) {
            try {
                scriptDialog.dismiss();
            } catch (Throwable ignored) {
            }
            scriptDialog = null;
        }
    }

    private void showScriptMenuDialog() {
        final UserscriptEngine currentEngine = engine;
        if (currentEngine == null) {
            showMessage(getString(R.string.script_menu_empty), Snackbar.LENGTH_LONG);
            return;
        }
        List<MenuCommand> commands;
        try {
            commands = currentEngine.getMenuCommands();
        } catch (Throwable t) {
            Log.w(TAG, "getMenuCommands failed", t);
            commands = null;
        }
        if (commands == null || commands.isEmpty()) {
            showMessage(getString(R.string.script_menu_empty), Snackbar.LENGTH_LONG);
            return;
        }
        List<ScriptRecord> records = null;
        try {
            records = currentEngine.getRecords();
        } catch (Throwable ignored) {
        }
        final List<MenuCommand> finalCommands = commands;
        String[] labels = new String[commands.size()];
        for (int i = 0; i < commands.size(); i++) {
            MenuCommand command = commands.get(i);
            String scriptName = null;
            if (command.scriptId != null && records != null) {
                for (ScriptRecord record : records) {
                    if (record != null && command.scriptId.equals(record.id)) {
                        scriptName = record.name;
                        break;
                    }
                }
            }
            String label = command.label == null ? "" : command.label;
            labels[i] = TextUtils.isEmpty(scriptName) ? label : "[" + scriptName + "] " + label;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.script_menu_title)
                .setItems(labels, (dialog, which) -> {
                    MenuCommand command = finalCommands.get(which);
                    try {
                        currentEngine.invokeMenuCommand(command.id);
                    } catch (Throwable t) {
                        Log.e(TAG, "invokeMenuCommand failed", t);
                        showMessage(getString(R.string.script_menu_invoke_failed),
                                Snackbar.LENGTH_LONG);
                    }
                })
                .setNegativeButton(R.string.close, null)
                .show();
    }

    // ---------------------------------------------------------------------
    // Keepalive status / battery optimization / about
    // ---------------------------------------------------------------------

    private boolean isIgnoringBatteryOptimizations() {
        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        return powerManager != null
                && powerManager.isIgnoringBatteryOptimizations(getPackageName());
    }

    // ---------------------------------------------------------------------
    // Adjustable top safe area (1.1.0)
    // ---------------------------------------------------------------------

    /**
     * Auto recommendation in dp: the larger of displayCutout.top and the top
     * rounded-corner radius (API 31+), floored to dp and capped at 120dp. With
     * no info it is 0. The emulator reports cutout top 128px at density 2.625
     * -> 48dp and a 36dp corner, so the recommendation is 48dp.
     */
    private int computeRecommendedTopSafeAreaDp(WindowInsetsCompat insets, int cutoutTopPx) {
        int roundedPx = 0;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                WindowInsets windowInsets = insets.toWindowInsets();
                if (windowInsets != null) {
                    RoundedCorner tl = windowInsets.getRoundedCorner(
                            RoundedCorner.POSITION_TOP_LEFT);
                    RoundedCorner tr = windowInsets.getRoundedCorner(
                            RoundedCorner.POSITION_TOP_RIGHT);
                    if (tl != null) {
                        roundedPx = Math.max(roundedPx, tl.getRadius());
                    }
                    if (tr != null) {
                        roundedPx = Math.max(roundedPx, tr.getRadius());
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "Unable to read top rounded corner insets", t);
            }
        }
        float density = getResources().getDisplayMetrics().density;
        int dp = (int) Math.floor(Math.max(cutoutTopPx, roundedPx) / density);
        return TopSafeAreaSettings.clamp(dp);
    }

    /**
     * Applies the effective top safe area S: a solid #0B1730 pad above the
     * page. S is applied as root top padding (with the cutout left/right and
     * the IME bottom padding), so the WebView starts exactly at y=S and the page
     * height shrinks accordingly. S=0 restores top y=0.
     */
    private void applyTopSafeArea(int dp) {
        currentTopSafeDp = TopSafeAreaSettings.clamp(dp);
        applyRootInsetPadding();
        updatePulldownOpenGap();
    }

    private void applyRootInsetPadding() {
        if (rootView == null) {
            return;
        }
        int topPx = Math.round(currentTopSafeDp
                * getResources().getDisplayMetrics().density);
        bottomInsetPx = computeBottomInsetPx();
        rootView.setPadding(insetLeftPx, topPx, insetRightPx, bottomInsetPx);
    }

    /**
     * Total bottom padding: IME wins when visible, otherwise the effective
     * bottom safe area (which already includes the system navigation bar), at
     * least any bottom cutout. The same px value pushes Snackbars up.
     */
    private int computeBottomInsetPx() {
        float density = getResources().getDisplayMetrics().density;
        int safePx = Math.round(currentBottomSafeDp * density);
        return Math.max(imeBottomPx, Math.max(safePx, cutoutBottomPx));
    }

    /** Open gap = max(164dp, S + 116dp); page translation = gap - S. */
    private void updatePulldownOpenGap() {
        if (pulldownContainer == null) {
            return;
        }
        int gapDp = Math.max(164, currentTopSafeDp + 116);
        int translateDp = Math.max(0, gapDp - currentTopSafeDp);
        pulldownContainer.setOpenTranslatePx(
                translateDp * getResources().getDisplayMetrics().density);
    }

    private void showTopSafeAreaSheet() {
        if (!isAlive()) {
            return;
        }
        if (topSafeSheet != null && topSafeSheet.isShowing()) {
            return;
        }
        topSafeSheet = new TopSafeAreaSheet(this, topSafeAreaSettings, this);
        topSafeSheet.show();
    }

    @Override
    public int getRecommendedTopSafeAreaDp() {
        return recommendedTopSafeDp;
    }

    /** Called live by the sheet: apply immediately and persist. */
    @Override
    public void onTopSafeAreaChanged(int dp, boolean auto) {
        if (auto) {
            topSafeAreaSettings.setAuto(true);
        } else {
            topSafeAreaSettings.setAuto(false);
            topSafeAreaSettings.setManualDp(TopSafeAreaSettings.clamp(dp));
        }
        applyTopSafeArea(topSafeAreaSettings.getEffectiveDp(recommendedTopSafeDp));
    }

    @Override
    public void onTopSafeAreaSheetDismissed() {
        topSafeSheet = null;
    }

    // ---------------------------------------------------------------------
    // Adjustable bottom safe area + always-visible navigation bar (1.1.4)
    // ---------------------------------------------------------------------

    /** Bottom rounded corner radius in px (API 31+), or 0 when unavailable. */
    private int readBottomRoundedCornerPx(WindowInsetsCompat insets) {
        int roundedPx = 0;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                WindowInsets windowInsets = insets.toWindowInsets();
                if (windowInsets != null) {
                    RoundedCorner bl = windowInsets.getRoundedCorner(
                            RoundedCorner.POSITION_BOTTOM_LEFT);
                    RoundedCorner br = windowInsets.getRoundedCorner(
                            RoundedCorner.POSITION_BOTTOM_RIGHT);
                    if (bl != null) {
                        roundedPx = Math.max(roundedPx, bl.getRadius());
                    }
                    if (br != null) {
                        roundedPx = Math.max(roundedPx, br.getRadius());
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "Unable to read bottom rounded corner insets", t);
            }
        }
        return roundedPx;
    }

    /**
     * Applies the effective bottom safe area S_b (dp). It is always at least
     * the live system navigation bar height, so the WebView page can never
     * extend underneath the visible gesture bar / three-button navigation.
     * Root bottom padding becomes max(ime.bottom, S_b px, cutout.bottom).
     * The pulldown open gap and top safe area are unchanged.
     */
    private void applyBottomSafeArea(int dp) {
        currentBottomSafeDp = Math.max(navBarMinDp,
                BottomSafeAreaSettings.clamp(dp));
        applyRootInsetPadding();
        if (currentSnackbar != null && currentSnackbar.isShown()) {
            applySnackbarInsets(currentSnackbar);
        }
    }

    private void showBottomSafeAreaSheet() {
        if (!isAlive()) {
            return;
        }
        if (bottomSafeSheet != null && bottomSafeSheet.isShowing()) {
            return;
        }
        bottomSafeSheet = new BottomSafeAreaSheet(this, bottomSafeAreaSettings, this);
        bottomSafeSheet.show();
    }

    @Override
    public int getRecommendedBottomSafeAreaDp() {
        return recommendedBottomSafeDp;
    }

    @Override
    public int getNavigationBarMinDp() {
        return navBarMinDp;
    }

    @Override
    public boolean isThreeButtonNavigation() {
        try {
            int mode = Settings.Secure.getInt(getContentResolver(), "navigation_mode", -1);
            if (mode >= 0) {
                // 0 = three-button, 1 = two-button (button-like), 2 = gesture.
                return mode != 2;
            }
        } catch (Throwable t) {
            Log.w(TAG, "Unable to read navigation_mode", t);
        }
        return navBarMinDp >= 40;
    }

    /** Called live by the bottom sheet: apply immediately and persist. */
    @Override
    public void onBottomSafeAreaChanged(int dp, boolean auto) {
        if (auto) {
            bottomSafeAreaSettings.setAuto(true);
        } else {
            bottomSafeAreaSettings.setAuto(false);
            bottomSafeAreaSettings.setManualDp(BottomSafeAreaSettings.clamp(dp));
        }
        applyBottomSafeArea(bottomSafeAreaSettings.getEffectiveDp(
                recommendedBottomSafeDp, navBarMinDp));
    }

    @Override
    public void onBottomSafeAreaSheetDismissed() {
        bottomSafeSheet = null;
    }

    // ---------------------------------------------------------------------
    // Configurable top-edge pull-down trigger zone (1.1.4)
    // ---------------------------------------------------------------------

    private void showPulldownTriggerSheet() {
        if (!isAlive()) {
            return;
        }
        if (pulldownTriggerSheet != null && pulldownTriggerSheet.isShowing()) {
            return;
        }
        pulldownTriggerSheet = new PulldownTriggerSheet(
                this, pulldownTriggerSettings, this);
        pulldownTriggerSheet.show();
    }

    /** Called live by the trigger sheet: apply immediately and persist. */
    @Override
    public void onPulldownTriggerChanged(int dp) {
        int value = PulldownTriggerSettings.clamp(dp);
        pulldownTriggerSettings.setHeightDp(value);
        if (pulldownContainer != null) {
            pulldownContainer.setTriggerZoneHeightDp(value);
        }
    }

    @Override
    public void onPulldownTriggerSheetDismissed() {
        pulldownTriggerSheet = null;
    }

    private void showKeepAliveDialog() {
        boolean running = KeepAliveService.isRunning();
        boolean ignoring = isIgnoringBatteryOptimizations();
        boolean notifications = NotificationManagerCompat.from(this).areNotificationsEnabled();

        String message = getString(R.string.keepalive_dialog_message,
                getString(running ? R.string.state_running : R.string.state_not_running),
                getString(running ? R.string.state_held : R.string.state_not_held),
                getString(ignoring ? R.string.state_allowed : R.string.state_restricted),
                getString(notifications ? R.string.state_enabled : R.string.state_disabled));

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this)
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
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "Battery optimization request intent unavailable", e);
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception e2) {
                Log.w(TAG, "Battery optimization settings unavailable", e2);
                openAppDetailsSettings();
            }
        }
    }

    private void openAppDetailsSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "Unable to open app settings", e);
            showMessage(getString(R.string.unable_to_open_settings), Snackbar.LENGTH_LONG);
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (!isAlive()) {
            return;
        }
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        App app = App.from(this);
        if (app.wasNotificationPrompted()) {
            return;
        }
        app.markNotificationPrompted();
        ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.POST_NOTIFICATIONS},
                REQUEST_POST_NOTIFICATIONS);
    }

    private void requestNotificationPermissionAgain() {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_POST_NOTIFICATIONS);
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "Unable to open notification settings", e);
            openAppDetailsSettings();
        }
    }

    private void showAboutDialog() {
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.about_title)
                .setMessage(getString(R.string.about_message, version))
                .setPositiveButton(R.string.close, null)
                .show();
    }

    private void showWebViewUpgradeDialog() {
        if (webViewUpgradeDialogShown || !isAlive()) {
            return;
        }
        webViewUpgradeDialogShown = true;
        new MaterialAlertDialogBuilder(this)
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
                startActivity(market);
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
            startActivity(web);
        } catch (Exception e) {
            Log.w(TAG, "Unable to open WebView update page", e);
            showMessage(getString(R.string.no_app_for_link), Snackbar.LENGTH_LONG);
        }
    }

    // ---------------------------------------------------------------------
    // App self-update (1.4.0): manual check, download, system installer
    // ---------------------------------------------------------------------

    private void onCheckAppUpdateClicked() {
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
    private void handleUpdateOnResume() {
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
            showMessage(getString(R.string.app_update_permission_denied), Snackbar.LENGTH_LONG);
        }
    }

    private boolean canRequestPackageInstalls() {
        return getPackageManager().canRequestPackageInstalls();
    }

    /** Renders the controller's current phase as a dialog; one dialog at a time. */
    private void syncUpdateUi() {
        if (!isAlive() || updateController == null) {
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
                        getString(R.string.app_update_check_failed_message,
                                controller.getErrorMessage()));
                break;
            case DOWNLOADING:
                showDownloadProgressDialog(controller.getManifest());
                break;
            case DOWNLOAD_FAILED:
                showUpdateFailureDialog(AppUpdateController.Phase.DOWNLOAD_FAILED,
                        R.string.app_update_download_failed_title,
                        getString(R.string.app_update_download_failed_message,
                                controller.getErrorMessage()));
                break;
            case INSTALL_FAILED:
                showUpdateFailureDialog(AppUpdateController.Phase.INSTALL_FAILED,
                        R.string.app_update_install_failed_title,
                        getString(R.string.app_update_install_failed_message,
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

    private void dismissUpdateDialog() {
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
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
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
        String message = getString(R.string.app_update_available_message,
                BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE,
                manifest.getVersionName(), manifest.getVersionCode(),
                formatUpdateSize(manifest.getSizeBytes()),
                formatUpdateChangelog(manifest.getChangelog()));
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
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
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.app_update_up_to_date_title)
                .setMessage(getString(R.string.app_update_up_to_date_message,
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

    private void showUpdateFailureDialog(AppUpdateController.Phase phase, int titleRes, String message) {
        AppUpdateController controller = updateController;
        if (controller == null) {
            return;
        }
        long seq = controller.getStateSeq();
        if (isUpdateDialogShowing(phase, seq)) {
            return;
        }
        dismissUpdateDialog();
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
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
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_update_progress, null, false);
        updateProgressMessage = view.findViewById(R.id.update_download_message);
        updateProgressBar = view.findViewById(R.id.update_download_progress);
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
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
        updateProgressMessage.setText(getString(R.string.app_update_downloading_progress,
                manifest.getVersionName(),
                Formatter.formatShortFileSize(this, downloaded),
                Formatter.formatShortFileSize(this, total),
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
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.app_update_ready_title)
                .setMessage(getString(R.string.app_update_ready_message,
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
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Log.w(TAG, "unknown app sources settings unavailable", e);
            controller.clearAwaitingInstallPermission();
            showMessage(getString(R.string.app_update_settings_unavailable), Snackbar.LENGTH_LONG);
        } catch (Exception e) {
            Log.w(TAG, "failed to open unknown app sources settings", e);
            controller.clearAwaitingInstallPermission();
            showMessage(getString(R.string.app_update_settings_unavailable), Snackbar.LENGTH_LONG);
        }
    }

    /** Re-verifies the pending APK off the main thread, then launches the installer. */
    private void verifyAndLaunchInstaller() {
        AppUpdateController controller = updateController;
        if (controller == null || !isAlive()) {
            return;
        }
        controller.verifyPendingForInstall(error -> {
            if (error != null || !isAlive()) {
                return;
            }
            launchSystemInstaller();
        });
    }

    private void launchSystemInstaller() {
        AppUpdateController controller = updateController;
        if (controller == null || !isAlive()) {
            return;
        }
        File apk = controller.getPendingApkFile();
        if (apk == null) {
            controller.reportInstallFailed(getString(R.string.app_update_error_missing_file));
            return;
        }
        Uri uri;
        try {
            uri = FileProvider.getUriForFile(this,
                    BuildConfig.APPLICATION_ID + ".fileprovider", apk);
        } catch (IllegalArgumentException e) {
            Log.w(TAG, "FileProvider uri failed", e);
            controller.reportInstallFailed(getString(R.string.app_update_error_missing_file));
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, ApkInstallVerifier.APK_MIME_TYPE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("apk", uri));
        try {
            dismissUpdateDialog();
            controller.markInstallerLaunched();
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Log.w(TAG, "no system installer available", e);
            controller.reportInstallFailed(getString(R.string.app_update_no_installer));
        } catch (Exception e) {
            Log.w(TAG, "failed to launch system installer", e);
            controller.reportInstallFailed(
                    getString(R.string.app_update_installer_failed, e.getClass().getSimpleName()));
        }
    }

    private String formatUpdateSize(long bytes) {
        return Formatter.formatShortFileSize(this, bytes)
                + "（" + String.format(Locale.CHINA, "%,d", bytes) + " 字节）";
    }

    private String formatUpdateChangelog(String changelog) {
        if (changelog == null || changelog.trim().isEmpty()) {
            return getString(R.string.app_update_changelog_empty);
        }
        return changelog.trim();
    }

    // ---------------------------------------------------------------------
    // Small helpers
    // ---------------------------------------------------------------------

    private boolean isAlive() {
        return !activityDestroying && !isFinishing() && !isDestroyed();
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    private void showMessage(CharSequence text, int duration) {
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

    private void showMessageWithAction(CharSequence text, int duration,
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
    private void applySnackbarInsets(Snackbar snackbar) {
        if (snackbar == null || bottomInsetPx <= 0) {
            return;
        }
        View snackbarView = snackbar.getView();
        ViewGroup.LayoutParams params = snackbarView.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
            margins.bottomMargin = Math.max(margins.bottomMargin, bottomInsetPx);
            snackbarView.setLayoutParams(margins);
        }
    }

    /**
     * Runtime-owned, tiny JS bridge for the at-top scroll probe. Registered as
     * {@code __mwiShellRuntime}. It is separate from the engine's
     * {@code __mwiShellHost} bridge and exposes only one method.
     */
    public final class RuntimeJsBridge {
        @JavascriptInterface
        public void setAtTop(final boolean atTop) {
            mainHandler.post(() -> {
                if (!isAlive() || pulldownContainer == null) {
                    return;
                }
                if (pulldownContainer.isAtTop() != atTop) {
                    Log.d(TAG, "runtime atTop=" + atTop);
                }
                pulldownContainer.setAtTop(atTop);
            });
        }
    }
}
