package com.lgz.mwishell.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * JVM tests for the 1.2.0 "check only, never download/apply" metadata update flow.
 * Injects a fake fetcher and a fake store (no network, no SQLite).
 */
public class MetaUpdateCheckerTest {

    private static final Map<String, String> VERSIONS = new LinkedHashMap<>();

    static {
        VERSIONS.put("edible", "0.516");
        VERSIONS.put("labyrinth", "1.6.10");
        VERSIONS.put("combat-bridge", "1.2.20");
        VERSIONS.put("mwitools", "26.4.28");
        VERSIONS.put("ranged", "8.23");
        VERSIONS.put("sunny", "2.0.21");
    }

    private static String updateUrl(String id) {
        return "https://mock.test/meta/" + id + ".meta.js";
    }

    private static String downloadUrl(String id) {
        return "https://mock.test/download/" + id + ".user.js";
    }

    private static List<ScriptRow> builtinRows() {
        List<ScriptRow> rows = new ArrayList<>();
        int i = 0;
        for (ScriptCatalog.Source src : ScriptCatalog.SOURCES) {
            ScriptRow r = new ScriptRow();
            r.id = src.id;
            r.ord = i++;
            r.name = src.name;
            r.version = VERSIONS.get(src.id);
            r.installed = true;
            r.enabled = true;
            r.code = "BUILTIN-CODE-" + src.id;
            r.updateUrl = updateUrl(src.id);
            r.downloadUrl = downloadUrl(src.id);
            rows.add(r);
        }
        return rows;
    }

    private static String meta(String name, String version) {
        return "// ==UserScript==\n"
                + "// @name " + name + "\n"
                + "// @version " + version + "\n"
                + "// ==/UserScript==\n";
    }

    static final class FakeStore implements MetaUpdateChecker.Store {
        final List<ScriptRow> rows;
        final List<String> recordedIds = Collections.synchronizedList(new ArrayList<String>());
        final List<Thread> recordedThreads =
                Collections.synchronizedList(new ArrayList<Thread>());
        final Map<String, String> recordedErrors =
                Collections.synchronizedMap(new HashMap<String, String>());
        final Map<String, String> recordedUpdateUrls =
                Collections.synchronizedMap(new HashMap<String, String>());
        final Map<String, AtomicInteger> recordedCounts = new ConcurrentHashMap<>();
        int ready = 6;
        int saveInstalledCalls = 0; // must stay 0: the checker store cannot save scripts

        FakeStore(List<ScriptRow> rows) {
            this.rows = rows;
        }

        ScriptRow byId(String id) {
            for (ScriptRow r : rows) {
                if (r.id.equals(id)) {
                    return r;
                }
            }
            return null;
        }

        @Override
        public List<ScriptRow> loadAllMeta() {
            return rows;
        }

        @Override
        public void recordCheck(String id, long at, String error, String updateUrl,
                                String downloadUrl) {
            recordedIds.add(id);
            recordedThreads.add(Thread.currentThread());
            AtomicInteger count = recordedCounts.get(id);
            if (count == null) {
                AtomicInteger fresh = new AtomicInteger();
                AtomicInteger raced = recordedCounts.putIfAbsent(id, fresh);
                count = raced != null ? raced : fresh;
            }
            count.incrementAndGet();
            recordedErrors.put(id, error);
            ScriptRow r = byId(id);
            if (r != null) {
                r.lastCheckedAt = at;
                r.error = error;
                if (updateUrl != null) {
                    r.updateUrl = updateUrl;
                    recordedUpdateUrls.put(id, updateUrl);
                }
                if (downloadUrl != null) {
                    r.downloadUrl = downloadUrl;
                }
            }
        }

        @Override
        public int countReady() {
            return ready;
        }

        List<String> recordedIdSnapshot() {
            synchronized (recordedIds) {
                return new ArrayList<>(recordedIds);
            }
        }

        List<Thread> recordedThreadSnapshot() {
            synchronized (recordedThreads) {
                return new ArrayList<>(recordedThreads);
            }
        }

        int countRecorded(String id) {
            AtomicInteger count = recordedCounts.get(id);
            return count == null ? 0 : count.get();
        }
    }

