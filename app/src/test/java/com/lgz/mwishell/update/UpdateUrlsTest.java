package com.lgz.mwishell.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UpdateUrlsTest {

    private static final String MANIFEST =
            "http://101.133.156.172:18080/mwi/update.json";

    @Test
    public void sameOriginRequiresEqualSchemeHostAndPort() {
        assertTrue(UpdateUrls.isSameOrigin(MANIFEST,
                "http://101.133.156.172:18080/mwi/mwi-shell-1.5.0.apk"));
        assertFalse(UpdateUrls.isSameOrigin(MANIFEST,
                "http://101.133.156.172:18081/mwi/mwi-shell-1.5.0.apk"));
        assertFalse(UpdateUrls.isSameOrigin(MANIFEST,
                "http://101.133.156.173:18080/mwi/mwi-shell-1.5.0.apk"));
        assertFalse(UpdateUrls.isSameOrigin(MANIFEST,
                "https://101.133.156.172:18080/mwi/mwi-shell-1.5.0.apk"));
        assertFalse(UpdateUrls.isSameOrigin(MANIFEST,
                "http://101.133.156.172/mwi/mwi-shell-1.5.0.apk"));
        assertFalse(UpdateUrls.isSameOrigin(MANIFEST,
                "http://sub.101.133.156.172:18080/mwi/mwi-shell-1.5.0.apk"));
    }

    @Test
    public void schemeAndHostAreCaseInsensitiveAndDefaultPortsApply() {
        assertTrue(UpdateUrls.isSameOrigin("HTTP://Example.COM/a.json",
                "http://example.com/b.apk"));
        assertTrue(UpdateUrls.isSameOrigin("https://example.com/a.json",
                "https://example.com:443/b.apk"));
        assertTrue(UpdateUrls.isSameOrigin("http://example.com:80/a.json",
                "http://example.com/b.apk"));
        assertFalse(UpdateUrls.isSameOrigin("http://example.com/a.json",
                "https://example.com/b.apk"));
        assertFalse(UpdateUrls.isSameOrigin("http://example.com/a.json",
                "http://example.com:8080/b.apk"));
        assertFalse(UpdateUrls.isSameOrigin("http://example.com/a.json",
                "http://example.com:443/b.apk"));
    }

    @Test
    public void rejectsUserInfoRelativeAndNonHttpUrls() {
        assertFalse(UpdateUrls.isSameOrigin("http://user@example.com/a.json",
                "http://example.com/b.apk"));
        assertFalse(UpdateUrls.isSameOrigin("http://example.com/a.json",
                "http://user:pass@example.com/b.apk"));
        assertFalse(UpdateUrls.isSameOrigin("http://example.com/a.json",
                "//example.com/b.apk"));
        assertFalse(UpdateUrls.isSameOrigin("http://example.com/a.json",
                "ftp://example.com/b.apk"));
        assertFalse(UpdateUrls.isSameOrigin("http://example.com/a.json",
                "javascript:alert(1)"));
        assertFalse(UpdateUrls.isSameOrigin("http://example.com/a.json",
                "http:///b.apk"));
        assertFalse(UpdateUrls.isSameOrigin(null, "http://example.com/b.apk"));
        assertFalse(UpdateUrls.isSameOrigin("http://example.com/a.json", null));
        assertFalse(UpdateUrls.isSameOrigin("", ""));
        assertFalse(UpdateUrls.isSameOrigin("not a url", "not a url"));
    }

    @Test
    public void isHttpUrlAcceptsOnlyAbsoluteHttpAndHttps() {
        assertTrue(UpdateUrls.isHttpUrl(MANIFEST));
        assertTrue(UpdateUrls.isHttpUrl("https://example.com/a"));
        assertFalse(UpdateUrls.isHttpUrl("ftp://example.com/a"));
        assertFalse(UpdateUrls.isHttpUrl("/mwi/update.json"));
        assertFalse(UpdateUrls.isHttpUrl("file:///tmp/update.json"));
        assertFalse(UpdateUrls.isHttpUrl("http://user@example.com/a"));
        assertFalse(UpdateUrls.isHttpUrl("http://"));
        assertFalse(UpdateUrls.isHttpUrl(null));
    }

    @Test
    public void resolvesRelativeAndAbsoluteRedirectLocations() {
        assertEquals("http://101.133.156.172:18080/mwi/next.json",
                UpdateUrls.resolveRedirect(MANIFEST, "next.json"));
        assertEquals("http://101.133.156.172:18080/mwi/v2/next.json",
                UpdateUrls.resolveRedirect(MANIFEST, "/mwi/v2/next.json"));
        assertEquals("http://101.133.156.172:18080/mwi/next.json",
                UpdateUrls.resolveRedirect(MANIFEST, "http://101.133.156.172:18080/mwi/next.json"));
        assertTrue(UpdateUrls.isSameOrigin(MANIFEST,
                UpdateUrls.resolveRedirect(MANIFEST, "next.json")));
        // Protocol-relative targets resolve but fail the same-origin check when the host differs.
        String otherHost = UpdateUrls.resolveRedirect(MANIFEST, "//evil.example/mwi/update.json");
        assertEquals("http://evil.example/mwi/update.json", otherHost);
        assertFalse(UpdateUrls.isSameOrigin(MANIFEST, otherHost));
        assertNull(UpdateUrls.resolveRedirect(MANIFEST, ""));
        assertNull(UpdateUrls.resolveRedirect(MANIFEST, null));
        assertNull(UpdateUrls.resolveRedirect(MANIFEST, "javascript:alert(1)"));
        assertNull(UpdateUrls.resolveRedirect(MANIFEST, "file:///tmp/a"));
        assertNull(UpdateUrls.resolveRedirect(MANIFEST, "http://user@example.com/a"));
        assertNull(UpdateUrls.resolveRedirect(MANIFEST, "//evil.example/a\nX: y"));
        assertNull(UpdateUrls.resolveRedirect(null, "next.json"));
    }

    @Test
    public void recognizesRedirectStatusCodes() {
        assertTrue(UpdateUrls.isRedirectStatus(301));
        assertTrue(UpdateUrls.isRedirectStatus(302));
        assertTrue(UpdateUrls.isRedirectStatus(303));
        assertTrue(UpdateUrls.isRedirectStatus(307));
        assertTrue(UpdateUrls.isRedirectStatus(308));
        assertFalse(UpdateUrls.isRedirectStatus(300));
        assertFalse(UpdateUrls.isRedirectStatus(304));
        assertFalse(UpdateUrls.isRedirectStatus(305));
        assertFalse(UpdateUrls.isRedirectStatus(306));
        assertFalse(UpdateUrls.isRedirectStatus(200));
        assertFalse(UpdateUrls.isRedirectStatus(404));
    }
}
