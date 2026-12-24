package com.lgz.mwishell.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.Test;

public class RequireHashTest {

    @Test
    public void sha256Base64MatchesKnownVector() {
        // SHA-256("abc") in Base64.
        assertEquals("ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0=",
                HashUtil.sha256Base64("abc".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void verifiesExpectedHashAndRejectsEverythingElse() {
        byte[] data = "abc".getBytes(StandardCharsets.UTF_8);
        assertTrue(HashUtil.verifySha256Base64(data,
                "ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0="));
        assertFalse(HashUtil.verifySha256Base64(data,
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        assertFalse(HashUtil.verifySha256Base64("abcd".getBytes(StandardCharsets.UTF_8),
                "ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0="));
        assertFalse(HashUtil.verifySha256Base64(data, null));
        assertFalse(HashUtil.verifySha256Base64(data, ""));
        assertFalse(HashUtil.verifySha256Base64(data, "not base64!!"));
        assertFalse(HashUtil.verifySha256Base64(null,
                "ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0="));
    }

    @Test
    public void toleratesMissingPaddingAndSha256Prefix() {
        byte[] data = "abc".getBytes(StandardCharsets.UTF_8);
        assertTrue(HashUtil.verifySha256Base64(data,
                "ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0"));
        assertTrue(HashUtil.verifySha256Base64(data,
                "sha256-ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0="));
        assertTrue(HashUtil.verifySha256Base64(data,
                " ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0= "));
    }

    @Test
    public void rejectHashWithWrongLength() {
        assertFalse(HashUtil.verifySha256Base64("abc".getBytes(StandardCharsets.UTF_8),
                "YWJj"));
    }
}