    static final class FakeFetcher implements MetaUpdateChecker.Fetcher {
        final Map<String, String> responses = new ConcurrentHashMap<>();
        final Set<String> failUrls =
                Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
        final List<String> calls = Collections.synchronizedList(new ArrayList<String>());
        /** Optional per-URL artificial delay, to make completions arrive out of order. */
        final Map<String, Long> delaysMs = new ConcurrentHashMap<>();
        /** Optional per-URL gate; a gated fetch blocks (even across interrupts) until counted down. */
        final Map<String, CountDownLatch> gates = new ConcurrentHashMap<>();
        final AtomicInteger active = new AtomicInteger();
        final AtomicInteger maxActive = new AtomicInteger();
        /** When set, every fetch waits for all parties, proving the requests overlap. */
        volatile CyclicBarrier barrier;

        @Override
        public String fetch(String url) throws IOException {
            calls.add(url);
            int nowActive = active.incrementAndGet();
            maxActive.accumulateAndGet(nowActive, Math::max);
            try {
                CyclicBarrier b = barrier;
                if (b != null) {
                    try {
                        b.await(2, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IOException("interrupted at barrier", e);
                    } catch (Exception e) {
                        throw new IOException("barrier broken for " + url + ": " + e, e);
                    }
                }
                CountDownLatch gate = gates.get(url);
                if (gate != null) {
                    awaitUninterruptibly(gate);
                }
                Long delay = delaysMs.get(url);
                if (delay != null && delay > 0L) {
                    try {
                        Thread.sleep(delay);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IOException("interrupted during delay", e);
                    }
                }
                if (failUrls.contains(url)) {
                    throw new IOException("boom for " + url);
                }
                String text = responses.get(url);
                if (text == null) {
                    throw new IOException("unexpected URL: " + url);
                }
                return text;
            } finally {
                active.decrementAndGet();
            }
        }

        List<String> callSnapshot() {
            synchronized (calls) {
                return new ArrayList<>(calls);
            }
        }

        /** Deliberately ignores interrupts so a timed-out worker can still finish later. */
        private static void awaitUninterruptibly(CountDownLatch latch) {
            boolean interrupted = false;
            try {
                while (true) {
                    try {
                        latch.await();
                        return;
                    } catch (InterruptedException e) {
                        interrupted = true;
                    }
                }
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private static ExecutorService newPool(int threads) {
        return Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "meta-check-test-worker");
            t.setDaemon(true);
            return t;
        });
    }

    private static FakeFetcher sameVersionFetcher() {
        FakeFetcher f = new FakeFetcher();
        for (ScriptCatalog.Source src : ScriptCatalog.SOURCES) {
            f.responses.put(updateUrl(src.id), meta(src.name, VERSIONS.get(src.id)));
        }
        return f;
    }

    @Test
    public void newerRemoteVersionIsReportedInAvailableUpdatesOnly() {
        List<ScriptRow> rows = builtinRows();
        FakeStore store = new FakeStore(rows);
        FakeFetcher fetcher = sameVersionFetcher();
        fetcher.responses.put(updateUrl("mwitools"), meta("MWITools", "26.5.0"));

        RefreshResult result = MetaUpdateChecker.check(true, store, fetcher);

        assertEquals(1, result.availableUpdates.size());
        AvailableUpdate u = result.availableUpdates.get(0);
        assertEquals("mwitools", u.id);
        assertEquals("MWITools", u.name);
        assertEquals("26.4.28", u.currentVersion);
        assertEquals("26.5.0", u.latestVersion);
        // getters mirror the fields
        assertEquals(u.id, u.getId());
        assertEquals(u.name, u.getName());
        assertEquals("26.4.28", u.getCurrentVersion());
        assertEquals("26.5.0", u.getLatestVersion());

        assertTrue("updated must stay empty in 1.2.0", result.updated.isEmpty());
        assertTrue("installed must stay empty in 1.2.0", result.installed.isEmpty());
        assertTrue("no errors: " + result.errors, result.errors.isEmpty());
        assertEquals(6, result.ready);
        assertEquals(0, store.saveInstalledCalls);

        // The check never fetched a download endpoint.
        assertEquals(6, fetcher.calls.size());
        for (String url : fetcher.calls) {
            assertTrue(url, url.contains("/meta/"));
            assertFalse(url, url.contains("/download/"));
        }

        // Stored script data was not changed by a metadata check.
        ScriptRow mw = store.byId("mwitools");
        assertEquals("26.4.28", mw.version);
        assertEquals("BUILTIN-CODE-mwitools", mw.code);
        assertTrue(mw.enabled);
        assertTrue(mw.installed);
        assertTrue("lastCheckedAt recorded", mw.lastCheckedAt > 0);

        // recordCheck ran for all six, clearing old errors.
        assertEquals(6, store.recordedIds.size());
        for (String id : store.recordedErrors.keySet()) {
            assertNull(store.recordedErrors.get(id));
        }
    }

