package com.lgz.mwishell.engine;

import java.util.ArrayList;
import java.util.List;

/** Result of a {@link UserscriptEngine#refresh(boolean, java.util.function.Consumer)} run. */
public final class RefreshResult {
    /** Display names of scripts that were already installed and successfully upgraded. */
    public List<String> updated = new ArrayList<>();
    /** Display names of scripts installed for the first time in this run. */
    public List<String> installed = new ArrayList<>();
    /** Human readable failure summaries ("name: reason"). */
    public List<String> errors = new ArrayList<>();
    /** Count of scripts that are installed and currently enabled. */
    public int ready;

    @Override
    public String toString() {
        return "RefreshResult{updated=" + updated + ", installed=" + installed
                + ", errors=" + errors + ", ready=" + ready + '}';
    }
}
