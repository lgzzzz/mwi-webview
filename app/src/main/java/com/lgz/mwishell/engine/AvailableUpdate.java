package com.lgz.mwishell.engine;

/**
 * One script whose source metadata advertises a version newer than the version currently
 * bundled/installed in the app.
 *
 * <p>1.2.0 semantics: the app only <em>notifies</em> about this; nothing is downloaded or
 * applied automatically.</p>
 */
public final class AvailableUpdate {
    public final String id;
    public final String name;
    public final String currentVersion;
    public final String latestVersion;

    public AvailableUpdate(String id, String name, String currentVersion, String latestVersion) {
        this.id = id;
        this.name = name;
        this.currentVersion = currentVersion;
        this.latestVersion = latestVersion;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getCurrentVersion() {
        return currentVersion;
    }

    public String getLatestVersion() {
        return latestVersion;
    }

    @Override
    public String toString() {
        return "AvailableUpdate{id='" + id + "', name='" + name + "', currentVersion='"
                + currentVersion + "', latestVersion='" + latestVersion + "'}";
    }
}
