package com.lgz.mwishell.update;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.IOException;
import java.net.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import okhttp3.OkHttpClient;

public class UpdateDownloaderTest {

    private static final String ZERO_SHA =
            "0000000000000000000000000000000000000000000000000000000000000000";

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private TestHttpServer server;
    private OkHttpClient http;
    private UpdateApkStore store;

    private static final class Progress {
        final List<Long> reads = new ArrayList<>();
        final List<Long> totals = new ArrayList<>();

        void record(long read, long total) {
            reads.add(read);
            totals.add(total);
        }
    }

    @Before
    public void setUp() throws Exception {
        server = new TestHttpServer();
        http = new OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .proxy(Proxy.NO_PROXY)
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(2, TimeUnit.SECONDS)
                .build();
        store = new UpdateApkStore(new File(temporaryFolder.getRoot(), "updates"));
    }

    @After
    public void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    private static byte[] payload(int length) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) {
            bytes[i] = (byte) (i * 13 + 5);
        }
        return bytes;
    }

    private String manifestUrl() {
        return server.baseUrl() + "/mwi/update.json";
    }

    private UpdateManifest manifest(int versionCode, String apkPath, String sha256, long size)
            throws Exception {
        String json = "{\"versionCode\":" + versionCode
                + ",\"versionName\":\"1.5.0\""
                + ",\"apkUrl\":\"" + server.baseUrl() + apkPath + "\""
                + ",\"sha256\":\"" + sha256 + "\""
                + ",\"sizeBytes\":" + size
                + ",\"changelog\":\"\"}";
        return UpdateManifest.parse(json, manifestUrl());
    }

    private File download(UpdateManifest manifest, UpdateDownloader.ProgressListener listener)
            throws UpdateException {
        return new UpdateDownloader(http)
                .newTask(manifestUrl(), manifest, store)
                .execute(listener);
    }

    private void assertNoPackageFiles() {
        assertFalse("final APK must not exist", store.apkFile(16).exists());
        assertFalse("partial file must not remain", store.partFile(16).exists());
    }

    @Test
    public void downloadsToPartThenPromotesVerifiedApk() throws Exception {
        byte[] body = payload(40_000);
        String sha = UpdateDigest.sha256Hex(body);
        server.route("/mwi/app.apk", exchange ->
                exchange.sendBytes(200, "application/vnd.android.package-archive", body));
        // Stale files for another version are removed; stale part for this version is replaced.
        store.prepare();
        Files.write(store.apkFile(15).toPath(), new byte[]{1, 2, 3});
        Files.write(store.partFile(16).toPath(), new byte[]{9, 9});
        Progress progress = new Progress();
        File result = download(manifest(16, "/mwi/app.apk", sha, body.length), progress::record);

        assertEquals(store.apkFile(16), result);
        assertTrue(result.isFile());
        assertEquals(body.length, result.length());
        assertArrayEquals(body, Files.readAllBytes(result.toPath()));
        assertFalse(store.partFile(16).exists());
        assertFalse(store.apkFile(15).exists());
        assertFalse(progress.reads.isEmpty());
        assertEquals(Long.valueOf(body.length), progress.reads.get(progress.reads.size() - 1));
        assertEquals(Long.valueOf(body.length), progress.totals.get(progress.totals.size() - 1));
        for (int i = 0; i < progress.reads.size(); i++) {
            assertTrue(progress.reads.get(i) <= body.length);
            assertEquals(Long.valueOf(body.length), progress.totals.get(i));
        }
    }

    @Test
    public void followsSameOriginRedirect() throws Exception {
        byte[] body = payload(20_000);
        String sha = UpdateDigest.sha256Hex(body);
        server.route("/mwi/app.apk", exchange ->
                exchange.redirect("/mwi/redirected.apk"));
        server.route("/mwi/redirected.apk", exchange ->
                exchange.sendBytes(200, "application/octet-stream", body));
        File result = download(manifest(16, "/mwi/app.apk", sha, body.length), null);
        assertArrayEquals(body, Files.readAllBytes(result.toPath()));
    }

    @Test
    public void rejectsCrossOriginRedirectAndCleansUp() throws Exception {
        byte[] body = payload(10_000);
        String sha = UpdateDigest.sha256Hex(body);
        TestHttpServer other = new TestHttpServer();
        try {
            other.route("/mwi/app.apk", exchange ->
                    exchange.sendBytes(200, "application/octet-stream", body));
            server.route("/mwi/app.apk", exchange ->
                    exchange.redirect(other.baseUrl() + "/mwi/app.apk"));
            try {
                download(manifest(16, "/mwi/app.apk", sha, body.length), null);
                fail("expected cross-origin rejection");
            } catch (UpdateException e) {
                assertTrue(e.getMessage(), e.getMessage().contains("其他来源"));
            }
            assertNoPackageFiles();
        } finally {
            other.stop();
        }
    }

    @Test
    public void rejectsTooManyRedirects() throws Exception {
        byte[] body = payload(100);
        server.route("/mwi/app.apk", exchange ->
                exchange.redirect("/mwi/app.apk"));
        try {
            download(manifest(16, "/mwi/app.apk", UpdateDigest.sha256Hex(body), body.length), null);
            fail("expected redirect limit");
        } catch (UpdateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("重定向次数过多"));
        }
        assertNoPackageFiles();
    }

    @Test
    public void rejectsContentLengthMismatchBeforeWriting() throws Exception {
        byte[] body = payload(1000);
        server.route("/mwi/app.apk", exchange ->
                exchange.sendBytes(200, "application/octet-stream", body));
        try {
            download(manifest(16, "/mwi/app.apk", UpdateDigest.sha256Hex(body), body.length - 1), null);
            fail("expected size mismatch");
        } catch (UpdateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("大小与更新清单不一致"));
        }
        assertNoPackageFiles();
    }

    @Test
    public void abortsChunkedStreamThatExceedsDeclaredSize() throws Exception {
        byte[] body = payload(1000);
        server.route("/mwi/app.apk", exchange ->
                exchange.sendChunked("application/octet-stream", body));
        try {
            download(manifest(16, "/mwi/app.apk", UpdateDigest.sha256Hex(body), body.length - 1), null);
            fail("expected oversized stream rejection");
        } catch (UpdateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("超出更新清单声明"));
        }
        assertNoPackageFiles();
    }

    @Test
    public void rejectsHashMismatchAndRemovesStalePart() throws Exception {
        byte[] body = payload(2000);
        server.route("/mwi/app.apk", exchange ->
                exchange.sendBytes(200, "application/octet-stream", body));
        store.prepare();
        Files.write(store.partFile(16).toPath(), "stale".getBytes(StandardCharsets.UTF_8));
        try {
            download(manifest(16, "/mwi/app.apk", ZERO_SHA, body.length), null);
            fail("expected hash mismatch");
        } catch (UpdateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("SHA-256 校验失败"));
        }
        assertNoPackageFiles();
    }

    @Test
    public void reportsHttpErrorAndCleansUp() throws Exception {
        byte[] body = payload(100);
        server.route("/mwi/other.apk", exchange ->
                exchange.sendBytes(200, "application/octet-stream", body));
        try {
            download(manifest(16, "/mwi/app.apk", UpdateDigest.sha256Hex(body), body.length), null);
            fail("expected HTTP error");
        } catch (UpdateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("HTTP 404"));
        }
        assertNoPackageFiles();
    }

    @Test
    public void cancelledTaskFailsWithoutLeavingFiles() throws Exception {
        byte[] body = payload(100);
        UpdateManifest manifest =
                manifest(16, "/mwi/app.apk", UpdateDigest.sha256Hex(body), body.length);
        UpdateDownloader.DownloadTask task =
                new UpdateDownloader(http).newTask(manifestUrl(), manifest, store);
        task.cancel();
        try {
            task.execute(null);
            fail("expected cancellation");
        } catch (UpdateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("下载已取消"));
        }
        assertNoPackageFiles();
    }

    @Test
    public void failedDownloadRemovesADestinationFromAPreviousAttempt() throws Exception {
        byte[] body = payload(500);
        server.route("/mwi/app.apk", exchange ->
                exchange.sendBytes(200, "application/octet-stream", body));
        store.prepare();
        Files.write(store.apkFile(16).toPath(), "old".getBytes(StandardCharsets.UTF_8));
        try {
            download(manifest(16, "/mwi/app.apk", ZERO_SHA, body.length), null);
            fail("expected hash mismatch");
        } catch (UpdateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("SHA-256 校验失败"));
        }
        assertNoPackageFiles();
    }
}
