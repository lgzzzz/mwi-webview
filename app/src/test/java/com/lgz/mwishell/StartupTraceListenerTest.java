package com.lgz.mwishell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** Pure-JVM tests for the StartupTrace observer API. */
public class StartupTraceListenerTest {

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
    public void listenerSeesRealChangesInOrderWithRevisions() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(900, clock);
        List<StartupTrace.Snapshot> events = new ArrayList<>();
        trace.addListener(events::add);

        assertEquals(0, trace.getSnapshot().revision);
        assertTrue(events.isEmpty());

        trace.defineStep("a", "A", false);
        clock.advance(20);
        trace.startStep("a");
        clock.advance(30);
        trace.finishStep("a", true, "ok");
        clock.advance(10);
        trace.complete();

        assertEquals(4, events.size());
        assertEquals(1, events.get(0).revision);
        assertEquals(StartupTrace.Status.PENDING, events.get(0).getStep("a").status);
        assertEquals(100, events.get(0).totalMs);

        assertEquals(2, events.get(1).revision);
        assertEquals(StartupTrace.Status.RUNNING, events.get(1).getStep("a").status);
        assertEquals(1020, events.get(1).getStep("a").startedAtMs);
        assertEquals(120, events.get(1).totalMs);

        assertEquals(3, events.get(2).revision);
        assertEquals(StartupTrace.Status.DONE, events.get(2).getStep("a").status);
        assertEquals("ok", events.get(2).getStep("a").detail);
        assertEquals(150, events.get(2).totalMs);

        assertEquals(4, events.get(3).revision);
        assertTrue(events.get(3).completed);
        assertEquals(1060, events.get(3).finishedAtMs);
        assertEquals(160, events.get(3).totalMs);
    }

    @Test
    public void noOpMutationsDoNotNotify() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(900, clock);
        List<StartupTrace.Snapshot> events = new ArrayList<>();
        trace.addListener(events::add);

        trace.defineStep("a", "A", false);
        trace.defineStep("a", "Changed", true);
        trace.defineStep(null, "ignored", false);
        trace.startStep("a");
        trace.startStep("a");
        trace.startStep(null);
        trace.finishStep("a", true, "first");
        clock.advance(50);
        trace.finishStep("a", false, "second");
        trace.finishStep(null, true, "ignored");
        clock.advance(50);
        trace.complete();
        trace.complete();

        assertEquals(4, events.size());
        assertEquals(1, events.get(0).revision);
        assertEquals(2, events.get(1).revision);
        assertEquals(3, events.get(2).revision);
        assertEquals(4, events.get(3).revision);
        assertEquals(StartupTrace.Status.DONE, trace.getStep("a").status);
    }

    @Test
    public void skipNotifiesOnlyWhenSomethingChanges() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        List<StartupTrace.Snapshot> events = new ArrayList<>();
        trace.addListener(events::add);

        trace.defineStep("a", "A", false);
        trace.skipStep("a", "same");
        trace.skipStep("a", "same");
        clock.advance(10);
        trace.skipStep("a", "changed");
        trace.skipStep(null, "ignored");

        assertEquals(3, events.size());
        assertEquals(StartupTrace.Status.SKIPPED, events.get(1).getStep("a").status);
        assertEquals("same", events.get(1).getStep("a").detail);
        assertEquals(2, events.get(1).revision);
        assertEquals("changed", events.get(2).getStep("a").detail);
        assertEquals(3, events.get(2).revision);
    }

    @Test(timeout = 5000)
    public void listenersRunOutsideLockAndExceptionsAreIsolated() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(900, clock);
        List<StartupTrace.Snapshot> delivered = new ArrayList<>();
        trace.addListener(snapshot -> {
            throw new IllegalStateException("broken observer");
        });
        trace.addListener(snapshot -> {
            assertNotNull(snapshot);
            // Re-entering the trace must not deadlock and must not corrupt its state.
            assertNotNull(trace.getSnapshot());
            assertNotNull(trace.getSteps());
            trace.getTotalMs();
            delivered.add(snapshot);
        });

        trace.defineStep("a", "A", false);
        trace.startStep("a");
        trace.finishStep("a", true, "ok");

        assertEquals(3, delivered.size());
        assertEquals(StartupTrace.Status.DONE, trace.getStep("a").status);
    }

    @Test
    public void snapshotsAreImmutableAndDetachedFromLaterState() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(900, clock);
        List<StartupTrace.Snapshot> events = new ArrayList<>();
        trace.addListener(events::add);

        trace.defineStep("a", "A", false);
        StartupTrace.Snapshot first = events.get(0);

        clock.advance(10);
        trace.startStep("a");
        trace.finishStep("a", true, "done");

        assertEquals(StartupTrace.Status.PENDING, first.getStep("a").status);
        assertEquals(StartupTrace.Status.DONE, events.get(2).getStep("a").status);
        assertFalse(first.completed);
        try {
            first.steps.clear();
            fail("snapshot steps should be unmodifiable");
        } catch (UnsupportedOperationException expected) {
            // expected
        }
        assertEquals(1, trace.getSteps().size());
    }

    @Test
    public void postCompleteBackgroundUpdateStillNotifiesWithFrozenTotal() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(900, clock);
        List<StartupTrace.Snapshot> events = new ArrayList<>();
        trace.addListener(events::add);

        trace.defineStep("ui", "UI", false);
        trace.defineStep("bg", "BG", true);
        trace.startStep("ui");
        trace.startStep("bg");
        clock.advance(50);
        trace.finishStep("ui", true, "first");
        trace.complete();
        int completeIndex = events.size() - 1;
        StartupTrace.Snapshot completed = events.get(completeIndex);
        assertTrue(completed.completed);
        assertEquals(150, completed.totalMs);

        clock.advance(500);
        trace.finishStep("bg", true, "late finish");

        StartupTrace.Snapshot late = events.get(events.size() - 1);
        assertTrue(late.revision > completed.revision);
        assertTrue(late.completed);
        assertEquals(150, late.totalMs);
        assertEquals(1050, late.finishedAtMs);
        assertEquals(StartupTrace.Status.DONE, late.getStep("bg").status);
        assertEquals(1550, late.getStep("bg").endedAtMs);

        trace.complete();
        assertEquals(7, events.size());
    }

    @Test
    public void removedListenerStopsReceivingEvents() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(900, clock);
        List<StartupTrace.Snapshot> events = new ArrayList<>();
        StartupTrace.Listener listener = events::add;
        trace.addListener(listener);
        trace.addListener(listener);

        trace.defineStep("a", "A", false);
        assertEquals(1, events.size());

        trace.removeListener(listener);
        trace.startStep("a");
        trace.complete();
        assertEquals(1, events.size());
    }
}
