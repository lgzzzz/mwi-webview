package com.lgz.mwishell.engine;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.WebView;

import androidx.webkit.ScriptHandler;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;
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

    private final Context appContext;
    private final WebView webView;
    private final ScriptStore store;
    private final GmBridge bridge;
    private final OkHttpClient http;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Object refreshLock = new Object();
    private PendingRefresh pendingRefresh;

    private volatile boolean closed;
    private boolean bridgeInstalled;
    private ScriptHandler docStartHandler;
    private volatile String bootstrap;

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
        this.bridge = new GmBridge(appContext, webView, store, http);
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
            try (InputStream in = appContext.getAssets().open(BOOTSTRAP_ASSET)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    out.write(buf, 0, n);
                }
                bootstrap = new String(out.toByteArray(), StandardCharsets.UTF_8);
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
        Map<String, ScriptStore.Row> rows = new HashMap<>();
        try {
            for (ScriptStore.Row r : store.loadAllMeta()) {
                rows.put(r.id, r);
            }
        } catch (Throwable t) {
            Log.w(TAG, "getRecords: loading rows failed", t);
        }
        List<ScriptRecord> out = new ArrayList<>(ScriptCatalog.SOURCES.size());
        for (ScriptCatalog.Source s : ScriptCatalog.SOURCES) {
            ScriptStore.Row r = rows.get(s.id);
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
        Log.i(TAG, "setEnabled " + id + "=" + enabled);
    }

    public List<MenuCommand> getMenuCommands() {
        return bridge.getMenuCommands();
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
     * Pulls metadata (when {@code checkUpdates}) and installs missing / upgraded scripts in
     * the background. The callback is always invoked on the main thread. Concurrent calls
     * are coalesced into the in-flight run and receive the same result. Failures are
     * reported in {@link RefreshResult#errors}; this method never throws to the caller.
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
        RefreshResult result = new RefreshResult();
        try {
            doRefresh(job.checkUpdates, result);
        } catch (Throwable t) {
            Log.w(TAG, "refresh failed", t);
            result.errors.add("刷新失败: " + describe(t));
        }
        try {
            result.ready = store.countReady();
        } catch (Throwable t) {
            Log.w(TAG, "countReady failed", t);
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

    private void doRefresh(boolean checkUpdates, RefreshResult result) {
        List<ScriptStore.Row> rows = store.loadAllMeta();
        Map<String, ScriptStore.Row> byId = new HashMap<>();
        for (ScriptStore.Row r : rows) {
            byId.put(r.id, r);
        }
        for (int i = 0; i < ScriptCatalog.SOURCES.size(); i++) {
            ScriptCatalog.Source src = ScriptCatalog.SOURCES.get(i);
            ScriptStore.Row cur = byId.get(src.id);
            boolean wasInstalled = cur != null && cur.installed;
            long now = System.currentTimeMillis();
            String label = cur != null && notEmpty(cur.name) ? cur.name : src.name;
            if (wasInstalled && !checkUpdates) {
                continue;
            }
            try {
                String metaUrl = cur != null && notEmpty(cur.updateUrl) ? cur.updateUrl : src.updateUrl;
                String metaText = httpGet(metaUrl);
                ScriptMeta meta = MetaParser.parse(metaText);
                String followUpdate = notEmpty(meta.updateUrl) ? meta.updateUrl : metaUrl;
                String followDownload = notEmpty(meta.downloadUrl)
                        ? meta.downloadUrl
                        : (cur != null && notEmpty(cur.downloadUrl) ? cur.downloadUrl : src.downloadUrl);
                boolean need = !wasInstalled
                        || VersionComparator.compare(meta.version, cur.version) > 0;
                if (!need) {
                    store.recordCheck(src.id, now, null, followUpdate, followDownload);
                    Log.i(TAG, "check " + src.id + " up-to-date v" + cur.version);
                    continue;
                }
                String code = httpGet(followDownload);
                ScriptMeta codeMeta = MetaParser.parse(code);
                if (wasInstalled && VersionComparator.compare(codeMeta.version, cur.version) <= 0) {
                    // The download endpoint did not return anything newer; keep what we have.
                    store.recordCheck(src.id, now, null, followUpdate, followDownload);
                    Log.i(TAG, "check " + src.id + " download not newer (v" + codeMeta.version
                            + " <= v" + cur.version + "), keeping installed copy");
                    continue;
                }
                List<ScriptStore.RequireRow> requires = new ArrayList<>();
                for (RequireSpec spec : codeMeta.requires) {
                    String reqCode = httpGet(spec.url);
                    if (spec.sha256Base64 != null
                            && !HashUtil.verifySha256Base64(
                            reqCode.getBytes(StandardCharsets.UTF_8), spec.sha256Base64)) {
                        throw new IOException("@require SHA-256 校验失败: " + spec.url);
                    }
                    requires.add(new ScriptStore.RequireRow(spec.url, reqCode));
                }
                ScriptStore.Row nr = new ScriptStore.Row();
                nr.id = src.id;
                nr.ord = cur != null ? cur.ord : i;
                nr.name = codeMeta.name;
                nr.version = codeMeta.version;
                nr.description = codeMeta.description;
                nr.author = codeMeta.author;
                nr.namespace = codeMeta.namespace;
                nr.runAt = codeMeta.runAt;
                nr.icon = codeMeta.icon;
                nr.license = codeMeta.license;
                nr.homepage = codeMeta.homepage;
                nr.supportUrl = codeMeta.supportUrl;
                nr.updateUrl = notEmpty(codeMeta.updateUrl) ? codeMeta.updateUrl : followUpdate;
                nr.downloadUrl = notEmpty(codeMeta.downloadUrl) ? codeMeta.downloadUrl : followDownload;
                nr.grantJson = toJsonArray(codeMeta.grants);
                nr.matchJson = toJsonArray(codeMeta.matches);
                nr.metaText = codeMeta.metaText;
                nr.code = code;
                nr.lastCheckedAt = now;
                store.saveInstalled(nr, requires);
                String display = notEmpty(codeMeta.name) ? codeMeta.name : label;
                if (wasInstalled) {
                    result.updated.add(display);
                } else {
                    result.installed.add(display);
                }
                Log.i(TAG, (wasInstalled ? "upgraded " : "installed ") + src.id
                        + " v" + codeMeta.version + " requires=" + requires.size());
            } catch (Throwable t) {
                String msg = describe(t);
                result.errors.add(label + ": " + msg);
                Log.w(TAG, "refresh-failed " + src.id + ": " + msg, t);
                try {
                    store.recordCheck(src.id, now, msg, null, null);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private String httpGet(String url) throws IOException {
        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "*/*")
                .build();
        try (Response resp = http.newCall(request).execute()) {
            if (!resp.isSuccessful()) {
                throw new IOException("HTTP " + resp.code()
                        + (resp.message() == null || resp.message().isEmpty()
                        ? "" : " " + resp.message()));
            }
            ResponseBody body = resp.body();
            if (body == null) {
                return "";
            }
            return body.string();
        }
    }

    private static String toJsonArray(List<String> values) {
        JSONArray arr = new JSONArray();
        for (String v : values) {
            arr.put(v);
        }
        return arr.toString();
    }

    private static String describe(Throwable t) {
        String m = t.getMessage();
        String cls = t.getClass().getSimpleName();
        if (m == null || m.isEmpty()) {
            return cls;
        }
        if (t instanceof IllegalArgumentException) {
            return m;
        }
        return m + " (" + cls + ")";
    }

    private static boolean notEmpty(String s) {
        return s != null && !s.isEmpty();
    }
}
