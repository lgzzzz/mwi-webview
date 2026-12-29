package com.lgz.mwishell.engine;

/** One stored {@code @resource} body for a script. */
final class ResourceRow {
    String name;
    String url;
    String code;

    ResourceRow(String name, String url, String code) {
        this.name = name;
        this.url = url;
        this.code = code;
    }
}
