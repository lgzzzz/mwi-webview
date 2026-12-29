package com.lgz.mwishell.engine;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 1.2.0 update check: metadata only. For every script it fetches the source's
 * {@code @updateURL} (a greasyfork {@code .meta.js} or, for combat-bridge, the full
 * script whose header is parsed) and compares {@code @version} with the version currently
 * stored in the app. A newer remote version ends up in
 * {@link RefreshResult#availableUpdates}.
 *
 * <p>Deliberately it never fetches the {@code @downloadURL}, never fetches a
 * {@code @require}, and has no access to a save-install operation: the app's bundled
 * scripts are the only code source and updates are notification-only.</p>
 *
 * <p>Pure Java: JVM tests inject a fake {@link Fetcher} and {@link Store}.</p>
 *
 * <p>The three-argument {@link #check(boolean, Store, Fetcher)} keeps the original serial
 * behaviour (a direct executor that runs each task inline). The five-argument overload
 * runs every installed script's fetch + parse + version comparison as its own task on
 * the supplied {@link Executor}, collects the results against one whole-check deadline,
 * and performs all {@link Store} writes on the calling thread in
 * {@link ScriptCatalog#SOURCES} order. Workers never touch the store, so a task that
 * finishes after its deadline cannot write late results.</p>
 */
final class MetaUpdateChecker {

    interface Fetcher {
        String fetch(String url) throws IOException;
    }

    interface Store {
        List<ScriptRow> loadAllMeta();

        void recordCheck(String id, long at, String error, String updateUrl, String downloadUrl);

        int countReady();
    }

    /** Sentinel: run without a whole-check deadline (the serial entry point). */
    private static final long NO_DEADLINE_MS = Long.MAX_VALUE;
    private static final String TIMEOUT_DETAIL = "检查超时";
    private static final String INTERRUPTED_DETAIL = "检查被中断";
    private static final Executor DIRECT_EXECUTOR = Runnable::run;

    private MetaUpdateChecker() {
    }

    /**
     * Serial, no-deadline entry point: every request runs inline on the calling thread.
     */
    static RefreshResult check(boolean checkUpdates, Store store, Fetcher fetcher) {
        return check(checkUpdates, store, fetcher, DIRECT_EXECUTOR, NO_DEADLINE_MS);
    }

    /**
     * @param checkUpdates when false no network request is made and only the current
     *                     {@link RefreshResult#ready} count is reported (the bundled scripts
     *                     are seeded, so there is nothing to install).
     * @param executor     runs the per-script fetch + parse tasks; workers must not access
     *                     {@code store}.
     * @param deadlineMs   deadline for the whole network phase, measured from the start of
     *                     this call. A script whose task has not completed by then is
     *                     cancelled and reported as {@code 检查超时}. Negative values
     *                     expire immediately.
     */
    static RefreshResult check(boolean checkUpdates, Store store, Fetcher fetcher,
                               Executor executor, long deadlineMs) {
        if (executor == null) {
            throw new NullPointerException("executor");
        }
        long now = System.currentTimeMillis();
        long startNanos = System.nanoTime();
        RefreshResult result = new RefreshResult();
        List<ScriptRow> rows = store.loadAllMeta();
        Map<String, ScriptRow> byId = new HashMap<>();
        for (ScriptRow r : rows) {
            byId.put(r.id, r);
        }
        boolean bounded = deadlineMs != NO_DEADLINE_MS;
        long deadlineNanos = bounded ? deadlineAfter(startNanos, deadlineMs) : 0L;

        // Ordered targets: one entry per builtin source, in catalog order.
        List<Entry> entries = new ArrayList<>(ScriptCatalog.SOURCES.size());
        for (ScriptCatalog.Source src : ScriptCatalog.SOURCES) {
            ScriptRow cur = byId.get(src.id);
            String label = cur != null && notEmpty(cur.name) ? cur.name : src.name;
            boolean installed = cur != null && cur.installed;
            String metaUrl = null;
            if (installed && checkUpdates) {
                metaUrl = notEmpty(cur.updateUrl) ? cur.updateUrl : src.updateUrl;
            }
            entries.add(new Entry(src, cur, label, metaUrl, installed));
        }

        if (checkUpdates) {
            for (Entry e : entries) {
                if (!e.installed) {
                    continue;
                }
                FutureTask<Attempt> task = new FutureTask<>(
                        () -> fetchAttempt(e.current, e.metaUrl, fetcher));
                e.task = task;
                try {
                    executor.execute(task);
                } catch (Throwable submitError) {
                    e.resolved = Attempt.failure(ErrorText.describe(submitError));
                }
            }

            boolean callerInterrupted = false;
            for (Entry e : entries) {
                if (!e.installed || e.resolved != null) {
                    continue;
                }
                FutureTask<Attempt> task = e.task;
                Attempt attempt;
                try {
                    if (task.isDone()) {
                        attempt = task.get();
                    } else if (callerInterrupted) {
                        task.cancel(true);
                        attempt = Attempt.failure(INTERRUPTED_DETAIL);
                    } else if (!bounded) {
                        attempt = task.get();
                    } else {
                        long remaining = deadlineNanos - System.nanoTime();
                        if (remaining <= 0L) {
                            task.cancel(true);
                            attempt = Attempt.failure(TIMEOUT_DETAIL);
                        } else {
                            try {
                                attempt = task.get(remaining, TimeUnit.NANOSECONDS);
                            } catch (TimeoutException te) {
                                task.cancel(true);
                                attempt = Attempt.failure(TIMEOUT_DETAIL);
                            }
                        }
                    }
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    callerInterrupted = true;
                    task.cancel(true);
                    attempt = Attempt.failure(INTERRUPTED_DETAIL);
                } catch (CancellationException ce) {
                    attempt = Attempt.failure(TIMEOUT_DETAIL);
                } catch (ExecutionException ee) {
                    Throwable cause = ee.getCause();
                    attempt = Attempt.failure(ErrorText.describe(cause != null ? cause : ee));
                }
                e.resolved = attempt;
            }
        }

        // Single writer: all store writes happen here, on the calling thread, in
        // ScriptCatalog.SOURCES order, exactly once per installed script.
        for (Entry e : entries) {
            if (!e.installed) {
                if (checkUpdates) {
                    result.errors.add(e.label + ": 尚未安装内置脚本");
                }
                continue;
            }
            if (!checkUpdates) {
                continue;
            }
            Attempt a = e.resolved;
            if (a != null && a.ok) {
                try {
                    // Metadata bookkeeping only: last check time / error / followed URL.
                    store.recordCheck(e.source.id, now, null, a.followUpdate, a.followDownload);
                    if (a.newer) {
                        result.availableUpdates.add(new AvailableUpdate(
                                e.source.id, e.label, e.current.version, a.latestVersion));
                    }
                } catch (Throwable t) {
                    String msg = ErrorText.describe(t);
                    result.errors.add(e.label + ": " + msg);
                }
            } else {
                String msg = a != null ? a.error : TIMEOUT_DETAIL;
                result.errors.add(e.label + ": " + msg);
                try {
                    store.recordCheck(e.source.id, now, msg, null, null);
                } catch (Throwable ignored) {
                }
            }
        }
        result.ready = store.countReady();
        return result;
    }

    /**
     * Worker body: fetch + parse + version comparison + follow URLs. Never touches the
     * store; any failure is captured as an {@link Attempt}.
     */
    private static Attempt fetchAttempt(ScriptRow current, String metaUrl, Fetcher fetcher) {
        try {
            String metaText = fetcher.fetch(metaUrl);
            ScriptMeta meta = MetaParser.parse(metaText);
            String followUpdate = notEmpty(meta.updateUrl) ? meta.updateUrl : metaUrl;
            // Download URL is bookkeeping only; it is never fetched.
            String followDownload = notEmpty(meta.downloadUrl) ? meta.downloadUrl : null;
            boolean newer = VersionComparator.compare(meta.version, current.version) > 0;
            return Attempt.success(newer, meta.version, followUpdate, followDownload);
        } catch (Throwable t) {
            return Attempt.failure(ErrorText.describe(t));
        }
    }

    private static long deadlineAfter(long startNanos, long deadlineMs) {
        if (deadlineMs <= 0L) {
            return startNanos;
        }
        long deltaNanos = TimeUnit.MILLISECONDS.toNanos(deadlineMs);
        if (deltaNanos > 0L && startNanos > Long.MAX_VALUE - deltaNanos) {
            return Long.MAX_VALUE;
        }
        return startNanos + deltaNanos;
    }

    private static boolean notEmpty(String s) {
        return s != null && !s.isEmpty();
    }

    /** One entry per builtin source, kept in {@link ScriptCatalog#SOURCES} order. */
    private static final class Entry {
        final ScriptCatalog.Source source;
        final ScriptRow current;
        final String label;
        final String metaUrl;
        final boolean installed;
        FutureTask<Attempt> task;
        /** Set for submit failures / collected results; written only on the calling thread. */
        Attempt resolved;

        Entry(ScriptCatalog.Source source, ScriptRow current, String label,
              String metaUrl, boolean installed) {
            this.source = source;
            this.current = current;
            this.label = label;
            this.metaUrl = metaUrl;
            this.installed = installed;
        }
    }

    /** Worker output; contains no store access. */
    private static final class Attempt {
        final boolean ok;
        final boolean newer;
        final String latestVersion;
        final String followUpdate;
        final String followDownload;
        final String error;

        private Attempt(boolean ok, boolean newer, String latestVersion, String followUpdate,
                        String followDownload, String error) {
            this.ok = ok;
            this.newer = newer;
            this.latestVersion = latestVersion;
            this.followUpdate = followUpdate;
            this.followDownload = followDownload;
            this.error = error;
        }

        static Attempt success(boolean newer, String latestVersion, String followUpdate,
                               String followDownload) {
            return new Attempt(true, newer, latestVersion, followUpdate, followDownload, null);
        }

        static Attempt failure(String error) {
            return new Attempt(false, false, null, null, null,
                    error != null ? error : "unknown error");
        }
    }
}
