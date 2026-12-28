package com.lgz.mwishell.update;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Objects;

/**
 * Origin helpers for update URLs. The APK URL (and every redirect target) must share the
 * scheme, host and effective port of the manifest URL.
 */
public final class UpdateUrls {

    private UpdateUrls() {
    }

    /** True when both URLs are absolute http(s) URLs without userinfo and share scheme, host and port. */
    public static boolean isSameOrigin(String firstUrl, String secondUrl) {
        Origin first = origin(firstUrl);
        Origin second = origin(secondUrl);
        return first != null && first.equals(second);
    }

    /** True for an absolute http(s) URL with a host and no userinfo. */
    public static boolean isHttpUrl(String url) {
        return origin(url) != null;
    }

    public static boolean isRedirectStatus(int code) {
        return code == 301 || code == 302 || code == 303 || code == 307 || code == 308;
    }

    /**
     * Resolves a redirect {@code Location} against {@code baseUrl}. Returns the absolute
     * http(s) target, or null when the target is missing, malformed, not http(s), has
     * userinfo or has no host. Callers still have to enforce same-origin.
     */
    public static String resolveRedirect(String baseUrl, String location) {
        if (baseUrl == null || location == null) {
            return null;
        }
        String trimmed = location.trim();
        if (trimmed.isEmpty() || trimmed.indexOf('\n') >= 0 || trimmed.indexOf('\r') >= 0) {
            return null;
        }
        try {
            URI target = new URI(baseUrl).resolve(trimmed);
            if (!target.isAbsolute() || target.isOpaque()) {
                return null;
            }
            String scheme = lower(target.getScheme());
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                return null;
            }
            if (target.getRawUserInfo() != null || target.getHost() == null
                    || target.getHost().isEmpty()) {
                return null;
            }
            return target.toString();
        } catch (URISyntaxException | IllegalArgumentException e) {
            return null;
        }
    }

    private static Origin origin(String url) {
        if (url == null) {
            return null;
        }
        try {
            URI uri = new URI(url);
            if (!uri.isAbsolute() || uri.isOpaque()) {
                return null;
            }
            String scheme = lower(uri.getScheme());
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                return null;
            }
            if (uri.getRawUserInfo() != null) {
                return null;
            }
            String host = uri.getHost();
            if (host == null || host.isEmpty()) {
                return null;
            }
            int port = uri.getPort();
            if (port == -1) {
                port = "https".equals(scheme) ? 443 : 80;
            }
            return new Origin(scheme, lower(host), port);
        } catch (URISyntaxException | IllegalArgumentException e) {
            return null;
        }
    }

    private static String lower(String value) {
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }

    private static final class Origin {
        final String scheme;
        final String host;
        final int port;

        Origin(String scheme, String host, int port) {
            this.scheme = scheme;
            this.host = host;
            this.port = port;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof Origin)) {
                return false;
            }
            Origin that = (Origin) other;
            return port == that.port && scheme.equals(that.scheme) && host.equals(that.host);
        }

        @Override
        public int hashCode() {
            return Objects.hash(scheme, host, port);
        }
    }
}
