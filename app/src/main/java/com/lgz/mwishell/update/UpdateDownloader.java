package com.lgz.mwishell.update;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Downloads the APK offered by a validated manifest into {@link UpdateApkStore}.
 *
 * <p>The body streams into {@code <name>.apk.part}. A file is promoted to
 * {@code <name>.apk} only after both the declared byte count and the SHA-256 digest
 * match. Redirects are followed manually (at most {@link #MAX_REDIRECTS}) and must
 * stay on the manifest origin. Any failure or cancellation removes both files.</p>
 */
public final class UpdateDownloader {

    public static final int MAX_REDIRECTS = 3;
    private static final long PROGRESS_INTERVAL_NANOS = 100_000_000L;
    private static final int BUFFER_SIZE = 16 * 1024;

    private final OkHttpClient client;

    public interface ProgressListener {
        /** Called from the download thread with bytes read so far and the declared total. */
        void onProgress(long bytesRead, long totalBytes);
    }

    public UpdateDownloader(OkHttpClient client) {
        this.client = client;
    }

    public DownloadTask newTask(String manifestUrl, UpdateManifest manifest, UpdateApkStore store) {
        return new DownloadTask(manifestUrl, manifest, store);
    }

    public final class DownloadTask {
        private final String manifestUrl;
        private final UpdateManifest manifest;
        private final UpdateApkStore store;
        private volatile Call call;
        private volatile boolean canceled;

        private DownloadTask(String manifestUrl, UpdateManifest manifest, UpdateApkStore store) {
            this.manifestUrl = manifestUrl;
            this.manifest = manifest;
            this.store = store;
        }

        /** Cancels the in-flight HTTP call; the task then fails with "下载已取消". */
        public void cancel() {
            canceled = true;
            Call current = call;
            if (current != null) {
                current.cancel();
            }
        }

        public File execute(ProgressListener listener) throws UpdateException {
            final int versionCode = manifest.getVersionCode();
            final long expectedSize = manifest.getSizeBytes();
            if (!store.prepare()) {
                throw new UpdateException("无法创建更新缓存目录");
            }
            store.cleanupExcept(versionCode);
            File part = store.partFile(versionCode);
            File destination = store.apkFile(versionCode);
            UpdateApkStore.deleteQuietly(part);
            UpdateApkStore.deleteQuietly(destination);
            boolean promoted = false;
            try {
                String currentUrl = manifest.getApkUrl();
                for (int redirects = 0; ; redirects++) {
                    if (canceled) {
                        throw new UpdateException("下载已取消");
                    }
                    Request request;
                    try {
                        request = new Request.Builder()
                                .url(currentUrl)
                                .header("Accept", "application/octet-stream")
                                .header("Accept-Encoding", "identity")
                                .header("Cache-Control", "no-cache")
                                .get()
                                .build();
                    } catch (IllegalArgumentException e) {
                        throw new UpdateException("安装包下载地址无效");
                    }
                    Call newCall = client.newCall(request);
                    call = newCall;
                    if (canceled) {
                        newCall.cancel();
                        throw new UpdateException("下载已取消");
                    }
                    try (Response response = newCall.execute()) {
                        int code = response.code();
                        if (UpdateUrls.isRedirectStatus(code)) {
                            if (redirects >= MAX_REDIRECTS) {
                                throw new UpdateException("下载地址重定向次数过多");
                            }
                            String next = UpdateUrls.resolveRedirect(
                                    currentUrl, response.header("Location"));
                            if (next == null || !UpdateUrls.isSameOrigin(manifestUrl, next)) {
                                throw new UpdateException("下载地址被重定向到其他来源，已拒绝");
                            }
                            currentUrl = next;
                            continue;
                        }
                        if (code != 200) {
                            throw new UpdateException("下载服务器返回 HTTP " + code);
                        }
                        ResponseBody body = response.body();
                        if (body == null) {
                            throw new UpdateException("下载服务器返回了空响应");
                        }
                        long contentLength = body.contentLength();
                        if (contentLength >= 0 && contentLength != expectedSize) {
                            throw new UpdateException("安装包大小与更新清单不一致");
                        }
                        UpdateDigest digest = new UpdateDigest();
                        long total = 0L;
                        long lastReport = 0L;
                        try (InputStream in = body.byteStream();
                             FileOutputStream out = new FileOutputStream(part)) {
                            byte[] buffer = new byte[BUFFER_SIZE];
                            int read;
                            while ((read = in.read(buffer)) != -1) {
                                if (read == 0) {
                                    continue;
                                }
                                total += read;
                                if (total > expectedSize) {
                                    throw new UpdateException("安装包大小超出更新清单声明，已中止下载");
                                }
                                out.write(buffer, 0, read);
                                digest.update(buffer, 0, read);
                                long now = System.nanoTime();
                                if (now - lastReport >= PROGRESS_INTERVAL_NANOS) {
                                    lastReport = now;
                                    report(listener, total, expectedSize);
                                }
                            }
                            out.flush();
                            try {
                                out.getFD().sync();
                            } catch (IOException ignored) {
                                // Best-effort durability; the hash check below still guards content.
                            }
                        }
                        report(listener, total, expectedSize);
                        if (total != expectedSize) {
                            throw new UpdateException("安装包大小与更新清单不一致");
                        }
                        if (!UpdateDigest.matchesHex(digest.hex(), manifest.getSha256())) {
                            throw new UpdateException("安装包 SHA-256 校验失败");
                        }
                        if (destination.exists() && !destination.delete()) {
                            throw new UpdateException("无法替换旧的安装包缓存");
                        }
                        if (!part.renameTo(destination)) {
                            throw new UpdateException("无法保存已校验的安装包");
                        }
                        promoted = true;
                        return destination;
                    } catch (IOException e) {
                        if (canceled) {
                            throw new UpdateException("下载已取消");
                        }
                        throw new UpdateException(UpdateErrors.describe(e), e);
                    } finally {
                        call = null;
                    }
                }
            } finally {
                if (!promoted) {
                    UpdateApkStore.deleteQuietly(part);
                    UpdateApkStore.deleteQuietly(destination);
                }
            }
        }
    }

    private static void report(ProgressListener listener, long bytesRead, long totalBytes) {
        if (listener == null) {
            return;
        }
        try {
            listener.onProgress(bytesRead, totalBytes);
        } catch (RuntimeException ignored) {
            // A broken progress observer must not abort an integrity-checked download.
        }
    }
}
