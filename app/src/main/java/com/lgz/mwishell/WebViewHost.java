package com.lgz.mwishell;

import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.lgz.mwishell.engine.UserscriptEngine;
import com.lgz.mwishell.startuplog.StartupLogUploader;

import java.util.Locale;

/**
 * Hosts the WebView + UserscriptEngine lifecycle: creation and configuration,
 * security settings, teardown, renderer-crash rebuild, the at-top scroll probe
 * (with its runtime-only JS bridge) and external-link routing. Extracted
 * unchanged from MainActivity.
 */
final class WebViewHost {

    private static final String TAG = MainActivity.TAG;
    private static final long RENDERER_REBUILD_DELAY_MS = 800L;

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

    private final MainActivity activity;
    private final RuntimeJsBridge runtimeJsBridge;
    private final Runnable rebuildRunnable = new Runnable() {
        @Override
        public void run() {
            rebuildWebViewAndLoad();
        }
    };

    WebViewHost(MainActivity activity) {
        this.activity = activity;
        this.runtimeJsBridge = new RuntimeJsBridge(activity);
    }

    void createWebViewAndEngine() {
        StartupCoordinator startup = activity.startup;
        StartupTrace trace = startup.startupTrace;
        if (trace == null || trace.isCompleted()) {
            trace = startup.startNewStartupTrace(StartupLogUploader.REASON_RESTART);
        }

        StartupCoordinator.defineStartupStep(trace, "webview.create",
                activity.getString(R.string.startup_step_webview_create), false);
        trace.startStep("webview.create");
        StartupCoordinator.logStartup("start webview.create");
        activity.startupPanel.refreshStartupUi();

        KeepAliveWebView view = new KeepAliveWebView(activity);
        view.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TypedValue background = new TypedValue();
        if (activity.getTheme().resolveAttribute(
                com.google.android.material.R.attr.colorSurface, background, true)) {
            view.setBackgroundColor(background.data);
        } else {
            view.setBackgroundColor(Color.TRANSPARENT);
        }
        configureWebView(view);
        // Runtime-owned tiny bridge for the at-top scroll probe. Registered
        // before any loadUrl; the engine separately registers __mwiShellHost.
        view.addJavascriptInterface(runtimeJsBridge, JS_BRIDGE_NAME);
        activity.webContainer.addView(view, 0);
        activity.webView = view;
        view.setKeepVisible(true);
        activity.documentStartSupported = true;
        trace.finishStep("webview.create", StartupTrace.Status.DONE, null);
        StartupCoordinator.logStartup("done webview.create elapsed="
                + StartupCoordinator.formatDuration(trace.getElapsedMs("webview.create")));
        activity.startupPanel.refreshStartupUi();

        StartupCoordinator.defineStartupStep(trace, "scripts.seed",
                activity.getString(R.string.startup_step_scripts_seed), false);
        StartupCoordinator.defineStartupStep(trace, "scripts.install",
                activity.getString(R.string.startup_step_scripts_install), false);
        trace.startStep("scripts.seed");
        StartupCoordinator.logStartup("start scripts.seed");
        activity.startupPanel.refreshStartupUi();

        try {
            activity.engine = new UserscriptEngine(activity.getApplicationContext(), view);
            startup.installPageTraceListener(activity.engine, trace);
            boolean seededOk = startup.engineHasInstalledScripts(activity.engine);
            if (seededOk) {
                int installedCount = startup.countInstalledScripts();
                trace.finishStep("scripts.seed", StartupTrace.Status.DONE,
                        activity.getString(R.string.startup_detail_seed_ok, installedCount));
                StartupCoordinator.logStartup("done scripts.seed elapsed="
                        + StartupCoordinator.formatDuration(trace.getElapsedMs("scripts.seed"))
                        + " installed=" + installedCount);
            } else {
                String seedError = startup.engineSeedError(activity.engine);
                if (TextUtils.isEmpty(seedError)) {
                    seedError = activity.getString(R.string.startup_detail_seed_failed_default);
                }
                trace.finishStep("scripts.seed", StartupTrace.Status.FAILED,
                        StartupCoordinator.truncateDetail(seedError));
                StartupCoordinator.logStartup("fail scripts.seed elapsed="
                        + StartupCoordinator.formatDuration(trace.getElapsedMs("scripts.seed"))
                        + " detail=" + StartupCoordinator.truncateDetail(seedError));
            }
            activity.startupPanel.refreshStartupUi();

            trace.startStep("scripts.install");
            StartupCoordinator.logStartup("start scripts.install");
            activity.startupPanel.refreshStartupUi();
            // install() must run before the first loadUrl: it registers the
            // @JavascriptInterface bridge and the document-start bootstrap.
            activity.documentStartSupported = activity.engine.install();
            trace.finishStep("scripts.install", StartupTrace.Status.DONE,
                    activity.documentStartSupported
                            ? activity.getString(R.string.startup_detail_install_ok)
                            : activity.getString(R.string.startup_detail_install_fallback));
            StartupCoordinator.logStartup("done scripts.install elapsed="
                    + StartupCoordinator.formatDuration(trace.getElapsedMs("scripts.install"))
                    + " documentStart=" + activity.documentStartSupported);
            activity.startupPanel.refreshStartupUi();
        } catch (Throwable t) {
            Log.e(TAG, "UserscriptEngine initialization failed", t);
            activity.documentStartSupported = false;
            if (activity.engine != null) {
                StartupTrace.Step seedStep = trace.getStep("scripts.seed");
                if (seedStep != null && !StartupCoordinator.isTerminal(seedStep.status)) {
                    trace.finishStep("scripts.seed", StartupTrace.Status.FAILED,
                            StartupCoordinator.truncateDetail(t.getMessage() != null
                                    ? t.getMessage()
                                    : activity.getString(R.string.startup_detail_install_failed)));
                    StartupCoordinator.logStartup("fail scripts.seed elapsed="
                            + StartupCoordinator.formatDuration(trace.getElapsedMs("scripts.seed")));
                }
                startup.finishStartupStep(trace, "scripts.install", StartupTrace.Status.FAILED,
                        StartupCoordinator.truncateDetail(t.getMessage() != null
                                ? t.getMessage()
                                : activity.getString(R.string.startup_detail_install_failed)));
                try {
                    activity.engine.shutdown();
                } catch (Throwable ignored) {
                }
                activity.engine = null;
            } else {
                startup.finishStartupStep(trace, "scripts.seed", StartupTrace.Status.FAILED,
                        StartupCoordinator.truncateDetail(t.getMessage() != null
                                ? t.getMessage()
                                : activity.getString(R.string.startup_detail_install_failed)));
                startup.skipStartupStep(trace, "scripts.install",
                        activity.getString(R.string.startup_detail_install_failed));
            }
        }
        App.from(activity).setEngine(activity.engine);

        if (activity.engine != null && !activity.documentStartSupported) {
            activity.webViewWarning.setVisibility(View.VISIBLE);
            activity.rootView.post(activity.systemDialogs::showWebViewUpgradeDialog);
        } else {
            activity.webViewWarning.setVisibility(View.GONE);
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
        view.setWebViewClient(new MwiWebViewClient(activity));
        view.setWebChromeClient(new MwiChromeClient(activity));
    }

    /** Security settings shared by the main WebView and transient popup WebViews. */
    static void applyWebSecuritySettings(WebSettings settings) {
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    }

    /** Tear down the current WebView + engine (before a rebuild or activity teardown). */
    void destroyWebViewAndEngine() {
        if (activity.pulldownContainer != null) {
            activity.pulldownContainer.setAtTop(false);
        }
        UserscriptEngine oldEngine = activity.engine;
        activity.engine = null;
        App app = App.from(activity);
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
        KeepAliveWebView oldView = activity.webView;
        activity.webView = null;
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
    void rebuildWebViewAndLoad() {
        cancelPendingRebuild();
        if (!activity.isAlive()) {
            return;
        }
        Log.i(TAG, "Rebuilding WebView and UserscriptEngine");
        activity.scriptManager.dismissScriptDialogQuietly();
        destroyWebViewAndEngine();
        activity.startup.startNewStartupTrace(StartupLogUploader.REASON_RENDERER_REBUILD);
        createWebViewAndEngine();
        activity.rendererLost = false;
        activity.pageFlow.loadGameUrl();
    }

    void handleRendererGone(boolean didCrash) {
        Log.e(TAG, "Renderer process gone (didCrash=" + didCrash + "); scheduling rebuild");
        activity.rendererLost = true;
        activity.errorTitleView.setText(R.string.renderer_crashed_title);
        activity.errorDetailView.setText(R.string.renderer_crashed_detail);
        activity.errorRetryAction = this::rebuildWebViewAndLoad;
        activity.startupPageController.onStartupPageFailed(
                activity.getString(R.string.startup_detail_renderer_crashed));
        activity.pageFlow.setUiMode(MainActivity.UiMode.PAGE_ERROR);
        if (activity.rootView != null) {
            activity.rootView.removeCallbacks(rebuildRunnable);
            // Briefly show the error layer (with "重试") before auto-recovering.
            activity.rootView.postDelayed(rebuildRunnable, RENDERER_REBUILD_DELAY_MS);
        }
    }

    /** Cancels a pending delayed renderer rebuild (activity teardown / manual rebuild). */
    void cancelPendingRebuild() {
        if (activity.rootView != null) {
            activity.rootView.removeCallbacks(rebuildRunnable);
        }
    }

    static void installAtTopProbe(WebView view) {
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
    static void installNoTextSelection(WebView view) {
        try {
            view.evaluateJavascript(NoTextSelectionGuard.INJECTION_JS, null);
        } catch (Throwable t) {
            Log.w(TAG, "long-press guard injection failed", t);
        }
    }

    static boolean isGameHost(String host) {
        if (host == null) {
            return false;
        }
        String normalized = host.toLowerCase(Locale.ROOT);
        return normalized.equals("milkywayidle.com")
                || normalized.endsWith(".milkywayidle.com")
                || normalized.equals("milkywayidlecn.com")
                || normalized.endsWith(".milkywayidlecn.com");
    }

    static void openExternally(MainActivity activity, Uri uri) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "No activity can open external URL: " + uri, e);
            Toast.makeText(activity, R.string.no_app_for_link, Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Runtime-owned, tiny JS bridge for the at-top scroll probe. Registered as
     * {@code __mwiShellRuntime}. It is separate from the engine's
     * {@code __mwiShellHost} bridge and exposes only one method.
     */
    static final class RuntimeJsBridge {
        private final MainActivity activity;

        RuntimeJsBridge(MainActivity activity) {
            this.activity = activity;
        }

        @JavascriptInterface
        public void setAtTop(final boolean atTop) {
            activity.mainHandler.post(() -> {
                if (!activity.isAlive() || activity.pulldownContainer == null) {
                    return;
                }
                if (activity.pulldownContainer.isAtTop() != atTop) {
                    Log.d(TAG, "runtime atTop=" + atTop);
                }
                activity.pulldownContainer.setAtTop(atTop);
            });
        }
    }
}
