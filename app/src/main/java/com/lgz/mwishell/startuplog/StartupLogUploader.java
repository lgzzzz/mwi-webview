package com.lgz.mwishell.startuplog;

import com.lgz.mwishell.StartupTrace;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Uploads startup trace snapshots to the remote log service without blocking startup.
 *
 * <p>Every request is self-contained (session metadata plus a full trace snapshot),
 * so a failed or coalesced request never loses the latest state. One daemon worker
 * sends events serially, keeps at most one pending snapshot per session and retries
 * transient failures a bounded number of times. The upload token only ever travels
 * in the Authorization header and is never logged.</p>
 */
public final class StartupLogUploader {

    public static final String REASON_COLD_START = "cold_start";
    public static final String REASON_ACTIVITY_RECREATED = "activity_recreated";
    public static final String REASON_RELOAD = "reload";
    public static final String REASON_RENDERER_REBUILD = "renderer_rebuild";
    public static final String REASON_RESTART = "restart";

    /** Upper bound on sessions tracked by one uploader (one app process). */
    static final int MAX_SESSIONS = 64;

    /** Delays before retries 1..4: five attempts in total. */
    private static final long[] DEFAULT_RETRY_DELAYS_MS = {500L, 1000L, 2000L, 4000L};

    private static final MediaType JSON_MEDIA_TYPE =
            MediaType.parse("application/json; charset=utf-8");

    /** Receives non-sensitive warning text; implementations must not throw. */
    public interface Reporter {
        void onWarning(String message);
    }

    /** Device fields included with every event for the remote viewer. */
    public static final class DeviceInfo {
        public final String manufacturer;
        public final String model;
        public final String androidRelease;
        public final int sdkInt;

        public DeviceInfo(String manufacturer, String model, String androidRelease, int sdkInt) {
            this.manufacturer = manufacturer;
            this.model = model;
            this.androidRelease = androidRelease;
            this.sdkInt = sdkInt;
        }
    }

    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    interface WallClock {
        long nowMs();
    }

    private static final class Session {
        final String sessionId = UUID.randomUUID().toString();
        final StartupTrace trace;
        final String reason;
        final long startedAtEpochMs;
        StartupTrace.Listener listener;
        StartupTrace.Snapshot latest;
        long latestRevision = -1L;
        long nextSeq;
        boolean dirty;
        boolean firstDelivered;
        boolean completedDelivered;

        Session(StartupTrace trace, String reason, long startedAtEpochMs) {
            this.trace = trace;
            this.reason = reason;
            this.startedAtEpochMs = startedAtEpochMs;
        }
    }

    private static final class Payload {
        final long seq;
        final String kind;
        final String json;
        final Request request;

        Payload(long seq, String kind, String json, Request request) {
            this.seq = seq;
            this.kind = kind;
            this.json = json;
            this.request = request;
        }
    }

    private static final class SendResult {
        static final int SUCCESS = 0;
        static final int RETRYABLE = 1;
        static final int PERMANENT = 2;

        final int outcome;
        final String detail;

        private SendResult(int outcome, String detail) {
            this.outcome = outcome;
            this.detail = detail;
        }
    }

    private final String uploadBaseUrl;
    private final String ingestToken;
    private final String versionName;
    private final int versionCode;
    private final DeviceInfo device;
    private final Reporter reporter;
    private final OkHttpClient client;
    private final Sleeper sleeper;
    private final WallClock wallClock;
    private final long[] retryDelaysMs;
    private final Object lock = new Object();
    private final List<Session> sessions = new ArrayList<>();
    private final Set<StartupTrace> tracked = new HashSet<>();
    private final Thread worker;
    private boolean closed;
    private volatile Call currentCall;

    public StartupLogUploader(String uploadBaseUrl, String ingestToken,
                              String versionName, int versionCode,
                              DeviceInfo device, Reporter reporter) {
        this(uploadBaseUrl, ingestToken, versionName, versionCode, device, reporter,
                defaultClient(), new Sleeper() {
                    @Override
                    public void sleep(long millis) throws InterruptedException {
                        Thread.sleep(millis);
                    }
                }, new WallClock() {
                    @Override
                    public long nowMs() {
                        return System.currentTimeMillis();
                    }
                }, DEFAULT_RETRY_DELAYS_MS);
    }

    StartupLogUploader(String uploadBaseUrl, String ingestToken,
                       String versionName, int versionCode,
                       DeviceInfo device, Reporter reporter,
                       OkHttpClient client, Sleeper sleeper, WallClock wallClock,
                       long[] retryDelaysMs) {
        if (!isConfigured(uploadBaseUrl, ingestToken)) {
            throw new IllegalArgumentException("startup log upload is not configured");
        }
        if (client == null || sleeper == null || wallClock == null) {
            throw new IllegalArgumentException("uploader dependencies must not be null");
        }
        this.uploadBaseUrl = normalizeBaseUrl(uploadBaseUrl);
        this.ingestToken = ingestToken.trim();
        this.versionName = versionName;
        this.versionCode = versionCode;
        this.device = device == null
                ? new DeviceInfo("unknown", "unknown", "unknown", 1) : device;
        this.reporter = reporter;
        this.client = client;
        this.sleeper = sleeper;
        this.wallClock = wallClock;
        this.retryDelaysMs = retryDelaysMs == null ? new long[0] : retryDelaysMs.clone();
        this.worker = new Thread(this::runWorker, "mwi-startup-log");
        this.worker.setDaemon(true);
        this.worker.start();
    }

