package com.lgz.mwishell.engine;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import com.lgz.mwishell.NotificationHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Headers;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * The synchronous {@code @JavascriptInterface} object exposed to the page as
 * {@code window.__mwiShellHost}. It is the only host API the bootstrap talks to.
 *
 * <p>All methods are called on WebView's JavaBridge thread, so every state container here
 * is thread safe. Script bodies are fetched one script at a time with
 * {@link #getScriptBundle(String)} instead of being bundled into the document-start
 * script.</p>
 */
final class GmBridge {

    static final String TAG = "MWIEngine";
    static final String JS_NAME = "__mwiShellHost";

    private final Context appContext;
    private final WebView webView;
    private final ScriptStore store;
    private final OkHttpClient http;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private volatile boolean closed;
    private volatile PageTraceListener pageTraceListener;

    private final Object menuLock = new Object();
    private final LinkedHashMap<String, MenuCommand> menuCommands = new LinkedHashMap<>();
    private final ConcurrentHashMap<String, String> pageErrors = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ActiveCall> activeCalls = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> bundleCache = new ConcurrentHashMap<>();
    private final Object bundleCacheLock = new Object();
    /** Bumped on every invalidation so an in-flight build cannot write back a stale bundle. */
    private final AtomicLong bundleCacheGeneration = new AtomicLong();

    private static final class ActiveCall {
        final Call call;
        volatile boolean userAborted;

        ActiveCall(Call call) {
            this.call = call;
        }
    }

    GmBridge(Context context, WebView webView, ScriptStore store, OkHttpClient http) {
        this.appContext = context.getApplicationContext();
        this.webView = webView;
        this.store = store;
        this.http = http;
    }

    void close() {
        closed = true;
        clearBundleCache();
        pageTraceListener = null;
        for (ActiveCall a : activeCalls.values()) {
            a.userAborted = true;
            try {
                a.call.cancel();
            } catch (Exception ignored) {
            }
        }
        activeCalls.clear();
        synchronized (menuLock) {
            menuCommands.clear();
        }
        pageErrors.clear();
    }

    void setPageTraceListener(PageTraceListener listener) {
        this.pageTraceListener = listener;
    }

    // ------------------------------------------------------------------ page lifecycle

    /** Called by the bootstrap at every top-frame document start. Old page state is void. */
    @JavascriptInterface
    public void pageBoot() {
        synchronized (menuLock) {
            menuCommands.clear();
        }
        pageErrors.clear();
        Log.i(TAG, "pageBoot");
        notifyPageTrace("-", "pageBoot", "");
    }

    @JavascriptInterface
    public void logScriptEvent(String scriptId, String event, String detail) {
        String line = "scriptEvent " + scriptId + " " + event
                + (detail == null || detail.isEmpty() ? "" : " " + ScriptStore.truncate(detail, 2000));
        Log.i(TAG, line);
        notifyPageTrace(scriptId, event, detail);
    }

    /** Delivers a trace event on the JavaBridge thread; listener failures never escape. */
    private void notifyPageTrace(String scriptId, String event, String detail) {
        if (closed) {
            return;
        }
        PageTraceListener listener = pageTraceListener;
        if (listener == null) {
            return;
        }
        try {
            listener.onPageEvent(scriptId, event, detail);
        } catch (Throwable ignored) {
        }
    }

    @JavascriptInterface
    public void reportError(String scriptId, String message) {
        if (scriptId == null) {
            scriptId = "-";
        }
        String msg = ScriptStore.truncate(message == null ? "" : message, 4000);
        pageErrors.put(scriptId, msg);
        Log.w(TAG, "scriptError " + scriptId + ": " + msg);
    }

    String getPageError(String scriptId) {
        return pageErrors.get(scriptId);
    }

    // ------------------------------------------------------------------ script delivery

    /**
     * Small metadata list for all enabled + installed scripts, in catalog order. This is
     * the only thing the document-start bootstrap reads up front; bodies are pulled later.
     */
    @JavascriptInterface
    public String getScriptIndex() {
        JSONArray arr = new JSONArray();
        try {
            for (ScriptRow r : store.loadEnabledInstalled()) {
                JSONObject o = new JSONObject();
                o.put("id", r.id);
                o.put("name", nz(r.name));
                o.put("version", nz(r.version));
                o.put("description", nz(r.description));
                o.put("author", nz(r.author));
                o.put("namespace", nz(r.namespace));
                o.put("runAt", r.runAt == null ? "document-idle" : r.runAt);
                o.put("grants", new JSONArray(nz(r.grantJson, "[]")));
                o.put("matches", new JSONArray(nz(r.matchJson, "[]")));
                o.put("updateURL", nz(r.updateUrl));
                o.put("downloadURL", nz(r.downloadUrl));
                o.put("icon", nz(r.icon));
                o.put("license", nz(r.license));
                o.put("homepageURL", nz(r.homepage));
                o.put("supportURL", nz(r.supportUrl));
                o.put("metaStr", nz(r.metaText));
                arr.put(o);
            }
        } catch (JSONException e) {
            Log.w(TAG, "getScriptIndex failed", e);
        }
        return arr.toString();
    }

    /**
     * Returns {@code {"code": "...", "requires": [{"url","code"}],
     * "resources": [{"name","url","code"}]}} or {@code {}} when unavailable.
     */
    @JavascriptInterface
    public String getScriptBundle(String scriptId) {
        if (!known(scriptId)) {
            return "{}";
        }
        String cached = bundleCache.get(scriptId);
        if (cached != null) {
            return cached;
        }
        long generation = bundleCacheGeneration.get();
        String bundle = buildScriptBundle(scriptId);
        if (!"{}".equals(bundle)) {
            synchronized (bundleCacheLock) {
                // Skip the write when the cache was invalidated (or the bridge closed)
                // while this bundle was being built.
                if (!closed && generation == bundleCacheGeneration.get()) {
                    bundleCache.putIfAbsent(scriptId, bundle);
                }
            }
        }
        return bundle;
    }

    /**
     * Drops all cached bundles. Called when stored scripts or enabled flags change and on
     * close; bumping the generation keeps an in-flight build from writing a stale bundle
     * back into the cache after the clear.
     */
    void clearBundleCache() {
        synchronized (bundleCacheLock) {
            bundleCacheGeneration.incrementAndGet();
            bundleCache.clear();
        }
    }

    /**
     * Pre-populates the bundle cache for one script without going through the JavaScript
     * bridge. Runs on the engine's prefetch thread and only reads SQLite / fills the cache.
     */
    void warmScriptBundle(String scriptId) {
        if (closed || !known(scriptId)) {
            return;
        }
        getScriptBundle(scriptId);
    }

    private String buildScriptBundle(String scriptId) {
        ScriptRow row;
        try {
            row = store.loadMeta(scriptId);
        } catch (Exception e) {
            Log.w(TAG, "loadMeta failed for " + scriptId, e);
            return "{}";
        }
        if (row == null || !row.installed || !row.enabled) {
            return "{}";
        }
        String code = store.loadCode(scriptId);
        if (code == null) {
            return "{}";
        }
        List<RequireRow> requires = store.loadRequires(scriptId);
        List<ResourceRow> resources = store.loadResources(scriptId);
        StringBuilder sb = new StringBuilder(code.length() + 1024);
        sb.append("{\"code\":").append(JSONObject.quote(code)).append(",\"requires\":[");
        for (int i = 0; i < requires.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            RequireRow q = requires.get(i);
            sb.append("{\"url\":").append(JSONObject.quote(nz(q.url)))
                    .append(",\"code\":").append(JSONObject.quote(nz(q.code))).append('}');
        }
        sb.append("],\"resources\":[");
        for (int i = 0; i < resources.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            ResourceRow q = resources.get(i);
            sb.append("{\"name\":").append(JSONObject.quote(nz(q.name)))
                    .append(",\"url\":").append(JSONObject.quote(nz(q.url)))
                    .append(",\"code\":").append(JSONObject.quote(nz(q.code))).append('}');
        }
        sb.append("]}");
        return sb.toString();
    }

    // ------------------------------------------------------------------ GM storage

    @JavascriptInterface
    public String gmGetValue(String scriptId, String key) {
        if (!known(scriptId) || key == null) {
            return null;
        }
        return store.getValue(scriptId, key);
    }

    @JavascriptInterface
    public String gmGetValues(String scriptId, String keysJson) {
        if (!known(scriptId)) {
            return "{}";
        }
        List<String> keys = null;
        if (keysJson != null) {
            try {
                JSONArray a = new JSONArray(keysJson);
                keys = new ArrayList<>(a.length());
                for (int i = 0; i < a.length(); i++) {
                    keys.add(a.optString(i));
                }
            } catch (JSONException e) {
                return "{}";
            }
        }
        Map<String, String> values = store.getValues(scriptId, keys);
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        boolean first = true;
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append(JSONObject.quote(e.getKey())).append(':').append(e.getValue());
        }
        sb.append('}');
        return sb.toString();
    }

    @JavascriptInterface
    public void gmSetValue(String scriptId, String key, String jsonValue) {
        if (!known(scriptId) || key == null) {
            return;
        }
        List<String[]> pairs = new ArrayList<>(1);
        pairs.add(new String[]{key, jsonValue == null ? "null" : jsonValue});
        store.putValues(scriptId, pairs);
    }

    /** {@code itemsJson} is a JSON array of {@code [key, rawJsonValue]} pairs. */
    @JavascriptInterface
    public void gmSetValues(String scriptId, String itemsJson) {
        if (!known(scriptId) || itemsJson == null) {
            return;
        }
        try {
            JSONArray arr = new JSONArray(itemsJson);
            List<String[]> pairs = new ArrayList<>(arr.length());
            for (int i = 0; i < arr.length(); i++) {
                JSONArray p = arr.optJSONArray(i);
                if (p == null || p.length() < 2) {
                    continue;
                }
                String k = p.optString(0, null);
                if (k == null) {
                    continue;
                }
                String v = p.optString(1, "null");
                if (v == null || v.isEmpty()) {
                    v = "null";
                }
                pairs.add(new String[]{k, v});
            }
            store.putValues(scriptId, pairs);
        } catch (JSONException e) {
            Log.w(TAG, "gmSetValues bad payload", e);
        }
    }

    @JavascriptInterface
    public void gmDeleteValue(String scriptId, String key) {
        if (known(scriptId) && key != null) {
            store.deleteValue(scriptId, key);
        }
    }

    @JavascriptInterface
    public void gmDeleteValues(String scriptId, String keysJson) {
        if (!known(scriptId) || keysJson == null) {
            return;
        }
        try {
            JSONArray a = new JSONArray(keysJson);
            List<String> keys = new ArrayList<>(a.length());
            for (int i = 0; i < a.length(); i++) {
                keys.add(a.optString(i));
            }
            store.deleteValues(scriptId, keys);
        } catch (JSONException e) {
            Log.w(TAG, "gmDeleteValues bad payload", e);
        }
    }

    @JavascriptInterface
    public String gmListValues(String scriptId) {
        if (!known(scriptId)) {
            return "[]";
        }
        return new JSONArray(store.listKeys(scriptId)).toString();
    }

    // ------------------------------------------------------------------ menu / notifications

    @JavascriptInterface
    public void gmRegisterMenuCommand(String scriptId, String commandId, String label) {
        if (!known(scriptId) || commandId == null) {
            return;
        }
        synchronized (menuLock) {
            menuCommands.put(commandId, new MenuCommand(commandId, scriptId,
                    label == null ? "" : label));
        }
        Log.i(TAG, "menuRegister " + scriptId + " " + commandId + " " + label);
    }

    @JavascriptInterface
    public void gmUnregisterMenuCommand(String scriptId, String commandId) {
        if (commandId == null) {
            return;
        }
        synchronized (menuLock) {
            MenuCommand cur = menuCommands.get(commandId);
            if (cur != null && (scriptId == null || scriptId.equals(cur.scriptId))) {
                menuCommands.remove(commandId);
            }
        }
    }

    List<MenuCommand> getMenuCommands() {
        synchronized (menuLock) {
            return new ArrayList<>(menuCommands.values());
        }
    }

    @JavascriptInterface
    public void gmNotification(String scriptId, String title, String text) {
        try {
            NotificationHelper.showScriptNotification(appContext, scriptId == null ? "" : scriptId,
                    title == null ? "" : title, text == null ? "" : text);
        } catch (Throwable t) {
            Log.w(TAG, "gmNotification failed", t);
        }
    }

    @JavascriptInterface
    public void gmOpenInTab(String url) {
        if (url == null) {
            return;
        }
        final String u = url.trim();
        if (!(u.startsWith("https://") || u.startsWith("http://"))) {
            Log.w(TAG, "gmOpenInTab blocked scheme: " + u);
            return;
        }
        mainHandler.post(() -> {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(u));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                appContext.startActivity(i);
            } catch (Exception e) {
                Log.w(TAG, "gmOpenInTab failed: " + u, e);
            }
        });
    }

    @JavascriptInterface
    public void gmSetClipboard(String text) {
        final String value = text == null ? "" : text;
        mainHandler.post(() -> {
            try {
                ClipboardManager cm = (ClipboardManager) appContext
                        .getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("userscript", value));
                }
            } catch (Exception e) {
                Log.w(TAG, "gmSetClipboard failed", e);
            }
        });
    }

    // ------------------------------------------------------------------ GM_xmlhttpRequest

    @JavascriptInterface
    public void gmHttpRequest(String requestId, String detailsJson) {
        if (closed || requestId == null) {
            return;
        }
        try {
            JSONObject d = new JSONObject(detailsJson == null ? "{}" : detailsJson);
            String urlStr = d.optString("url", "");
            HttpUrl url = HttpUrl.parse(urlStr);
            if (url == null) {
                throw new IllegalArgumentException("invalid url: " + urlStr);
            }
            String method = d.optString("method", "GET").toUpperCase(Locale.ROOT);
            boolean anonymous = d.optBoolean("anonymous", false);
            Headers.Builder hb = new Headers.Builder();
            JSONObject headers = d.optJSONObject("headers");
            boolean hasCookieHeader = false;
            if (headers != null) {
                for (Iterator<String> it = headers.keys(); it.hasNext(); ) {
                    String k = it.next();
                    Object hv = headers.opt(k);
                    if (hv instanceof JSONArray) {
                        JSONArray a = (JSONArray) hv;
                        for (int i = 0; i < a.length(); i++) {
                            hb.add(k, a.optString(i));
                            if ("cookie".equalsIgnoreCase(k)) {
                                hasCookieHeader = true;
                            }
                        }
                    } else if (hv != null) {
                        hb.add(k, String.valueOf(hv));
                        if ("cookie".equalsIgnoreCase(k)) {
                            hasCookieHeader = true;
                        }
                    }
                }
            }
            if (!anonymous && !hasCookieHeader) {
                try {
                    String cookie = CookieManager.getInstance().getCookie(url.toString());
                    if (cookie != null && !cookie.isEmpty()) {
                        hb.add("Cookie", cookie);
                    }
                } catch (Exception e) {
                    Log.w(TAG, "cookie lookup failed", e);
                }
            }
            RequestBody body = buildBody(d.optJSONObject("body"), hb);
            if (body == null && requiresBody(method)) {
                body = RequestBody.create(new byte[0], null);
            }
            if (body != null && ("GET".equals(method) || "HEAD".equals(method))) {
                // OkHttp refuses a body on GET/HEAD; userscript authors sometimes pass one.
                body = null;
            }
            Request.Builder rb = new Request.Builder().url(url).headers(hb.build());
            rb.method(method, body);
            Call call = http.newCall(rb.build());
            long timeout = d.optLong("timeout", 0L);
            if (timeout > 0) {
                call.timeout().timeout(timeout, TimeUnit.MILLISECONDS);
            }
            ActiveCall holder = new ActiveCall(call);
            activeCalls.put(requestId, holder);
            final String responseType = d.optString("responseType", "text");
            call.enqueue(new Callback() {
                @Override
                public void onFailure(Call c, java.io.IOException e) {
                    activeCalls.remove(requestId);
                    boolean aborted = holder.userAborted;
                    boolean timedOut = !aborted
                            && (e instanceof InterruptedIOException || e instanceof SocketTimeoutException);
                    JSONObject out = new JSONObject();
                    try {
                        out.put("error", e.getClass().getSimpleName()
                                + (e.getMessage() == null ? "" : ": " + e.getMessage()));
                        out.put("aborted", aborted);
                        out.put("timedOut", timedOut);
                        out.put("finalUrl", url.toString());
                    } catch (JSONException ignored) {
                    }
                    sendHttpResult(requestId, out.toString());
                }

                @Override
                public void onResponse(Call c, Response response) {
                    activeCalls.remove(requestId);
                    try (Response r = response) {
                        ResponseBody b = r.body();
                        byte[] bytes = b == null ? new byte[0] : b.bytes();
                        JSONObject out = new JSONObject();
                        Charset cs = StandardCharsets.UTF_8;
                        MediaType mt = b == null ? null : b.contentType();
                        if (mt != null && mt.charset() != null) {
                            cs = mt.charset();
                        }
                        out.put("status", r.code());
                        out.put("statusText", r.message());
                        out.put("finalUrl", r.request().url().toString());
                        out.put("headers", headersToString(r.headers()));
                        if ("arraybuffer".equals(responseType) || "blob".equals(responseType)) {
                            out.put("bodyBase64", Base64.encodeToString(bytes, Base64.NO_WRAP));
                        } else {
                            out.put("bodyText", new String(bytes, cs));
                        }
                        try {
                            for (String ck : r.headers("Set-Cookie")) {
                                CookieManager.getInstance().setCookie(
                                        r.request().url().toString(), ck);
                            }
                        } catch (Exception ignored) {
                        }
                        sendHttpResult(requestId, out.toString());
                    } catch (Throwable t) {
                        JSONObject out = new JSONObject();
                        try {
                            out.put("error", "response failed: " + t);
                            out.put("aborted", false);
                            out.put("timedOut", false);
                        } catch (JSONException ignored) {
                        }
                        sendHttpResult(requestId, out.toString());
                    }
                }
            });
        } catch (Exception e) {
            Log.w(TAG, "gmHttpRequest failed", e);
            JSONObject out = new JSONObject();
            try {
                out.put("error", e.getClass().getSimpleName()
                        + (e.getMessage() == null ? "" : ": " + e.getMessage()));
                out.put("aborted", false);
                out.put("timedOut", false);
            } catch (JSONException ignored) {
            }
            sendHttpResult(requestId, out.toString());
        }
    }

    @JavascriptInterface
    public void gmHttpAbort(String requestId) {
        if (requestId == null) {
            return;
        }
        ActiveCall a = activeCalls.remove(requestId);
        if (a != null) {
            a.userAborted = true;
            try {
                a.call.cancel();
            } catch (Exception ignored) {
            }
        }
    }

    private void sendHttpResult(String requestId, String json) {
        mainHandler.post(() -> {
            if (closed) {
                return;
            }
            String js = "(function(){try{var s=window.__mwiShell;"
                    + "if(s&&s.httpResult)s.httpResult(" + JSONObject.quote(requestId) + ","
                    + JSONObject.quote(json) + ");}catch(e){}})()";
            try {
                webView.evaluateJavascript(js, null);
            } catch (Exception e) {
                Log.w(TAG, "evaluateJavascript(httpResult) failed", e);
            }
        });
    }

    private RequestBody buildBody(JSONObject body, Headers.Builder hb) throws JSONException {
        if (body == null) {
            return null;
        }
        String kind = body.optString("kind", "text");
        String contentType = null;
        for (String name : hb.build().names()) {
            if ("content-type".equalsIgnoreCase(name)) {
                contentType = hb.build().get(name);
            }
        }
        if ("text".equals(kind)) {
            String text = body.optString("text", "");
            MediaType mt = contentType == null ? null : MediaType.parse(contentType);
            return RequestBody.create(text, mt);
        }
        if ("base64".equals(kind)) {
            byte[] bytes = Base64.decode(body.optString("base64", ""), Base64.DEFAULT);
            MediaType mt = contentType == null ? null : MediaType.parse(contentType);
            return RequestBody.create(bytes, mt);
        }
        if ("form".equals(kind)) {
            MultipartBody.Builder mb = new MultipartBody.Builder().setType(MultipartBody.FORM);
            JSONArray parts = body.optJSONArray("parts");
            if (parts != null) {
                for (int i = 0; i < parts.length(); i++) {
                    JSONArray p = parts.optJSONArray(i);
                    if (p == null || p.length() < 2) {
                        continue;
                    }
                    String name = p.optString(0, "");
                    String text = p.isNull(1) ? null : p.optString(1, null);
                    if (text != null) {
                        mb.addFormDataPart(name, text);
                    } else {
                        String filename = p.isNull(2) ? "blob" : p.optString(2, "blob");
                        String type = p.isNull(3) ? null : p.optString(3, null);
                        byte[] bytes = Base64.decode(p.optString(4, ""), Base64.DEFAULT);
                        MediaType mt = type == null || type.isEmpty() ? null : MediaType.parse(type);
                        mb.addFormDataPart(name, filename, RequestBody.create(bytes, mt));
                    }
                }
            }
            return mb.build();
        }
        return null;
    }

    private static boolean requiresBody(String method) {
        switch (method) {
            case "POST":
            case "PUT":
            case "PATCH":
            case "PROPPATCH":
            case "REPORT":
                return true;
            default:
                return false;
        }
    }

    private static String headersToString(Headers headers) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < headers.size(); i++) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(headers.name(i)).append(": ").append(headers.value(i));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ helpers

    private static boolean known(String scriptId) {
        return scriptId != null && ScriptCatalog.byId(scriptId) != null;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String nz(String s, String fallback) {
        return s == null || s.isEmpty() ? fallback : s;
    }
}
