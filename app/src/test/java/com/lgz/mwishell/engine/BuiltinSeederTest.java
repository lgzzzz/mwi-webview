package com.lgz.mwishell.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JVM tests for the 1.2.0 offline seeding / upgrade rules. Uses an in-memory store and the
 * real bundled assets (read from app/src/main/assets; Gradle unit tests run in app/).
 */
public class BuiltinSeederTest {

    static final String RESOURCE_URL =
            "https://raw.githubusercontent.com/YangLeda/Userscripts-For-MilkyWayIdle/"
                    + "60e0b844c41ce6a03a589d00d62bfbf00db55ab7/src/features/combat-power/"
                    + "snapshot.json";
    static final String RESOURCE_SHA = "14kjHtP8tWfZVR3crWYVHoWFyBVL5cTLAWGkkFEJYyY=";

    private static final Map<String, String> EXPECTED_VERSIONS = new LinkedHashMap<>();

    static {
        EXPECTED_VERSIONS.put("edible", "0.516");
        EXPECTED_VERSIONS.put("labyrinth", "1.6.10");
        EXPECTED_VERSIONS.put("combat-bridge", "1.2.20");
        EXPECTED_VERSIONS.put("mwitools", "26.4.28");
        EXPECTED_VERSIONS.put("ranged", "8.23");
        EXPECTED_VERSIONS.put("sunny", "2.0.21");
    }

    // ------------------------------------------------------------------ helpers

    private static Path assetsDir() {
        String prop = System.getProperty("mwi.assets.dir");
        List<String> candidates = new ArrayList<>();
        if (prop != null) {
            candidates.add(prop);
        }
        candidates.addAll(Arrays.asList(
                "src/main/assets", "app/src/main/assets", "../app/src/main/assets",
                "../../app/src/main/assets"));
        for (String c : candidates) {
            if (new File(c, "scripts/mwitools.user.js").isFile()) {
                return Paths.get(c);
            }
        }
        throw new AssertionError("assets dir not found from "
                + new File(".").getAbsolutePath());
    }

    private static BuiltinSeeder.AssetSource fileAssets(Path root) {
        return path -> new String(Files.readAllBytes(root.resolve(path)),
                StandardCharsets.UTF_8);
    }

    private static ScriptRow copyRow(ScriptRow r) {
        if (r == null) {
            return null;
        }
        ScriptRow c = new ScriptRow();
        c.id = r.id;
        c.ord = r.ord;
        c.name = r.name;
        c.version = r.version;
        c.description = r.description;
        c.author = r.author;
        c.namespace = r.namespace;
        c.runAt = r.runAt;
        c.icon = r.icon;
        c.license = r.license;
        c.homepage = r.homepage;
        c.supportUrl = r.supportUrl;
        c.updateUrl = r.updateUrl;
        c.downloadUrl = r.downloadUrl;
        c.grantJson = r.grantJson;
        c.matchJson = r.matchJson;
        c.metaText = r.metaText;
        c.code = r.code;
        c.error = r.error;
        c.bundleHash = r.bundleHash;
        c.enabled = r.enabled;
        c.installed = r.installed;
        c.lastCheckedAt = r.lastCheckedAt;
        c.installedAt = r.installedAt;
        c.updatedAt = r.updatedAt;
        return c;
    }

    /** Minimal in-memory stand-in for the scripts/requires/resources tables. */
    static final class FakeStore implements BuiltinSeeder.Store {
        final Map<String, ScriptRow> rows = new LinkedHashMap<>();
        final Map<String, List<RequireRow>> requires = new LinkedHashMap<>();
        final Map<String, List<ResourceRow>> resources = new LinkedHashMap<>();
        int saveCalls = 0;

        @Override
        public ScriptRow loadMeta(String id) {
            return copyRow(rows.get(id));
        }

        @Override
        public void saveInstalled(ScriptRow row, List<RequireRow> reqs,
                                  List<ResourceRow> res) {
            saveCalls++;
            ScriptRow stored = copyRow(row);
            stored.installed = true;
            rows.put(row.id, stored);
            requires.put(row.id, new ArrayList<>(reqs));
            resources.put(row.id, new ArrayList<>(res));
        }
    }

