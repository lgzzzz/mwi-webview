package com.lgz.mwishell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Pure JVM unit tests for {@link StartupTrace}. Every test injects a fake clock
 * so no Android runtime method is ever invoked.
 */
public class StartupTraceTest {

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

        void set(long ms) {
            now.set(ms);
        }
    }

    @Test
    public void constructorUsesInjectedClockAndClampsTotal() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(800, clock);

        assertEquals(800, trace.getStartedAtMs());
        assertEquals(0, trace.getFinishedAtMs());
        assertFalse(trace.isCompleted());

        clock.advance(200);
        assertEquals(400, trace.getTotalMs());

        clock.set(700);
        assertEquals(0, trace.getTotalMs());

        clock.set(1500);
        assertEquals(700, trace.getTotalMs());
    }

    @Test
    public void defineStepPreservesDefinitionOrderAndIgnoresDuplicates() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);

        trace.defineStep("a", "Step A", false);
        trace.defineStep("b", "Step B", true);
        trace.defineStep("c", "Step C", false);
        trace.defineStep("a", "Changed A", true);

        List<StartupTrace.Step> steps = trace.getSteps();
        assertEquals(3, steps.size());

        assertEquals("a", steps.get(0).id);
        assertEquals("Step A", steps.get(0).label);
        assertFalse(steps.get(0).background);
        assertEquals(StartupTrace.Status.PENDING, steps.get(0).status);
        assertEquals(0, steps.get(0).startedAtMs);
        assertEquals(0, steps.get(0).endedAtMs);
        assertEquals("", steps.get(0).detail);

        assertEquals("b", steps.get(1).id);
        assertEquals("Step B", steps.get(1).label);
        assertTrue(steps.get(1).background);

        assertEquals("c", steps.get(2).id);

        StartupTrace.Step first = trace.getStep("a");
        assertEquals("Step A", first.label);
        assertFalse(first.background);
    }

    @Test
    public void startAndFinishRecordDurations() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(900, clock);
        trace.defineStep("init", "初始化", false);

        clock.advance(100);
        trace.startStep("init");

        StartupTrace.Step running = trace.getStep("init");
        assertEquals(StartupTrace.Status.RUNNING, running.status);
        assertEquals(1100, running.startedAtMs);
        assertEquals(0, running.endedAtMs);
        assertEquals("", running.detail);

        StartupTrace.Step current = trace.getCurrentStep();
        assertNotNull(current);
        assertEquals("init", current.id);
        assertEquals(1100, current.startedAtMs);

        clock.advance(60);
        assertEquals(60, trace.getElapsedMs("init"));

        trace.finishStep("init", true, "窗口就绪");
        StartupTrace.Step done = trace.getStep("init");
        assertEquals(StartupTrace.Status.DONE, done.status);
        assertEquals(1100, done.startedAtMs);
        assertEquals(1160, done.endedAtMs);
        assertEquals("窗口就绪", done.detail);
        assertEquals(60, trace.getElapsedMs("init"));
        assertNull(trace.getCurrentStep());

        clock.advance(40);
        assertEquals(60, trace.getElapsedMs("init"));
    }

    @Test
    public void finishWithoutStartRecordsZeroDurationAndKeepsFirstTerminal() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.defineStep("late", "Late", false);

        clock.advance(25);
        trace.finishStep("late", true, "直接完成");

        StartupTrace.Step step = trace.getStep("late");
        assertEquals(StartupTrace.Status.DONE, step.status);
        assertEquals(1025, step.startedAtMs);
        assertEquals(1025, step.endedAtMs);
        assertEquals("直接完成", step.detail);
        assertEquals(0, trace.getElapsedMs("late"));

        clock.advance(50);
        trace.finishStep("late", false, "不应覆盖");

        step = trace.getStep("late");
        assertEquals(StartupTrace.Status.DONE, step.status);
        assertEquals("直接完成", step.detail);
        assertEquals(1025, step.endedAtMs);
        assertEquals(0, trace.getElapsedMs("late"));
    }

    @Test
    public void finishStatusMappingNormalizesPendingAndRunningToDone() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);

        trace.defineStep("run", "Run", false);
        trace.startStep("run");
        clock.advance(10);
        trace.finishStep("run", StartupTrace.Status.RUNNING, "running->done");
        StartupTrace.Step run = trace.getStep("run");
        assertEquals(StartupTrace.Status.DONE, run.status);
        assertEquals("running->done", run.detail);
        assertEquals(1000, run.startedAtMs);
        assertEquals(1010, run.endedAtMs);

        trace.defineStep("pend", "Pend", false);
        clock.advance(10);
        trace.finishStep("pend", StartupTrace.Status.PENDING, null);
        StartupTrace.Step pend = trace.getStep("pend");
        assertEquals(StartupTrace.Status.DONE, pend.status);
        assertEquals(1020, pend.startedAtMs);
        assertEquals(1020, pend.endedAtMs);
        assertEquals("", pend.detail);

        trace.defineStep("fail", "Fail", false);
        trace.startStep("fail");
        clock.advance(5);
        trace.finishStep("fail", StartupTrace.Status.FAILED, "boom");
        StartupTrace.Step fail = trace.getStep("fail");
        assertEquals(StartupTrace.Status.FAILED, fail.status);
        assertEquals("boom", fail.detail);
        assertEquals(5, trace.getElapsedMs("fail"));
    }

    @Test
    public void finishWithFalseMarksFailedAndNormalizesNullDetail() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.startStep("net");

        clock.advance(30);
        trace.finishStep("net", false, null);

        StartupTrace.Step step = trace.getStep("net");
        assertEquals(StartupTrace.Status.FAILED, step.status);
        assertEquals(1000, step.startedAtMs);
        assertEquals(1030, step.endedAtMs);
        assertEquals("", step.detail);
        assertEquals(30, trace.getElapsedMs("net"));
        assertNull(trace.getCurrentStep());
    }

    @Test
    public void skipUnstartedStepKeepsZeroTimestampsAndUpdatesDetail() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.defineStep("never", "Never", false);

        clock.advance(10);
        trace.skipStep("never", "无需执行");

        StartupTrace.Step step = trace.getStep("never");
        assertEquals(StartupTrace.Status.SKIPPED, step.status);
        assertEquals(0, step.startedAtMs);
        assertEquals(0, step.endedAtMs);
        assertEquals("无需执行", step.detail);
        assertEquals(0, trace.getElapsedMs("never"));
        assertNull(trace.getCurrentStep());

        clock.advance(50);
        trace.skipStep("never", "仍无需执行");
        step = trace.getStep("never");
        assertEquals("仍无需执行", step.detail);
        assertEquals(0, step.startedAtMs);
        assertEquals(0, step.endedAtMs);
        assertEquals(0, trace.getElapsedMs("never"));
    }

    @Test
    public void skipStartedStepRecordsEndOnceAndUpdatesDetail() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.defineStep("mid", "Mid", false);
        trace.startStep("mid");

        clock.advance(40);
        trace.skipStep("mid", "第一次跳过");

        StartupTrace.Step step = trace.getStep("mid");
        assertEquals(StartupTrace.Status.SKIPPED, step.status);
        assertEquals(1000, step.startedAtMs);
        assertEquals(1040, step.endedAtMs);
        assertEquals("第一次跳过", step.detail);
        assertEquals(40, trace.getElapsedMs("mid"));
        assertNull(trace.getCurrentStep());

        clock.advance(100);
        trace.skipStep("mid", "更新说明");
        step = trace.getStep("mid");
        assertEquals("更新说明", step.detail);
        assertEquals(1000, step.startedAtMs);
        assertEquals(1040, step.endedAtMs);
        assertEquals(40, trace.getElapsedMs("mid"));
    }

    @Test
    public void autoCreatesUndefinedStepsOnStartFinishAndSkip() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);

        trace.startStep("auto-start");
        StartupTrace.Step started = trace.getStep("auto-start");
        assertNotNull(started);
        assertEquals("auto-start", started.label);
        assertFalse(started.background);
        assertEquals(StartupTrace.Status.RUNNING, started.status);
        assertEquals(1000, started.startedAtMs);
        assertEquals(0, started.endedAtMs);
        assertEquals("", started.detail);

        clock.advance(20);
        trace.finishStep("auto-finish", true, "done");
        StartupTrace.Step finished = trace.getStep("auto-finish");
        assertNotNull(finished);
        assertEquals("auto-finish", finished.label);
        assertFalse(finished.background);
        assertEquals(StartupTrace.Status.DONE, finished.status);
        assertEquals(1020, finished.startedAtMs);
        assertEquals(1020, finished.endedAtMs);

        trace.skipStep("auto-skip", null);
        StartupTrace.Step skipped = trace.getStep("auto-skip");
        assertNotNull(skipped);
        assertEquals("auto-skip", skipped.label);
        assertFalse(skipped.background);
        assertEquals(StartupTrace.Status.SKIPPED, skipped.status);
        assertEquals(0, skipped.startedAtMs);
        assertEquals(0, skipped.endedAtMs);
        assertEquals("", skipped.detail);

        List<StartupTrace.Step> steps = trace.getSteps();
        assertEquals(3, steps.size());
        assertEquals("auto-start", steps.get(0).id);
        assertEquals("auto-finish", steps.get(1).id);
        assertEquals("auto-skip", steps.get(2).id);
    }

    @Test
    public void currentStepSelectsLatestStartedNonBackgroundRunningStep() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.defineStep("a", "A", false);
        trace.defineStep("bg", "BG", true);
        trace.defineStep("b", "B", false);

        assertNull(trace.getCurrentStep());

        trace.startStep("a");
        assertEquals("a", trace.getCurrentStep().id);

        clock.advance(10);
        trace.startStep("bg");
        assertEquals("a", trace.getCurrentStep().id);

        clock.advance(10);
        trace.startStep("b");
        assertEquals("b", trace.getCurrentStep().id);

        trace.startStep("a");
        assertEquals(1000, trace.getStep("a").startedAtMs);
        assertEquals("b", trace.getCurrentStep().id);

        trace.finishStep("b", true, "ok");
        assertEquals("a", trace.getCurrentStep().id);

        trace.finishStep("a", true, "ok");
        assertNull(trace.getCurrentStep());
        assertEquals(StartupTrace.Status.RUNNING, trace.getStep("bg").status);
    }

    @Test
    public void currentStepTieBreaksByDefinitionOrderAndPrefersLaterStart() {
        FakeClock clock = new FakeClock(500);
        StartupTrace trace = new StartupTrace(500, clock);
        trace.defineStep("defined-first", "First", false);
        trace.defineStep("defined-last", "Last", false);

        // Same clock instant: the later defined step wins even though it started first.
        trace.startStep("defined-last");
        trace.startStep("defined-first");
        assertEquals(500, trace.getStep("defined-first").startedAtMs);
        assertEquals(500, trace.getStep("defined-last").startedAtMs);
        assertEquals("defined-last", trace.getCurrentStep().id);

        FakeClock clock2 = new FakeClock(1000);
        StartupTrace trace2 = new StartupTrace(1000, clock2);
        trace2.defineStep("early", "Early", false);
        trace2.defineStep("late", "Late", false);
        trace2.startStep("late");
        clock2.advance(10);
        trace2.startStep("early");
        // A later start time wins regardless of definition order.
        assertEquals("early", trace2.getCurrentStep().id);
    }

    @Test
    public void completeFreezesTotalClearsCurrentAndAllowsBackgroundUpdates() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(900, clock);
        trace.defineStep("ui", "UI", false);
        trace.defineStep("bg", "BG", true);

        clock.advance(100);
        trace.startStep("ui");
        trace.startStep("bg");
        clock.advance(50);
        trace.finishStep("ui", true, "first frame");

        assertEquals(50, trace.getElapsedMs("bg"));
        assertNull(trace.getCurrentStep());

        trace.complete();
        assertTrue(trace.isCompleted());
        assertEquals(1150, trace.getFinishedAtMs());
        assertEquals(250, trace.getTotalMs());
        assertNull(trace.getCurrentStep());

        clock.advance(500);
        assertEquals(250, trace.getTotalMs());
        assertEquals(50, trace.getElapsedMs("bg"));

        trace.complete();
        assertEquals(1150, trace.getFinishedAtMs());
        assertEquals(250, trace.getTotalMs());

        trace.finishStep("bg", true, "late finish");
        StartupTrace.Step bg = trace.getStep("bg");
        assertEquals(StartupTrace.Status.DONE, bg.status);
        assertEquals(1650, bg.endedAtMs);
        assertEquals(550, trace.getElapsedMs("bg"));
        assertEquals(250, trace.getTotalMs());
        assertNull(trace.getCurrentStep());

        trace.defineStep("bg2", "BG2", true);
        clock.advance(100);
        trace.startStep("bg2");
        assertEquals(1750, trace.getStep("bg2").startedAtMs);
        assertEquals(0, trace.getElapsedMs("bg2"));

        clock.advance(50);
        trace.finishStep("bg2", true, null);
        assertEquals(StartupTrace.Status.DONE, trace.getStep("bg2").status);
        assertEquals(50, trace.getElapsedMs("bg2"));
        assertEquals(250, trace.getTotalMs());
        assertNull(trace.getCurrentStep());
    }

    @Test
    public void completeIsIdempotentAndClampsNegativeValues() {
        FakeClock clock = new FakeClock(500);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.startStep("a");

        trace.complete();
        assertTrue(trace.isCompleted());
        assertEquals(500, trace.getFinishedAtMs());
        assertEquals(0, trace.getTotalMs());
        assertEquals(0, trace.getElapsedMs("a"));

        clock.set(200);
        trace.complete();
        assertEquals(500, trace.getFinishedAtMs());
        assertEquals(0, trace.getTotalMs());

        FakeClock clock2 = new FakeClock(1000);
        StartupTrace trace2 = new StartupTrace(1000, clock2);
        trace2.startStep("b");
        clock2.set(900);
        assertEquals(0, trace2.getTotalMs());
        assertEquals(0, trace2.getElapsedMs("b"));
        trace2.finishStep("b", true, null);
        assertEquals(0, trace2.getElapsedMs("b"));
    }

    @Test
    public void restartFromTerminalResetsStep() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.defineStep("work", "Work", false);

        trace.startStep("work");
        clock.advance(20);
        trace.finishStep("work", false, "首次失败");
        clock.advance(20);
        trace.startStep("work");

        StartupTrace.Step step = trace.getStep("work");
        assertEquals(StartupTrace.Status.RUNNING, step.status);
        assertEquals(1040, step.startedAtMs);
        assertEquals(0, step.endedAtMs);
        assertEquals("", step.detail);
        assertEquals("work", trace.getCurrentStep().id);
        assertEquals(0, trace.getElapsedMs("work"));

        clock.advance(10);
        trace.finishStep("work", true, "重试成功");
        step = trace.getStep("work");
        assertEquals(StartupTrace.Status.DONE, step.status);
        assertEquals(1040, step.startedAtMs);
        assertEquals(1050, step.endedAtMs);
        assertEquals(10, trace.getElapsedMs("work"));
        assertEquals("重试成功", step.detail);

        clock.advance(5);
        trace.skipStep("work", "再次跳过");
        assertEquals(StartupTrace.Status.SKIPPED, trace.getStep("work").status);
        clock.advance(5);
        trace.startStep("work");
        step = trace.getStep("work");
        assertEquals(StartupTrace.Status.RUNNING, step.status);
        assertEquals(1060, step.startedAtMs);
        assertEquals(0, step.endedAtMs);
        assertEquals("", step.detail);
    }

    @Test
    public void repeatedStartAndFinishAreIdempotent() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.defineStep("a", "A", false);

        trace.startStep("a");
        clock.advance(10);
        trace.startStep("a");

        StartupTrace.Step step = trace.getStep("a");
        assertEquals(StartupTrace.Status.RUNNING, step.status);
        assertEquals(1000, step.startedAtMs);
        assertEquals(0, step.endedAtMs);

        clock.advance(10);
        trace.finishStep("a", true, "first");
        clock.advance(10);
        trace.finishStep("a", false, "second");
        trace.finishStep("a", StartupTrace.Status.FAILED, "third");

        step = trace.getStep("a");
        assertEquals(StartupTrace.Status.DONE, step.status);
        assertEquals(1000, step.startedAtMs);
        assertEquals(1020, step.endedAtMs);
        assertEquals("first", step.detail);
        assertNull(trace.getCurrentStep());
    }

    @Test
    public void resetStepReturnsTerminalStepToPendingAndCanRestart() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.defineStep("script:a", "Script A", false);
        trace.defineStep("other", "Other", false);

        trace.startStep("script:a");
        clock.advance(30);
        trace.finishStep("script:a", StartupTrace.Status.FAILED, "旧文档失败");
        trace.startStep("other");
        clock.advance(20);
        long totalBefore = trace.getTotalMs();

        trace.resetStep("script:a");

        StartupTrace.Step reset = trace.getStep("script:a");
        assertEquals(StartupTrace.Status.PENDING, reset.status);
        assertEquals(0, reset.startedAtMs);
        assertEquals(0, reset.endedAtMs);
        assertEquals("", reset.detail);
        assertEquals(0, trace.getElapsedMs("script:a"));
        // The reset step is not the current one; other steps and the total are untouched.
        assertEquals("other", trace.getCurrentStep().id);
        assertEquals(StartupTrace.Status.RUNNING, trace.getStep("other").status);
        assertEquals(1030, trace.getStep("other").startedAtMs);
        assertEquals(totalBefore, trace.getTotalMs());
        assertEquals(2, trace.getSteps().size());

        int indexBefore = -1;
        for (int i = 0; i < trace.getSteps().size(); i++) {
            if ("script:a".equals(trace.getSteps().get(i).id)) {
                indexBefore = i;
            }
        }
        assertEquals(0, indexBefore);

        trace.startStep("script:a");
        clock.advance(10);
        trace.finishStep("script:a", true, "新文档成功");
        StartupTrace.Step rerun = trace.getStep("script:a");
        assertEquals(StartupTrace.Status.DONE, rerun.status);
        assertEquals(1050, rerun.startedAtMs);
        assertEquals(1060, rerun.endedAtMs);
        assertEquals(10, trace.getElapsedMs("script:a"));
        assertEquals("新文档成功", rerun.detail);
    }

    @Test
    public void resetStepIsNoOpWhenCompletedOrUnknown() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.defineStep("a", "A", false);
        trace.startStep("a");
        clock.advance(10);
        trace.finishStep("a", true, "done");

        // null / unknown ids never create steps.
        trace.resetStep(null);
        trace.resetStep("unknown");
        assertNull(trace.getStep("unknown"));
        assertEquals(1, trace.getSteps().size());

        clock.advance(40);
        trace.complete();
        long total = trace.getTotalMs();
        trace.resetStep("a");

        StartupTrace.Step step = trace.getStep("a");
        assertEquals(StartupTrace.Status.DONE, step.status);
        assertEquals(1010, step.endedAtMs);
        assertEquals("done", step.detail);
        assertEquals(total, trace.getTotalMs());
        assertTrue(trace.isCompleted());
    }

    @Test
    public void unknownAndNullIdsAreSafe() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);

        trace.defineStep(null, "ignored", false);
        trace.startStep(null);
        trace.finishStep(null, true, "ignored");
        trace.finishStep(null, StartupTrace.Status.FAILED, "ignored");
        trace.skipStep(null, "ignored");

        assertTrue(trace.getSteps().isEmpty());
        assertNull(trace.getStep(null));
        assertNull(trace.getStep("unknown"));
        assertEquals(0, trace.getElapsedMs(null));
        assertEquals(0, trace.getElapsedMs("unknown"));
        assertNull(trace.getCurrentStep());
    }

    @Test
    public void snapshotsAreImmutableAndDetachedFromTraceState() {
        FakeClock clock = new FakeClock(1000);
        StartupTrace trace = new StartupTrace(1000, clock);
        trace.defineStep("a", "A", false);
        trace.startStep("a");

        StartupTrace.Step earlySnapshot = trace.getStep("a");
        StartupTrace.Step earlyCurrent = trace.getCurrentStep();
        List<StartupTrace.Step> earlySteps = trace.getSteps();
        assertNotSame(earlySnapshot, trace.getStep("a"));
        assertNotSame(earlySteps, trace.getSteps());

        clock.advance(50);
        trace.finishStep("a", true, "done");
        StartupTrace.Step latest = trace.getStep("a");

        assertEquals(StartupTrace.Status.RUNNING, earlySnapshot.status);
        assertEquals(0, earlySnapshot.endedAtMs);
        assertEquals("", earlySnapshot.detail);
        assertNotNull(earlyCurrent);
        assertEquals(StartupTrace.Status.RUNNING, earlyCurrent.status);
        assertEquals(StartupTrace.Status.RUNNING, earlySteps.get(0).status);
        assertEquals(StartupTrace.Status.DONE, latest.status);
        assertEquals(1050, latest.endedAtMs);
        assertEquals("done", latest.detail);

        try {
            earlySteps.add(latest);
            fail("getSteps() should return an unmodifiable list");
        } catch (UnsupportedOperationException expected) {
            // expected
        }
        try {
            earlySteps.clear();
            fail("getSteps() should return an unmodifiable list");
        } catch (UnsupportedOperationException expected) {
            // expected
        }
        assertEquals(1, trace.getSteps().size());
    }

    @Test
    public void concurrentUpdatesRemainConsistent() throws Exception {
        final int threads = 8;
        final int stepsPerThread = 40;
        final FakeClock clock = new FakeClock(1000);
        final StartupTrace trace = new StartupTrace(1000, clock);

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<?>> futures = new ArrayList<>();
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        try {
            for (int t = 0; t < threads; t++) {
                final int threadIndex = t;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        go.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                    for (int i = 0; i < stepsPerThread; i++) {
                        String id = "t" + threadIndex + "-" + i;
                        trace.defineStep(id, "Step " + id, threadIndex % 2 == 0);
                        trace.startStep(id);
                        if (i % 5 == 0) {
                            trace.skipStep(id, "skip");
                        } else {
                            trace.finishStep(id, i % 3 != 0, "d" + i);
                        }
                    }
                    return null;
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        }

        List<StartupTrace.Step> snapshots = trace.getSteps();
        assertEquals(threads * stepsPerThread, snapshots.size());
        for (StartupTrace.Step step : snapshots) {
            assertNotNull(step.id);
            assertEquals("Step " + step.id, step.label);
            assertTrue(step.status == StartupTrace.Status.DONE
                    || step.status == StartupTrace.Status.FAILED
                    || step.status == StartupTrace.Status.SKIPPED);
        }
        assertNull(trace.getCurrentStep());
    }

    @Test
    public void concurrentCompleteFreezesFinishedAtOnlyOnce() throws Exception {
        final AtomicLong clockCalls = new AtomicLong();
        StartupTrace.Clock countingClock = () -> clockCalls.incrementAndGet() * 10L;
        final StartupTrace trace = new StartupTrace(0, countingClock);

        final int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<?>> futures = new ArrayList<>();
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        try {
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        go.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                    trace.complete();
                    return null;
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        }

        assertTrue(trace.isCompleted());
        assertEquals(10L, trace.getFinishedAtMs());
        assertEquals(10L, trace.getTotalMs());
        assertEquals(1L, clockCalls.get());

        trace.complete();
        assertEquals(10L, trace.getFinishedAtMs());
        assertEquals(1L, clockCalls.get());
    }
}
