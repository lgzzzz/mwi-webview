package com.lgz.mwishell.startuplog;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimal loopback HTTP/1.1 server for startup-log uploader tests. Records each
 * request (headers and body) before invoking the handler, and closes the connection
 * after one response. Only java.net is used so tests stay plain JVM.
 */
final class StartupLogTestServer implements AutoCloseable {

    interface Handler {
        void handle(RecordedRequest request, Response response) throws Exception;
    }

    interface Response {
        void respond(int status) throws IOException;
    }

    static final class RecordedRequest {
        final String method;
        final String path;
        final Map<String, String> headers;
        final String body;

        RecordedRequest(String method, String path, Map<String, String> headers, String body) {
            this.method = method;
            this.path = path;
            this.headers = Collections.unmodifiableMap(headers);
            this.body = body;
        }

        String header(String name) {
            return headers.get(name.toLowerCase(Locale.ROOT));
        }
    }

    private final ServerSocket serverSocket;
    private final ExecutorService workers;
    private final List<RecordedRequest> requests =
            Collections.synchronizedList(new ArrayList<>());
    private final Handler handler;
    private volatile boolean closed;

    StartupLogTestServer(Handler handler) throws IOException {
        this.handler = handler;
        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0));
        workers = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "mwi-startup-log-test-http");
            thread.setDaemon(true);
            return thread;
        });
        Thread acceptor = new Thread(this::acceptLoop, "mwi-startup-log-test-accept");
        acceptor.setDaemon(true);
        acceptor.start();
    }

    String baseUrl() {
        return "http://127.0.0.1:" + serverSocket.getLocalPort() + "/logs/api/sessions";
    }

    List<RecordedRequest> requests() {
        synchronized (requests) {
            return new ArrayList<>(requests);
        }
    }

    private void acceptLoop() {
        while (!closed) {
            try {
                final Socket socket = serverSocket.accept();
                workers.execute(() -> handleConnection(socket));
            } catch (IOException e) {
                if (!closed) {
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
            Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            int headerBytes = 0;
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                headerBytes += line.length();
                if (headerBytes > 32 * 1024) {
                    return;
                }
                int colon = line.indexOf(':');
                if (colon > 0) {
                    headers.put(line.substring(0, colon).trim().toLowerCase(Locale.ROOT),
                            line.substring(colon + 1).trim());
                }
            }
            int contentLength = 0;
            String lengthHeader = headers.get("content-length");
            if (lengthHeader != null) {
                try {
                    contentLength = Integer.parseInt(lengthHeader);
                } catch (NumberFormatException ignored) {
                    return;
                }
            }
            if (contentLength < 0 || contentLength > 256 * 1024) {
                return;
            }
            byte[] bodyBytes = new byte[contentLength];
            int offset = 0;
            while (offset < contentLength) {
                int read = in.read(bodyBytes, offset, contentLength - offset);
                if (read < 0) {
                    return;
                }
                offset += read;
            }
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) {
                return;
            }
            String target = parts[1];
            int query = target.indexOf('?');
            String path = query >= 0 ? target.substring(0, query) : target;
            String body = new String(bodyBytes, StandardCharsets.UTF_8);
            RecordedRequest request = new RecordedRequest(parts[0], path, headers, body);
            requests.add(request);

            OutputStream out = socket.getOutputStream();
            final boolean[] responded = {false};
            Response response = status -> {
                if (responded[0]) {
                    return;
                }
                responded[0] = true;
                byte[] responseBody = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
                String head = "HTTP/1.1 " + status + " " + reason(status) + "\r\n"
                        + "Content-Type: application/json\r\n"
                        + "Content-Length: " + responseBody.length + "\r\n"
                        + "Connection: close\r\n\r\n";
                out.write(head.getBytes(StandardCharsets.US_ASCII));
                out.write(responseBody);
                out.flush();
            };
            try {
                handler.handle(request, response);
                if (!responded[0]) {
                    response.respond(500);
                }
            } catch (Exception e) {
                if (!responded[0]) {
                    try {
                        response.respond(500);
                    } catch (IOException ignored) {
                        // Client already disconnected.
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
                if (line.size() > 32 * 1024) {
                    return null;
                }
                line.write(b);
            }
        }
        if (b == -1 && line.size() == 0) {
            return null;
        }
        return line.toString(StandardCharsets.US_ASCII.name());
    }

    private static String reason(int status) {
        switch (status) {
            case 200:
                return "OK";
            case 201:
                return "Created";
            case 202:
                return "Accepted";
            case 302:
                return "Found";
            case 400:
                return "Bad Request";
            case 401:
                return "Unauthorized";
            case 403:
                return "Forbidden";
            case 404:
                return "Not Found";
            case 405:
                return "Method Not Allowed";
            case 429:
                return "Too Many Requests";
            case 500:
                return "Internal Server Error";
            case 503:
                return "Service Unavailable";
            default:
                return "Status";
        }
    }

    @Override
    public void close() {
        closed = true;
        try {
            serverSocket.close();
        } catch (IOException ignored) {
            // Test cleanup.
        }
        workers.shutdownNow();
    }
}