    @Test
    public void sameOrOlderRemoteVersionIsNotAnUpdate() {
        List<ScriptRow> rows = builtinRows();
        FakeStore store = new FakeStore(rows);
        FakeFetcher fetcher = sameVersionFetcher();
        fetcher.responses.put(updateUrl("labyrinth"), meta("迷宫胜率计算器", "1.6.0"));
        fetcher.responses.put(updateUrl("edible"), meta("[银河奶牛]食用工具", "0.516"));

        RefreshResult result = MetaUpdateChecker.check(true, store, fetcher);

        assertTrue(result.availableUpdates.isEmpty());
        assertTrue(result.errors.isEmpty());
        assertEquals(6, result.ready);
        assertEquals("1.6.10", store.byId("labyrinth").version);
    }

    @Test
    public void downloadEndpointsAreNeverCalledEvenIfTheyWouldFail() {
        List<ScriptRow> rows = builtinRows();
        FakeStore store = new FakeStore(rows);
        FakeFetcher fetcher = sameVersionFetcher();
        fetcher.responses.put(updateUrl("ranged"), meta("Ranged Way Idle", "8.24"));
        // Any attempt to fetch a download URL would throw and show up in result.errors.
        for (ScriptCatalog.Source src : ScriptCatalog.SOURCES) {
            fetcher.failUrls.add(downloadUrl(src.id));
        }

        RefreshResult result = MetaUpdateChecker.check(true, store, fetcher);

        assertTrue("must not touch download URLs: " + result.errors, result.errors.isEmpty());
        assertEquals(1, result.availableUpdates.size());
        assertEquals("ranged", result.availableUpdates.get(0).id);
        assertEquals("8.24", result.availableUpdates.get(0).latestVersion);
        for (String url : fetcher.calls) {
            assertFalse("download endpoint fetched: " + url, url.contains("/download/"));
        }
    }

    @Test
    public void errorsAreReportedAndDoNotBreakExistingScripts() {
        List<ScriptRow> rows = builtinRows();
        FakeStore store = new FakeStore(rows);
        FakeFetcher fetcher = sameVersionFetcher();
        fetcher.failUrls.add(updateUrl("mwitools"));
        fetcher.responses.put(updateUrl("sunny"), meta("Sunny's MWI 增强", "2.1.0"));

        RefreshResult result = MetaUpdateChecker.check(true, store, fetcher);

        assertEquals(1, result.errors.size());
        assertTrue(result.errors.get(0), result.errors.get(0).startsWith("MWITools: "));
        assertTrue(result.errors.get(0), result.errors.get(0).contains("boom for"));
        assertEquals(1, result.availableUpdates.size());
        assertEquals("sunny", result.availableUpdates.get(0).id);

        ScriptRow mw = store.byId("mwitools");
        assertEquals("BUILTIN-CODE-mwitools", mw.code);
        assertEquals("26.4.28", mw.version);
        assertTrue(mw.enabled);
        assertNotNull("error recorded", mw.error);
        assertTrue(mw.lastCheckedAt > 0);
        assertNull("sunny error cleared", store.recordedErrors.get("sunny"));
    }

    @Test
    public void aLaterSuccessfulCheckClearsThePreviousError() {
        List<ScriptRow> rows = builtinRows();
        FakeStore store = new FakeStore(rows);
        FakeFetcher bad = sameVersionFetcher();
        bad.failUrls.add(updateUrl("mwitools"));
        MetaUpdateChecker.check(true, store, bad);
        assertNotNull(store.byId("mwitools").error);

        FakeFetcher good = sameVersionFetcher();
        RefreshResult result = MetaUpdateChecker.check(true, store, good);
        assertTrue(result.errors.isEmpty());
        assertNull(store.byId("mwitools").error);
    }