    private static ScriptRow oldInstalledRow(String id, int ord, String version,
                                             boolean enabled) {
        ScriptRow r = new ScriptRow();
        r.id = id;
        r.ord = ord;
        r.name = "old " + id;
        r.version = version;
        r.code = "OLD-CODE-" + id;
        r.enabled = enabled;
        r.installed = true;
        r.lastCheckedAt = 123456789L;
        r.updateUrl = "https://old.example.test/" + id + ".meta.js";
        r.downloadUrl = "https://old.example.test/" + id + ".user.js";
        r.bundleHash = null; // 1.1.x rows have no fingerprint after the v1->v2 migration
        return r;
    }

    // ------------------------------------------------------------------ tests

    @Test
    public void seedsAllSixScriptsAndRequiresOffline() throws Exception {
        Path root = assetsDir();
        FakeStore store = new FakeStore();
        BuiltinSeeder.Result result = BuiltinSeeder.seed(
                ScriptCatalog.SOURCES, fileAssets(root), store);

        assertTrue("seed errors: " + result.errors, result.isOk());
        assertEquals(6, result.written.size());
        assertEquals(0, result.errors.size());
        assertEquals(6, store.rows.size());

        for (ScriptCatalog.Source src : ScriptCatalog.SOURCES) {
            ScriptRow row = store.rows.get(src.id);
            assertNotNull("missing " + src.id, row);
            assertTrue(row.installed);
            assertTrue("enabled default", row.enabled);
            assertEquals(EXPECTED_VERSIONS.get(src.id), row.version);
            assertNotNull(row.bundleHash);
            assertFalse(row.bundleHash.isEmpty());
            assertTrue(row.ord >= 0 && row.ord < 6);

            String assetCode = new String(Files.readAllBytes(
                    root.resolve("scripts/" + src.id + ".user.js")), StandardCharsets.UTF_8);
            assertEquals("code should be the bundled asset", assetCode, row.code);
            assertNotNull(row.metaText);
            assertTrue(row.metaText.contains("@version"));
            assertNotNull(row.updateUrl);
            assertTrue(row.updateUrl.startsWith("https://"));
            assertNotNull(row.grantJson);
            assertNotNull(row.matchJson);
        }

        // @require bodies: edible 1 (lz-string), ranged 2 (expr-eval + lz-string),
        // mwitools 3 (Chart.js + zoom + hammer) => 6 rows total; the rest have none.
        assertEquals(1, store.requires.get("edible").size());
        assertEquals(0, store.requires.get("labyrinth").size());
        assertEquals(0, store.requires.get("combat-bridge").size());
        assertEquals(3, store.requires.get("mwitools").size());
        assertEquals(2, store.requires.get("ranged").size());
        assertEquals(0, store.requires.get("sunny").size());

        List<RequireRow> mw = store.requires.get("mwitools");
        assertTrue(mw.get(0).url.contains("Chart.js/4.3.3/chart.umd.min.js"));
        assertTrue(mw.get(1).url.contains("chartjs-plugin-zoom/2.0.1"));
        assertTrue(mw.get(2).url.contains("hammer.js/2.0.8"));
        assertEquals(new String(Files.readAllBytes(root.resolve(
                        "scripts/requires/chartjs-4.3.3/chart.umd.min.js")),
                        StandardCharsets.UTF_8), mw.get(0).code);

        // Ranged requires expr-eval first, then lz-string.
        List<RequireRow> ranged = store.requires.get("ranged");
        assertTrue(ranged.get(0).url.contains("expr-eval@2.0.2"));
        assertTrue(ranged.get(1).url.contains("lz-string@1.5.0"));

        // @resource bodies: only MWITools declares mwiCombat.
        assertEquals(1, store.resources.get("mwitools").size());
        for (String id : Arrays.asList("edible", "labyrinth", "combat-bridge", "ranged",
                "sunny")) {
            assertEquals("unexpected resource for " + id, 0, store.resources.get(id).size());
        }
        ResourceRow res = store.resources.get("mwitools").get(0);
        assertEquals("mwiCombat", res.name);
        assertEquals(RESOURCE_URL, res.url);
        byte[] snapshot = Files.readAllBytes(root.resolve("scripts/resources/mwiCombat.json"));
        assertEquals(387_249, snapshot.length);
        assertEquals(new String(snapshot, StandardCharsets.UTF_8), res.code);
        assertTrue(HashUtil.verifySha256Base64(res.code.getBytes(StandardCharsets.UTF_8),
                RESOURCE_SHA));
    }

