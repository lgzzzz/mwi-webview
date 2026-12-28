package com.lgz.mwishell.engine;

/**
 * Receives page lifecycle and per-script trace events from the engine.
 *
 * <p>Callbacks run synchronously on WebView's JavaBridge thread. Implementations must be
 * fast and must not block or call back into the WebView.</p>
 */
public interface PageTraceListener {
    void onPageEvent(String scriptId, String event, String detail);
}
