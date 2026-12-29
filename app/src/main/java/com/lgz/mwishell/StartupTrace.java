package com.lgz.mwishell;

import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thread-safe model of one app startup trace.
 *
 * <p>Steps are stored in definition order and exposed only through immutable
 * {@link Step} snapshots. State access is synchronized internally; optional
 * {@link Listener}s are notified with an immutable {@link Snapshot} after a
 * real state change, outside the internal lock. The clock is injectable so
 * unit tests do not touch the Android runtime.</p>
 */
public final class StartupTrace {

    public enum Status { PENDING, RUNNING, DONE, FAILED, SKIPPED }

    public interface Clock {
        long nowMs();
    }

    /** Immutable snapshot of a single startup step. */
    public static final class Step {
        public final String id;
        public final String label;
        public final boolean background;
        public final Status status;
        public final long startedAtMs;
        public final long endedAtMs;
        public final String detail;

        private Step(String id, String label, boolean background, Status status,
                     long startedAtMs, long endedAtMs, String detail) {
            this.id = id;
            this.label = label;
            this.background = background;
            this.status = status;
            this.startedAtMs = startedAtMs;
            this.endedAtMs = endedAtMs;
            this.detail = detail;
        }

        public String getId() { return id; }

        public String getLabel() { return label; }

        public boolean isBackground() { return background; }

        public Status getStatus() { return status; }

        public long getStartedAtMs() { return startedAtMs; }

        public long getEndedAtMs() { return endedAtMs; }

        public String getDetail() { return detail; }
    }

    /**
     * Immutable snapshot of the whole trace at one revision. {@link #totalMs} is
     * frozen once the trace is completed and otherwise reflects {@link #capturedAtMs}.
     */
    public static final class Snapshot {
        public final long startedAtMs;
        public final long finishedAtMs;
        public final long capturedAtMs;
        public final boolean completed;
        public final long totalMs;
        public final long revision;
        public final List<Step> steps;

        private Snapshot(long startedAtMs, long finishedAtMs, long capturedAtMs,
                         boolean completed, long totalMs, long revision, List<Step> steps) {
            this.startedAtMs = startedAtMs;
            this.finishedAtMs = finishedAtMs;
            this.capturedAtMs = capturedAtMs;
            this.completed = completed;
            this.totalMs = totalMs;
            this.revision = revision;
            this.steps = steps;
        }

        public Step getStep(String id) {
            if (id == null) {
                return null;
            }
            for (Step step : steps) {
                if (id.equals(step.id)) {
                    return step;
                }
            }
            return null;
        }
    }

    /**
     * Receives an immutable snapshot after each real trace change. Callbacks run
     * outside the trace lock and must be fast and non-blocking.
     */
    public interface Listener {
        void onTraceChanged(Snapshot snapshot);
    }

    private static final class MutableStep {
        final String id;
        final String label;
        final boolean background;
        Status status = Status.PENDING;
        long startedAtMs;
        long endedAtMs;
        String detail = "";

        MutableStep(String id, String label, boolean background) {
            this.id = id;
            this.label = label;
            this.background = background;
        }

        Step snapshot() {
            return new Step(id, label, background, status, startedAtMs, endedAtMs, detail);
        }
    }

    private static final Clock SYSTEM_CLOCK = new Clock() {
        @Override
        public long nowMs() {
            return SystemClock.elapsedRealtime();
        }
    };

    private final Clock clock;
    private final long startedAtMs;
    private final Map<String, MutableStep> steps = new LinkedHashMap<>();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private long finishedAtMs;
    private boolean completed;
    private long revision;

    public StartupTrace() {
        this(SYSTEM_CLOCK.nowMs(), SYSTEM_CLOCK);
    }

    public StartupTrace(long startedAtMs) {
        this(startedAtMs, SYSTEM_CLOCK);
    }

    public StartupTrace(long startedAtMs, Clock clock) {
        this.clock = clock != null ? clock : SYSTEM_CLOCK;
        this.startedAtMs = startedAtMs;
    }

    public void defineStep(String id, String label, boolean background) {
        Snapshot snapshot = null;
        synchronized (this) {
            if (id == null || steps.containsKey(id)) {
                return;
            }
            steps.put(id, new MutableStep(id, label != null ? label : id, background));
            revision++;
            if (!listeners.isEmpty()) {
                snapshot = snapshotLocked(clock.nowMs());
            }
        }
        dispatch(snapshot);
    }