    @Test
    public void upgradeReplacesOldCodeButKeepsEnabledOrderAndCheckState() throws Exception {
        Path root = assetsDir();
        FakeStore store = new FakeStore();
        // A 1.1.x install: old online version, user disabled MWITools, custom order.
        store.rows.put("mwitools", oldInstalledRow("mwitools", 4, "26.4.23", false));
        store.rows.put("edible", oldInstalledRow("edible", 0, "0.513", true));

        BuiltinSeeder.Result result = BuiltinSeeder.seed(
                ScriptCatalog.SOURCES, fileAssets(root), store);

        assertTrue("seed errors: " + result.errors, result.isOk());
        assertEquals(6, store.rows.size());

        ScriptRow mw = store.rows.get("mwitools");
        assertNotNull(mw);
        assertEquals("bundled code must replace the old online code",
                "26.4.28", mw.version);
        assertFalse("OLD-CODE", mw.code.startsWith("OLD-CODE"));
        assertEquals("enabled=false must be preserved", false, mw.enabled);
        assertEquals("ord must be preserved", 4, mw.ord);
        assertEquals(123456789L, mw.lastCheckedAt);
        assertNotNull(mw.bundleHash);
        assertEquals(3, store.requires.get("mwitools").size());
        assertEquals(1, store.resources.get("mwitools").size());

        ScriptRow edible = store.rows.get("edible");
        assertEquals("0.516", edible.version);
        assertTrue(edible.enabled);
        assertEquals(0, edible.ord);
    }

    @Test
    public void differentBundleFingerprintForcesReseedAndSameFingerprintIsANoOp()
            throws Exception {
        Path root = assetsDir();
        FakeStore store = new FakeStore();
        BuiltinSeeder.AssetSource base = fileAssets(root);

        BuiltinSeeder.Result first = BuiltinSeeder.seed(ScriptCatalog.SOURCES, base, store);
        assertTrue(first.isOk());
        assertEquals(6, first.written.size());
        assertEquals(6, store.saveCalls);

        BuiltinSeeder.Result second = BuiltinSeeder.seed(ScriptCatalog.SOURCES, base, store);
        assertTrue(second.isOk());
        assertEquals(0, second.written.size());
        assertEquals(6, second.unchanged.size());
        assertEquals("unchanged bundle must not be written again", 6, store.saveCalls);

        // Simulate a new bundled MWITools (same @version, different code) - the
        // fingerprint must force a re-seed even though the version is unchanged.
        BuiltinSeeder.AssetSource changed = path -> {
            String text = base.read(path);
            if (path.endsWith("scripts/mwitools.user.js")) {
                text = text + "\n// mwi-ui 1.2.0 change\n";
            }
            return text;
        };
        BuiltinSeeder.Result third = BuiltinSeeder.seed(ScriptCatalog.SOURCES, changed, store);
        assertTrue(third.isOk());
        assertEquals(Arrays.asList("mwitools"), third.written);
        assertEquals(5, third.unchanged.size());
        assertEquals(7, store.saveCalls);
        assertTrue(store.rows.get("mwitools").code.endsWith("// mwi-ui 1.2.0 change\n"));
        assertEquals("26.4.28", store.rows.get("mwitools").version);

        BuiltinSeeder.Result fourth = BuiltinSeeder.seed(ScriptCatalog.SOURCES, changed, store);
        assertTrue(fourth.isOk());
        assertEquals(0, fourth.written.size());
        assertEquals(7, store.saveCalls);
    }

