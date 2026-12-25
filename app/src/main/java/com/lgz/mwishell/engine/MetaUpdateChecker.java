package com.lgz.mwishell.engine;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    private MetaUpdateChecker() {
    }

    /**
     * @param checkUpdates when false no network request is made and only the current
     *                     {@link RefreshResult#ready} count is reported (the bundled scripts
     *                     are seeded, so there is nothing to install).
     */
    static RefreshResult check(boolean checkUpdates, Store store, Fetcher fetcher) {
        RefreshResult result = new RefreshResult();
        List<ScriptRow> rows = store.loadAllMeta();
        Map<String, ScriptRow> byId = new HashMap<>();
        for (ScriptRow r : rows) {
            byId.put(r.id, r);
        }
        long now = System.currentTimeMillis();
        for (ScriptCatalog.Source src : ScriptCatalog.SOURCES) {
            ScriptRow cur = byId.get(src.id);
            String label = cur != null && notEmpty(cur.name) ? cur.name : src.name;
            if (cur == null || !cur.installed) {
                if (checkUpdates) {
                    result.errors.add(label + ": 尚未安装内置脚本");
                }
                continue;
            }
            if (!checkUpdates) {
                continue;
            }
            try {
                String metaUrl = notEmpty(cur.updateUrl) ? cur.updateUrl : src.updateUrl;
                String metaText = fetcher.fetch(metaUrl);
                ScriptMeta meta = MetaParser.parse(metaText);
                String followUpdate = notEmpty(meta.updateUrl) ? meta.updateUrl : metaUrl;
                // Download URL is bookkeeping only; it is never fetched.
                String followDownload = notEmpty(meta.downloadUrl) ? meta.downloadUrl : null;
                // Metadata bookkeeping only: last check time / error / followed URL.
                store.recordCheck(src.id, now, null, followUpdate, followDownload);
                if (VersionComparator.compare(meta.version, cur.version) > 0) {
                    result.availableUpdates.add(new AvailableUpdate(
                            src.id, label, cur.version, meta.version));
                }
            } catch (Throwable t) {
                String msg = ErrorText.describe(t);
                result.errors.add(label + ": " + msg);
                try {
                    store.recordCheck(src.id, now, msg, null, null);
                } catch (Throwable ignored) {
                }
            }
        }
        result.ready = store.countReady();
        return result;
    }

    private static boolean notEmpty(String s) {
        return s != null && !s.isEmpty();
    }
}
