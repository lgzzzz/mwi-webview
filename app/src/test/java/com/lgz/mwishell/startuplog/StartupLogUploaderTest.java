package com.lgz.mwishell.startuplog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.lgz.mwishell.StartupTrace;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

import okhttp3.OkHttpClient;

/** JVM tests for StartupLogUploader against a loopback HTTP server. */
public class StartupLogUploaderTest {

    private static final String TOKEN = "test-ingest-token";
    private static final String SESSION_PATH_PATTERN =
            "/logs/api/sessions/[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}/events";
    private static final long[] RETRY_DELAYS = {500L, 1000L, 2000L, 4000L};

    private static final class FakeClock implements StartupTrace.Clock {
        private final AtomicLong now;

        FakeClock(long initialMs) {
            this.now = new AtomicLong(initialMs);
        }

        @Override
        public long nowMs() {
            return now.get();
        }

        void advance(long deltaMs) {
            now.addAndGet(deltaMs);
        }
    }

    private static final class RecordingSleeper implements StartupLogUploader.Sleeper {
        final List<Long> delays = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void sleep(long millis) {
            delays.add(millis);
        }
    }

    private static final class BlockingSleeper implements StartupLogUploader.Sleeper {
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);

        @Override
        public void sleep(long millis) throws InterruptedException {
            entered.countDown();
            release.await(5, TimeUnit.SECONDS);
        }
    }

    private static final class CollectingReporter implements StartupLogUploader.Reporter {
        final List<String> warnings = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void onWarning(String message) {
            warnings.add(message);
        }
    }

    private static OkHttpClient testClient() {
        return new OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(2, TimeUnit.SECONDS)
                .writeTimeout(2, TimeUnit.SECONDS)
                .callTimeout(5, TimeUnit.SECONDS)
                .build();
    }

    private static StartupLogUploader uploader(StartupLogTestServer server,
                                               CollectingReporter reporter,
                                               StartupLogUploader.Sleeper sleeper,
                                               StartupLogUploader.WallClock wallClock,
                                               long[] delays) {
        return new StartupLogUploader(server.baseUrl(), TOKEN, "1.5.0", 17,
                new StartupLogUploader.DeviceInfo("Google", "Pixel 9", "15", 35),
                reporter, testClient(), sleeper, wallClock, delays);
    }

    private static StartupLogUploader.WallClock fixedWallClock() {
        return () -> 1700000000000L;
    }

    @Test
    public void isConfiguredValidatesUrlAndToken() {
        assertTrue(StartupLogUploader.isConfigured(
                "http://101.133.156.172:18080/logs/api/sessions", "abcDEF_123-45678"));
        assertTrue(StartupLogUploader.isConfigured(
                " https://example.test/logs/api/sessions/ ", "0123456789abcdef"));
        assertFalse(StartupLogUploader.isConfigured("", "token"));
        assertFalse(StartupLogUploader.isConfigured(null, "token"));
        assertFalse(StartupLogUploader.isConfigured("http://host/logs", ""));
        assertFalse(StartupLogUploader.isConfigured("http://host/logs", "CHANGE_ME"));
        assertFalse(StartupLogUploader.isConfigured("http://host/logs", "short"));
        assertFalse(StartupLogUploader.isConfigured("http://host/logs", "has space and more"));
        assertFalse(StartupLogUploader.isConfigured("http://host/logs", "line\nbreak-1234567890"));
        assertFalse(StartupLogUploader.isConfigured("http://host/logs", "非ASCII-1234567890"));
        assertFalse(StartupLogUploader.isConfigured("http://host/logs", "plus+not-allowed-123"));
        assertFalse(StartupLogUploader.isConfigured("ftp://host/logs", "0123456789abcdef"));
        assertFalse(StartupLogUploader.isConfigured("http://user:pass@host/logs",
                "0123456789abcdef"));
        assertFalse(StartupLogUploader.isConfigured("http://host/logs?x=1",
                "0123456789abcdef"));
        assertFalse(StartupLogUploader.isConfigured("http://host/logs#x",
                "0123456789abcdef"));
        assertFalse(StartupLogUploader.isConfigured("not a url", "0123456789abcdef"));
    }

    @Test
    public void constructorRejectsUnconfiguredValues() {
        try {
            new StartupLogUploader("", TOKEN, "1.5.0", 17,
                    new StartupLogUploader.DeviceInfo("", "", "", 0), null,
                    testClient(), new RecordingSleeper(), fixedWallClock(), RETRY_DELAYS);
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // expected
        }
    }

    @Test(timeout = 20000)
    public void uploadsLiveSnapshotsThenCompleteAndLateBackgroundUpdate() throws Exception {
        StartupLogTestServer server = new StartupLogTestServer(
                (request, response) -> response.respond(202));
        CollectingReporter reporter = new CollectingReporter();
        StartupLogUploader uploader = uploader(server, reporter, new RecordingSleeper(),
                fixedWallClock(), RETRY_DELAYS);
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        try {
            assertTrue(uploader.track(trace, StartupLogUploader.REASON_COLD_START,
                    1699999999000L));
            await("initial session request", () -> !server.requests().isEmpty());

            StartupLogTestServer.RecordedRequest first = server.requests().get(0);
            assertEquals("POST", first.method);
            assertTrue(first.path, first.path.matches(SESSION_PATH_PATTERN));
            String sessionId = sessionIdFromPath(first.path);
            assertEquals("Bearer " + TOKEN, first.header("authorization"));
            assertTrue(first.header("content-type").startsWith("application/json"));
            assertEquals("no-cache", first.header("cache-control"));
            assertEquals(String.valueOf(first.body.getBytes(StandardCharsets.UTF_8).length),
                    first.header("content-length"));
            assertTrue(first.body.contains("\"schemaVersion\":1"));
            assertTrue(first.body.contains("\"sessionId\":\"" + sessionId + "\""));
            assertTrue(first.body.contains("\"seq\":1"));
            assertTrue(first.body.contains("\"kind\":\"session\""));
            assertTrue(first.body.contains("\"reason\":\"cold_start\""));
            assertTrue(first.body.contains("\"versionName\":\"1.5.0\",\"versionCode\":17"));
            assertTrue(first.body.contains("\"manufacturer\":\"Google\",\"model\":\"Pixel 9\""));
            assertTrue(first.body.contains("\"androidRelease\":\"15\",\"sdkInt\":35"));
            assertTrue(first.body.contains("\"startedAtEpochMs\":1699999999000"));
            assertTrue(first.body.contains("\"completed\":false,\"totalMs\":0"));
            assertTrue(first.body.contains("\"steps\":[]"));
            assertFalse(first.body.contains(TOKEN));

            trace.defineStep("app.init", "应用初始化", false);
            trace.startStep("app.init");
            await("running step snapshot", () -> anyBodyContains(server,
                    "\"id\":\"app.init\"", "\"status\":\"RUNNING\""));
            assertFalse("running snapshot must be sent before completion",
                    anyBodyContains(server, "\"kind\":\"complete\""));
            assertTrue(anyBodyContains(server, "\"sessionId\":\"" + sessionId + "\""));

            trace.finishStep("app.init", true, "ok");
            trace.defineStep("bg", "后台", true);
            trace.startStep("bg");
            trace.defineStep("ui", "界面", false);
            trace.startStep("ui");
            clock.advance(50);
            trace.finishStep("ui", true, "ready");
            trace.complete();
            await("complete snapshot", () -> anyBodyContains(server, "\"kind\":\"complete\""));

            StartupLogTestServer.RecordedRequest complete = latestBodyContaining(server,
                    "\"kind\":\"complete\"");
            assertTrue(complete.path.matches(SESSION_PATH_PATTERN));
            assertEquals(sessionId, sessionIdFromPath(complete.path));
            assertTrue(complete.body.contains("\"completed\":true,\"totalMs\":50"));
            assertTrue(complete.body.contains("\"id\":\"app.init\""));
            assertTrue(complete.body.contains("\"id\":\"bg\""));
            assertTrue(complete.body.contains("\"id\":\"ui\""));
            long completeSeq = seqOf(complete.body);
            assertTrue(completeSeq > seqOf(first.body));

            clock.advance(100);
            trace.finishStep("bg", true, "late");
            await("late background snapshot", () -> anyBodyContains(server,
                    "\"detail\":\"late\""));
            StartupLogTestServer.RecordedRequest late = latestBodyContaining(server,
                    "\"detail\":\"late\"");
            assertTrue(late.body.contains("\"kind\":\"snapshot\""));
            assertTrue(late.body.contains("\"completed\":true,\"totalMs\":50"));
            assertTrue(late.body.contains("\"id\":\"bg\""));
            assertTrue(late.body.contains("\"status\":\"DONE\""));
            assertTrue(seqOf(late.body) > completeSeq);
            assertTrue(reporter.warnings.isEmpty());
        } finally {
            uploader.close();
            server.close();
        }
    }

    @Test(timeout = 20000)
    public void onlyLatestSnapshotIsQueuedWhileRequestIsBlocked() throws Exception {
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        StartupLogTestServer server = new StartupLogTestServer((request, response) -> {
            if (calls.incrementAndGet() == 1) {
                firstStarted.countDown();
                release.await(5, TimeUnit.SECONDS);
            }
            response.respond(202);
        });
        StartupLogUploader uploader = uploader(server, new CollectingReporter(),
                new RecordingSleeper(), fixedWallClock(), RETRY_DELAYS);
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        try {
            long before = System.nanoTime();
            assertTrue(uploader.track(trace, StartupLogUploader.REASON_RELOAD, 1700000000000L));
            assertTrue("first request did not start",
                    firstStarted.await(5, TimeUnit.SECONDS));
            // While the first request is blocked, trace updates must return immediately
            // and collapse into one pending snapshot.
            for (String id : new String[]{"a", "b", "c"}) {
                trace.defineStep(id, id, false);
                trace.startStep(id);
                trace.finishStep(id, true, "ok");
            }
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - before);
            assertTrue("trace updates blocked on upload (" + elapsedMs + " ms)", elapsedMs < 1000);

            release.countDown();
            await("latest snapshot", () -> anyBodyContains(server, "\"id\":\"c\""));
            Thread.sleep(200);
            List<StartupLogTestServer.RecordedRequest> requests = server.requests();
            assertEquals(2, requests.size());
            assertTrue(requests.get(0).body.contains("\"kind\":\"session\""));
            StartupLogTestServer.RecordedRequest latest = requests.get(1);
            assertEquals(2L, seqOf(latest.body));
            assertTrue(latest.body.contains("\"id\":\"a\""));
            assertTrue(latest.body.contains("\"id\":\"b\""));
            assertTrue(latest.body.contains("\"id\":\"c\""));
            assertTrue(latest.body.contains("\"kind\":\"snapshot\""));
        } finally {
            release.countDown();
            uploader.close();
            server.close();
        }
    }

    @Test(timeout = 20000)
    public void retriesTransientFailuresWithBackoffAndSamePayload() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        StartupLogTestServer server = new StartupLogTestServer((request, response) -> {
            int call = calls.incrementAndGet();
            response.respond(call < 3 ? 503 : 202);
        });
        RecordingSleeper sleeper = new RecordingSleeper();
        CollectingReporter reporter = new CollectingReporter();
        StartupLogUploader uploader = uploader(server, reporter, sleeper, fixedWallClock(),
                RETRY_DELAYS);
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        try {
            assertTrue(uploader.track(trace, StartupLogUploader.REASON_COLD_START,
                    1700000000000L));
            await("three attempts", () -> server.requests().size() >= 3);
            Thread.sleep(150);
            List<StartupLogTestServer.RecordedRequest> requests = server.requests();
            assertEquals(3, requests.size());
            assertEquals(requests.get(0).body, requests.get(1).body);
            assertEquals(requests.get(0).body, requests.get(2).body);
            assertEquals(1L, seqOf(requests.get(0).body));
            assertEquals(java.util.Arrays.asList(500L, 1000L), sleeper.delays);
            assertTrue(reporter.warnings.isEmpty());
        } finally {
            uploader.close();
            server.close();
        }
    }

    @Test(timeout = 20000)
    public void stopsOnPermanentClientErrorWithoutRetry() throws Exception {
        StartupLogTestServer server = new StartupLogTestServer(
                (request, response) -> response.respond(401));
        RecordingSleeper sleeper = new RecordingSleeper();
        CollectingReporter reporter = new CollectingReporter();
        StartupLogUploader uploader = uploader(server, reporter, sleeper, fixedWallClock(),
                RETRY_DELAYS);
        StartupTrace trace = new StartupTrace(1000, new FakeClock(1000));
        try {
            assertTrue(uploader.track(trace, StartupLogUploader.REASON_COLD_START,
                    1700000000000L));
            await("first request", () -> !server.requests().isEmpty());
            Thread.sleep(200);
            assertEquals(1, server.requests().size());
            assertTrue(sleeper.delays.isEmpty());
            assertEquals(1, reporter.warnings.size());
            assertTrue(reporter.warnings.get(0).contains("HTTP 401"));
            assertFalse(reporter.warnings.get(0).contains(TOKEN));
            assertFalse(server.requests().get(0).body.contains(TOKEN));
        } finally {
            uploader.close();
            server.close();
        }
    }

    @Test(timeout = 20000)
    public void stopsRedirectsWithoutRetry() throws Exception {
        StartupLogTestServer server = new StartupLogTestServer(
                (request, response) -> response.respond(302));
        RecordingSleeper sleeper = new RecordingSleeper();
        CollectingReporter reporter = new CollectingReporter();
        StartupLogUploader uploader = uploader(server, reporter, sleeper, fixedWallClock(),
                RETRY_DELAYS);
        StartupTrace trace = new StartupTrace(1000, new FakeClock(1000));
        try {
            assertTrue(uploader.track(trace, StartupLogUploader.REASON_COLD_START,
                    1700000000000L));
            await("first request", () -> !server.requests().isEmpty());
            Thread.sleep(200);
            assertEquals(1, server.requests().size());
            assertTrue(sleeper.delays.isEmpty());
            assertTrue(reporter.warnings.get(0).contains("HTTP 302"));
        } finally {
            uploader.close();
            server.close();
        }
    }

    @Test(timeout = 20000)
    public void givesUpAfterFiveAttempts() throws Exception {
        StartupLogTestServer server = new StartupLogTestServer(
                (request, response) -> response.respond(503));
        RecordingSleeper sleeper = new RecordingSleeper();
        CollectingReporter reporter = new CollectingReporter();
        StartupLogUploader uploader = uploader(server, reporter, sleeper, fixedWallClock(),
                RETRY_DELAYS);
        StartupTrace trace = new StartupTrace(1000, new FakeClock(1000));
        try {
            assertTrue(uploader.track(trace, StartupLogUploader.REASON_COLD_START,
                    1700000000000L));
            await("five attempts", () -> server.requests().size() >= 5);
            Thread.sleep(200);
            assertEquals(5, server.requests().size());
            assertEquals(java.util.Arrays.asList(500L, 1000L, 2000L, 4000L), sleeper.delays);
            assertEquals(1, reporter.warnings.size());
            assertTrue(reporter.warnings.get(0).contains("5 attempts"));
            assertTrue(reporter.warnings.get(0).contains("HTTP 503"));
            assertFalse(reporter.warnings.get(0).contains(TOKEN));
        } finally {
            uploader.close();
            server.close();
        }
    }

    @Test(timeout = 20000)
    public void switchesToNewerSnapshotDuringRetryBackoff() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        StartupLogTestServer server = new StartupLogTestServer((request, response) ->
                response.respond(calls.incrementAndGet() == 1 ? 503 : 202));
        BlockingSleeper sleeper = new BlockingSleeper();
        CollectingReporter reporter = new CollectingReporter();
        StartupLogUploader uploader = uploader(server, reporter, sleeper, fixedWallClock(),
                RETRY_DELAYS);
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        try {
            assertTrue(uploader.track(trace, StartupLogUploader.REASON_COLD_START,
                    1700000000000L));
            assertTrue("first attempt did not fail",
                    sleeper.entered.await(5, TimeUnit.SECONDS));
            trace.defineStep("step", "Step", false);
            trace.startStep("step");
            clock.advance(10);
            trace.finishStep("step", true, "ok");
            sleeper.release.countDown();

            await("retry with newer snapshot", () -> server.requests().size() >= 2);
            Thread.sleep(150);
            List<StartupLogTestServer.RecordedRequest> requests = server.requests();
            assertEquals(2, requests.size());
            StartupLogTestServer.RecordedRequest second = requests.get(1);
            assertEquals(2L, seqOf(second.body));
            assertTrue(second.body.contains("\"id\":\"step\""));
            assertTrue(second.body.contains("\"status\":\"DONE\""));
            // The first delivered event still carries kind=session for a new session.
            assertTrue(second.body.contains("\"kind\":\"session\""));
            assertTrue(reporter.warnings.isEmpty());
        } finally {
            sleeper.release.countDown();
            uploader.close();
            server.close();
        }
    }

    @Test(timeout = 20000)
    public void closeStopsWorkerAndDetachesListener() throws Exception {
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        StartupLogTestServer server = new StartupLogTestServer((request, response) -> {
            firstStarted.countDown();
            release.await(5, TimeUnit.SECONDS);
            response.respond(202);
        });
        StartupLogUploader uploader = uploader(server, new CollectingReporter(),
                new RecordingSleeper(), fixedWallClock(), RETRY_DELAYS);
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        try {
            assertTrue(uploader.track(trace, StartupLogUploader.REASON_COLD_START,
                    1700000000000L));
            assertTrue(firstStarted.await(5, TimeUnit.SECONDS));
            uploader.close();
            release.countDown();
            trace.defineStep("after-close", "After", false);
            trace.startStep("after-close");
            Thread.sleep(200);
            assertEquals(1, server.requests().size());
        } finally {
            release.countDown();
            uploader.close();
            server.close();
        }
    }

    private static boolean anyBodyContains(StartupLogTestServer server, String... needles) {
        for (StartupLogTestServer.RecordedRequest request : server.requests()) {
            boolean all = true;
            for (String needle : needles) {
                if (!request.body.contains(needle)) {
                    all = false;
                    break;
                }
            }
            if (all) {
                return true;
            }
        }
        return false;
    }

    private static StartupLogTestServer.RecordedRequest latestBodyContaining(
            StartupLogTestServer server, String needle) {
        List<StartupLogTestServer.RecordedRequest> requests = server.requests();
        for (int i = requests.size() - 1; i >= 0; i--) {
            if (requests.get(i).body.contains(needle)) {
                return requests.get(i);
            }
        }
        fail("no request body contains " + needle);
        return null;
    }

    private static String sessionIdFromPath(String path) {
        assertTrue("unexpected session path: " + path, path.matches(SESSION_PATH_PATTERN));
        String[] parts = path.split("/");
        assertEquals(6, parts.length);
        return parts[4];
    }

    private static long seqOf(String body) {
        int index = body.indexOf("\"seq\":");
        assertTrue("missing seq in " + body, index >= 0);
        int start = index + "\"seq\":".length();
        int end = body.indexOf(',', start);
        return Long.parseLong(body.substring(start, end));
    }

    private static void await(String what, BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                fail("timed out waiting for " + what);
            }
            Thread.sleep(10);
        }
    }
}