    @Test
    public void checkUpdatesFalseMakesNoRequestAndOnlyReportsReady() {
        List<ScriptRow> rows = builtinRows();
        FakeStore store = new FakeStore(rows);
        FakeFetcher fetcher = sameVersionFetcher();

        RefreshResult result = MetaUpdateChecker.check(false, store, fetcher);

        assertEquals(0, fetcher.calls.size());
        assertEquals(0, store.recordedIds.size());
        assertTrue(result.availableUpdates.isEmpty());
        assertTrue(result.errors.isEmpty());
        assertEquals(6, result.ready);
    }

    @Test
    public void followsUpdateUrlAdvertisedByTheRemoteMetadata() {
        List<ScriptRow> rows = builtinRows();
        FakeStore store = new FakeStore(rows);
        FakeFetcher fetcher = sameVersionFetcher();
        String next = "https://mock.test/meta/mwitools-v2.meta.js";
        fetcher.responses.put(updateUrl("mwitools"),
                "// ==UserScript==\n"
                        + "// @name MWITools\n"
                        + "// @version 26.5.0\n"
                        + "// @updateURL " + next + "\n"
                        + "// @downloadURL " + downloadUrl("mwitools") + "\n"
                        + "// ==/UserScript==\n");

        RefreshResult result = MetaUpdateChecker.check(true, store, fetcher);

        assertEquals(1, result.availableUpdates.size());
        assertEquals(next, store.recordedUpdateUrls.get("mwitools"));
        assertEquals(next, store.byId("mwitools").updateUrl);
    }

    @Test
    public void missingInstalledScriptIsReportedOnlyWhenCheckingUpdates() {
        List<ScriptRow> rows = builtinRows();
        rows.removeIf(r -> r.id.equals("sunny"));
        FakeStore store = new FakeStore(rows);
        FakeFetcher fetcher = sameVersionFetcher();

        RefreshResult result = MetaUpdateChecker.check(true, store, fetcher);
        assertEquals(1, result.errors.size());
        assertTrue(result.errors.get(0).startsWith("Sunny's MWI 增强: "));
        assertEquals(5, fetcher.calls.size());
    }

    @Test
    public void refreshResultToStringMentionsAvailableUpdates() {
        RefreshResult r = new RefreshResult();
        r.availableUpdates.add(new AvailableUpdate("x", "X", "1.0", "1.1"));
        assertTrue(r.toString().contains("availableUpdates"));
        assertTrue(r.toString().contains("X"));
        assertFalse(r.toString().contains("installed="));
        assertTrue(new AvailableUpdate("x", "X", "1.0", "1.1").toString()
                .contains("latestVersion='1.1'"));
    }

    // ------------------------------------------------------------------
    // Parallel / deadline behaviour of the five-argument check
    // ------------------------------------------------------------------

