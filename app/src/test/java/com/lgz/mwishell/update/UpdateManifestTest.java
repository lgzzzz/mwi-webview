package com.lgz.mwishell.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.junit.Test;

public class UpdateManifestTest {

    private static final String MANIFEST_URL =
            "http://101.133.156.172:18080/mwi/update.json";
    private static final String APK_URL =
            "http://101.133.156.172:18080/mwi/mwi-shell-1.4.1.apk";
    private static final String SHA_ABC =
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static final String SHA_ABC_UPPER = SHA_ABC.toUpperCase();

    /** Quotes a raw string as a JSON string literal (callers escape inner JSON themselves). */
    private static String q(String value) {
        return "\"" + value + "\"";
    }

    private static String json(Object versionCode, Object versionName, Object apkUrl,
                               Object sha256, Object sizeBytes, Object changelog) {
        return "{\"versionCode\":" + versionCode
                + ",\"versionName\":" + versionName
                + ",\"apkUrl\":" + apkUrl
                + ",\"sha256\":" + sha256
                + ",\"sizeBytes\":" + sizeBytes
                + ",\"changelog\":" + changelog + "}";
    }

    private static String validJson() {
        return json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC_UPPER), 7733000L,
                q("- 修复问题\\n- 优化体验"));
    }

    private static UpdateManifest parse(String json) throws UpdateManifestException {
        return UpdateManifest.parse(json, MANIFEST_URL);
    }

    private static void assertRejected(String json, String messagePart) {
        try {
            parse(json);
            fail("expected rejection containing: " + messagePart);
        } catch (UpdateManifestException e) {
            assertTrue("unexpected message: " + e.getMessage(),
                    e.getMessage().contains(messagePart));
        }
    }

    @Test
    public void parsesValidManifestAndNormalizesHash() throws Exception {
        UpdateManifest manifest = parse(validJson());
        assertEquals(16, manifest.getVersionCode());
        assertEquals("1.4.1", manifest.getVersionName());
        assertEquals(APK_URL, manifest.getApkUrl());
        assertEquals(SHA_ABC, manifest.getSha256());
        assertEquals(7733000L, manifest.getSizeBytes());
        assertEquals("- 修复问题\n- 优化体验", manifest.getChangelog());
    }

    @Test
    public void parsesUtf8BytesAndNullChangelog() throws Exception {
        String changelog = "第一行\n第二行 \"引号\" \\ 反斜杠";
        String source = json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC), 100L,
                q(changelog.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")));
        UpdateManifest fromBytes = UpdateManifest.parse(
                source.getBytes(StandardCharsets.UTF_8), MANIFEST_URL);
        assertEquals(changelog, fromBytes.getChangelog());

        String nullChangelog = json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC), 100L, "null");
        assertEquals("", parse(nullChangelog).getChangelog());
    }

    @Test
    public void acceptsBoundaryValues() throws Exception {
        StringBuilder changelog = new StringBuilder();
        for (int i = 0; i < UpdateManifest.MAX_CHANGELOG_LENGTH; i++) {
            changelog.append('a');
        }
        UpdateManifest manifest = parse(json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC),
                UpdateManifest.MAX_APK_BYTES, q(changelog.toString())));
        assertEquals(UpdateManifest.MAX_APK_BYTES, manifest.getSizeBytes());
        assertEquals(UpdateManifest.MAX_CHANGELOG_LENGTH, manifest.getChangelog().length());

        StringBuilder versionName = new StringBuilder();
        for (int i = 0; i < UpdateManifest.MAX_VERSION_NAME_LENGTH; i++) {
            versionName.append('1');
        }
        assertEquals(UpdateManifest.MAX_VERSION_NAME_LENGTH,
                parse(json(1, q(versionName.toString()), q(APK_URL), q(SHA_ABC), 1L, q("")))
                        .getVersionName().length());
    }

    @Test
    public void rejectsMissingOrUnknownOrDuplicateFields() {
        assertRejected("{\"versionName\":\"1.4.1\",\"apkUrl\":\"" + APK_URL
                + "\",\"sha256\":\"" + SHA_ABC + "\",\"sizeBytes\":1,\"changelog\":\"\"}",
                "缺少字段：versionCode");
        assertRejected("{\"versionCode\":16,\"versionName\":\"1.4.1\",\"sha256\":\""
                + SHA_ABC + "\",\"sizeBytes\":1,\"changelog\":\"\"}", "缺少字段：apkUrl");
        assertRejected("{\"versionCode\":16,\"versionName\":\"1.4.1\",\"apkUrl\":\""
                + APK_URL + "\",\"sha256\":\"" + SHA_ABC + "\",\"sizeBytes\":1}",
                "缺少字段：changelog");
        assertRejected(validJson().replace("{\"versionCode\":16,",
                "{\"versionCode\":16,\"extra\":1,"), "未知字段：extra");
        assertRejected(validJson().replace("\"versionCode\":16,",
                "\"versionCode\":16,\"versionCode\":17,"), "字段重复：versionCode");
    }

    @Test
    public void rejectsWrongTypes() {
        assertRejected(json(q("16"), q("1.4.1"), q(APK_URL), q(SHA_ABC), 1L, q("")),
                "versionCode 必须是整数");
        assertRejected(json(false, q("1.4.1"), q(APK_URL), q(SHA_ABC), 1L, q("")),
                "versionCode 必须是整数");
        assertRejected(json("16.0", q("1.4.1"), q(APK_URL), q(SHA_ABC), 1L, q("")),
                "只支持整数");
        assertRejected(json(16, true, q(APK_URL), q(SHA_ABC), 1L, q("")),
                "versionName 必须是字符串");
        assertRejected(json(16, q("1.4.1"), true, q(SHA_ABC), 1L, q("")),
                "apkUrl 必须是字符串");
        assertRejected(json(16, q("1.4.1"), q(APK_URL), 123, 1L, q("")),
                "sha256 必须是字符串");
        assertRejected(json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC), true, q("")),
                "sizeBytes 必须是整数");
        assertRejected(json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC), 1L, "[]"),
                "changelog 必须是字符串或 null");
        assertRejected("[]", "必须是 JSON 对象");
        assertRejected(validJson() + " {}", "多余内容");
        assertRejected("", "为空");
    }

    @Test
    public void rejectsInvalidVersionCodeAndVersionName() {
        assertRejected(json(0, q("1.4.1"), q(APK_URL), q(SHA_ABC), 1L, q("")),
                "versionCode 超出有效范围");
        assertRejected(json(-1, q("1.4.1"), q(APK_URL), q(SHA_ABC), 1L, q("")),
                "versionCode 超出有效范围");
        assertRejected(json(2147483648L, q("1.4.1"), q(APK_URL), q(SHA_ABC), 1L, q("")),
                "versionCode 超出有效范围");
        assertRejected(validJson().replace("\"versionCode\":16", "\"versionCode\":016"),
                "前导零");
        assertRejected(json(16, q(""), q(APK_URL), q(SHA_ABC), 1L, q("")),
                "versionName 不能为空");
        assertRejected(json(16, q(" 1.4.1"), q(APK_URL), q(SHA_ABC), 1L, q("")),
                "versionName 不能为空");
        assertRejected(json(16, q("1.4.1\\n"), q(APK_URL), q(SHA_ABC), 1L, q("")),
                "versionName 不能为空或包含首尾空白");
        assertRejected(json(16, q("1.4\\u00011"), q(APK_URL), q(SHA_ABC), 1L, q("")),
                "versionName 包含控制字符");
        StringBuilder tooLong = new StringBuilder();
        for (int i = 0; i < UpdateManifest.MAX_VERSION_NAME_LENGTH + 1; i++) {
            tooLong.append('9');
        }
        assertRejected(json(16, q(tooLong.toString()), q(APK_URL), q(SHA_ABC), 1L, q("")),
                "versionName 长度超过上限");
    }

    @Test
    public void rejectsInvalidOrCrossOriginApkUrls() {
        assertRejected(json(16, q("1.4.1"), q("http://101.133.156.172:18081/mwi/app.apk"),
                q(SHA_ABC), 1L, q("")), "同源");
        assertRejected(json(16, q("1.4.1"), q("http://101.133.156.173:18080/mwi/app.apk"),
                q(SHA_ABC), 1L, q("")), "同源");
        assertRejected(json(16, q("1.4.1"), q("https://101.133.156.172:18080/mwi/app.apk"),
                q(SHA_ABC), 1L, q("")), "同源");
        assertRejected(json(16, q("1.4.1"), q("http://101.133.156.172/mwi/app.apk"),
                q(SHA_ABC), 1L, q("")), "同源");
        assertRejected(json(16, q("1.4.1"), q("http://user@101.133.156.172:18080/mwi/app.apk"),
                q(SHA_ABC), 1L, q("")), "不是有效的 HTTP(S) 地址");
        assertRejected(json(16, q("1.4.1"), q("http://user:pass@101.133.156.172:18080/mwi/app.apk"),
                q(SHA_ABC), 1L, q("")), "不是有效的 HTTP(S) 地址");
        assertRejected(json(16, q("1.4.1"), q("/mwi/app.apk"), q(SHA_ABC), 1L, q("")),
                "不是有效的 HTTP(S) 地址");
        assertRejected(json(16, q("1.4.1"), q("file:///tmp/app.apk"), q(SHA_ABC), 1L, q("")),
                "不是有效的 HTTP(S) 地址");
        assertRejected(json(16, q("1.4.1"), q("javascript:alert(1)"), q(SHA_ABC), 1L, q("")),
                "不是有效的 HTTP(S) 地址");
        assertRejected(json(16, q("1.4.1"), q(APK_URL + "#frag"), q(SHA_ABC), 1L, q("")),
                "URL 片段");
        assertRejected(json(16, q("1.4.1"), q(" " + APK_URL), q(SHA_ABC), 1L, q("")),
                "空白");
        StringBuilder longUrl = new StringBuilder(APK_URL);
        longUrl.append('?').append(new String(new char[UpdateManifest.MAX_URL_LENGTH]).replace('\0', 'a'));
        assertRejected(json(16, q("1.4.1"), q(longUrl.toString()), q(SHA_ABC), 1L, q("")),
                "apkUrl 长度无效");
    }

    @Test
    public void rejectsInvalidHashAndSize() {
        assertRejected(json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC.substring(0, 63)), 1L, q("")),
                "sha256 必须是 64 位十六进制字符串");
        assertRejected(json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC + "0"), 1L, q("")),
                "sha256 必须是 64 位十六进制字符串");
        assertRejected(json(16, q("1.4.1"), q(APK_URL), q("g" + SHA_ABC.substring(1)), 1L, q("")),
                "sha256 必须是 64 位十六进制字符串");
        assertRejected(json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC), 0, q("")),
                "sizeBytes 必须大于 0");
        assertRejected(json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC), -5, q("")),
                "sizeBytes 必须大于 0");
        assertRejected(json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC),
                UpdateManifest.MAX_APK_BYTES + 1, q("")), "sizeBytes 超过上限");
    }

    @Test
    public void validatesChangelogLengthAndCharacters() {
        StringBuilder tooLong = new StringBuilder();
        for (int i = 0; i < UpdateManifest.MAX_CHANGELOG_LENGTH + 1; i++) {
            tooLong.append('a');
        }
        assertRejected(json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC), 1L, q(tooLong.toString())),
                "changelog 长度超过上限");
        assertRejected(json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC), 1L, q("ok\\u0001bad")),
                "changelog 包含控制字符");
        try {
            UpdateManifest manifest = parse(json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC), 1L,
                    q("第一行\\n第二行\\tTab")));
            assertEquals("第一行\n第二行\tTab", manifest.getChangelog());
        } catch (UpdateManifestException e) {
            fail("tabs and newlines must be accepted: " + e.getMessage());
        }
    }

    @Test
    public void rejectsOversizedOrInvalidUtf8OrInvalidBaseUrl() {
        byte[] oversized = new byte[UpdateManifest.MAX_MANIFEST_BYTES + 1];
        Arrays.fill(oversized, (byte) ' ');
        try {
            UpdateManifest.parse(oversized, MANIFEST_URL);
            fail("expected oversized rejection");
        } catch (UpdateManifestException e) {
            assertTrue(e.getMessage().contains("过大"));
        }
        byte[] invalidUtf8 = new byte[] {'{', (byte) 0xFF, (byte) 0xFE, '}'};
        try {
            UpdateManifest.parse(invalidUtf8, MANIFEST_URL);
            fail("expected UTF-8 rejection");
        } catch (UpdateManifestException e) {
            assertTrue(e.getMessage().contains("UTF-8"));
        }
        try {
            UpdateManifest.parse(validJson(), "ftp://101.133.156.172/update.json");
            fail("expected base URL rejection");
        } catch (UpdateManifestException e) {
            assertTrue(e.getMessage().contains("清单地址无效"));
        }
        try {
            UpdateManifest.parse(validJson(), null);
            fail("expected base URL rejection");
        } catch (UpdateManifestException e) {
            assertTrue(e.getMessage().contains("清单地址无效"));
        }
    }

    @Test
    public void rejectsMalformedJson() {
        assertRejected("{\"versionCode\":16,\"versionName\":\"1.4.1\",}", "字段名必须是字符串");
        assertRejected("{\"versionCode\":16", "缺少逗号或右花括号");
        assertRejected("{\"versionCode\":16,\"versionName\":\"1.4.1\"", "缺少逗号或右花括号");
        assertRejected("not json", "无法识别的字面量");
        assertRejected("@", "无法识别的值");
        assertRejected("{\"versionCode\":16e2}", "只支持整数");
        assertRejected("{\"versionCode\":" + new String(new char[20]).replace('\0', '['),
                "嵌套层级过深");
    }

    @Test
    public void toJsonRoundTripsEscapedChangelog() throws Exception {
        String escaped = "行1\\n\\\"引号\\\" \\\\ 反斜杠\\t制表符";
        UpdateManifest original = parse(json(16, q("1.4.1"), q(APK_URL), q(SHA_ABC), 1L, q(escaped)));
        String serialized = original.toJson();
        UpdateManifest again = parse(serialized);
        assertEquals(original.getVersionCode(), again.getVersionCode());
        assertEquals(original.getVersionName(), again.getVersionName());
        assertEquals(original.getApkUrl(), again.getApkUrl());
        assertEquals(original.getSha256(), again.getSha256());
        assertEquals(original.getSizeBytes(), again.getSizeBytes());
        assertEquals(original.getChangelog(), again.getChangelog());
        assertNotNull(again.getChangelog());
        assertFalse(again.getChangelog().isEmpty());
    }
}
