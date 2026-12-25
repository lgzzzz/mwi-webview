package com.lgz.mwishell.engine;

/** One stored {@code @require} body for a script. */
final class RequireRow {
    String url;
    String code;

    RequireRow(String url, String code) {
        this.url = url;
        this.code = code;
    }
}
