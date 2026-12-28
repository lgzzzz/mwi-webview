package com.lgz.mwishell.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

public class UpdateDigestTest {

    // Known SHA-256 vectors.
    private static final String SHA_ABC =
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static final String SHA_EMPTY =
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    @Test
    public void matchesKnownVectors() throws Exception {
        assertEquals(SHA_ABC, UpdateDigest.sha256Hex("abc".getBytes(StandardCharsets.UTF_8)));
        assertEquals(SHA_EMPTY, UpdateDigest.sha256Hex(new byte[0]));
        assertEquals(SHA_ABC, UpdateDigest.sha256Hex(
                new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    public void streamingInChunksEqualsOneShot() {
        byte[] payload = new byte[50_000];
        for (int i = 0; i < payload.length; i++) {
            payload[i] = (byte) (i * 31 + 7);
        }
        String oneShot = UpdateDigest.sha256Hex(payload);
        UpdateDigest streamed = new UpdateDigest();
        for (int offset = 0; offset < payload.length; offset += 777) {
            int length = Math.min(777, payload.length - offset);
            streamed.update(payload, offset, length);
        }
        assertEquals(oneShot, streamed.hex());
        assertEquals(oneShot, streamed.hex());
        assertEquals(oneShot, UpdateDigest.sha256Hex(payload));
    }

    @Test
    public void validatesAndNormalizesHexDigests() {
        assertTrue(UpdateDigest.isHexSha256(SHA_ABC));
        assertTrue(UpdateDigest.isHexSha256(SHA_ABC.toUpperCase()));
        assertEquals(SHA_ABC, UpdateDigest.normalizeHex(SHA_ABC.toUpperCase()));
        assertEquals(SHA_ABC, UpdateDigest.normalizeHex(SHA_ABC));
        assertNull(UpdateDigest.normalizeHex(SHA_ABC.substring(1)));
        assertNull(UpdateDigest.normalizeHex(SHA_ABC + "0"));
        assertNull(UpdateDigest.normalizeHex("g" + SHA_ABC.substring(1)));
        assertNull(UpdateDigest.normalizeHex(null));
        assertNull(UpdateDigest.normalizeHex(""));
    }

    @Test
    public void comparesHashesCaseInsensitivelyAndRejectsBadInput() {
        assertTrue(UpdateDigest.matchesHex(SHA_ABC, SHA_ABC));
        assertTrue(UpdateDigest.matchesHex(SHA_ABC.toUpperCase(), SHA_ABC));
        assertTrue(UpdateDigest.matchesHex(SHA_ABC, SHA_ABC.toUpperCase()));
        assertFalse(UpdateDigest.matchesHex(SHA_EMPTY, SHA_ABC));
        assertFalse(UpdateDigest.matchesHex(null, SHA_ABC));
        assertFalse(UpdateDigest.matchesHex(SHA_ABC, null));
        assertFalse(UpdateDigest.matchesHex("abc", SHA_ABC));
    }

    @Test
    public void digestCannotBeUpdatedAfterFinalizing() {
        UpdateDigest digest = new UpdateDigest();
        digest.update("abc".getBytes(StandardCharsets.UTF_8));
        assertEquals(SHA_ABC, digest.hex());
        try {
            digest.update(new byte[]{1});
            fail("expected IllegalStateException");
        } catch (IllegalStateException expected) {
            // expected
        }
    }
}
