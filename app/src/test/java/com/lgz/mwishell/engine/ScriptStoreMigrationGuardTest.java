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
 * Source-level guard for the v1 → v2 → v3 schema migrations: an upgrade install from 1.1.x
 * or 1.2.x must keep enabled flags, script order, requires and the whole GM value table.
 * The old onUpgrade implementation dropped every table, which would silently erase user
 * data; v3 only adds the {@code resources} table.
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
    public void schemaVersionIsThreeAndUpgradeIsAdditive() throws Exception {
        String src = storeSource();
        assertTrue(src.contains("DB_VERSION = 3"));
        assertTrue("must add the bundle_hash column in place",
                src.contains("ALTER TABLE scripts ADD COLUMN bundle_hash TEXT"));
        assertTrue("v3 must define the resources table",
                src.contains("CREATE TABLE IF NOT EXISTS resources ("));

        String upgrade = methodBody(src, "public void onUpgrade(");
        assertFalse("onUpgrade must not drop tables/user data", upgrade.contains("DROP TABLE"));
        assertFalse("onUpgrade must not recreate the tables", upgrade.contains("onCreate("));
        assertFalse("onUpgrade must not delete existing rows", upgrade.contains("DELETE FROM"));
        assertTrue("v2 upgrade step must remain", upgrade.contains("oldVersion < 2"));
        assertTrue("v3 upgrade must add the resources table, not recreate the database",
                upgrade.contains("oldVersion < 3") && upgrade.contains("RESOURCES_TABLE_SQL"));
    }

    @Test
    public void saveInstalledDoesNotTouchGmValues() throws Exception {
        String src = storeSource();
        String save = methodBody(src, "public void saveInstalled(");
        assertFalse("saveInstalled must not delete GM values",
                save.contains("script_values"));
    }

    @Test
    public void saveInstalledReplacesRequiresAndResourcesInTheSameMethod() throws Exception {
        String src = storeSource();
        String save = methodBody(src, "public void saveInstalled(");
        assertTrue(save.contains("db.delete(\"requires\""));
        assertTrue(save.contains("db.delete(\"resources\""));
        assertTrue(save.contains("db.insertOrThrow(\"resources\""));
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
