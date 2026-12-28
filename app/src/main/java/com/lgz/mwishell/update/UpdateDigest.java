package com.lgz.mwishell.update;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/** SHA-256 helpers (lowercase hex) shared by update downloads and APK verification. */
public final class UpdateDigest {

    public static final int SHA256_HEX_LENGTH = 64;
    private static final int BUFFER_SIZE = 16 * 1024;
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private final MessageDigest digest;
    private String finalizedHex;

    public UpdateDigest() {
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    public UpdateDigest update(byte[] data) {
        return update(data, 0, data.length);
    }

    public UpdateDigest update(byte[] data, int offset, int length) {
        if (finalizedHex != null) {
            throw new IllegalStateException("digest already finalized");
        }
        digest.update(data, offset, length);
        return this;
    }

    /** Finishes the digest. Repeated calls return the same lowercase hex string. */
    public String hex() {
        if (finalizedHex == null) {
            finalizedHex = toHex(digest.digest());
        }
        return finalizedHex;
    }

    public static String sha256Hex(byte[] data) {
        return new UpdateDigest().update(data).hex();
    }

    public static String sha256Hex(InputStream in) throws IOException {
        UpdateDigest digest = new UpdateDigest();
        byte[] buffer = new byte[BUFFER_SIZE];
        int read;
        while ((read = in.read(buffer)) != -1) {
            if (read > 0) {
                digest.update(buffer, 0, read);
            }
        }
        return digest.hex();
    }

    /** True only for exactly 64 hexadecimal characters. */
    public static boolean isHexSha256(String value) {
        if (value == null || value.length() != SHA256_HEX_LENGTH) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F');
            if (!hex) {
                return false;
            }
        }
        return true;
    }

    /** Returns lowercase hex, or null when {@code value} is not a 64-character hex digest. */
    public static String normalizeHex(String value) {
        if (!isHexSha256(value)) {
            return null;
        }
        return value.toLowerCase(Locale.ROOT);
    }

    /** Case-insensitive, constant-time comparison of two 64-character hex digests. */
    public static boolean matchesHex(String actualHex, String expectedHex) {
        String actual = normalizeHex(actualHex);
        String expected = normalizeHex(expectedHex);
        if (actual == null || expected == null) {
            return false;
        }
        return MessageDigest.isEqual(actual.getBytes(StandardCharsets.US_ASCII),
                expected.getBytes(StandardCharsets.US_ASCII));
    }

    private static String toHex(byte[] bytes) {
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 0xFF;
            out[i * 2] = HEX[value >>> 4];
            out[i * 2 + 1] = HEX[value & 0x0F];
        }
        return new String(out);
    }
}
