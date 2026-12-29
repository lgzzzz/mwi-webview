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
import java.util.function.Consumer;

import okhttp3.Dispatcher;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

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
 * ({@link #seedBuiltins()}), so the app works offline on first start. {@link #refresh}
 * only checks source metadata and reports newer versions through
 * {@link RefreshResult#availableUpdates}; it never downloads or applies script code.</p>
 */
public final class UserscriptEngine {

    private static final String TAG = GmBridge.TAG;
    private static final String BOOTSTRAP_ASSET = "mwi-bootstrap.js";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/120.0.0.0 Mobile Safari/537.36 MWI-Shell/1.0.0";

    /**
     * All refreshes are serialized so two engine instances (or a double tap) cannot
     * interleave writes to the same SQLite rows.
     */
    private static final ExecutorService REFRESH_EXECUTOR =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "mwi-userscript-refresh");
                t.setDaemon(true);
                return t;
            });

    /** Deadline for one metadata check round (six @updateURL requests in parallel). */
    private static final long META_CHECK_DEADLINE_MS = 10_000L;

    /**
     * Workers for the parallel metadata check. Shared and never shut down; the refresh
     * round itself is still serialized on {@link #REFRESH_EXECUTOR}.
     */
    private static final ExecutorService META_FETCH_EXECUTOR =
            Executors.newFixedThreadPool(6, r -> {
                Thread t = new Thread(r, "mwi-meta-fetch");
                t.setDaemon(true);
                return t;
            });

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
    /** Dedicated client for metadata checks; short timeouts, separate dispatcher. */
    private final OkHttpClient metaHttp;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Object refreshLock = new Object();
    private PendingRefresh pendingRefresh;

    private volatile boolean closed;
    private boolean bridgeInstalled;
    private ScriptHandler docStartHandler;
    private volatile String bootstrap;
    /** Last seed failure summary (null when the bundled scripts are all in place). */
    private volatile String seedError;

    private static final class PendingRefresh {
        final boolean checkUpdates;
        final List<Consumer<RefreshResult>> callbacks = new ArrayList<>();

        PendingRefresh(boolean checkUpdates, Consumer<RefreshResult> cb) {
            this.checkUpdates = checkUpdates;
            this.callbacks.add(cb);
        }
    }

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
        // The shared http client above stays untouched for GM_xmlhttpRequest; metadata
        // checks get their own dispatcher and tight per-call timeouts.
        this.metaHttp = http.newBuilder()
                .dispatcher(new Dispatcher())
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .writeTimeout(4, TimeUnit.SECONDS)
                .callTimeout(8, TimeUnit.SECONDS)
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
            rec.lastCheckedAt = r != null ? r.lastCheckedAt : 0L;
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

    // ------------------------------------------------------------------ refresh

    /**
     * Checks source metadata in the background (1.2.0: notification-only).
     *
     * <p>With {@code checkUpdates == true} each source's {@code @updateURL} is fetched and
     * its {@code @version} compared with the bundled/installed version. Newer versions are
     * reported in {@link RefreshResult#availableUpdates}; {@link RefreshResult#updated}
     * and {@link RefreshResult#installed} always stay empty. No script body or
     * {@code @require} is downloaded and no installed script is modified. With
     * {@code checkUpdates == false} no network request is made; the result only carries
     * the current {@code ready} count.</p>
     *
     * <p>The callback is always invoked on the main thread. Concurrent calls are coalesced
     * into the in-flight run and receive the same result. Failures are reported in
     * {@link RefreshResult#errors}; this method never throws to the caller.</p>
     */
    public void refresh(boolean checkUpdates, Consumer<RefreshResult> cb) {
        if (cb == null) {
            throw new NullPointerException("callback");
        }
        PendingRefresh job;
        synchronized (refreshLock) {
            if (pendingRefresh != null) {
                pendingRefresh.callbacks.add(cb);
                return;
            }
            job = new PendingRefresh(checkUpdates, cb);
            pendingRefresh = job;
        }
        try {
            REFRESH_EXECUTOR.execute(() -> runRefresh(job));
        } catch (RejectedExecutionException e) {
            synchronized (refreshLock) {
                if (pendingRefresh == job) {
                    pendingRefresh = null;
                }
            }
            RefreshResult rr = new RefreshResult();
            rr.errors.add("刷新任务提交失败: " + e);
            deliver(job, rr);
        }
    }

    private void runRefresh(PendingRefresh job) {
        RefreshResult result;
        try {
            // 1.2.0: metadata-only check. MetaUpdateChecker has no save-install path and
            // never fetches the @downloadURL / @require endpoints. The six metadata
            // requests run in parallel on META_FETCH_EXECUTOR within a 10s round deadline;
            // the refresh round itself stays serialized on REFRESH_EXECUTOR.
            result = MetaUpdateChecker.check(job.checkUpdates, store, this::httpGetMeta,
                    META_FETCH_EXECUTOR, META_CHECK_DEADLINE_MS);
        } catch (Throwable t) {
            Log.w(TAG, "refresh failed", t);
            result = new RefreshResult();
            result.errors.add("刷新失败: " + ErrorText.describe(t));
            try {
                result.ready = store.countReady();
            } catch (Throwable ignored) {
            }
        }
        if (!result.availableUpdates.isEmpty()) {
            for (AvailableUpdate u : result.availableUpdates) {
                Log.i(TAG, "update-available " + u);
            }
        }
        deliver(job, result);
    }

    private void deliver(PendingRefresh job, RefreshResult result) {
        final List<Consumer<RefreshResult>> callbacks;
        synchronized (refreshLock) {
            if (pendingRefresh == job) {
                pendingRefresh = null;
            }
            callbacks = new ArrayList<>(job.callbacks);
        }
        mainHandler.post(() -> {
            for (Consumer<RefreshResult> cb : callbacks) {
                try {
                    cb.accept(result);
                } catch (Throwable t) {
                    Log.w(TAG, "refresh callback threw", t);
                }
            }
        });
    }

    /**
     * Fetches one script metadata document for the update check using the dedicated
     * {@link #metaHttp} client. Logs host, elapsed time and outcome; the full URL (which
     * may carry a query string) is never logged.
     */
    private String httpGetMeta(String url) throws IOException {
        long startedAt = System.nanoTime();
        HttpUrl httpUrl = HttpUrl.parse(url);
        // Log only the host: metadata URLs may carry a query string, never log the full URL.
        String host = httpUrl == null ? "?" : httpUrl.host();
        if (httpUrl == null) {
            IOException e = new IOException("invalid url");
            Log.w(TAG, "meta fetch failed host=" + host
                    + " elapsedMs=" + elapsedMs(startedAt)
                    + " error=" + ErrorText.describe(e));
            throw e;
        }
        try {
            Request request = new Request.Builder()
                    .url(httpUrl)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "*/*")
                    .build();
            try (Response resp = metaHttp.newCall(request).execute()) {
                if (!resp.isSuccessful()) {
                    throw new IOException("HTTP " + resp.code()
                            + (resp.message() == null || resp.message().isEmpty()
                            ? "" : " " + resp.message()));
                }
                ResponseBody body = resp.body();
                String text = body == null ? "" : body.string();
                Log.i(TAG, "meta fetch ok host=" + host
                        + " elapsedMs=" + elapsedMs(startedAt));
                return text;
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "meta fetch failed host=" + host
                    + " elapsedMs=" + elapsedMs(startedAt)
                    + " error=" + ErrorText.describe(e));
            throw e;
        }
    }

    private static long elapsedMs(long startedNanos) {
        return (System.nanoTime() - startedNanos) / 1_000_000L;
    }

    private static boolean notEmpty(String s) {
        return s != null && !s.isEmpty();
    }
}
