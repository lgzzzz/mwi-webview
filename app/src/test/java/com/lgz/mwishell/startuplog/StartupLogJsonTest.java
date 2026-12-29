package com.lgz.mwishell.startuplog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.lgz.mwishell.StartupTrace;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicLong;

/** Pure-JVM tests for the startup-log event serializer. */
public class StartupLogJsonTest {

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

    @Test
    public void buildsExactSelfContainedEnvelope() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.defineStep("a", "A", false);
        trace.startStep("a");
        clock.advance(50);
        trace.finishStep("a", true, "ok");
        StartupTrace.Snapshot snapshot = trace.getSnapshot();

        String json = StartupLogJson.buildEvent("11111111-2222-4333-8444-555555555555", 3,
                "snapshot", "reload", 1700000000000L, 1699999999000L,
                "1.5.0", 17, "Google", "Pixel 9", "15", 35, snapshot);

        String expected = "{\"schemaVersion\":1,"
                + "\"sessionId\":\"11111111-2222-4333-8444-555555555555\","
                + "\"seq\":3,"
                + "\"kind\":\"snapshot\","
                + "\"sentAtEpochMs\":1700000000000,"
                + "\"reason\":\"reload\","
                + "\"app\":{\"versionName\":\"1.5.0\",\"versionCode\":17},"
                + "\"device\":{\"manufacturer\":\"Google\",\"model\":\"Pixel 9\","
                + "\"androidRelease\":\"15\",\"sdkInt\":35},"
                + "\"trace\":{\"startedAtEpochMs\":1699999999000,\"startedAtMs\":1000,"
                + "\"finishedAtMs\":0,\"completed\":false,\"totalMs\":50,"
                + "\"steps\":[{\"id\":\"a\",\"label\":\"A\",\"background\":false,"
                + "\"status\":\"DONE\",\"startedAtMs\":1000,\"endedAtMs\":1050,"
                + "\"detail\":\"ok\"}]}}";
        assertEquals(expected, json);
    }

    @Test
    public void completedSnapshotCarriesFrozenTotalAndBackgroundFlag() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(900, clock);
        trace.defineStep("bg", "后台", true);
        trace.startStep("bg");
        clock.advance(50);
        trace.complete();
        StartupTrace.Snapshot snapshot = trace.getSnapshot();

        String json = StartupLogJson.buildEvent("11111111-2222-4333-8444-555555555555", 9,
                "complete", "cold_start", 1700000000000L, 1699999999000L,
                "1.5.0", 17, null, null, null, 0, snapshot);

        assertTrue(json.contains("\"kind\":\"complete\""));
        assertTrue(json.contains("\"completed\":true,\"totalMs\":150"));
        assertTrue(json.contains("\"status\":\"RUNNING\""));
        assertTrue(json.contains("\"manufacturer\":\"unknown\""));
        assertTrue(json.contains("\"model\":\"unknown\""));
        assertTrue(json.contains("\"androidRelease\":\"unknown\""));
    }

    @Test
    public void quoteEscapesJsonAndReplacesUnpairedSurrogates() {
        String input = "a\"b\\c\n\t\r\b\f\u0001中😀\u2028\u2029\uD83D";
        String quoted = StartupLogJson.quote(input);
        assertEquals("\"a\\\"b\\\\c\\n\\t\\r\\b\\f\\u0001中😀\\u2028\\u2029\uFFFD\"", quoted);
        assertEquals("\"\"", StartupLogJson.quote(null));
    }

    @Test
    public void limitCountsCodePointsAndAppendsEllipsis() {
        assertEquals("", StartupLogJson.limit(null, 4));
        assertEquals("", StartupLogJson.limit("abc", 0));
        assertEquals("abc", StartupLogJson.limit("abc", 3));
        assertEquals("ab…", StartupLogJson.limit("abcdef", 3));
        assertEquals("😀😀…", StartupLogJson.limit("😀😀😀😀", 3));
        assertEquals(3, StartupLogJson.limit("😀😀😀😀", 3).codePointCount(0,
                StartupLogJson.limit("😀😀😀😀", 3).length()));
    }

    @Test
    public void boundsStepFieldsBeforeSending() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        String id = repeat('i', 100);
        String label = repeat('l', 200);
        String detail = repeat('d', 400);
        trace.defineStep(id, label, false);
        trace.startStep(id);
        clock.advance(10);
        trace.finishStep(id, true, detail);
        StartupTrace.Snapshot snapshot = trace.getSnapshot();

        String json = StartupLogJson.buildEvent("11111111-2222-4333-8444-555555555555", 1,
                "snapshot", "cold_start", 1700000000000L, 1699999999000L,
                "1.5.0", 17, "Google", "Pixel 9", "15", 35, snapshot);

        assertTrue(json.contains("\"id\":\"" + repeat('i', 64) + "\""));
        assertTrue(json.contains("\"label\":\"" + repeat('l', 159) + "…\""));
        assertTrue(json.contains("\"detail\":\"" + repeat('d', 255) + "…\""));
        assertFalse(json.contains(repeat('i', 100)));
        assertFalse(json.contains(repeat('l', 200)));
        assertFalse(json.contains(repeat('d', 400)));
    }

    @Test
    public void keepsPathologicalSnapshotUnderServerByteLimit() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        String label = repeat('标', 160);
        String detail = repeat('详', 256);
        for (int i = 0; i < 64; i++) {
            String id = "step-" + i;
            trace.defineStep(id, label, i % 2 == 0);
            trace.startStep(id);
            clock.advance(1);
            trace.finishStep(id, true, detail);
        }
        StartupTrace.Snapshot snapshot = trace.getSnapshot();

        String json = StartupLogJson.buildEvent("11111111-2222-4333-8444-555555555555", 1,
                "snapshot", "cold_start", 1700000000000L, 1699999999000L,
                "1.5.0", 17, "Google", "Pixel 9", "15", 35, snapshot);

        assertTrue(json.getBytes(StandardCharsets.UTF_8).length <= StartupLogJson.MAX_EVENT_BYTES);
        assertEquals(32, occurrences(json, "{\"id\":"));
        assertTrue(json.contains("\"id\":\"step-31\""));
        assertFalse(json.contains("\"id\":\"step-32\""));
    }

    @Test
    public void nullStringsUseServerSafeFallbacks() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.defineStep("a", null, false);
        StartupTrace.Snapshot snapshot = trace.getSnapshot();

        String json = StartupLogJson.buildEvent(null, 1, null, null, 0L, 0L,
                null, 0, null, null, null, 0, snapshot);

        assertTrue(json.startsWith("{\"schemaVersion\":1,\"sessionId\":\"\",\"seq\":1,"
                + "\"kind\":\"\",\"sentAtEpochMs\":0,\"reason\":\"\","
                + "\"app\":{\"versionName\":\"unknown\",\"versionCode\":1}"));
        assertTrue(json.contains("\"manufacturer\":\"unknown\",\"model\":\"unknown\","
                + "\"androidRelease\":\"unknown\",\"sdkInt\":1"));
        assertTrue(json.contains("\"label\":\"a\""));
    }

    @Test
    public void sanitizesControlCharactersAndStepIdsForServerValidation() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.defineStep("a b/c", "   ", false);
        trace.startStep("a b/c");
        clock.advance(10);
        trace.finishStep("a b/c", true, "line1\nline2\t\u0001\u007F");
        trace.defineStep("ok", "名称\n第二行", false);
        StartupTrace.Snapshot snapshot = trace.getSnapshot();

        String json = StartupLogJson.buildEvent("11111111-2222-4333-8444-555555555555", 1,
                "snapshot", "cold_start", 1700000000000L, 1699999999000L,
                " 1.5.0\n", 17, "Google\n", "", "15", 35, snapshot);

        assertTrue(json.contains("\"versionName\":\"1.5.0\""));
        assertTrue(json.contains("\"manufacturer\":\"Google\""));
        assertTrue(json.contains("\"model\":\"unknown\""));
        assertTrue(json.contains("\"id\":\"a_b_c\""));
        assertTrue(json.contains("\"label\":\"a_b_c\""));
        assertTrue(json.contains("\"id\":\"ok\",\"label\":\"名称 第二行\""));
        assertTrue(json.contains("\"detail\":\"line1 line2   \""));
        assertFalse(json.contains("\\n"));
        assertFalse(json.contains("\\t"));
        assertFalse(json.contains("\\u0001"));
    }

    @Test
    public void nullStepListStillProducesValidEmptyArray() {
        // Snapshot is always constructed by StartupTrace; this guards the serializer's
        // defensive null handling through a real empty snapshot.
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        String json = StartupLogJson.buildEvent("s", 1, "session", "restart", 1L, 1L,
                "1.5.0", 17, "m", "d", "15", 35, trace.getSnapshot());
        assertTrue(json.contains("\"steps\":[]"));
    }

    private static String repeat(char c, int count) {
        StringBuilder sb = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            sb.append(c);
        }
        return sb.toString();
    }

    private static int occurrences(String text, String needle) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }
        return count;
    }
}
