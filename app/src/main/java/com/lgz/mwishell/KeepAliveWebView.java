package com.lgz.mwishell;

import android.content.Context;
import android.view.View;
import android.webkit.WebView;

/**
 * WebView that keeps its page "visible" to Chromium while the game is meant to
 * keep running in the background.
 *
 * <p>Chromium derives page visibility (and therefore timer throttling and
 * freezing) from the WebView's window visibility. When the user presses Home or
 * the screen turns off, Android delivers {@code onWindowVisibilityChanged(GONE)}
 * and {@code onVisibilityChanged(..., GONE)}. Passing {@link View#VISIBLE} to
 * super instead, while {@link #keepVisible} is true, keeps
 * {@code document.visibilityState} at "visible" and prevents background JS
 * timers from being frozen. This has to be combined with the foreground service
 * and the partial wake lock; neither mechanism alone is sufficient.</p>
 *
 * <p>We deliberately never call {@link WebView#onPause()} or
 * {@link WebView#pauseTimers()}: doing so would pause JS and defeat the goal.
 * {@link #setKeepVisible(boolean)} is only switched off on an explicit user
 * exit, right before the process is torn down.</p>
 */
public final class KeepAliveWebView extends WebView {

    private boolean keepVisible = true;

    public KeepAliveWebView(Context context) {
        super(context);
    }

    public void setKeepVisible(boolean keepVisible) {
        this.keepVisible = keepVisible;
    }

    public boolean isKeepVisible() {
        return keepVisible;
    }

    @Override
    public void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(keepVisible ? View.VISIBLE : visibility);
    }

    @Override
    public void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, keepVisible ? View.VISIBLE : visibility);
    }
}