    @Test
    public void changedRequireBodyAlsoChangesTheBundleFingerprint() {
        List<RequireRow> requires = Arrays.asList(
                new RequireRow("https://x.test/a.js", "var a = 1;"));
        String h1 = BuiltinSeeder.bundleHash("code", requires);
        String h2 = BuiltinSeeder.bundleHash("code", requires);
        assertEquals(h1, h2);
        String h3 = BuiltinSeeder.bundleHash("code2", requires);
        assertFalse(h1.equals(h3));
        String h4 = BuiltinSeeder.bundleHash("code", Arrays.asList(
                new RequireRow("https://x.test/a.js", "var a = 2;")));
        assertFalse(h1.equals(h4));
        assertFalse(h1.equals(BuiltinSeeder.bundleHash("code", new ArrayList<>())));

        // Regression: without @resources the fingerprint is byte-for-byte the v1 algorithm,
        // so scripts without resources are not rewritten by the resource support.
        assertEquals("WFzCrCD8As1vj98uFnyM0tgRbRVYC7rMwZnhcEQfMdw=", h1);
        assertEquals(h1, BuiltinSeeder.bundleHash("code", requires, null));
        assertEquals(h1, BuiltinSeeder.bundleHash("code", requires, new ArrayList<>()));

        // A resource segment is appended only when resources exist; name, url and code all
        // participate in the fingerprint.
        List<ResourceRow> resources = Arrays.asList(
                new ResourceRow("mwiCombat", "https://x.test/s.json", "{\"a\":1}"));
        String withResource = BuiltinSeeder.bundleHash("code", requires, resources);
        assertFalse(h1.equals(withResource));
        assertEquals(withResource, BuiltinSeeder.bundleHash("code", requires,
                Arrays.asList(new ResourceRow("mwiCombat", "https://x.test/s.json",
                        "{\"a\":1}"))));
        assertFalse(withResource.equals(BuiltinSeeder.bundleHash("code", requires,
                Arrays.asList(new ResourceRow("mwiCombat", "https://x.test/s.json",
                        "{\"a\":2}")))));
        assertFalse(withResource.equals(BuiltinSeeder.bundleHash("code", requires,
                Arrays.asList(new ResourceRow("other", "https://x.test/s.json",
                        "{\"a\":1}")))));
        assertFalse(withResource.equals(BuiltinSeeder.bundleHash("code", requires,
                Arrays.asList(new ResourceRow("mwiCombat", "https://x.test/t.json",
                        "{\"a\":1}")))));
    }

    @Test
    public void badRequireHashFailsThatScriptWithoutTouchingItsOldRow() throws Exception {
        Path root = assetsDir();
        FakeStore store = new FakeStore();
        store.rows.put("mwitools", oldInstalledRow("mwitools", 3, "26.4.23", false));

        BuiltinSeeder.AssetSource corrupt = path -> {
            String text = fileAssets(root).read(path);
            if (path.endsWith("chartjs-4.3.3/chart.umd.min.js")) {
                text = text + "\n/* corrupted */\n";
            }
            return text;
        };
        BuiltinSeeder.Result result = BuiltinSeeder.seed(ScriptCatalog.SOURCES, corrupt, store);

        assertFalse(result.isOk());
        assertEquals(1, result.errors.size());
        assertTrue(result.errors.get(0), result.errors.get(0).contains("mwitools"));
        assertTrue(result.errors.get(0), result.errors.get(0).contains("SHA-256"));
        ScriptRow old = store.rows.get("mwitools");
        assertEquals("old code must survive a failed seed", "OLD-CODE-mwitools", old.code);
        assertEquals("26.4.23", old.version);
        assertEquals(false, old.enabled);
        // The other five scripts are still seeded; MWITools' old row is untouched.
        assertEquals(5, result.written.size());
        assertEquals(5, store.saveCalls);
        assertFalse(result.written.contains("mwitools"));
    }

    @Test
    public void badResourceHashFailsThatScriptWithoutTouchingItsOldRow() throws Exception {
        Path root = assetsDir();
        FakeStore store = new FakeStore();
        store.rows.put("mwitools", oldInstalledRow("mwitools", 3, "26.4.27", false));

        BuiltinSeeder.AssetSource corrupt = path -> {
            String text = fileAssets(root).read(path);
            if (path.endsWith("scripts/resources/mwiCombat.json")) {
                text = text + "\n/* corrupted */\n";
            }
            return text;
        };
        BuiltinSeeder.Result result = BuiltinSeeder.seed(ScriptCatalog.SOURCES, corrupt, store);

        assertFalse(result.isOk());
        assertEquals(1, result.errors.size());
        assertTrue(result.errors.get(0), result.errors.get(0).contains("mwitools"));
        assertTrue(result.errors.get(0), result.errors.get(0).contains("SHA-256"));
        ScriptRow old = store.rows.get("mwitools");
        assertEquals("old code must survive a failed seed", "OLD-CODE-mwitools", old.code);
        assertEquals("26.4.27", old.version);
        assertEquals(false, old.enabled);
        assertEquals("failed seed must not store resources",
                0, store.resources.getOrDefault("mwitools", new ArrayList<>()).size());
        // The other five scripts are still seeded; MWITools' old row is untouched.
        assertEquals(5, result.written.size());
        assertEquals(5, store.saveCalls);
        assertFalse(result.written.contains("mwitools"));
    }

