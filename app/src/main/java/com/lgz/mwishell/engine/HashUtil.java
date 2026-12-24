package com.lgz.mwishell.engine;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/** SHA-256 helpers for {@code @require ...#sha256-<base64>} verification. */
public final class HashUtil {

    private HashUtil() {
    }

    public static byte[] sha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return md.digest(data);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is mandatory on every Java/Android runtime.
            throw new IllegalStateException(e);
        }
    }

    public static String sha256Base64(byte[] data) {
        return Base64.getEncoder().encodeToString(sha256(data));
    }

    /**
     * Verifies {@code data} against a SHA-256 Base64 digest (the format used by
     * {@code @require url#sha256-...}). Accepts missing Base64 padding and whitespace.
     */
    public static boolean verifySha256Base64(byte[] data, String expectedBase64) {
        if (data == null || expectedBase64 == null) {
            return false;
        }
        String cleaned = expectedBase64.replaceAll("\\s+", "");
        if (cleaned.isEmpty()) {
            return false;
        }
        if (cleaned.startsWith("sha256-")) {
            cleaned = cleaned.substring("sha256-".length());
        }
        try {
            cleaned = padBase64(cleaned);
            byte[] expected = Base64.getDecoder().decode(cleaned);
            if (expected.length != 32) {
                return false;
            }
            return MessageDigest.isEqual(sha256(data), expected);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String padBase64(String s) {
        int mod = s.length() % 4;
        if (mod == 0) {
            return s;
        }
        if (mod == 1) {
            return s; // invalid length; decode will reject it
        }
        StringBuilder b = new StringBuilder(s);
        while (b.length() % 4 != 0) {
            b.append('=');
        }
        return b.toString();
    }
}
