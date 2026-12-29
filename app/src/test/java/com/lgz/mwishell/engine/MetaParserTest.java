package com.lgz.mwishell.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Arrays;

import org.junit.Test;

public class MetaParserTest {

    private static final String SHA =
            "AaB6aVBgu9b1y80d/HEgMq4AnFJ7K/Y+9tzK1/MrvF4=";

    private static String sampleHeader() {
        return "// ==UserScript==\n"
                + "// @name         Demo Script\n"
                + "// @name:zh-CN  演示脚本\n"
                + "// @namespace    https://example.test/\n"
                + "// @version      1.2.3\n"
                + "// @description  Does demo things\n"
                + "// @author       Tester\n"
                + "// @match        https://www.milkywayidle.com/*\n"
                + "// @match        https://milkywayidle.com/*\n"
                + "// @run-at       document-start\n"
                + "// @grant        GM_getValue\n"
                + "// @grant        GM_setValue\n"
                + "// @require      https://cdn.example.test/lib.js#sha256-" + SHA + "\n"
                + "// @require      https://cdn.example.test/plain.js\n"
                + "// @resource     mwiCombat https://cdn.example.test/snapshot.json#sha256-" + SHA + "\n"
                + "// @resource     plainResource https://cdn.example.test/plain.txt\n"
                + "// @updateURL    https://example.test/demo.meta.js\n"
                + "// @downloadURL  https://example.test/demo.user.js\n"
                + "// ==/UserScript==\n"
                + "\n// body follows\n(function () { })();\n";
    }

    @Test
    public void parsesAllCoreFields() {
        ScriptMeta m = MetaParser.parse(sampleHeader());
        assertEquals("Demo Script", m.name);
        assertEquals("https://example.test/", m.namespace);
        assertEquals("1.2.3", m.version);
        assertEquals("Does demo things", m.description);
        assertEquals("Tester", m.author);
        assertEquals("document-start", m.runAt);
        assertEquals("https://example.test/demo.meta.js", m.updateUrl);
        assertEquals("https://example.test/demo.user.js", m.downloadUrl);
        assertEquals(Arrays.asList("GM_getValue", "GM_setValue"), m.grants);
        assertEquals(Arrays.asList("https://www.milkywayidle.com/*",
                "https://milkywayidle.com/*"), m.matches);
        assertNotNull(m.metaText);
        assertTrue(m.metaText.startsWith("// ==UserScript=="));
        assertTrue(m.metaText.contains("// ==/UserScript=="));
    }

    @Test
    public void parsesRequiresWithAndWithoutSha256() {
        ScriptMeta m = MetaParser.parse(sampleHeader());
        assertEquals(2, m.requires.size());

        RequireSpec withHash = m.requires.get(0);
        assertEquals("https://cdn.example.test/lib.js", withHash.url);
        assertEquals(SHA, withHash.sha256Base64);

        RequireSpec plain = m.requires.get(1);
        assertEquals("https://cdn.example.test/plain.js", plain.url);
        assertNull(plain.sha256Base64);
    }

    @Test
    public void parsesResourcesWithAndWithoutSha256() {
        ScriptMeta m = MetaParser.parse(sampleHeader());
        assertEquals(2, m.resources.size());

        ResourceSpec withHash = m.resources.get(0);
        assertEquals("mwiCombat", withHash.name);
        assertEquals("https://cdn.example.test/snapshot.json", withHash.url);
        assertEquals(SHA, withHash.sha256Base64);
        assertEquals("mwiCombat https://cdn.example.test/snapshot.json#sha256-" + SHA,
                withHash.raw);

        ResourceSpec plain = m.resources.get(1);
        assertEquals("plainResource", plain.name);
        assertEquals("https://cdn.example.test/plain.txt", plain.url);
        assertNull(plain.sha256Base64);
    }

