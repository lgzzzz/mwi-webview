package com.lgz.mwishell.engine;

import java.util.Objects;

/** A single {@code @require} entry from a userscript metadata block. */
public final class RequireSpec {

    /** Download URL without a {@code #sha256-...} fragment. */
    public final String url;
    /** Expected SHA-256 as Base64, or {@code null} when the meta gives no hash. */
    public final String sha256Base64;
    /** The original meta value, kept for diagnostics. */
    public final String raw;

    public RequireSpec(String url, String sha256Base64, String raw) {
        this.url = Objects.requireNonNull(url, "url");
        this.sha256Base64 = sha256Base64;
        this.raw = raw == null ? url : raw;
    }

    @Override
    public String toString() {
        return "RequireSpec{url='" + url + "', sha256Base64=" + sha256Base64 + '}';
    }
}
