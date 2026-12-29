package com.lgz.mwishell.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/**
 * Optional smoke test against the six current online source files kept outside the repo
 * (default /private/tmp/mwi-source, override with -Dmwi.source.dir=...). It only reads the
 * metadata header, so no script body text is copied into the repository or APK.
 *
 * <p>Skipped when the directory is absent (e.g. a clean checkout or CI).</p>
 */
public class RealSourceSmokeTest {

    private static final String SOURCE_DIR = System.getProperty(
            "mwi.source.dir", "/private/tmp/mwi-source");

    private static final Map<String, String> EXPECTED_VERSIONS = new HashMap<>();

    static {
        EXPECTED_VERSIONS.put("edible", "0.516");
        EXPECTED_VERSIONS.put("labyrinth", "1.6.10");
        EXPECTED_VERSIONS.put("combat-bridge", "1.2.20");
        EXPECTED_VERSIONS.put("mwitools", "26.4.28");
        EXPECTED_VERSIONS.put("ranged", "8.23");
        EXPECTED_VERSIONS.put("sunny", "2.0.21");
    }

    @Test
    public void parsesAllSixOnlineHeaders() throws IOException {
        File dir = new File(SOURCE_DIR);
        Assume.assumeTrue("online sources not present at " + SOURCE_DIR, dir.isDirectory());
        File[] files = dir.listFiles((d, name) -> name.endsWith(".user.js"));
        assertNotNull(files);
        assertEquals(6, files.length);

        int matched = 0;
        for (File f : files) {
            String base = f.getName().substring(0, f.getName().length() - ".user.js".length());
            ScriptCatalog.Source source = ScriptCatalog.byId(base);
            assertNotNull("unknown script file " + f.getName(), source);
            String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            ScriptMeta meta = MetaParser.parse(text);
            assertNotNull(meta.name);
            assertTrue(meta.name.length() > 0);
            assertEquals(source.name, meta.name);
            String expected = EXPECTED_VERSIONS.get(base);
            assertEquals(base + " version", expected, meta.version);
            matched++;
        }
        assertEquals(6, matched);
    }
}
