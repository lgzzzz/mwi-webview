package com.lgz.mwishell.update;

import java.util.Set;

/**
 * Pure JVM rules applied to a downloaded update APK before the system installer may
 * be launched. {@link ApkInstallVerifier} supplies the values read from PackageManager.
 */
public final class ApkVerification {

    private ApkVerification() {
    }

    /**
     * Checks package name, versionCode (equal to the manifest, strictly greater than the
     * installed app) and signer certificate digests (same set as the installed app).
     *
     * @return null when installation may proceed, otherwise a user-facing Chinese reason
     */
    public static String verify(String expectedPackage, int expectedVersionCode,
                                int currentVersionCode, String archivePackage,
                                long archiveVersionCode, Set<String> installedSignerDigests,
                                Set<String> archiveSignerDigests) {
        if (expectedPackage == null || !expectedPackage.equals(archivePackage)) {
            return "安装包应用包名与当前应用不一致";
        }
        if (archiveVersionCode != (long) expectedVersionCode) {
            return "安装包 versionCode 与更新清单不一致";
        }
        if (archiveVersionCode <= (long) currentVersionCode) {
            return "安装包版本不高于当前版本，已拒绝安装";
        }
        if (installedSignerDigests == null || installedSignerDigests.isEmpty()) {
            return "无法读取当前应用的签名证书";
        }
        if (archiveSignerDigests == null || archiveSignerDigests.isEmpty()) {
            return "无法读取安装包的签名证书";
        }
        if (!installedSignerDigests.equals(archiveSignerDigests)) {
            return "安装包签名与当前应用不一致";
        }
        return null;
    }
}
