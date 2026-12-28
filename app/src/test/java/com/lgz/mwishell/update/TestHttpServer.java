package com.lgz.mwishell.update;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimal loopback HTTP/1.1 server for the OkHttp client/downloader tests. One request per
 * connection; supports fixed-length and chunked bodies plus 302 redirects. Uses only
 * java.net so it compiles against the Android unit-test classpath.
 */
final class TestHttpServer {

    interface Handler {
        void handle(Exchange exchange) throws IOException;
    }

    static final class Exchange {
        final String method;
        final String path;
        private final OutputStream out;
        private boolean responded;

        Exchange(String method, String path, OutputStream out) {
            this.method = method;
            this.path = path;
            this.out = out;
        }

        void sendBytes(int status, String contentType, byte[] body) throws IOException {
            byte[] head = (statusLine(status)
                    + "Content-Type: " + contentType + "\r\n"
                    + "Content-Length: " + body.length + "\r\n"
                    + "Connection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
            out.write(head);
            out.write(body);
            out.flush();
            responded = true;
        }

        void sendText(int status, String contentType, String body) throws IOException {
            sendBytes(status, contentType, body.getBytes(StandardCharsets.UTF_8));
        }

        void sendChunked(String contentType, byte[] body) throws IOException {
            String head = "HTTP/1.1 200 OK\r\n"
                    + "Content-Type: " + contentType + "\r\n"
                    + "Transfer-Encoding: chunked\r\n"
                    + "Connection: close\r\n\r\n";
            out.write(head.getBytes(StandardCharsets.US_ASCII));
            out.write((Integer.toHexString(body.length) + "\r\n").getBytes(StandardCharsets.US_ASCII));
            out.write(body);
            out.write("\r\n0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            out.flush();
            responded = true;
        }

        void redirect(String location) throws IOException {
            String head = "HTTP/1.1 302 Found\r\n"
                    + "Location: " + location + "\r\n"
                    + "Content-Length: 0\r\n"
                    + "Connection: close\r\n\r\n";
            out.write(head.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            responded = true;
        }

        void sendStatus(int status) throws IOException {
            String head = statusLine(status)
                    + "Content-Length: 0\r\n"
                    + "Connection: close\r\n\r\n";
            out.write(head.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            responded = true;
        }

        private static String statusLine(int status) {
            String reason;
            switch (status) {
                case 200:
                    reason = "OK";
                    break;
                case 302:
                    reason = "Found";
                    break;
                case 404:
                    reason = "Not Found";
                    break;
                case 503:
                    reason = "Service Unavailable";
                    break;
                default:
                    reason = "Status";
            }
            return "HTTP/1.1 " + status + " " + reason + "\r\n";
        }
    }

    private final ServerSocket serverSocket;
    private final ExecutorService workers;
    private final Map<String, Handler> routes = new ConcurrentHashMap<>();
    private volatile boolean closed;

    TestHttpServer() throws IOException {
        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0));
        workers = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "mwi-update-test-http");
            thread.setDaemon(true);
            return thread;
        });
        Thread acceptor = new Thread(this::acceptLoop, "mwi-update-test-accept");
        acceptor.setDaemon(true);
        acceptor.start();
    }

    int port() {
        return serverSocket.getLocalPort();
    }

    String baseUrl() {
        return "http://127.0.0.1:" + port();
    }

    void route(String path, Handler handler) {
        routes.put(path, handler);
    }

    private void acceptLoop() {
        while (!closed) {
            try {
                final Socket socket = serverSocket.accept();
                workers.execute(() -> handleConnection(socket));
            } catch (IOException e) {
                if (!closed) {
                    // Listener was closed concurrently; nothing else to accept.
                    return;
                }
            } catch (RuntimeException e) {
                return;
            }
        }
    }

    private void handleConnection(Socket socket) {
        try (Socket closeable = socket) {
            socket.setSoTimeout(5000);
            InputStream in = new BufferedInputStream(socket.getInputStream());
            String requestLine = readLine(in);
            if (requestLine == null || requestLine.isEmpty()) {
                return;
            }
            // Drain request headers.
            int headerBytes = 0;
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                headerBytes += line.length();
                if (headerBytes > 16 * 1024) {
                    return;
                }
            }
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) {
                return;
            }
            String target = parts[1];
            int query = target.indexOf('?');
            String path = query >= 0 ? target.substring(0, query) : target;
            Exchange exchange = new Exchange(parts[0], path, socket.getOutputStream());
            Handler handler = routes.get(path);
            if (handler == null) {
                exchange.sendStatus(404);
                return;
            }
            try {
                handler.handle(exchange);
            } catch (IOException e) {
                if (!exchange.responded) {
                    try {
                        exchange.sendStatus(500);
                    } catch (IOException ignored) {
                        // Client is gone.
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // Client aborted or disconnected; tests assert on the client-side outcome.
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') {
                break;
            }
            if (b != '\r') {
                if (line.size() > 16 * 1024) {
                    return null;
                }
                line.write(b);
            }
        }
        if (b == -1 && line.size() == 0) {
            return null;
        }
        return new String(line.toByteArray(), StandardCharsets.US_ASCII);
    }

    void stop() {
        closed = true;
        closeQuietly(serverSocket);
        workers.shutdownNow();
    }

    private static void closeQuietly(Closeable closeable) {
        try {
            closeable.close();
        } catch (IOException ignored) {
            // Best-effort shutdown.
        }
    }
}
