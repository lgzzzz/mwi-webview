package com.lgz.mwishell.engine;

/**
 * UI-facing snapshot of one catalog script. Instances are fresh copies; mutating them does
 * not affect engine state.
 */
public final class ScriptRecord {
    public String id;
    public String name;
    public String version;
    public String description;
    public String author;
    public String runAt;
    /** Compatibility / warning text supplied by the catalog (e.g. Ranged vs MWITools). */
    public String notice;
    /** Last refresh or page execution error, if any. */
    public String error;
    public String updateUrl;
    public String downloadUrl;
    public boolean enabled;
    public boolean installed;
    public long lastCheckedAt;

    @Override
    public String toString() {
        return "ScriptRecord{id='" + id + "', name='" + name + "', version='" + version
                + "', enabled=" + enabled + ", installed=" + installed + ", error='" + error + "'}";
    }
}
