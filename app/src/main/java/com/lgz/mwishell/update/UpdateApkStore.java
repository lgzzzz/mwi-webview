package com.lgz.mwishell.update;

import java.io.File;

/**
 * Files owned by the updater below {@code cacheDir/updates}: one scratch
 * {@code mwi-shell-<versionCode>.apk.part} and one verified
 * {@code mwi-shell-<versionCode>.apk}. Other files in the directory are never touched.
 */
public final class UpdateApkStore {

    public static final String DIR_NAME = "updates";
    private static final String PREFIX = "mwi-shell-";
    private static final String APK_SUFFIX = ".apk";
    private static final String PART_SUFFIX = ".apk.part";

    private final File directory;

    public UpdateApkStore(File updatesDir) {
        this.directory = updatesDir;
    }

    public File directory() {
        return directory;
    }

    public File apkFile(int versionCode) {
        return new File(directory, PREFIX + versionCode + APK_SUFFIX);
    }

    public File partFile(int versionCode) {
        return new File(directory, PREFIX + versionCode + PART_SUFFIX);
    }

    /** Creates the directory if needed. False when it cannot be used as a directory. */
    public boolean prepare() {
        return directory.isDirectory() || directory.mkdirs();
    }

    public void deleteVersion(int versionCode) {
        deleteQuietly(apkFile(versionCode));
        deleteQuietly(partFile(versionCode));
    }

    /**
     * Deletes updater-owned APK and part files except those for {@code keepVersionCode}.
     * A non-positive value deletes every updater-owned file.
     */
    public void cleanupExcept(int keepVersionCode) {
        File[] files = directory.listFiles();
        if (files == null) {
            return;
        }
        String keepApk = PREFIX + keepVersionCode + APK_SUFFIX;
        String keepPart = PREFIX + keepVersionCode + PART_SUFFIX;
        for (File file : files) {
            if (!file.isFile()) {
                continue;
            }
            String name = file.getName();
            if (!name.startsWith(PREFIX)
                    || (!name.endsWith(APK_SUFFIX) && !name.endsWith(PART_SUFFIX))) {
                continue;
            }
            if (keepVersionCode > 0 && (name.equals(keepApk) || name.equals(keepPart))) {
                continue;
            }
            deleteQuietly(file);
        }
    }

    public void clear() {
        cleanupExcept(-1);
    }

    static void deleteQuietly(File file) {
        if (file != null && file.exists()) {
            // Best-effort cleanup of our own cache files.
            file.delete();
        }
    }
}
