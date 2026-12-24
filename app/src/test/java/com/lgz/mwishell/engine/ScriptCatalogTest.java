package com.lgz.mwishell.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class ScriptCatalogTest {

    @Test
    public void hasSixSourcesInExecutionOrder() {
        List<String> ids = ScriptCatalog.ids();
        assertEquals(Arrays.asList("edible", "labyrinth", "combat-bridge", "mwitools",
                "ranged", "sunny"), ids);
        assertEquals(6, ScriptCatalog.SOURCES.size());
    }

    @Test
    public void urlsAreHttpsAndCarryExpectedScriptNumbers() {
        for (ScriptCatalog.Source s : ScriptCatalog.SOURCES) {
            assertTrue(s.id + " update url", s.updateUrl.startsWith("https://"));
            assertTrue(s.id + " download url", s.downloadUrl.startsWith("https://"));
            assertNotNull(s.name);
            assertTrue(!s.name.isEmpty());
        }
        assertTrue(ScriptCatalog.byId("edible").updateUrl.contains("/499963/"));
        assertTrue(ScriptCatalog.byId("labyrinth").updateUrl.contains("/566829/"));
        assertTrue(ScriptCatalog.byId("combat-bridge").updateUrl
                .equals("https://mwisim.org/scripts/combat-data-bridge.user.js"));
        assertTrue(ScriptCatalog.byId("mwitools").updateUrl.contains("/494467/MWITools.meta.js"));
        assertTrue(ScriptCatalog.byId("ranged").updateUrl.contains("/535671/"));
        assertTrue(ScriptCatalog.byId("sunny").updateUrl.contains("/577171/"));
        for (ScriptCatalog.Source s : ScriptCatalog.SOURCES) {
            if (!"combat-bridge".equals(s.id)) {
                assertTrue(s.id, s.updateUrl.endsWith(".meta.js"));
                assertTrue(s.id, s.downloadUrl.endsWith(".user.js"));
            }
        }
    }

    @Test
    public void rangedCarriesTheCompatibilityNoticeOnly() {
        for (ScriptCatalog.Source s : ScriptCatalog.SOURCES) {
            if ("ranged".equals(s.id)) {
                assertNotNull(s.notice);
                assertTrue(s.notice.contains("MWITools"));
                assertTrue(s.notice.contains("26.4"));
            } else {
                assertNull(s.notice);
            }
        }
    }

    @Test
    public void byIdRejectsUnknown() {
        assertNull(ScriptCatalog.byId("nope"));
        assertNull(ScriptCatalog.byId(null));
        assertEquals("mwitools", ScriptCatalog.byId("mwitools").id);
    }
}
