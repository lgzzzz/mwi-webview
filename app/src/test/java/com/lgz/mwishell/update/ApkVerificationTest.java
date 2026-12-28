package com.lgz.mwishell.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public class ApkVerificationTest {

    private static final String PACKAGE = "com.lgz.mwishell";
    private static final String INSTALLED_CERT =
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String OTHER_CERT =
            "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
    private static final String SECOND_CERT =
            "cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc";

    private static Set<String> set(String... values) {
        return new HashSet<>(Arrays.asList(values));
    }

    @Test
    public void acceptsMatchingPackageVersionAndSignature() {
        assertNull(ApkVerification.verify(PACKAGE, 16, 15, PACKAGE, 16,
                set(INSTALLED_CERT), set(INSTALLED_CERT)));
        assertNull(ApkVerification.verify(PACKAGE, 16, 15, PACKAGE, 16,
                set(INSTALLED_CERT, SECOND_CERT), set(SECOND_CERT, INSTALLED_CERT)));
    }

    @Test
    public void rejectsWrongPackage() {
        String error = ApkVerification.verify(PACKAGE, 16, 15, "com.lgz.other", 16,
                set(INSTALLED_CERT), set(INSTALLED_CERT));
        assertNotNull(error);
        assertTrue(error.contains("包名"));
    }

    @Test
    public void rejectsVersionCodeNotEqualToManifest() {
        String lower = ApkVerification.verify(PACKAGE, 16, 15, PACKAGE, 15,
                set(INSTALLED_CERT), set(INSTALLED_CERT));
        assertNotNull(lower);
        assertTrue(lower.contains("versionCode 与更新清单不一致"));
        String higher = ApkVerification.verify(PACKAGE, 16, 15, PACKAGE, 17,
                set(INSTALLED_CERT), set(INSTALLED_CERT));
        assertEquals(lower, higher);
    }

    @Test
    public void rejectsDowngradeOrSameVersionEvenIfManifestMatches() {
        String same = ApkVerification.verify(PACKAGE, 15, 15, PACKAGE, 15,
                set(INSTALLED_CERT), set(INSTALLED_CERT));
        assertNotNull(same);
        assertTrue(same.contains("不高于当前版本"));
        String older = ApkVerification.verify(PACKAGE, 14, 15, PACKAGE, 14,
                set(INSTALLED_CERT), set(INSTALLED_CERT));
        assertEquals(same, older);
    }

    @Test
    public void rejectsMissingOrMismatchedSigners() {
        String noInstalled = ApkVerification.verify(PACKAGE, 16, 15, PACKAGE, 16,
                Collections.<String>emptySet(), set(INSTALLED_CERT));
        assertTrue(noInstalled.contains("当前应用的签名证书"));
        String noArchive = ApkVerification.verify(PACKAGE, 16, 15, PACKAGE, 16,
                set(INSTALLED_CERT), null);
        assertTrue(noArchive.contains("安装包的签名证书"));
        String mismatch = ApkVerification.verify(PACKAGE, 16, 15, PACKAGE, 16,
                set(INSTALLED_CERT), set(OTHER_CERT));
        assertTrue(mismatch.contains("签名与当前应用不一致"));
        String missingExtra = ApkVerification.verify(PACKAGE, 16, 15, PACKAGE, 16,
                set(INSTALLED_CERT), set(INSTALLED_CERT, SECOND_CERT));
        assertTrue(missingExtra.contains("签名与当前应用不一致"));
    }
}
