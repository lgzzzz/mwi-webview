package com.lgz.mwishell.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Regression guard for the 1.2.0 CursorWindow crash: after the mwi-ui MWITools changes
 * the bundled script is 2,079,868 bytes, which is larger than Android's ~2MB
 * CursorWindow. A plain {@code SELECT code} therefore threw SQLiteBlobTooBigException
 * and MWITools never ran.
 *
 * <p>Android SQLite is not available to plain JVM tests, so this asserts the query shape
 * in the source (length() first, then substr() chunks, never the whole code column) and
 * separately simulates the character-based chunk loop on a multi-byte string.</p>
 */
public class CursorWindowChunkingGuardTest {

    private static final int CHUNK = 256 * 1024;

    private static String storeSource() throws IOException {
        String[] candidates = {
                "src/main/java/com/lgz/mwishell/engine/ScriptStore.java",
                "app/src/main/java/com/lgz/mwishell/engine/ScriptStore.java",
                "../app/src/main/java/com/lgz/mwishell/engine/ScriptStore.java",
        };
        for (String c : candidates) {
            File f = new File(c);
            if (f.isFile()) {
                return new String(Files.readAllBytes(Paths.get(c)), StandardCharsets.UTF_8);
            }
        }
        throw new AssertionError("ScriptStore.java not found from "
                + new File(".").getAbsolutePath());
    }

    @Test
    public void loadCodeNoLongerSelectsTheWholeCodeColumn() throws Exception {
        String src = storeSource();
        assertFalse("whole-row SELECT code is the CursorWindow bug",
                src.contains("SELECT code FROM scripts"));
        assertTrue(src.contains(
                "SELECT length(code) FROM scripts WHERE id = ? AND installed = 1"));
        assertTrue(src.contains(
                "SELECT substr(code, ?, ?) FROM scripts WHERE id = ? AND installed = 1"));
        assertTrue(src.contains("TEXT_CHUNK_CHARS = 256 * 1024"));
        assertTrue("SQLite substr() is 1-based", src.contains("offset + 1"));
        assertTrue(src.contains("readChunkedText"));
    }

    @Test
    public void loadRequiresAlsoReadsCodeInChunksInPositionOrder() throws Exception {
        String src = storeSource();
        assertFalse("whole-row requires code SELECT must be gone",
                src.contains("SELECT url, code FROM requires"));
        assertTrue(src.contains(
                "SELECT position, url, length(code) FROM requires WHERE script_id = ?"));
        assertTrue(src.contains("ORDER BY position ASC"));
        assertTrue(src.contains("SELECT substr(code, ?, ?) FROM requires"));
    }

    @Test
    public void loadResourcesAlsoReadsCodeInChunksInPositionOrder() throws Exception {
        String src = storeSource();
        assertFalse("whole-row resources code SELECT must be gone",
                src.contains("SELECT name, url, code FROM resources"));
        assertTrue(src.contains(
                "SELECT position, name, url, length(code) FROM resources WHERE script_id = ?"));
        assertTrue(src.contains("SELECT substr(code, ?, ?) FROM resources"));
        String load = src.substring(src.indexOf("List<ResourceRow> loadResources("));
        int end = load.indexOf("\n    }");
        assertTrue("loadResources must read in position order",
                load.substring(0, end).contains("ORDER BY position ASC"));
    }

    @Test
    public void chunkSizeStaysFarBelowTheCursorWindowLimit() {
        // Worst case 4 UTF-8 bytes per character: 256K chars = 1MB < 2MB CursorWindow.
        assertTrue((long) CHUNK * 4 < 2L * 1024 * 1024);
        // ...while still requiring at least two reads for the 2,079,868-byte MWITools.
        assertTrue(2_079_868L > CHUNK);
    }

    @Test
    public void characterBasedChunkLoopPreservesTheExactTextIncludingMultiByteChars() {
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 120_000; i++) {
            big.append("血刃斩a🪨"); // Chinese (3-byte) + ASCII + a 4-byte emoji surrogate pair
        }
        String text = big.toString();
        assertTrue(text.length() > CHUNK);
        String rebuilt = simulateChunkedRead(text);
        assertEquals(text, rebuilt);
    }

    /** Mirrors ScriptStore.readChunkedText: SQLite length() counts characters (code points)
     *  and substr(offset+1, CHUNK) slices by the same character unit. */
    private static String simulateChunkedRead(String text) {
        int lengthChars = text.codePointCount(0, text.length());
        StringBuilder sb = new StringBuilder();
        for (long offset = 0; offset < lengthChars; offset += CHUNK) {
            int start = text.offsetByCodePoints(0, (int) offset);
            int end = text.offsetByCodePoints(0,
                    (int) Math.min(lengthChars, offset + CHUNK));
            sb.append(text, start, end);
        }
        return sb.toString();
    }
}
