package com.lgz.mwishell;

import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Message;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.GeolocationPermissions;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import java.util.Locale;

/**
 * Main WebView chrome client: popup routing, JS alert/confirm/prompt dialogs,
 * console logging and permission/geolocation denial. Extracted unchanged from
 * the former MainActivity inner class.
 */
final class MwiChromeClient extends WebChromeClient {

    private static final String TAG = MainActivity.TAG;

    private final MainActivity activity;

    MwiChromeClient(MainActivity activity) {
        this.activity = activity;
    }

    @Override
    public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture,
                                  Message resultMsg) {
        if (view != activity.webView || resultMsg == null) {
            return false;
        }
        // Popups (window.open / target=_blank) are created off-screen and
        // their URL is routed to the main WebView (same-site) or the system
        // browser (external).
        final WebView popup = new WebView(activity);
        popup.setAlpha(0f);
        activity.webContainer.addView(popup, new FrameLayout.LayoutParams(1, 1));
        WebSettings popupSettings = popup.getSettings();
        popupSettings.setJavaScriptEnabled(true);
        popupSettings.setDomStorageEnabled(true);
        popupSettings.setSupportMultipleWindows(false);
        // Apply the same file/content/mixed-content restrictions as the main view.
        WebViewHost.applyWebSecuritySettings(popupSettings);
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
        if (window != null && window != activity.webView) {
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
                && WebViewHost.isGameHost(uri.getHost())) {
            if (activity.webView != null) {
                activity.webView.loadUrl(uri.toString());
            }
            return;
        }
        if ("about".equals(scheme) || "blob".equals(scheme)
                || "data".equals(scheme) || "javascript".equals(scheme)) {
            return;
        }
        WebViewHost.openExternally(activity, uri);
    }

    @Override
    public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
        if (!activity.isAlive()) {
            result.confirm();
            return true;
        }
        String text = message == null ? "" : message;
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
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
        if (!activity.isAlive()) {
            result.cancel();
            return true;
        }
        String text = message == null ? "" : message;
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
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
        if (!activity.isAlive()) {
            result.cancel();
            return true;
        }
        View promptView = LayoutInflater.from(activity)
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

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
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