    private static OkHttpClient defaultClient() {
        return new OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .writeTimeout(5, TimeUnit.SECONDS)
                .callTimeout(10, TimeUnit.SECONDS)
                .build();
    }

    /** True for a usable http(s) base URL without credentials/query/fragment and a safe token. */
    public static boolean isConfigured(String uploadBaseUrl, String ingestToken) {
        String base = uploadBaseUrl == null ? "" : uploadBaseUrl.trim();
        String token = ingestToken == null ? "" : ingestToken.trim();
        if (base.isEmpty() || token.isEmpty() || "CHANGE_ME".equalsIgnoreCase(token)) {
            return false;
        }
        // Match the server's token contract (16-256 chars of [A-Za-z0-9._~-]).
        if (token.length() < 16 || token.length() > 256) {
            return false;
        }
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            boolean allowed = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '~'
                    || c == '-';
            if (!allowed) {
                return false;
            }
        }
        HttpUrl url = HttpUrl.parse(base);
        if (url == null) {
            return false;
        }
        if (!"http".equals(url.scheme()) && !"https".equals(url.scheme())) {
            return false;
        }
        if (!url.username().isEmpty() || !url.password().isEmpty()) {
            return false;
        }
        return url.query() == null && url.fragment() == null && !url.host().isEmpty();
    }

    private static String normalizeBaseUrl(String value) {
        String base = value == null ? "" : value.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }

    private static String normalizeReason(String reason) {
        if (REASON_COLD_START.equals(reason)
                || REASON_ACTIVITY_RECREATED.equals(reason)
                || REASON_RELOAD.equals(reason)
                || REASON_RENDERER_REBUILD.equals(reason)
                || REASON_RESTART.equals(reason)) {
            return reason;
        }
        return REASON_RESTART;
    }

    /**
     * Starts tracking a startup trace. Must be called on the thread that creates the
     * trace, before its first step is defined, so the initial session event is queued
     * ahead of normal step updates.
     *
     * @return true when the session was accepted; false when closed, duplicated or full.
     */
    public boolean track(StartupTrace trace, String reason, long startedAtEpochMs) {
        if (trace == null) {
            return false;
        }
        final Session session;
        Session evicted = null;
        synchronized (lock) {
            if (closed || tracked.contains(trace)) {
                return false;
            }
            if (sessions.size() >= MAX_SESSIONS) {
                // Completed/idle old sessions give up their slot; if every slot still
                // has an unsent snapshot the new session is dropped instead.
                for (Session candidate : sessions) {
                    if (!candidate.dirty) {
                        evicted = candidate;
                        break;
                    }
                }
                if (evicted == null) {
                    reportWarning("startup log upload queue full; session dropped");
                    return false;
                }
                sessions.remove(evicted);
                tracked.remove(evicted.trace);
            }
            session = new Session(trace, normalizeReason(reason), startedAtEpochMs);
            session.listener = snapshot -> onTraceChanged(session, snapshot);
            sessions.add(session);
            tracked.add(trace);
        }
        if (evicted != null && evicted.listener != null) {
            evicted.trace.removeListener(evicted.listener);
        }
        trace.addListener(session.listener);
        // getSnapshot() may be newer than the listener's first event (or older than
        // one delivered concurrently); revision filtering keeps only the newest.
        StartupTrace.Snapshot initial = trace.getSnapshot();
        synchronized (lock) {
            if (closed) {
                trace.removeListener(session.listener);
                sessions.remove(session);
                tracked.remove(trace);
                return false;
            }
            acceptLocked(session, initial);
        }
        return true;
    }

    private void onTraceChanged(Session session, StartupTrace.Snapshot snapshot) {
        synchronized (lock) {
            if (closed) {
                return;
            }
            acceptLocked(session, snapshot);
        }
    }

    private void acceptLocked(Session session, StartupTrace.Snapshot snapshot) {
        if (snapshot == null || snapshot.revision <= session.latestRevision) {
            return;
        }
        session.latest = snapshot;
        session.latestRevision = snapshot.revision;
        session.dirty = true;
        lock.notifyAll();
    }

    /** Stops the worker and detaches listeners; pending unsent events are dropped. */
    public void close() {
        List<Session> snapshot;
        synchronized (lock) {
            if (closed) {
                return;
            }
            closed = true;
            snapshot = new ArrayList<>(sessions);
            lock.notifyAll();
        }
        Call call = currentCall;
        if (call != null) {
            call.cancel();
        }
        worker.interrupt();
        for (Session session : snapshot) {
            if (session.listener != null) {
                session.trace.removeListener(session.listener);
            }
        }
    }

    private void runWorker() {
        while (true) {
            final Session session;
            final StartupTrace.Snapshot snapshot;
            synchronized (lock) {
                while (true) {
                    if (closed) {
                        return;
                    }
                    Session next = null;
                    for (Session candidate : sessions) {
                        if (candidate.dirty && candidate.latest != null) {
                            next = candidate;
                            break;
                        }
                    }
                    if (next != null) {
                        next.dirty = false;
                        session = next;
                        snapshot = next.latest;
                        break;
                    }
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        if (closed) {
                            return;
                        }
                    }
                }
            }
            deliver(session, snapshot);
        }
    }

    private void deliver(Session session, StartupTrace.Snapshot snapshot) {
        try {
            deliverLoop(session, snapshot);
        } catch (RuntimeException e) {
            // Never let an unexpected runtime failure kill the upload worker.
            reportWarning("startup log upload failed: " + e.getClass().getSimpleName());
        }
    }

    private void deliverLoop(Session session, StartupTrace.Snapshot snapshot) {
        Payload payload = buildPayload(session, snapshot);
        if (payload == null) {
            reportWarning("startup log upload skipped: invalid request");
            return;
        }
        int nextRetry = 0;
        while (!isClosed()) {
            SendResult result = send(payload);
            if (result.outcome == SendResult.SUCCESS) {
                synchronized (lock) {
                    session.firstDelivered = true;
                    if (snapshot.completed) {
                        session.completedDelivered = true;
                    }
                }
                return;
            }
            if (isClosed()) {
                return;
            }
            if (result.outcome == SendResult.PERMANENT) {
                reportWarning("startup log upload rejected (" + result.detail + ")");
                return;
            }
            if (nextRetry >= retryDelaysMs.length) {
                reportWarning("startup log upload failed after "
                        + (nextRetry + 1) + " attempts (" + result.detail + ")");
                return;
            }
            if (!sleep(retryDelaysMs[nextRetry++])) {
                return;
            }
            boolean useNewer = false;
            synchronized (lock) {
                if (closed) {
                    return;
                }
                if (session.latest != null && session.latest.revision > snapshot.revision) {
                    snapshot = session.latest;
                    // The worker now owns this newest snapshot; future arrivals set dirty again.
                    session.dirty = false;
                    useNewer = true;
                }
            }
            if (useNewer) {
                payload = buildPayload(session, snapshot);
                if (payload == null) {
                    reportWarning("startup log upload skipped: invalid request");
                    return;
                }
            }
        }
    }

    private Payload buildPayload(Session session, StartupTrace.Snapshot snapshot) {
        final long seq;
        final String kind;
        synchronized (lock) {
            seq = ++session.nextSeq;
            if (!session.firstDelivered) {
                kind = "session";
            } else if (snapshot.completed && !session.completedDelivered) {
                kind = "complete";
            } else {
                kind = "snapshot";
            }
        }
        String json = StartupLogJson.buildEvent(session.sessionId, seq, kind, session.reason,
                wallClock.nowMs(), session.startedAtEpochMs, versionName, versionCode,
                device.manufacturer, device.model, device.androidRelease, device.sdkInt, snapshot);
        Request request;
        try {
            request = new Request.Builder()
                    .url(uploadBaseUrl + "/" + session.sessionId + "/events")
                    .header("Authorization", "Bearer " + ingestToken)
                    .header("Accept", "application/json")
                    .header("Cache-Control", "no-cache")
                    .post(RequestBody.create(json, JSON_MEDIA_TYPE))
                    .build();
        } catch (IllegalArgumentException e) {
            // A validated base URL plus a UUID session id must stay valid; if it
            // somehow does not, drop the event rather than sending it elsewhere.
            return null;
        }
        return new Payload(seq, kind, json, request);
    }

    private SendResult send(Payload payload) {
        Call call = client.newCall(payload.request);
        currentCall = call;
        try (Response response = call.execute()) {
            int code = response.code();
            if (code >= 200 && code < 300) {
                return new SendResult(SendResult.SUCCESS, "HTTP " + code);
            }
            if (code == 408 || code == 429 || (code >= 500 && code <= 599)) {
                return new SendResult(SendResult.RETRYABLE, "HTTP " + code);
            }
            return new SendResult(SendResult.PERMANENT, "HTTP " + code);
        } catch (IOException e) {
            if (isClosed()) {
                return new SendResult(SendResult.PERMANENT, "cancelled");
            }
            return new SendResult(SendResult.RETRYABLE, e.getClass().getSimpleName());
        } finally {
            if (currentCall == call) {
                currentCall = null;
            }
        }
    }

    private boolean sleep(long delayMs) {
        if (delayMs <= 0) {
            return !isClosed();
        }
        try {
            sleeper.sleep(delayMs);
            return !isClosed();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private boolean isClosed() {
        synchronized (lock) {
            return closed;
        }
    }

    private void reportWarning(String message) {
        if (reporter == null || message == null) {
            return;
        }
        try {
            reporter.onWarning(message);
        } catch (RuntimeException ignored) {
            // Diagnostics must not break uploading.
        }
    }
}
