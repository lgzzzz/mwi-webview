package com.lgz.mwishell.update;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

/**
 * PackageManager-backed verification of a downloaded update APK: file size and
 * SHA-256 against the manifest, package name, versionCode and signer certificates
 * against the installed app. Works on API 26+ ({@code signingInfo} on API 28+,
 * legacy {@code signatures} on API 26/27).
 */
public final class ApkInstallVerifier {

    public static final String APK_MIME_TYPE = "application/vnd.android.package-archive";

    private ApkInstallVerifier() {
    }

    /**
     * Reads the downloaded APK and the installed app through PackageManager.
     *
     * @return null when the APK may be handed to the system installer, otherwise a
     * user-facing Chinese reason
     */
    @SuppressWarnings("deprecation")
    public static String verify(Context context, File apkFile, UpdateManifest manifest,
                                int currentVersionCode) {
        if (apkFile == null || !apkFile.isFile()) {
            return "安装包文件不存在，请重新下载";
        }
        if (apkFile.length() != manifest.getSizeBytes()) {
            return "安装包大小校验失败，请重新下载";
        }
        try (InputStream in = new FileInputStream(apkFile)) {
            if (!UpdateDigest.matchesHex(UpdateDigest.sha256Hex(in), manifest.getSha256())) {
                return "安装包完整性校验失败，请重新下载";
            }
        } catch (IOException e) {
            return "读取安装包失败，请重新下载";
        }

        PackageManager packageManager = context.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28
                ? PackageManager.GET_SIGNING_CERTIFICATES
                : PackageManager.GET_SIGNATURES;
        PackageInfo archive;
        try {
            archive = packageManager.getPackageArchiveInfo(apkFile.getAbsolutePath(), flags);
        } catch (RuntimeException e) {
            return "无法解析安装包";
        }
        if (archive == null) {
            return "无法解析安装包";
        }
        PackageInfo installed;
        try {
            installed = packageManager.getPackageInfo(context.getPackageName(), flags);
        } catch (PackageManager.NameNotFoundException e) {
            return "无法读取当前应用信息";
        }
        long archiveVersionCode = Build.VERSION.SDK_INT >= 28
                ? archive.getLongVersionCode()
                : archive.versionCode;
        return ApkVerification.verify(
                context.getPackageName(),
                manifest.getVersionCode(),
                currentVersionCode,
                archive.packageName,
                archiveVersionCode,
                signerDigests(installed),
                signerDigests(archive));
    }

    /**
     * SHA-256 digests of the certificates that currently sign the package. On API 28+
     * this uses {@code signingInfo.getApkContentsSigners()} (falling back to a single
     * signing certificate history); API 26/27 use the legacy {@code signatures} array.
     */
    @SuppressWarnings("deprecation")
    private static Set<String> signerDigests(PackageInfo info) {
        Set<String> digests = new HashSet<>();
        Signature[] signatures = null;
        if (Build.VERSION.SDK_INT >= 28) {
            SigningInfo signingInfo = info.signingInfo;
            if (signingInfo != null) {
                signatures = signingInfo.getApkContentsSigners();
                if ((signatures == null || signatures.length == 0)
                        && !signingInfo.hasMultipleSigners()) {
                    signatures = signingInfo.getSigningCertificateHistory();
                }
            }
        }
        if ((signatures == null || signatures.length == 0) && info.signatures != null) {
            signatures = info.signatures;
        }
        if (signatures != null) {
            for (Signature signature : signatures) {
                if (signature != null) {
                    digests.add(UpdateDigest.sha256Hex(signature.toByteArray()));
                }
            }
        }
        return digests;
    }
}
