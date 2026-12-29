package com.lgz.mwishell.engine;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.WebView;

import androidx.webkit.ScriptHandler;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

/**
 * Entry point for the userscript engine. Runtime owns one instance per WebView and calls
 * {@link #install()} (main thread) before the WebView's first {@code loadUrl()}.
 *
 * <p>Only a small bootstrap is registered with
 * {@link WebViewCompat#addDocumentStartJavaScript(WebView, String, java.util.Set)}. The
 * bootstrap calls the synchronous {@code __mwiShellHost} JavaScript interface to obtain the
 * enabled-script index and then each script body in turn. Script bodies never pass through
 * the document-start script argument.</p>
 *
 * <p>1.2.0: the six scripts and their {@code @require} bodies are bundled in
 * {@code assets/scripts/} and seeded into the SQLite store from the constructor
 * ({@link #seedBuiltins()}), so the app works offline on first start. The app itself
 * never checks or downloads script updates; the scripts' own in-page update checks
 * (GM_info.updateURL / downloadURL) keep working.</p>
 */
public final class UserscriptEngine {

    private static final String TAG = GmBridge.TAG;
    private static final String BOOTSTRAP_ASSET = "mwi-bootstrap.js";

    /**
     * Serial prefetch of script bundles so the synchronous document-start bootstrap reads
     * already-built JSON from {@link GmBridge}'s cache instead of SQLite.
     */
    private static final ExecutorService BUNDLE_PREFETCH_EXECUTOR =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "mwi-bundle-prefetch");
                t.setDaemon(true);
                return t;
            });

    private final Context appContext;
    private final WebView webView;
    private final ScriptStore store;
    private final GmBridge bridge;
    private final OkHttpClient http;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private volatile boolean closed;
    private boolean bridgeInstalled;
    private ScriptHandler docStartHandler;
    private volatile String bootstrap;
    /** Last seed failure summary (null when the bundled scripts are all in place). */
    private volatile String seedError;

    public UserscriptEngine(Context context, WebView webView) {
        if (context == null || webView == null) {
            throw new NullPointerException("context and webView are required");
        }
        this.appContext = context.getApplicationContext();
        this.webView = webView;
        this.store = ScriptStore.get(appContext);
        this.store.ensureCatalog(ScriptCatalog.SOURCES);
        this.http = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .build();
        this.bridge = new GmBridge(appContext, webView, store, http);
        // 1.2.0: the scripts are bundled in the APK. Seed them synchronously so
        // hasInstalledScripts()/hasReadyScripts() are already true before install()/loadUrl.
        seedBuiltins();
    }

    // ------------------------------------------------------------------ builtin seed

    /**
     * Ensures the six scripts bundled in {@code assets/scripts/} are installed in the
     * SQLite store (offline). This already happens in the constructor; the method is
     * exposed for a retry after a failed seed and is idempotent.
     *
     * <p>If the SHA-256 fingerprint of the bundled bundle (script + requires) differs from
     * what is stored, the bundled code/meta/requires replace the stored ones. The
     * {@code enabled} flag, script order and all GM values are preserved.</p>
     *
     * @return true when all six bundled scripts are installed after this call.
     */
    public boolean seedBuiltins() {
        try {
            BuiltinSeeder.Result r = BuiltinSeeder.seed(
                    ScriptCatalog.SOURCES, this::readAssetText, store);
            if (!r.written.isEmpty()) {
                Log.i(TAG, "seed builtins written=" + r.written + " unchanged=" + r.unchanged);
            }
            if (!r.errors.isEmpty()) {
                seedError = r.summary();
                Log.w(TAG, "seed builtins failed: " + seedError);
                bridge.clearBundleCache();
                return false;
            }
            seedError = null;
            bridge.clearBundleCache();
            scheduleBundlePrefetch();
            return true;
        } catch (Throwable t) {
            seedError = ErrorText.describe(t);
            Log.w(TAG, "seed builtins threw", t);
            bridge.clearBundleCache();
            return false;
        }
    }

    /** Last seed failure summary, or null when seeding succeeded. */
    public String getSeedError() {
        return seedError;
    }

    private String readAssetText(String assetPath) throws IOException {
        try (InputStream in = appContext.getAssets().open(assetPath)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    // ------------------------------------------------------------------ bundle prefetch

    /**
     * Schedules a cold-cache prefetch of all enabled + installed script bundles. Runs on
     * a single daemon thread; the task checks {@link #closed} between scripts and never
     * lets an exception escape.
     */
    private void scheduleBundlePrefetch() {
        if (closed) {
            return;
        }
        try {
            BUNDLE_PREFETCH_EXECUTOR.execute(this::prefetchBundles);
        } catch (RejectedExecutionException e) {
            Log.w(TAG, "bundle prefetch submit failed", e);
        }
    }

    private void prefetchBundles() {
        if (closed) {
            return;
        }
        List<ScriptRow> rows;
        try {
            rows = store.loadEnabledInstalled();
            // Stable sort: document-start scripts first (the bootstrap runs those
            // synchronously at document start), catalog order within each run-at group.
            Collections.sort(rows, (a, b) -> Integer.compare(
                    runAtPriority(a.runAt), runAtPriority(b.runAt)));
        } catch (Throwable t) {
            Log.w(TAG, "bundle prefetch: loading script list failed", t);
            return;
        }
        for (ScriptRow r : rows) {
            if (closed) {
                return;
            }
            try {
                bridge.warmScriptBundle(r.id);
            } catch (Throwable t) {
                Log.w(TAG, "bundle prefetch failed for " + r.id, t);
            }
        }
    }

    /** Bootstrap execution order; unknown run-at values behave like document-idle. */
    private static int runAtPriority(String runAt) {
        if (runAt == null) {
            return 3;
        }
        switch (runAt) {
            case "document-start":
                return 0;
            case "document-body":
                return 1;
            case "document-end":
                return 2;
            default:
                return 3;
        }
    }

    // ------------------------------------------------------------------ install / inject

    /**
     * Registers the JS bridge and the document-start bootstrap. Must be called on the main
     * thread before the WebView loads its first URL.
     *
     * @return true when DOCUMENT_START_SCRIPT is supported and the bootstrap was
     *         registered. false means the caller should call {@link #injectFallback()} from
     *         {@code onPageStarted} instead.
     */
    public boolean install() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            throw new IllegalStateException("install() must be called on the main thread");
        }
        if (closed) {
            return false;
        }
        if (!bridgeInstalled) {
            webView.addJavascriptInterface(bridge, GmBridge.JS_NAME);
            bridgeInstalled = true;
        }
        boolean supported = isDocumentStartSupported();
        if (!supported) {
            return false;
        }
        if (docStartHandler == null) {
            String js = bootstrapJs();
            if (js == null) {
                return false;
            }
            try {
                docStartHandler = WebViewCompat.addDocumentStartJavaScript(
                        webView, js, Collections.singleton("*"));
            } catch (Throwable t) {
                Log.w(TAG, "addDocumentStartJavaScript failed", t);
                return false;
            }
        }
        return true;
    }

    public boolean isDocumentStartSupported() {
        try {
            return WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Fallback for WebViews without DOCUMENT_START_SCRIPT: runtime calls this from
     * {@code onPageStarted}. The bootstrap itself is idempotent per document, so a
     * duplicate injection is harmless.
     */
    public void injectFallback() {
        if (closed) {
            return;
        }
        final String js = bootstrapJs();
        if (js == null) {
            return;
        }
        Runnable r = () -> {
            if (closed) {
                return;
            }
            try {
                webView.evaluateJavascript(js, null);
            } catch (Throwable t) {
                Log.w(TAG, "injectFallback evaluateJavascript failed", t);
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
        } else {
            mainHandler.post(r);
        }
    }

    private String bootstrapJs() {
        String b = bootstrap;
        if (b != null) {
            return b;
        }
        synchronized (this) {
            if (bootstrap != null) {
                return bootstrap;
            }
            try {
                bootstrap = readAssetText(BOOTSTRAP_ASSET);
                return bootstrap;
            } catch (IOException e) {
                Log.e(TAG, "bootstrap asset " + BOOTSTRAP_ASSET + " missing", e);
                return null;
            }
        }
    }

    // ------------------------------------------------------------------ state

    public boolean hasInstalledScripts() {
        return store.hasInstalled();
    }

    public boolean hasReadyScripts() {
        return store.hasReady();
    }

    public List<ScriptRecord> getRecords() {
        Map<String, ScriptRow> rows = new HashMap<>();
        try {
            for (ScriptRow r : store.loadAllMeta()) {
                rows.put(r.id, r);
            }
        } catch (Throwable t) {
            Log.w(TAG, "getRecords: loading rows failed", t);
        }
        List<ScriptRecord> out = new ArrayList<>(ScriptCatalog.SOURCES.size());
        for (ScriptCatalog.Source s : ScriptCatalog.SOURCES) {
            ScriptRow r = rows.get(s.id);
            ScriptRecord rec = new ScriptRecord();
            rec.id = s.id;
            rec.name = r != null && notEmpty(r.name) ? r.name : s.name;
            rec.version = r != null && r.version != null ? r.version : "";
            rec.description = r != null && r.description != null ? r.description : "";
            rec.author = r != null && r.author != null ? r.author : "";
            rec.runAt = r != null && notEmpty(r.runAt) ? r.runAt : ScriptCatalog.DEFAULT_RUN_AT;
            rec.notice = s.notice;
            rec.error = r != null ? r.error : null;
            String pageError = bridge.getPageError(s.id);
            if (notEmpty(pageError)) {
                rec.error = notEmpty(rec.error) ? rec.error + " | " + pageError : pageError;
            }
            rec.updateUrl = r != null && notEmpty(r.updateUrl) ? r.updateUrl : s.updateUrl;
            rec.downloadUrl = r != null && notEmpty(r.downloadUrl) ? r.downloadUrl : s.downloadUrl;
            rec.enabled = r == null || r.enabled;
            rec.installed = r != null && r.installed;
            out.add(rec);
        }
        return out;
    }

    public void setEnabled(String id, boolean enabled) {
        if (ScriptCatalog.byId(id) == null) {
            return;
        }
        store.setEnabled(id, enabled);
        bridge.clearBundleCache();
        scheduleBundlePrefetch();
        Log.i(TAG, "setEnabled " + id + "=" + enabled);
    }

    public List<MenuCommand> getMenuCommands() {
        return bridge.getMenuCommands();
    }

    /**
     * Observes page lifecycle and per-script trace events (called on WebView's JavaBridge
     * thread). May be set at any time after construction; {@code null} clears it.
     */
    public void setPageTraceListener(PageTraceListener listener) {
        bridge.setPageTraceListener(closed ? null : listener);
    }

    public void invokeMenuCommand(String commandId) {
        if (commandId == null || closed) {
            return;
        }
        final String js = "(function(){try{var s=window.__mwiShell;"
                + "if(s&&s.runMenuCommand)s.runMenuCommand(" + JSONObject.quote(commandId)
                + ");}catch(e){}})()";
        Runnable r = () -> {
            if (closed) {
                return;
            }
            try {
                webView.evaluateJavascript(js, null);
            } catch (Throwable t) {
                Log.w(TAG, "invokeMenuCommand failed", t);
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
        } else {
            mainHandler.post(r);
        }
    }

    /**
     * Optional cleanup for a WebView that is about to be destroyed. Safe to omit: the
     * engine has no static instance state (the SQLite store is shared by design).
     */
    public void shutdown() {
        closed = true;
        bridge.close();
        Runnable r = () -> {
            try {
                if (docStartHandler != null) {
                    docStartHandler.remove();
                }
            } catch (Throwable ignored) {
            }
            try {
                webView.removeJavascriptInterface(GmBridge.JS_NAME);
            } catch (Throwable ignored) {
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
        } else {
            mainHandler.post(r);
        }
    }

    private static boolean notEmpty(String s) {
        return s != null && !s.isEmpty();
    }
}
