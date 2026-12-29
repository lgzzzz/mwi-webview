package com.lgz.mwishell.engine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Copies the userscripts bundled in the APK into the SQLite store.
 *
 * <p>1.2.0: the six scripts live in {@code assets/scripts/<id>.user.js} and their
 * {@code @require} bodies in {@code assets/scripts/requires/...} (URL → path mapping in
 * {@code assets/scripts/require-map.txt}). {@code @resource} bodies live in
 * {@code assets/scripts/resources/...} (URL → path mapping in
 * {@code assets/scripts/resource-map.txt}). Seeding is completely offline.</p>
 *
 * <p>Rules:</p>
 * <ul>
 *   <li>First install: all six scripts + their requires are written; enabled defaults to
 *       true.</li>
 *   <li>Upgrade from a 1.1.x online install: when the SHA-256 fingerprint of the bundled
 *       bundle (script + requires + resources) differs from what is stored, the
 *       code/meta/requires/resources are
 *       replaced with the bundled version. The caller-visible {@code enabled} state, order
 *       and the separate GM value table are preserved (the store never deletes values, and
 *       the seeder carries the old row's enabled flag/order forward).</li>
 *   <li>Unchanged fingerprint: nothing is written.</li>
 * </ul>
 *
 * <p>Pure Java (no Android imports) so the upgrade rules are covered by plain JVM tests.</p>
 */
final class BuiltinSeeder {

    static final String REQUIRE_MAP_ASSET = "scripts/require-map.txt";
    static final String RESOURCE_MAP_ASSET = "scripts/resource-map.txt";

    interface AssetSource {
        /** Reads a UTF-8 asset; throws when the asset does not exist. */
        String read(String assetPath) throws IOException;
    }

    interface Store {
        ScriptRow loadMeta(String id);

        void saveInstalled(ScriptRow row, List<RequireRow> requires,
                           List<ResourceRow> resources);
    }

    static final class Result {
        /** Script ids whose stored bundle was written or upgraded in this run. */
        final List<String> written = new ArrayList<>();
        /** Script ids whose stored bundle already matched the bundled fingerprint. */
        final List<String> unchanged = new ArrayList<>();
        /** Per-script failure strings ("id: reason"). */
        final List<String> errors = new ArrayList<>();

        boolean isOk() {
            return errors.isEmpty();
        }

        String summary() {
            return String.join(" | ", errors);
        }
    }

    private BuiltinSeeder() {
    }

    static String scriptAsset(String id) {
        return "scripts/" + id + ".user.js";
    }

    static Result seed(List<ScriptCatalog.Source> sources, AssetSource assets, Store store) {
        Result result = new Result();
        Map<String, String> requireMap;
        Map<String, String> resourceMap;
        try {
            requireMap = parseRequireMap(assets.read(REQUIRE_MAP_ASSET));
        } catch (Throwable t) {
            result.errors.add("require-map: " + ErrorText.describe(t));
            return result;
        }
        try {
            resourceMap = parseResourceMap(assets.read(RESOURCE_MAP_ASSET));
        } catch (Throwable t) {
            result.errors.add("resource-map: " + ErrorText.describe(t));
            return result;
        }

        for (int i = 0; i < sources.size(); i++) {
            ScriptCatalog.Source src = sources.get(i);
            try {
                String code = assets.read(scriptAsset(src.id));
                ScriptMeta meta = MetaParser.parse(code);

                List<RequireRow> requires = new ArrayList<>();
                for (RequireSpec spec : meta.requires) {
                    String assetPath = requireMap.get(spec.url);
                    if (assetPath == null) {
                        throw new IOException("未内置 @require: " + spec.url);
                    }
                    String reqCode = assets.read(assetPath);
                    if (spec.sha256Base64 != null
                            && !HashUtil.verifySha256Base64(
                            reqCode.getBytes(StandardCharsets.UTF_8), spec.sha256Base64)) {
                        throw new IOException("@require SHA-256 校验失败: " + spec.url);
                    }
                    requires.add(new RequireRow(spec.url, reqCode));
                }

                List<ResourceRow> resources = new ArrayList<>();
                for (ResourceSpec spec : meta.resources) {
                    String assetPath = resourceMap.get(spec.url);
                    if (assetPath == null) {
                        throw new IOException("未内置 @resource: " + spec.name + " " + spec.url);
                    }
                    String resCode = assets.read(assetPath);
                    if (spec.sha256Base64 != null
                            && !HashUtil.verifySha256Base64(
                            resCode.getBytes(StandardCharsets.UTF_8), spec.sha256Base64)) {
                        throw new IOException("@resource SHA-256 校验失败: " + spec.name);
                    }
                    resources.add(new ResourceRow(spec.name, spec.url, resCode));
                }

                String hash = bundleHash(code, requires, resources);
                ScriptRow cur = store.loadMeta(src.id);
                if (cur != null && cur.installed && hash.equals(cur.bundleHash)) {
                    result.unchanged.add(src.id);
                    continue;
                }

                ScriptRow row = new ScriptRow();
                row.id = src.id;
                row.ord = cur != null ? cur.ord : i;
                row.name = meta.name;
                row.version = meta.version;
                row.description = meta.description;
                row.author = meta.author;
                row.namespace = meta.namespace;
                row.runAt = meta.runAt;
                row.icon = meta.icon;
                row.license = meta.license;
                row.homepage = meta.homepage;
                row.supportUrl = meta.supportUrl;
                row.updateUrl = notEmpty(meta.updateUrl) ? meta.updateUrl
                        : (cur != null && notEmpty(cur.updateUrl) ? cur.updateUrl : src.updateUrl);
                row.downloadUrl = notEmpty(meta.downloadUrl) ? meta.downloadUrl
                        : (cur != null && notEmpty(cur.downloadUrl) ? cur.downloadUrl : src.downloadUrl);
                row.grantJson = JsonUtil.stringArray(meta.grants);
                row.matchJson = JsonUtil.stringArray(meta.matches);
                row.metaText = meta.metaText;
                row.code = code;
                row.bundleHash = hash;
                row.enabled = cur == null || cur.enabled;
                row.lastCheckedAt = cur != null ? cur.lastCheckedAt : 0L;

                store.saveInstalled(row, requires, resources);
                result.written.add(src.id);
            } catch (Throwable t) {
                result.errors.add(src.id + ": " + ErrorText.describe(t));
            }
        }
        return result;
    }

    /** Parses the URL → asset path map (one tab/whitespace-separated pair per line). */
    static Map<String, String> parseRequireMap(String text) {
        return parseAssetMap(text);
    }

    /** Same URL → asset path format as {@link #parseRequireMap}, for {@code @resource}. */
    static Map<String, String> parseResourceMap(String text) {
        return parseAssetMap(text);
    }

    private static Map<String, String> parseAssetMap(String text) {
        Map<String, String> map = new LinkedHashMap<>();
        if (text == null) {
            return map;
        }
        for (String line : text.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            int ws = -1;
            for (int i = 0; i < t.length(); i++) {
                if (Character.isWhitespace(t.charAt(i))) {
                    ws = i;
                    break;
                }
            }
            if (ws < 1) {
                continue;
            }
            String url = t.substring(0, ws).trim();
            String path = t.substring(ws + 1).trim();
            if (!url.isEmpty() && !path.isEmpty()) {
                map.put(url, path);
            }
        }
        return map;
    }

    /**
     * SHA-256 (Base64) over a canonical byte stream: a version tag, the script code and
     * each require URL + code in order. Any change to the bundled script or any @require
     * body changes the fingerprint and forces a re-seed.
     *
     * <p>Resources are appended in a separate segment only when non-empty, so scripts
     * without {@code @resource} keep the exact v1 fingerprint and are not re-written when
     * the resource support was added.</p>
     */
    static String bundleHash(String code, List<RequireRow> requires) {
        return bundleHash(code, requires, null);
    }

    static String bundleHash(String code, List<RequireRow> requires,
                             List<ResourceRow> resources) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update("mwi-builtin-bundle-v1\n".getBytes(StandardCharsets.UTF_8));
            md.update(String.valueOf(code == null ? "" : code).getBytes(StandardCharsets.UTF_8));
            if (requires != null) {
                for (RequireRow r : requires) {
                    md.update((byte) 1);
                    md.update(String.valueOf(r.url == null ? "" : r.url)
                            .getBytes(StandardCharsets.UTF_8));
                    md.update((byte) 2);
                    md.update(String.valueOf(r.code == null ? "" : r.code)
                            .getBytes(StandardCharsets.UTF_8));
                    md.update((byte) 3);
                }
            }
            if (resources != null && !resources.isEmpty()) {
                md.update("mwi-builtin-resources-v1\n".getBytes(StandardCharsets.UTF_8));
                for (ResourceRow r : resources) {
                    md.update((byte) 4);
                    md.update(String.valueOf(r.name == null ? "" : r.name)
                            .getBytes(StandardCharsets.UTF_8));
                    md.update((byte) 5);
                    md.update(String.valueOf(r.url == null ? "" : r.url)
                            .getBytes(StandardCharsets.UTF_8));
                    md.update((byte) 6);
                    md.update(String.valueOf(r.code == null ? "" : r.code)
                            .getBytes(StandardCharsets.UTF_8));
                    md.update((byte) 7);
                }
            }
            return Base64.getEncoder().encodeToString(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean notEmpty(String s) {
        return s != null && !s.isEmpty();
    }
}
