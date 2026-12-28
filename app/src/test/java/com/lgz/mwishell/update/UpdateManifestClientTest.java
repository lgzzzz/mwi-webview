package com.lgz.mwishell.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.net.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import okhttp3.OkHttpClient;

public class UpdateManifestClientTest {

    private static final String SHA_ABC =
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    private TestHttpServer server;
    private OkHttpClient http;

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
    }

    @After
    public void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    private String manifestUrl() {
        return server.baseUrl() + "/mwi/update.json";
    }

    private String validJson(TestHttpServer target, int versionCode) {
        return "{\"versionCode\":" + versionCode
                + ",\"versionName\":\"1.5.0\""
                + ",\"apkUrl\":\"" + target.baseUrl() + "/mwi/mwi-shell-" + versionCode + ".apk\""
                + ",\"sha256\":\"" + SHA_ABC + "\""
                + ",\"sizeBytes\":123456"
                + ",\"changelog\":\"说明\"}";
    }

    private UpdateManifest fetch() throws UpdateException {
        return new UpdateManifestClient(http).newTask(manifestUrl()).execute();
    }

    @Test
    public void fetchesAndValidatesManifest() throws Exception {
        server.route("/mwi/update.json", exchange -> exchange.sendText(200, "application/json; charset=utf-8", validJson(server, 16)));
        UpdateManifest manifest = fetch();
        assertEquals(16, manifest.getVersionCode());
        assertEquals("1.5.0", manifest.getVersionName());
        assertEquals(server.baseUrl() + "/mwi/mwi-shell-16.apk", manifest.getApkUrl());
        assertEquals("说明", manifest.getChangelog());
    }

    @Test
    public void followsSameOriginRelativeRedirect() throws Exception {
        server.route("/mwi/update.json", exchange ->
                exchange.redirect("/mwi/update-v2.json"));
        server.route("/mwi/update-v2.json", exchange -> exchange.sendText(200, "application/json", validJson(server, 17)));
        assertEquals(17, fetch().getVersionCode());
    }

    @Test
    public void rejectsCrossOriginRedirect() throws Exception {
        TestHttpServer other = new TestHttpServer();
        try {
            server.route("/mwi/update.json", exchange ->
                    exchange.redirect(other.baseUrl() + "/mwi/update.json"));
            other.route("/mwi/update.json", exchange -> exchange.sendText(200, "application/json", validJson(other, 16)));
            try {
                fetch();
                fail("expected cross-origin redirect rejection");
            } catch (UpdateException e) {
                assertTrue(e.getMessage(), e.getMessage().contains("其他来源"));
            }
        } finally {
            other.stop();
        }
    }

    @Test
    public void rejectsTooManyRedirects() throws Exception {
        server.route("/mwi/update.json", exchange ->
                exchange.redirect("/mwi/update.json"));
        try {
            fetch();
            fail("expected redirect limit");
        } catch (UpdateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("重定向次数过多"));
        }
    }

    @Test
    public void reportsNon200AndEmptyResponses() throws Exception {
        server.route("/mwi/update.json", exchange -> exchange.sendStatus(503));
        try {
            fetch();
            fail("expected HTTP error");
        } catch (UpdateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("HTTP 503"));
        }
    }

    @Test
    public void rejectsOversizedManifestBody() throws Exception {
        byte[] body = new byte[UpdateManifest.MAX_MANIFEST_BYTES + 1];
        java.util.Arrays.fill(body, (byte) ' ');
        server.route("/mwi/update.json", exchange ->
                exchange.sendBytes(200, "application/json", body));
        try {
            fetch();
            fail("expected size limit");
        } catch (UpdateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("过大"));
        }
    }

    @Test
    public void rejectsInvalidManifestBody() throws Exception {
        server.route("/mwi/update.json", exchange -> exchange.sendText(200, "application/json", "{\"versionCode\":16}"));
        try {
            fetch();
            fail("expected schema rejection");
        } catch (UpdateManifestException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("缺少字段"));
        }
    }

    @Test
    public void cancelledTaskFailsWithoutSendingRequest() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        server.route("/mwi/update.json", exchange -> {
            requests.incrementAndGet();
            exchange.sendText(200, "application/json", validJson(server, 16));
        });
        UpdateManifestClient.FetchTask task =
                new UpdateManifestClient(http).newTask(manifestUrl());
        task.cancel();
        try {
            task.execute();
            fail("expected cancellation");
        } catch (UpdateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("已取消"));
        }
        assertEquals(0, requests.get());
    }

    @Test
    public void mapsSlowResponseToTimeoutMessage() throws Exception {
        server.route("/mwi/update.json", exchange -> {
            try {
                Thread.sleep(1500L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            exchange.sendText(200, "application/json", validJson(server, 16));
        });
        OkHttpClient impatient = http.newBuilder()
                .readTimeout(250, TimeUnit.MILLISECONDS)
                .build();
        try {
            new UpdateManifestClient(impatient).newTask(manifestUrl()).execute();
            fail("expected timeout");
        } catch (UpdateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("超时"));
        }
    }

    @Test
    public void mapsConnectionRefusedToNetworkMessage() throws Exception {
        int port = server.port();
        server.stop();
        server = null;
        UpdateManifestClient client = new UpdateManifestClient(http);
        try {
            client.newTask("http://127.0.0.1:" + port + "/mwi/update.json").execute();
            fail("expected connection failure");
        } catch (UpdateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("无法连接更新服务器"));
        }
    }
}