    @Test
    public void resourceSpecSupportsSpaceSeparatedHashAndRejectsMissingParts() {
        ResourceSpec a = MetaParser.parseResource("mwiCombat https://x.test/a.json#sha256-" + SHA);
        assertEquals("mwiCombat", a.name);
        assertEquals("https://x.test/a.json", a.url);
        assertEquals(SHA, a.sha256Base64);

        ResourceSpec b = MetaParser.parseResource("  res  https://x.test/b.json #SHA256-" + SHA);
        assertEquals("res", b.name);
        assertEquals("https://x.test/b.json", b.url);
        assertEquals(SHA, b.sha256Base64);

        ResourceSpec c = MetaParser.parseResource("res https://x.test/c.json");
        assertEquals("https://x.test/c.json", c.url);
        assertNull(c.sha256Base64);

        try {
            MetaParser.parseResource("https://x.test/no-name.json");
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("@resource"));
        }
        try {
            MetaParser.parseResource("name-only");
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("@resource"));
        }
    }

    @Test
    public void duplicateResourceNameKeepsFirstDeclaration() {
        String header = "// ==UserScript==\n"
                + "// @name R\n// @version 1\n"
                + "// @resource first https://x.test/first.json\n"
                + "// @resource second https://x.test/second.json\n"
                + "// @resource first https://x.test/duplicate.json\n"
                + "// ==/UserScript==\n";
        ScriptMeta m = MetaParser.parse(header);
        assertEquals(2, m.resources.size());
        assertEquals("first", m.resources.get(0).name);
        assertEquals("https://x.test/first.json", m.resources.get(0).url);
        assertEquals("second", m.resources.get(1).name);
    }

    @Test
    public void defaultRunAtIsDocumentIdle() {
        String header = "// ==UserScript==\n"
                + "// @name  Bare\n"
                + "// @version 0.1\n"
                + "// ==/UserScript==\n";
        assertEquals("document-idle", MetaParser.parse(header).runAt);
    }

    @Test
    public void handlesBomCrLfAndLocalizedNameFallback() {
        String header = "\uFEFF// ==UserScript==\r\n"
                + "// @name:zh-CN  只有中文名\r\n"
                + "// @version  2.0\r\n"
                + "// @run-at  document-end\r\n"
                + "// ==/UserScript==\r\n";
        ScriptMeta m = MetaParser.parse(header);
        assertEquals("只有中文名", m.name);
        assertEquals("2.0", m.version);
        assertEquals("document-end", m.runAt);
    }

    @Test
    public void normalizesUnknownRunAt() {
        String header = "// ==UserScript==\n"
                + "// @name X\n// @version 1\n// @run-at something-else\n// ==/UserScript==\n";
        assertEquals("document-idle", MetaParser.parse(header).runAt);
        assertEquals("document-body", MetaParser.normalizeRunAt(" DOCUMENT-BODY "));
    }

    @Test
    public void rejectsMissingOrInvalidHeaders() {
        try {
            MetaParser.parse("console.log('no header');");
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("==UserScript=="));
        }
        try {
            MetaParser.parse("// ==UserScript==\n// @name no-version\n// ==/UserScript==\n");
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("@version"));
        }
        try {
            MetaParser.parse("// ==UserScript==\n// @version 1\n// ==/UserScript==\n");
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("@name"));
        }
        try {
            MetaParser.parse("// ==UserScript==\n// @name x\n// @version 1\n");
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("==/UserScript=="));
        }
    }

    @Test
    public void requireSpecSupportsSpaceSeparatedHashAndLowercase() {
        RequireSpec a = MetaParser.parseRequire("https://x.test/a.js #sha256-" + SHA);
        assertEquals("https://x.test/a.js", a.url);
        assertEquals(SHA, a.sha256Base64);

        RequireSpec b = MetaParser.parseRequire("https://x.test/b.js#SHA256-" + SHA);
        assertEquals("https://x.test/b.js", b.url);
        assertEquals(SHA, b.sha256Base64);

        RequireSpec c = MetaParser.parseRequire("  https://x.test/c.js  ");
        assertEquals("https://x.test/c.js", c.url);
        assertNull(c.sha256Base64);
    }

    @Test
    public void ignoresLocalizedDuplicateNameWhenBaseNameExists() {
        ScriptMeta m = MetaParser.parse(sampleHeader());
        assertEquals("Demo Script", m.name);
    }
}
