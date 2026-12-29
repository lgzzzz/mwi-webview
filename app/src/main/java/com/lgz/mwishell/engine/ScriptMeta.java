package com.lgz.mwishell.engine;

import java.util.Collections;
import java.util.List;

/** Parsed userscript metadata block. Never contains script body text. */
public final class ScriptMeta {

    public final String name;
    public final String namespace;
    public final String version;
    public final String description;
    public final String author;
    public final String runAt;
    public final String updateUrl;
    public final String downloadUrl;
    public final String icon;
    public final String license;
    public final String homepage;
    public final String supportUrl;
    public final List<String> grants;
    public final List<String> matches;
    public final List<RequireSpec> requires;
    public final List<ResourceSpec> resources;
    /** Raw metadata block (from "==UserScript==" through "==/UserScript=="). */
    public final String metaText;

    public ScriptMeta(String name, String namespace, String version, String description,
                      String author, String runAt, String updateUrl, String downloadUrl,
                      String icon, String license, String homepage, String supportUrl,
                      List<String> grants, List<String> matches, List<RequireSpec> requires,
                      List<ResourceSpec> resources, String metaText) {
        this.name = name;
        this.namespace = namespace;
        this.version = version;
        this.description = description;
        this.author = author;
        this.runAt = runAt;
        this.updateUrl = updateUrl;
        this.downloadUrl = downloadUrl;
        this.icon = icon;
        this.license = license;
        this.homepage = homepage;
        this.supportUrl = supportUrl;
        this.grants = Collections.unmodifiableList(grants);
        this.matches = Collections.unmodifiableList(matches);
        this.requires = Collections.unmodifiableList(requires);
        this.resources = Collections.unmodifiableList(resources);
        this.metaText = metaText;
    }

    @Override
    public String toString() {
        return "ScriptMeta{name='" + name + "', version='" + version + "', runAt='" + runAt + "'}";
    }
}
