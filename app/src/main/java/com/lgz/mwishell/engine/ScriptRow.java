package com.lgz.mwishell.engine;

/**
 * Plain mutable snapshot of one row in the {@code scripts} table. Deliberately free of
 * Android types so the seeding / metadata-check logic can be covered by plain JVM tests.
 */
final class ScriptRow {
    String id;
    int ord;
    String name;
    String version;
    String description;
    String author;
    String namespace;
    String runAt;
    String icon;
    String license;
    String homepage;
    String supportUrl;
    String updateUrl;
    String downloadUrl;
    String grantJson;
    String matchJson;
    String metaText;
    String code;
    String error;
    /** SHA-256 (Base64) of the builtin bundle (script + requires) last seeded/installed. */
    String bundleHash;
    boolean enabled;
    boolean installed;
    long lastCheckedAt;
    long installedAt;
    long updatedAt;
}
