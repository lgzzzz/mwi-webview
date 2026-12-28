package com.lgz.mwishell.update;

/** Compares the installed and offered app versions. Only a strictly higher versionCode may update. */
public final class UpdatePolicy {

    public enum Status {
        UP_TO_DATE,
        NEWER_AVAILABLE,
        REMOTE_OLDER
    }

    private UpdatePolicy() {
    }

    public static Status compare(int currentVersionCode, int remoteVersionCode) {
        if (remoteVersionCode > currentVersionCode) {
            return Status.NEWER_AVAILABLE;
        }
        if (remoteVersionCode < currentVersionCode) {
            return Status.REMOTE_OLDER;
        }
        return Status.UP_TO_DATE;
    }

    public static boolean isNewer(int remoteVersionCode, int currentVersionCode) {
        return remoteVersionCode > currentVersionCode;
    }
}
