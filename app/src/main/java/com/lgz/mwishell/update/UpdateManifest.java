package com.lgz.mwishell.update;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Validated app update manifest ({@code update.json}). The schema is fixed:
 * {@code versionCode}, {@code versionName}, {@code apkUrl}, {@code sha256},
 * {@code sizeBytes} and {@code changelog}. Unknown fields, missing fields, wrong
 * types and out-of-range values are rejected by {@link #parse}.
 */
public final class UpdateManifest {

    /** Maximum accepted manifest body. */
    public static final int MAX_MANIFEST_BYTES = 64 * 1024;
    /** Maximum accepted APK size (150 MiB). */
    public static final long MAX_APK_BYTES = 150L * 1024L * 1024L;
    public static final int MAX_VERSION_NAME_LENGTH = 40;
    public static final int MAX_CHANGELOG_LENGTH = 4000;
    public static final int MAX_URL_LENGTH = 2048;

    private static final Set<String> FIELDS = new HashSet<>(Arrays.asList(
            "versionCode", "versionName", "apkUrl", "sha256", "sizeBytes", "changelog"));
    private static final String[] REQUIRED_FIELDS = {
            "versionCode", "versionName", "apkUrl", "sha256", "sizeBytes", "changelog"};

    private final int versionCode;
    private final String versionName;
    private final String apkUrl;
    private final String sha256;
    private final long sizeBytes;
    private final String changelog;

    private UpdateManifest(int versionCode, String versionName, String apkUrl, String sha256,
                          long sizeBytes, String changelog) {
        this.versionCode = versionCode;
        this.versionName = versionName;
        this.apkUrl = apkUrl;
        this.sha256 = sha256;
        this.sizeBytes = sizeBytes;
        this.changelog = changelog;
    }

    /**
     * Decodes a UTF-8 manifest body (at most {@link #MAX_MANIFEST_BYTES}) and validates it
     * against {@code manifestUrl} (the origin the APK URL must share).
     */
    public static UpdateManifest parse(byte[] raw, String manifestUrl) throws UpdateManifestException {
        if (raw == null || raw.length == 0) {
            throw new UpdateManifestException("更新清单为空");
        }
        if (raw.length > MAX_MANIFEST_BYTES) {
            throw new UpdateManifestException("更新清单过大（上限 " + MAX_MANIFEST_BYTES + " 字节）");
        }
        String json;
        try {
            json = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(raw))
                    .toString();
        } catch (CharacterCodingException e) {
            throw new UpdateManifestException("更新清单不是有效的 UTF-8 文本");
        }
        return parse(json, manifestUrl);
    }

    public static UpdateManifest parse(String json, String manifestUrl) throws UpdateManifestException {
        if (json == null || json.isEmpty()) {
            throw new UpdateManifestException("更新清单为空");
        }
        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_MANIFEST_BYTES) {
            throw new UpdateManifestException("更新清单过大（上限 " + MAX_MANIFEST_BYTES + " 字节）");
        }
        if (!UpdateUrls.isHttpUrl(manifestUrl)) {
            throw new UpdateManifestException("更新清单地址无效");
        }
        Object root = StrictJson.parse(json);
        if (!(root instanceof Map)) {
            throw new UpdateManifestException("更新清单必须是 JSON 对象");
        }
        Map<?, ?> map = (Map<?, ?>) root;
        for (Object key : map.keySet()) {
            if (!FIELDS.contains(key)) {
                throw new UpdateManifestException("更新清单包含未知字段：" + key);
            }
        }
        for (String required : REQUIRED_FIELDS) {
            if (!map.containsKey(required)) {
                throw new UpdateManifestException("更新清单缺少字段：" + required);
            }
        }

        Object versionCodeValue = map.get("versionCode");
        if (!(versionCodeValue instanceof Long)) {
            throw new UpdateManifestException("versionCode 必须是整数");
        }
        long versionCodeLong = (Long) versionCodeValue;
        if (versionCodeLong <= 0 || versionCodeLong > Integer.MAX_VALUE) {
            throw new UpdateManifestException("versionCode 超出有效范围");
        }
        int versionCode = (int) versionCodeLong;

        Object versionNameValue = map.get("versionName");
        if (!(versionNameValue instanceof String)) {
            throw new UpdateManifestException("versionName 必须是字符串");
        }
        String versionName = (String) versionNameValue;
        if (versionName.isEmpty() || !versionName.equals(versionName.trim())) {
            throw new UpdateManifestException("versionName 不能为空或包含首尾空白");
        }
        if (versionName.length() > MAX_VERSION_NAME_LENGTH) {
            throw new UpdateManifestException("versionName 长度超过上限");
        }
        if (hasControlChars(versionName, false)) {
            throw new UpdateManifestException("versionName 包含控制字符");
        }

        Object apkUrlValue = map.get("apkUrl");
        if (!(apkUrlValue instanceof String)) {
            throw new UpdateManifestException("apkUrl 必须是字符串");
        }
        String apkUrl = (String) apkUrlValue;
        if (apkUrl.isEmpty() || apkUrl.length() > MAX_URL_LENGTH) {
            throw new UpdateManifestException("apkUrl 长度无效");
        }
        if (!apkUrl.equals(apkUrl.trim()) || hasWhitespaceOrControl(apkUrl)) {
            throw new UpdateManifestException("apkUrl 不能包含空白或控制字符");
        }
        if (apkUrl.indexOf('#') >= 0) {
            throw new UpdateManifestException("apkUrl 不能包含 URL 片段");
        }
        if (!UpdateUrls.isHttpUrl(apkUrl)) {
            throw new UpdateManifestException("apkUrl 不是有效的 HTTP(S) 地址");
        }
        if (!UpdateUrls.isSameOrigin(manifestUrl, apkUrl)) {
            throw new UpdateManifestException("apkUrl 必须与更新清单同源");
        }

        Object shaValue = map.get("sha256");
        if (!(shaValue instanceof String)) {
            throw new UpdateManifestException("sha256 必须是字符串");
        }
        String sha256 = UpdateDigest.normalizeHex((String) shaValue);
        if (sha256 == null) {
            throw new UpdateManifestException("sha256 必须是 64 位十六进制字符串");
        }

        Object sizeValue = map.get("sizeBytes");
        if (!(sizeValue instanceof Long)) {
            throw new UpdateManifestException("sizeBytes 必须是整数");
        }
        long sizeBytes = (Long) sizeValue;
        if (sizeBytes <= 0) {
            throw new UpdateManifestException("sizeBytes 必须大于 0");
        }
        if (sizeBytes > MAX_APK_BYTES) {
            throw new UpdateManifestException("sizeBytes 超过上限（150 MiB）");
        }

        Object changelogValue = map.get("changelog");
        String changelog;
        if (changelogValue == null) {
            changelog = "";
        } else if (changelogValue instanceof String) {
            changelog = (String) changelogValue;
            if (changelog.length() > MAX_CHANGELOG_LENGTH) {
                throw new UpdateManifestException("changelog 长度超过上限");
            }
            if (hasControlChars(changelog, true)) {
                throw new UpdateManifestException("changelog 包含控制字符");
            }
        } else {
            throw new UpdateManifestException("changelog 必须是字符串或 null");
        }

        return new UpdateManifest(versionCode, versionName, apkUrl, sha256, sizeBytes, changelog);
    }

    public int getVersionCode() {
        return versionCode;
    }

    public String getVersionName() {
        return versionName;
    }

    public String getApkUrl() {
        return apkUrl;
    }

    public String getSha256() {
        return sha256;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getChangelog() {
        return changelog;
    }

    /** Serializes the validated manifest; the result parses back to an equal manifest. */
    public String toJson() {
        StringBuilder out = new StringBuilder(256);
        out.append("{\"versionCode\":").append(versionCode)
                .append(",\"versionName\":");
        appendJsonString(out, versionName);
        out.append(",\"apkUrl\":");
        appendJsonString(out, apkUrl);
        out.append(",\"sha256\":");
        appendJsonString(out, sha256);
        out.append(",\"sizeBytes\":").append(sizeBytes)
                .append(",\"changelog\":");
        appendJsonString(out, changelog);
        out.append('}');
        return out.toString();
    }

    private static void appendJsonString(StringBuilder out, String value) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    out.append("\\\"");
                    break;
                case '\\':
                    out.append("\\\\");
                    break;
                case '\b':
                    out.append("\\b");
                    break;
                case '\f':
                    out.append("\\f");
                    break;
                case '\n':
                    out.append("\\n");
                    break;
                case '\r':
                    out.append("\\r");
                    break;
                case '\t':
                    out.append("\\t");
                    break;
                default:
                    if (c < 0x20 || c == 0x7F) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
            }
        }
        out.append('"');
    }

    private static boolean hasControlChars(String value, boolean allowLineBreaks) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (allowLineBreaks && (c == '\n' || c == '\r' || c == '\t')) {
                continue;
            }
            if (c < 0x20 || c == 0x7F) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasWhitespaceOrControl(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c <= 0x20 || c == 0x7F || Character.isWhitespace(c)) {
                return true;
            }
        }
        return false;
    }
}
