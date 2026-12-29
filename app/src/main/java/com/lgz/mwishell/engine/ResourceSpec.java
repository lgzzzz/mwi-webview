package com.lgz.mwishell.engine;

import java.util.Objects;

/** A single {@code @resource <name> <url>} entry from a userscript metadata block. */
public final class ResourceSpec {

    /** The name passed to {@code GM_getResourceText(name)}. */
    public final String name;
    /** Download URL without a {@code #sha256-...} fragment. */
    public final String url;
    /** Expected SHA-256 as Base64, or {@code null} when the meta gives no hash. */
    public final String sha256Base64;
    /** The original meta value (name + URL), kept for diagnostics. */
    public final String raw;

    public ResourceSpec(String name, String url, String sha256Base64, String raw) {
        this.name = Objects.requireNonNull(name, "name");
        this.url = Objects.requireNonNull(url, "url");
        this.sha256Base64 = sha256Base64;
        String fallback = name + " " + url;
        this.raw = raw == null ? fallback : raw;
    }

    @Override
    public String toString() {
        return "ResourceSpec{name='" + name + "', url='" + url
                + "', sha256Base64=" + sha256Base64 + '}';
    }
}
