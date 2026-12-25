package com.lgz.mwishell.engine;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Source-level guard for the v1 → v2 schema migration: an upgrade install from 1.1.x must
 * keep enabled flags, script order and the whole GM value table. The old onUpgrade
 * implementation dropped every table, which would silently erase user data.
 *
 * <p>(SQLite itself is Android-only, so this is asserted on the source text; the upgrade
 * path is additionally exercised on the emulator by QA.)</p>
 */
public class ScriptStoreMigrationGuardTest {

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
    public void schemaVersionIsTwoAndUpgradeIsAdditive() throws Exception {
        String src = storeSource();
        assertTrue(src.contains("DB_VERSION = 2"));
        assertTrue("must add the bundle_hash column in place",
                src.contains("ALTER TABLE scripts ADD COLUMN bundle_hash TEXT"));

        String upgrade = methodBody(src, "public void onUpgrade(");
        assertFalse("onUpgrade must not drop tables/user data", upgrade.contains("DROP TABLE"));
        assertFalse("onUpgrade must not recreate the tables", upgrade.contains("onCreate("));
    }

    @Test
    public void saveInstalledDoesNotTouchGmValues() throws Exception {
        String src = storeSource();
        String save = methodBody(src, "public void saveInstalled(");
        assertFalse("saveInstalled must not delete GM values",
                save.contains("script_values"));
    }

    private static String methodBody(String src, String marker) {
        int start = src.indexOf(marker);
        assertTrue("marker not found: " + marker, start >= 0);
        int brace = src.indexOf('{', start);
        assertTrue("no body for " + marker, brace >= 0);
        int depth = 0;
        for (int i = brace; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return src.substring(brace, i + 1);
                }
            }
        }
        throw new AssertionError("unbalanced method: " + marker);
    }
}