    @Test(timeout = 10_000L)
    public void sixFetchesRunConcurrentlyOnTheProvidedExecutor() throws Exception {
        FakeStore store = new FakeStore(builtinRows());
        FakeFetcher fetcher = sameVersionFetcher();
        // All six fetches must be inside fetch() at the same time or the barrier breaks.
        fetcher.barrier = new CyclicBarrier(6);
        ExecutorService pool = newPool(6);
        try {
            RefreshResult result = MetaUpdateChecker.check(true, store, fetcher, pool, 10_000L);

            assertTrue("unexpected errors: " + result.errors, result.errors.isEmpty());
            assertEquals(6, result.ready);
            assertEquals("all six fetches must overlap", 6, fetcher.maxActive.get());
            assertEquals(6, fetcher.callSnapshot().size());
            for (String url : fetcher.callSnapshot()) {
                assertTrue(url, url.contains("/meta/"));
                assertFalse("download endpoint fetched: " + url, url.contains("/download/"));
            }
            assertTrue(result.availableUpdates.isEmpty());
            assertTrue("updated must stay empty in 1.2.0", result.updated.isEmpty());
            assertTrue("installed must stay empty in 1.2.0", result.installed.isEmpty());
            assertEquals(ScriptCatalog.ids(), store.recordedIdSnapshot());
            for (Thread t : store.recordedThreadSnapshot()) {
                assertSame("recordCheck must run on the calling thread", Thread.currentThread(), t);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test(timeout = 10_000L)
    public void deadlineTimesOutSlowScriptWithoutLosingOtherResultsOrWritingLate() throws Exception {
        FakeStore store = new FakeStore(builtinRows());
        FakeFetcher fetcher = sameVersionFetcher();
        fetcher.responses.put(updateUrl("sunny"), meta("Sunny's MWI 增强", "2.1.0"));
        CountDownLatch gate = new CountDownLatch(1);
        // The slow script is first in catalog order, so waiting for it must be bounded by
        // the whole-check deadline and must not discard the results of the others.
        fetcher.gates.put(updateUrl("edible"), gate);
        ExecutorService pool = newPool(6);
        try {
            long begin = System.nanoTime();
            RefreshResult result = MetaUpdateChecker.check(true, store, fetcher, pool, 300L);
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - begin);
            assertTrue("check must return around the deadline, took " + elapsedMs + " ms",
                    elapsedMs < 3000L);

            assertEquals(1, result.errors.size());
            assertTrue(result.errors.get(0),
                    result.errors.get(0).startsWith("[银河奶牛]食用工具: "));
            assertTrue(result.errors.get(0), result.errors.get(0).contains("超时"));
            assertEquals(1, result.availableUpdates.size());
            assertEquals("sunny", result.availableUpdates.get(0).id);
            assertEquals("2.1.0", result.availableUpdates.get(0).latestVersion);
            assertEquals(6, result.ready);

            assertEquals("all scripts recorded in catalog order",
                    ScriptCatalog.ids(), store.recordedIdSnapshot());
            assertEquals(1, store.countRecorded("edible"));
            assertEquals(1, store.countRecorded("sunny"));
            assertNotNull("timed-out script records an error", store.recordedErrors.get("edible"));
            assertTrue(store.recordedErrors.get("edible").contains("超时"));
            assertNull("successful script clears the error", store.recordedErrors.get("sunny"));
            for (Thread t : store.recordedThreadSnapshot()) {
                assertSame("recordCheck must run on the calling thread", Thread.currentThread(), t);
            }

            // Let the timed-out worker finish late (it ignores interrupts); it must not
            // cause a second recordCheck or any late store write.
            gate.countDown();
            Thread.sleep(250L);
            assertEquals(6, store.recordedIdSnapshot().size());
            assertEquals(1, store.countRecorded("edible"));
            assertEquals(1, result.errors.size());
        } finally {
            gate.countDown();
            pool.shutdownNow();
        }
    }

    @Test(timeout = 10_000L)
    public void outOfOrderCompletionsStillReportAndWriteInCatalogOrder() throws Exception {
        FakeStore store = new FakeStore(builtinRows());
        FakeFetcher fetcher = sameVersionFetcher();
        fetcher.responses.put(updateUrl("mwitools"), meta("MWITools", "26.5.0"));
        fetcher.responses.put(updateUrl("sunny"), meta("Sunny's MWI 增强", "2.1.0"));
        fetcher.failUrls.add(updateUrl("edible"));
        fetcher.failUrls.add(updateUrl("ranged"));
        // Completion order: ranged, edible, sunny, mwitools, labyrinth, combat-bridge.
        fetcher.delaysMs.put(updateUrl("ranged"), 60L);
        fetcher.delaysMs.put(updateUrl("edible"), 100L);
        fetcher.delaysMs.put(updateUrl("sunny"), 110L);
        fetcher.delaysMs.put(updateUrl("mwitools"), 120L);
        fetcher.delaysMs.put(updateUrl("labyrinth"), 150L);
        fetcher.delaysMs.put(updateUrl("combat-bridge"), 200L);
        ExecutorService pool = newPool(6);
        try {
            RefreshResult result = MetaUpdateChecker.check(true, store, fetcher, pool, 10_000L);

            assertEquals("writes follow catalog order, not completion order",
                    ScriptCatalog.ids(), store.recordedIdSnapshot());
            assertEquals(2, result.errors.size());
            assertTrue(result.errors.get(0),
                    result.errors.get(0).startsWith("[银河奶牛]食用工具: "));
            assertTrue(result.errors.get(1),
                    result.errors.get(1).startsWith("Ranged Way Idle: "));
            assertEquals(2, result.availableUpdates.size());
            assertEquals("mwitools", result.availableUpdates.get(0).id);
            assertEquals("sunny", result.availableUpdates.get(1).id);
            assertNotNull(store.recordedErrors.get("edible"));
            assertNotNull(store.recordedErrors.get("ranged"));
            assertNull(store.recordedErrors.get("mwitools"));
            assertNull(store.recordedErrors.get("labyrinth"));
            assertEquals(1, store.countRecorded("edible"));
            assertEquals(1, store.countRecorded("ranged"));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test(timeout = 10_000L)
    public void allRecordCheckCallsStayOnTheCallingThread() throws Exception {
        FakeStore store = new FakeStore(builtinRows());
        FakeFetcher fetcher = sameVersionFetcher();
        ExecutorService pool = newPool(4);
        try {
            RefreshResult result = MetaUpdateChecker.check(true, store, fetcher, pool, 10_000L);
            assertTrue(result.errors.isEmpty());
        } finally {
            pool.shutdownNow();
        }
        assertEquals(ScriptCatalog.ids(), store.recordedIdSnapshot());
        List<Thread> threads = store.recordedThreadSnapshot();
        assertEquals(6, threads.size());
        for (Thread t : threads) {
            assertSame("recordCheck must run on the calling thread", Thread.currentThread(), t);
        }
    }

    @Test
    public void rejectedTasksAreReportedAndRecordedOncePerScript() {
        FakeStore store = new FakeStore(builtinRows());
        FakeFetcher fetcher = sameVersionFetcher();
        Executor rejecting = command -> {
            throw new RejectedExecutionException("executor is shut down");
        };

        RefreshResult result = MetaUpdateChecker.check(true, store, fetcher, rejecting, 1_000L);

        assertEquals(0, fetcher.callSnapshot().size());
        assertEquals(6, result.errors.size());
        assertEquals(6, result.ready);
        assertEquals(ScriptCatalog.ids(), store.recordedIdSnapshot());
        for (String error : result.errors) {
            assertTrue(error, error.contains("executor is shut down"));
        }
        for (ScriptCatalog.Source src : ScriptCatalog.SOURCES) {
            assertEquals(1, store.countRecorded(src.id));
            assertNotNull(store.recordedErrors.get(src.id));
        }
    }

    @Test(timeout = 10_000L)
    public void checkUpdatesFalseWithExecutorMakesNoRequestAndNoWrite() throws Exception {
        FakeStore store = new FakeStore(builtinRows());
        FakeFetcher fetcher = sameVersionFetcher();
        ExecutorService pool = newPool(4);
        try {
            RefreshResult result = MetaUpdateChecker.check(false, store, fetcher, pool, 10_000L);

            assertEquals(0, fetcher.callSnapshot().size());
            assertTrue(store.recordedIdSnapshot().isEmpty());
            assertTrue(result.errors.isEmpty());
            assertTrue(result.availableUpdates.isEmpty());
            assertEquals(6, result.ready);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test(timeout = 10_000L)
    public void missingScriptIsNotFetchedOrRecordedWhenParallel() throws Exception {
        List<ScriptRow> rows = builtinRows();
        rows.removeIf(r -> r.id.equals("sunny"));
        FakeStore store = new FakeStore(rows);
        FakeFetcher fetcher = sameVersionFetcher();
        ExecutorService pool = newPool(6);
        try {
            RefreshResult result = MetaUpdateChecker.check(true, store, fetcher, pool, 10_000L);

            assertEquals(5, fetcher.callSnapshot().size());
            assertTrue(result.errors.size() == 1);
            assertTrue(result.errors.get(0),
                    result.errors.get(0).startsWith("Sunny's MWI 增强: 尚未安装内置脚本"));
            assertEquals(Arrays.asList("edible", "labyrinth", "combat-bridge", "mwitools",
                    "ranged"), store.recordedIdSnapshot());
            assertNull("missing script must not be recorded", store.recordedErrors.get("sunny"));
            assertEquals(6, result.ready);
        } finally {
            pool.shutdownNow();
        }
    }
}