    public void startStep(String id) {
        if (id == null) {
            return;
        }
        Snapshot snapshot = null;
        synchronized (this) {
            MutableStep step = getOrCreate(id);
            if (step.status == Status.RUNNING) {
                // Repeated start while running is a no-op and keeps the original start time.
                return;
            }
            long now = clock.nowMs();
            step.status = Status.RUNNING;
            step.startedAtMs = now;
            step.endedAtMs = 0L;
            step.detail = "";
            revision++;
            if (!listeners.isEmpty()) {
                snapshot = snapshotLocked(now);
            }
        }
        dispatch(snapshot);
    }

    /**
     * Returns an existing step to PENDING and clears its timing/detail. Used when a
     * second top-level navigation starts a fresh page round inside the same trace, so
     * terminal states from the previous document cannot complete the new round.
     *
     * <p>Safe no-op for null/unknown ids, an already-reset step, and once the trace is
     * completed; other steps and the trace total are unaffected. A real reset bumps the
     * revision and notifies listeners outside the lock.</p>
     */
    public void resetStep(String id) {
        if (id == null) {
            return;
        }
        Snapshot snapshot = null;
        synchronized (this) {
            if (completed) {
                return;
            }
            MutableStep step = steps.get(id);
            if (step == null) {
                return;
            }
            if (step.status == Status.PENDING
                    && step.startedAtMs == 0L
                    && step.endedAtMs == 0L
                    && step.detail.isEmpty()) {
                // Already in the reset state: no real change, so no revision bump.
                return;
            }
            step.status = Status.PENDING;
            step.startedAtMs = 0L;
            step.endedAtMs = 0L;
            step.detail = "";
            revision++;
            if (!listeners.isEmpty()) {
                snapshot = snapshotLocked(clock.nowMs());
            }
        }
        dispatch(snapshot);
    }

    public void finishStep(String id, Status status, String detail) {
        if (id == null) {
            return;
        }
        Snapshot snapshot = null;
        synchronized (this) {
            MutableStep step = getOrCreate(id);
            if (isTerminal(step.status)) {
                // The first terminal state wins; repeated finish calls do not overwrite it.
                return;
            }
            Status target = normalizeTerminalStatus(status);
            long now = clock.nowMs();
            if (step.status == Status.PENDING) {
                // Finished without ever being started: start and end at the same instant.
                step.startedAtMs = now;
            }
            step.status = target;
            step.endedAtMs = now;
            step.detail = detail != null ? detail : "";
            revision++;
            if (!listeners.isEmpty()) {
                snapshot = snapshotLocked(now);
            }
        }
        dispatch(snapshot);
    }

    public void finishStep(String id, boolean ok, String detail) {
        finishStep(id, ok ? Status.DONE : Status.FAILED, detail);
    }

    public void skipStep(String id, String detail) {
        if (id == null) {
            return;
        }
        Snapshot snapshot = null;
        synchronized (this) {
            MutableStep step = getOrCreate(id);
            String text = detail != null ? detail : "";
            if (step.status == Status.SKIPPED) {
                // Repeated skip only refreshes the detail; the end time stays as first recorded.
                if (text.equals(step.detail)) {
                    return;
                }
                step.detail = text;
                revision++;
                if (!listeners.isEmpty()) {
                    snapshot = snapshotLocked(clock.nowMs());
                }
            } else {
                long capturedAtMs = 0L;
                boolean haveClock = false;
                if (step.status == Status.PENDING) {
                    step.startedAtMs = 0L;
                    step.endedAtMs = 0L;
                } else {
                    capturedAtMs = clock.nowMs();
                    haveClock = true;
                    step.endedAtMs = capturedAtMs;
                }
                step.status = Status.SKIPPED;
                step.detail = text;
                revision++;
                if (!listeners.isEmpty()) {
                    if (!haveClock) {
                        capturedAtMs = clock.nowMs();
                    }
                    snapshot = snapshotLocked(capturedAtMs);
                }
            }
        }
        dispatch(snapshot);
    }