    @Test
    public void unmappedResourceFailsThatScript() throws Exception {
        Path root = assetsDir();
        FakeStore store = new FakeStore();
        BuiltinSeeder.AssetSource extraResource = path -> {
            String text = fileAssets(root).read(path);
            if (path.endsWith("scripts/mwitools.user.js")) {
                text = text.replaceFirst("// ==/UserScript==",
                        "// @resource missingRes https://missing.example.test/x.json\n"
                                + "// ==/UserScript==");
            }
            return text;
        };
        BuiltinSeeder.Result result = BuiltinSeeder.seed(
                ScriptCatalog.SOURCES, extraResource, store);

        assertFalse(result.isOk());
        assertEquals(1, result.errors.size());
        assertTrue(result.errors.get(0), result.errors.get(0).contains("mwitools"));
        assertTrue(result.errors.get(0), result.errors.get(0).contains("@resource"));
        assertFalse(result.written.contains("mwitools"));
        assertEquals(5, result.written.size());
        assertNull(store.rows.get("mwitools"));
    }

    @Test
    public void requireMapParsesAllSixUrlsAndPointsAtExistingAssets() throws Exception {
        Path root = assetsDir();
        String text = new String(Files.readAllBytes(
                root.resolve("scripts/require-map.txt")), StandardCharsets.UTF_8);
        Map<String, String> map = BuiltinSeeder.parseRequireMap(text);
        assertEquals(6, map.size());
        assertTrue(map.containsKey(
                "https://cdnjs.cloudflare.com/ajax/libs/lz-string/1.5.0/lz-string.min.js"));
        assertTrue(map.containsKey(
                "https://cdn.jsdelivr.net/npm/lz-string@1.5.0/libs/lz-string.min.js"));
        for (Map.Entry<String, String> e : map.entrySet()) {
            assertTrue(e.getKey().startsWith("https://"));
            assertTrue("asset missing: " + e.getValue(),
                    Files.isRegularFile(root.resolve(e.getValue())));
        }
        assertEquals(map.get("https://cdnjs.cloudflare.com/ajax/libs/lz-string/1.5.0/lz-string.min.js"),
                map.get("https://cdn.jsdelivr.net/npm/lz-string@1.5.0/libs/lz-string.min.js"));
    }

    @Test
    public void resourceMapParsesMwiCombatUrlAndPointsAtExistingAsset() throws Exception {
        Path root = assetsDir();
        String text = new String(Files.readAllBytes(
                root.resolve("scripts/resource-map.txt")), StandardCharsets.UTF_8);
        Map<String, String> map = BuiltinSeeder.parseResourceMap(text);
        assertEquals(1, map.size());
        assertEquals("scripts/resources/mwiCombat.json", map.get(RESOURCE_URL));
        Path asset = root.resolve(map.get(RESOURCE_URL));
        assertTrue("asset missing: " + asset, Files.isRegularFile(asset));
        byte[] bytes = Files.readAllBytes(asset);
        assertEquals(387_249, bytes.length);
        assertTrue(HashUtil.verifySha256Base64(bytes, RESOURCE_SHA));
    }

    @Test
    public void grantAndMatchListsAreSerializedAsJsonStringArrays() throws Exception {
        Path root = assetsDir();
        FakeStore store = new FakeStore();
        BuiltinSeeder.seed(ScriptCatalog.SOURCES, fileAssets(root), store);
        ScriptRow edible = store.rows.get("edible");
        assertEquals("[\"GM.xmlHttpRequest\",\"GM_registerMenuCommand\",\"GM_openInTab\","
                        + "\"GM_setValue\",\"GM_getValue\"]", edible.grantJson);
        assertTrue(edible.matchJson.startsWith("[\"https://www.milkywayidle.com/*\""));
        // JsonUtil handles quotes/backslashes/control characters safely.
        assertEquals("\"a\\\"b\\\\c\\n\"", JsonUtil.quote("a\"b\\c\n"));
        assertEquals("[]", JsonUtil.stringArray(new ArrayList<>()));
    }

    @Test
    public void seederNeverTouchesGmValuesBecauseItsStoreInterfaceHasNoValueMethods() {
        // Structural guarantee: the only persistence operation exposed to the seeder is
        // saveInstalled(row, requires, resources). GM values live in script_values, which this
        // interface cannot reach; the SQL UPDATE in ScriptStore.saveInstalled does not
        // touch script_values either.
        for (java.lang.reflect.Method m : BuiltinSeeder.Store.class.getDeclaredMethods()) {
            assertTrue(m.getName(), m.getName().equals("loadMeta")
                    || m.getName().equals("saveInstalled"));
        }
    }
}
