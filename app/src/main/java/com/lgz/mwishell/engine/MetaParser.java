package com.lgz.mwishell.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Parses the {@code // ==UserScript== ... // ==/UserScript==} metadata header of a userscript
 * or a greasyfork {@code .meta.js} response.
 *
 * <p>Pure Java on purpose: it is covered by plain JVM unit tests and never touches Android
 * APIs. The parser only reads the header, so calling it on a multi-megabyte script body is
 * cheap.</p>
 */
public final class MetaParser {

    private static final int SCAN_LIMIT = 2000;

    private MetaParser() {
    }

    /**
     * @throws IllegalArgumentException if the input has no usable metadata block.
     */
    public static ScriptMeta parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("脚本内容为空");
        }
        String src = text;
        if (!src.isEmpty() && src.charAt(0) == '\uFEFF') {
            src = src.substring(1);
        }
        String[] lines = src.split("\r\n|\r|\n", -1);
        int start = -1;
        int limit = Math.min(lines.length, SCAN_LIMIT);
        for (int i = 0; i < limit; i++) {
            if ("==UserScript==".equals(stripComment(lines[i]))) {
                start = i;
                break;
            }
        }
        if (start < 0) {
            throw new IllegalArgumentException("缺少 ==UserScript== 元数据块");
        }

        Map<String, String> map = new LinkedHashMap<>();
        List<String> grants = new ArrayList<>();
        List<String> matches = new ArrayList<>();
        List<String> localeNames = new ArrayList<>();
        Map<String, RequireSpec> requires = new LinkedHashMap<>();
        Map<String, ResourceSpec> resources = new LinkedHashMap<>();
        StringBuilder raw = new StringBuilder();
        boolean closed = false;
        int end = Math.min(lines.length, start + SCAN_LIMIT);
        for (int i = start; i < end; i++) {
            String original = lines[i];
            if (raw.length() > 0) {
                raw.append('\n');
            }
            raw.append(original);
            String s = stripComment(original);
            if (i == start) {
                continue;
            }
            if (s.equals("==/UserScript==") || s.startsWith("==/UserScript==")) {
                closed = true;
                break;
            }
            if (!s.startsWith("@")) {
                continue;
            }
            int sp = firstWhitespace(s);
            String key;
            String value;
            if (sp < 0) {
                key = s.substring(1).trim();
                value = "";
            } else {
                key = s.substring(1, sp).trim();
                value = s.substring(sp + 1).trim();
            }
            String lowerKey = key.toLowerCase(Locale.ROOT);
            if (lowerKey.startsWith("name:")) {
                if (!value.isEmpty()) {
                    localeNames.add(value);
                }
                continue;
            }
            switch (lowerKey) {
                case "name":
                    map.put("name", value);
                    break;
                case "namespace":
                    map.put("namespace", value);
                    break;
                case "version":
                    map.put("version", value);
                    break;
                case "description":
                    map.put("description", value);
                    break;
                case "author":
                    map.put("author", value);
                    break;
                case "run-at":
                    map.put("run-at", value);
                    break;
                case "updateurl":
                    map.put("updateURL", value);
                    break;
                case "downloadurl":
                    map.put("downloadURL", value);
                    break;
                case "icon":
                    map.put("icon", value);
                    break;
                case "license":
                    map.put("license", value);
                    break;
                case "homepageurl":
                case "homepage":
                    map.put("homepage", value);
                    break;
                case "supporturl":
                    map.put("supportURL", value);
                    break;
                case "grant":
                    if (!value.isEmpty()) {
                        grants.add(value);
                    }
                    break;
                case "match":
                    if (!value.isEmpty()) {
                        matches.add(value);
                    }
                    break;
                case "require": {
                    if (!value.isEmpty()) {
                        RequireSpec spec = parseRequire(value);
                        if (!requires.containsKey(spec.url)) {
                            requires.put(spec.url, spec);
                        }
                    }
                    break;
                }
                case "resource": {
                    if (!value.isEmpty()) {
                        ResourceSpec spec = parseResource(value);
                        // First declaration of a name wins, like @require dedup by URL.
                        if (!resources.containsKey(spec.name)) {
                            resources.put(spec.name, spec);
                        }
                    }
                    break;
                }
                default:
                    // @connect, @exclude, @noframes, @name:xx, @description:xx ... are not
                    // needed by the engine at runtime.
                    break;
            }
        }
        if (!closed) {
            throw new IllegalArgumentException("元数据块缺少 ==/UserScript== 结尾");
        }
        String name = map.get("name");
        if (name == null || name.isEmpty()) {
            name = localeNames.isEmpty() ? null : localeNames.get(0);
        }
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException("元数据缺少 @name");
        }
        String version = map.get("version");
        if (version == null || version.trim().isEmpty()) {
            throw new IllegalArgumentException("元数据缺少 @version");
        }
        return new ScriptMeta(
                name,
                emptyToNull(map.get("namespace")),
                version.trim(),
                emptyToNull(map.get("description")),
                emptyToNull(map.get("author")),
                normalizeRunAt(map.get("run-at")),
                emptyToNull(map.get("updateURL")),
                emptyToNull(map.get("downloadURL")),
                emptyToNull(map.get("icon")),
                emptyToNull(map.get("license")),
                emptyToNull(map.get("homepage")),
                emptyToNull(map.get("supportURL")),
                grants,
                matches,
                new ArrayList<>(requires.values()),
                new ArrayList<>(resources.values()),
                raw.toString());
    }

    public static String normalizeRunAt(String value) {
        if (value == null) {
            return "document-idle";
        }
        String s = value.trim().toLowerCase(Locale.ROOT);
        switch (s) {
            case "document-start":
            case "document-body":
            case "document-end":
            case "document-idle":
                return s;
            default:
                return "document-idle";
        }
    }

    /**
     * Parses one {@code @require} value: a URL optionally followed by {@code #sha256-<base64>}
     * (the fragment may also be a separate whitespace-delimited token).
     */
    public static RequireSpec parseRequire(String value) {
        if (value == null) {
            throw new IllegalArgumentException("@require 为空");
        }
        String v = value.trim();
        String hash = null;
        int idx = v.toLowerCase(Locale.ROOT).indexOf("#sha256-");
        if (idx >= 0) {
            hash = v.substring(idx + "#sha256-".length()).trim();
            int ws = firstWhitespace(hash);
            if (ws >= 0) {
                hash = hash.substring(0, ws);
            }
            v = v.substring(0, idx).trim();
        } else {
            String[] parts = v.split("\\s+");
            if (parts.length > 1) {
                for (int i = 1; i < parts.length; i++) {
                    String p = parts[i].trim();
                    if (p.toLowerCase(Locale.ROOT).startsWith("#sha256-")) {
                        hash = p.substring("#sha256-".length());
                        break;
                    }
                }
                v = parts[0];
            }
        }
        if (v.isEmpty()) {
            throw new IllegalArgumentException("@require 缺少 URL");
        }
        if (hash != null) {
            hash = hash.trim();
            if (hash.isEmpty()) {
                hash = null;
            }
        }
        return new RequireSpec(v, hash, value.trim());
    }

    /**
     * Parses one {@code @resource} value: {@code <name> <url>[#sha256-<base64>]}.
     * The URL fragment / trailing hash follows the same rules as {@code @require}.
     */
    public static ResourceSpec parseResource(String value) {
        if (value == null) {
            throw new IllegalArgumentException("@resource 为空");
        }
        String v = value.trim();
        int sp = firstWhitespace(v);
        if (sp < 1) {
            throw new IllegalArgumentException("@resource 缺少 URL");
        }
        String name = v.substring(0, sp).trim();
        String rest = v.substring(sp + 1).trim();
        if (rest.isEmpty()) {
            throw new IllegalArgumentException("@resource 缺少 URL");
        }
        RequireSpec target = parseRequire(rest);
        return new ResourceSpec(name, target.url, target.sha256Base64, value.trim());
    }

    private static String stripComment(String rawLine) {
        String s = rawLine.trim();
        if (!s.isEmpty() && s.charAt(0) == '\uFEFF') {
            s = s.substring(1).trim();
        }
        for (int guard = 0; guard < 4; guard++) {
            if (s.startsWith("//")) {
                s = s.substring(2).trim();
            } else if (s.startsWith("/*")) {
                s = s.substring(2).trim();
            } else if (s.startsWith("*")) {
                s = s.substring(1).trim();
            } else {
                break;
            }
        }
        return s;
    }

    private static int firstWhitespace(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isWhitespace(s.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static String emptyToNull(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }
}
