package com.lgz.mwishell;

import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.SystemClock;
import android.util.Log;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.Locale;

/**
 * Main WebView client: startup page-round hooks, at-top probe / no-text-selection
 * injection, external-link routing, page error layers and renderer recovery.
 * Extracted unchanged from the former MainActivity inner class.
 */
final class MwiWebViewClient extends WebViewClient {

    private static final String TAG = MainActivity.TAG;

    private final MainActivity activity;

    MwiWebViewClient(MainActivity activity) {
        this.activity = activity;
    }

    @Override
    public void onPageStarted(WebView view, String url, Bitmap favicon) {
        super.onPageStarted(view, url, favicon);
        if (view != activity.webView) {
            return;
        }
        activity.startup.pageStartedAtMs = SystemClock.elapsedRealtime();
        // New document: the old scroll position no longer applies. Keep the
        // pulldown disabled until the probe reports the new page's state.
        if (activity.pulldownContainer != null) {
            activity.pulldownContainer.setAtTop(false);
        }
        activity.startupPageController.handleStartupPageStarted(url);
        if (!activity.documentStartSupported && activity.engine != null) {
            try {
                // Old Android System WebView: inject on every top-frame start
                // instead of using addDocumentStartJavaScript.
                activity.engine.injectFallback();
            } catch (Throwable t) {
                Log.e(TAG, "injectFallback failed", t);
            }
        }
    }

    @Override
    public void onPageFinished(WebView view, String url) {
        super.onPageFinished(view, url);
        if (view != activity.webView) {
            return;
        }
        StartupCoordinator.logStartup("onPageFinished afterPageStart="
                + StartupCoordinator.formatPageElapsed(
                        activity.startup.elapsedSincePageStartMs()));
        // Only finishes the background page.resources step (and, when the
        // bootstrap dom-ready marker never arrived, acts as the DOM-ready
        // fallback). It never switches to PAGE_READY on its own, never waits for
        // scripts here, and never hides a PAGE_ERROR overlay.
        activity.startupPageController.handleStartupPageFinished(url);
        PagePerf.log(view, "onPageFinished", TAG);
        WebViewHost.installAtTopProbe(view);
        WebViewHost.installNoTextSelection(view);
    }

    @Override
    public void onPageCommitVisible(WebView view, String url) {
        super.onPageCommitVisible(view, url);
        if (view != activity.webView) {
            return;
        }
        StartupCoordinator.logStartup("onPageCommitVisible afterPageStart="
                + StartupCoordinator.formatPageElapsed(
                        activity.startup.elapsedSincePageStartMs()));
        // The startup panel may be dismissed before onPageFinished once DOM ready
        // + scripts finish, so the at-top probe must be present from the first
        // visual commit (it is idempotent; onPageFinished re-runs it).
        WebViewHost.installAtTopProbe(view);
        // 1.1.6: install the no-text-selection style/listeners as early as
        // the first visual commit; onPageFinished re-runs the idempotent
        // script for good measure.
        WebViewHost.installNoTextSelection(view);
    }

    @Override
    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
        if (view != activity.webView || request == null || request.getUrl() == null) {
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
            if (WebViewHost.isGameHost(uri.getHost())) {
                return false; // stay inside the WebView
            }
            WebViewHost.openExternally(activity, uri);
            return true;
        }
        if ("about".equals(scheme) || "blob".equals(scheme)
                || "data".equals(scheme) || "javascript".equals(scheme)) {
            return false;
        }
        if (request.isForMainFrame()) {
            WebViewHost.openExternally(activity, uri);
        }
        return true;
    }

    @Override
    public void onReceivedError(WebView view, WebResourceRequest request,
                                WebResourceError error) {
        if (view != activity.webView || request == null || !request.isForMainFrame()) {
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
        activity.pageFlow.showPageError(R.string.page_error_title,
                activity.getString(R.string.page_error_detail, description, code));
    }

    @Override
    public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                    WebResourceResponse errorResponse) {
        if (view != activity.webView || request == null || !request.isForMainFrame()) {
            return;
        }
        int status = errorResponse == null ? 0 : errorResponse.getStatusCode();
        if (status >= 400) {
            activity.pageFlow.showPageError(R.string.page_error_title,
                    activity.getString(R.string.http_error_detail, status));
        }
    }

    @Override
    public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
        // Never call handler.proceed(): cancel the insecure connection.
        handler.cancel();
        if (view == activity.webView) {
            activity.pageFlow.showPageError(R.string.ssl_error_title,
                    activity.getString(R.string.ssl_error_detail));
        }
    }

    @Override
    public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
        boolean didCrash = detail != null && detail.didCrash();
        Log.e(TAG, "onRenderProcessGone didCrash=" + didCrash);
        if (view != activity.webView) {
            if (view != null) {
                try {
                    view.destroy();
                } catch (Throwable ignored) {
                }
            }
            return true;
        }
        activity.webHost.handleRendererGone(didCrash);
        return true;
    }
}
