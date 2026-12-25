package com.lgz.mwishell.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Result of a {@link UserscriptEngine#refresh(boolean, java.util.function.Consumer)} run.
 *
 * <p>Since 1.2.0 the check is notification-only: scripts are bundled in the APK, so
 * {@link #updated} and {@link #installed} are always empty (kept for source compatibility)
 * and a newer remote version is reported through {@link #availableUpdates}. Nothing is
 * downloaded or applied automatically.</p>
 */
public final class RefreshResult {
    /** Always empty since 1.2.0 (kept for compatibility; no script is auto-upgraded). */
    public List<String> updated = new ArrayList<>();
    /** Always empty since 1.2.0 (kept for compatibility; scripts are bundled and seeded). */
    public List<String> installed = new ArrayList<>();
    /** Human readable failure summaries ("name: reason"). */
    public List<String> errors = new ArrayList<>();
    /**
     * Scripts whose source metadata advertises a version newer than the bundled one.
     * Never null; empty when everything is up to date.
     */
    public List<AvailableUpdate> availableUpdates = new ArrayList<>();
    /** Count of scripts that are installed and currently enabled. */
    public int ready;

    @Override
    public String toString() {
        return "RefreshResult{availableUpdates=" + availableUpdates + ", errors=" + errors
                + ", ready=" + ready + '}';
    }
}