    public void complete() {
        Snapshot snapshot = null;
        synchronized (this) {
            if (completed) {
                return;
            }
            long now = clock.nowMs();
            finishedAtMs = now;
            completed = true;
            revision++;
            if (!listeners.isEmpty()) {
                snapshot = snapshotLocked(now);
            }
        }
        dispatch(snapshot);
    }

    /** Registers a listener; it is not called for the current state, only future changes. */
    public void addListener(Listener listener) {
        if (listener == null) {
            return;
        }
        synchronized (this) {
            if (!listeners.contains(listener)) {
                listeners.add(listener);
            }
        }
    }

    public void removeListener(Listener listener) {
        if (listener == null) {
            return;
        }
        synchronized (this) {
            listeners.remove(listener);
        }
    }

    /** Immutable snapshot of the current trace state, including the current total. */
    public synchronized Snapshot getSnapshot() {
        return snapshotLocked(clock.nowMs());
    }

    public synchronized boolean isCompleted() {
        return completed;
    }

    public synchronized long getStartedAtMs() {
        return startedAtMs;
    }

    public synchronized long getFinishedAtMs() {
        return finishedAtMs;
    }

    public synchronized long getTotalMs() {
        long end = completed ? finishedAtMs : clock.nowMs();
        return Math.max(0L, end - startedAtMs);
    }

    public synchronized long getElapsedMs(String id) {
        if (id == null) {
            return 0L;
        }
        MutableStep step = steps.get(id);
        if (step == null) {
            return 0L;
        }
        switch (step.status) {
            case PENDING:
                return 0L;
            case RUNNING: {
                // Once the trace is complete, a still-running step is cut off at finishedAtMs.
                long end = completed ? finishedAtMs : clock.nowMs();
                return Math.max(0L, end - step.startedAtMs);
            }
            default:
                return Math.max(0L, step.endedAtMs - step.startedAtMs);
        }
    }

    public synchronized Step getCurrentStep() {
        if (completed) {
            return null;
        }
        MutableStep best = null;
        for (MutableStep step : steps.values()) {
            if (step.status != Status.RUNNING || step.background) {
                continue;
            }
            // Later definition order wins ties because iteration follows definition order.
            if (best == null || step.startedAtMs >= best.startedAtMs) {
                best = step;
            }
        }
        return best == null ? null : best.snapshot();
    }

    public synchronized List<Step> getSteps() {
        List<Step> snapshots = new ArrayList<>(steps.size());
        for (MutableStep step : steps.values()) {
            snapshots.add(step.snapshot());
        }
        return Collections.unmodifiableList(snapshots);
    }

    public synchronized Step getStep(String id) {
        if (id == null) {
            return null;
        }
        MutableStep step = steps.get(id);
        return step == null ? null : step.snapshot();
    }

    /** Must be called while holding the monitor. */
    private Snapshot snapshotLocked(long capturedAtMs) {
        List<Step> snapshots = new ArrayList<>(steps.size());
        for (MutableStep step : steps.values()) {
            snapshots.add(step.snapshot());
        }
        long end = completed ? finishedAtMs : capturedAtMs;
        long totalMs = Math.max(0L, end - startedAtMs);
        return new Snapshot(startedAtMs, finishedAtMs, capturedAtMs, completed,
                totalMs, revision, Collections.unmodifiableList(snapshots));
    }

    private void dispatch(Snapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        for (Listener listener : listeners) {
            try {
                listener.onTraceChanged(snapshot);
            } catch (RuntimeException ignored) {
                // Observers must never break startup or other observers.
            }
        }
    }

    private MutableStep getOrCreate(String id) {
        MutableStep step = steps.get(id);
        if (step == null) {
            step = new MutableStep(id, id, false);
            steps.put(id, step);
        }
        return step;
    }

    private static boolean isTerminal(Status status) {
        return status == Status.DONE || status == Status.FAILED || status == Status.SKIPPED;
    }

    private static Status normalizeTerminalStatus(Status status) {
        if (status == Status.FAILED) {
            return Status.FAILED;
        }
        if (status == Status.SKIPPED) {
            return Status.SKIPPED;
        }
        // PENDING, RUNNING, null and DONE all mean a successful finish.
        return Status.DONE;
    }
}
