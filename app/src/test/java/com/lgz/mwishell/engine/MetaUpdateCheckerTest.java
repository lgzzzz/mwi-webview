package com.lgz.mwishell.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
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
        VERSIONS.put("edible", "0.515");
        VERSIONS.put("labyrinth", "1.6.8");
        VERSIONS.put("combat-bridge", "1.2.20");
        VERSIONS.put("mwitools", "26.4.25");
        VERSIONS.put("ranged", "8.22");
        VERSIONS.put("sunny", "2.0.19");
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
        final List<String> recordedIds = new ArrayList<>();
        final Map<String, String> recordedErrors = new HashMap<>();
        final Map<String, String> recordedUpdateUrls = new HashMap<>();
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
    }

    static final class FakeFetcher implements MetaUpdateChecker.Fetcher {
        final Map<String, String> responses = new HashMap<>();
        final Set<String> failUrls = new HashSet<>();
        final List<String> calls = new ArrayList<>();

        @Override
        public String fetch(String url) throws IOException {
            calls.add(url);
            if (failUrls.contains(url)) {
                throw new IOException("boom for " + url);
            }
            String text = responses.get(url);
            if (text == null) {
                throw new IOException("unexpected URL: " + url);
            }
            return text;
        }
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
        assertEquals("26.4.25", u.currentVersion);
        assertEquals("26.5.0", u.latestVersion);
        // getters mirror the fields
        assertEquals(u.id, u.getId());
        assertEquals(u.name, u.getName());
        assertEquals("26.4.25", u.getCurrentVersion());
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
        assertEquals("26.4.25", mw.version);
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
        fetcher.responses.put(updateUrl("edible"), meta("[银河奶牛]食用工具", "0.515"));

        RefreshResult result = MetaUpdateChecker.check(true, store, fetcher);

        assertTrue(result.availableUpdates.isEmpty());
        assertTrue(result.errors.isEmpty());
        assertEquals(6, result.ready);
        assertEquals("1.6.8", store.byId("labyrinth").version);
    }

    @Test
    public void downloadEndpointsAreNeverCalledEvenIfTheyWouldFail() {
        List<ScriptRow> rows = builtinRows();
        FakeStore store = new FakeStore(rows);
        FakeFetcher fetcher = sameVersionFetcher();
        fetcher.responses.put(updateUrl("ranged"), meta("Ranged Way Idle", "8.23"));
        // Any attempt to fetch a download URL would throw and show up in result.errors.
        for (ScriptCatalog.Source src : ScriptCatalog.SOURCES) {
            fetcher.failUrls.add(downloadUrl(src.id));
        }

        RefreshResult result = MetaUpdateChecker.check(true, store, fetcher);

        assertTrue("must not touch download URLs: " + result.errors, result.errors.isEmpty());
        assertEquals(1, result.availableUpdates.size());
        assertEquals("ranged", result.availableUpdates.get(0).id);
        assertEquals("8.23", result.availableUpdates.get(0).latestVersion);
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
        assertEquals("26.4.25", mw.version);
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
}
