package com.lgz.mwishell.update;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Fetches and validates {@code update.json}. Redirects are followed manually (at most
 * {@link #MAX_REDIRECTS}), only to same-origin http(s) targets. The response body is
 * read up to {@link UpdateManifest#MAX_MANIFEST_BYTES}; non-200 responses and
 * truncated/oversized bodies fail.
 */
public final class UpdateManifestClient {

    public static final int MAX_REDIRECTS = 3;
    private final OkHttpClient client;

    public UpdateManifestClient(OkHttpClient client) {
        this.client = client;
    }

    public FetchTask newTask(String manifestUrl) {
        return new FetchTask(manifestUrl);
    }

    public final class FetchTask {
        private final String manifestUrl;
        private volatile Call call;
        private volatile boolean canceled;

        private FetchTask(String manifestUrl) {
            this.manifestUrl = manifestUrl;
        }

        /** Cancels the in-flight HTTP call; the task then fails with "已取消". */
        public void cancel() {
            canceled = true;
            Call current = call;
            if (current != null) {
                current.cancel();
            }
        }

        public UpdateManifest execute() throws UpdateException {
            String url = manifestUrl;
            for (int redirects = 0; ; redirects++) {
                if (canceled) {
                    throw new UpdateException("已取消");
                }
                Request request;
                try {
                    request = new Request.Builder()
                            .url(url)
                            .header("Accept", "application/json")
                            .header("Accept-Encoding", "identity")
                            .header("Cache-Control", "no-cache")
                            .get()
                            .build();
                } catch (IllegalArgumentException e) {
                    throw new UpdateException("更新清单地址无效");
                }
                Call newCall = client.newCall(request);
                call = newCall;
                if (canceled) {
                    newCall.cancel();
                    throw new UpdateException("已取消");
                }
                try (Response response = newCall.execute()) {
                    int code = response.code();
                    if (UpdateUrls.isRedirectStatus(code)) {
                        if (redirects >= MAX_REDIRECTS) {
                            throw new UpdateException("更新服务器重定向次数过多");
                        }
                        String location = response.header("Location");
                        String next = UpdateUrls.resolveRedirect(url, location);
                        if (next == null || !UpdateUrls.isSameOrigin(manifestUrl, next)) {
                            throw new UpdateException("更新清单被重定向到其他来源，已拒绝");
                        }
                        url = next;
                        continue;
                    }
                    if (code != 200) {
                        throw new UpdateException("更新服务器返回 HTTP " + code);
                    }
                    ResponseBody body = response.body();
                    if (body == null) {
                        throw new UpdateException("更新服务器返回了空响应");
                    }
                    byte[] raw = readLimited(body.byteStream(), UpdateManifest.MAX_MANIFEST_BYTES);
                    return UpdateManifest.parse(raw, manifestUrl);
                } catch (IOException e) {
                    if (canceled) {
                        throw new UpdateException("已取消");
                    }
                    throw new UpdateException(UpdateErrors.describe(e), e);
                } finally {
                    call = null;
                }
            }
        }
    }

    private static byte[] readLimited(InputStream in, int limit) throws IOException, UpdateException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = in.read(buffer)) != -1) {
            if (read == 0) {
                continue;
            }
            if (out.size() + read > limit) {
                throw new UpdateException("更新清单过大（上限 " + limit + " 字节）");
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }
}
