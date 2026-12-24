package com.lgz.mwishell.engine;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SQLite persistence for installed userscripts, their {@code @require} bodies and the
 * per-script GM value store. All mutations happen inside transactions so an interrupted
 * install can never leave a half-written script next to a previous good version.
 *
 * <p>The store is a process-wide singleton: multiple {@link UserscriptEngine} instances
 * (e.g. after the WebView renderer is recreated) share one database connection.</p>
 */
final class ScriptStore extends SQLiteOpenHelper {

    private static final String DB_NAME = "mwi_userscripts.db";
    private static final int DB_VERSION = 1;

    private static final String META_COLUMNS =
            "id, ord, name, version, description, author, namespace, run_at, icon, license, "
                    + "homepage, support_url, update_url, download_url, grant_json, match_json, "
                    + "meta_text, enabled, installed, last_checked_at, installed_at, updated_at, error";

    private static ScriptStore shared;

    static synchronized ScriptStore get(Context context) {
        if (shared == null) {
            shared = new ScriptStore(context.getApplicationContext());
        }
        return shared;
    }

    private ScriptStore(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
        setWriteAheadLoggingEnabled(true);
    }

    /** One row of the {@code scripts} table. {@code code} is only loaded on demand. */
    static final class Row {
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
        boolean enabled;
        boolean installed;
        long lastCheckedAt;
        long installedAt;
        long updatedAt;
    }

    static final class RequireRow {
        String url;
        String code;

        RequireRow(String url, String code) {
            this.url = url;
            this.code = code;
        }
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE scripts ("
                + "id TEXT PRIMARY KEY NOT NULL,"
                + "ord INTEGER NOT NULL DEFAULT 0,"
                + "name TEXT,"
                + "version TEXT,"
                + "description TEXT,"
                + "author TEXT,"
                + "namespace TEXT,"
                + "run_at TEXT,"
                + "icon TEXT,"
                + "license TEXT,"
                + "homepage TEXT,"
                + "support_url TEXT,"
                + "update_url TEXT,"
                + "download_url TEXT,"
                + "grant_json TEXT,"
                + "match_json TEXT,"
                + "meta_text TEXT,"
                + "code TEXT,"
                + "enabled INTEGER NOT NULL DEFAULT 1,"
                + "installed INTEGER NOT NULL DEFAULT 0,"
                + "last_checked_at INTEGER NOT NULL DEFAULT 0,"
                + "installed_at INTEGER NOT NULL DEFAULT 0,"
                + "updated_at INTEGER NOT NULL DEFAULT 0,"
                + "error TEXT"
                + ")");
        db.execSQL("CREATE TABLE requires ("
                + "script_id TEXT NOT NULL,"
                + "position INTEGER NOT NULL,"
                + "url TEXT NOT NULL,"
                + "code TEXT NOT NULL,"
                + "PRIMARY KEY (script_id, position)"
                + ")");
        db.execSQL("CREATE TABLE script_values ("
                + "script_id TEXT NOT NULL,"
                + "key TEXT NOT NULL,"
                + "value TEXT NOT NULL,"
                + "updated_at INTEGER NOT NULL,"
                + "PRIMARY KEY (script_id, key)"
                + ")");
        db.execSQL("CREATE INDEX idx_script_values_script ON script_values (script_id)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Version 1 is the first schema. Future schema bumps should migrate in place.
        db.execSQL("DROP TABLE IF EXISTS scripts");
        db.execSQL("DROP TABLE IF EXISTS requires");
        db.execSQL("DROP TABLE IF EXISTS script_values");
        onCreate(db);
    }

    /**
     * Ensures the six catalog rows exist (enabled by default, not installed) and keeps the
     * catalog ordering. Existing rows are never overwritten.
     */
    void ensureCatalog(List<ScriptCatalog.Source> sources) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (int i = 0; i < sources.size(); i++) {
                ScriptCatalog.Source s = sources.get(i);
                ContentValues v = new ContentValues();
                v.put("id", s.id);
                v.put("ord", i);
                v.put("name", s.name);
                v.put("update_url", s.updateUrl);
                v.put("download_url", s.downloadUrl);
                v.put("run_at", ScriptCatalog.DEFAULT_RUN_AT);
                v.put("enabled", 1);
                v.put("installed", 0);
                v.put("last_checked_at", 0L);
                db.insertWithOnConflict("scripts", null, v, SQLiteDatabase.CONFLICT_IGNORE);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    List<Row> loadAllMeta() {
        List<Row> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT " + META_COLUMNS + " FROM scripts ORDER BY ord ASC", null)) {
            while (c.moveToNext()) {
                out.add(readMetaRow(c));
            }
        }
        return out;
    }

    Row loadMeta(String id) {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT " + META_COLUMNS + " FROM scripts WHERE id = ?", new String[]{id})) {
            if (c.moveToFirst()) {
                return readMetaRow(c);
            }
        }
        return null;
    }

    String loadCode(String id) {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT code FROM scripts WHERE id = ? AND installed = 1", new String[]{id})) {
            if (c.moveToFirst()) {
                return c.getString(0);
            }
        }
        return null;
    }

    List<RequireRow> loadRequires(String id) {
        List<RequireRow> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT url, code FROM requires WHERE script_id = ? ORDER BY position ASC",
                new String[]{id})) {
            while (c.moveToNext()) {
                out.add(new RequireRow(c.getString(0), c.getString(1)));
            }
        }
        return out;
    }

    List<Row> loadEnabledInstalled() {
        List<Row> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT " + META_COLUMNS + " FROM scripts"
                        + " WHERE installed = 1 AND enabled = 1 ORDER BY ord ASC", null)) {
            while (c.moveToNext()) {
                out.add(readMetaRow(c));
            }
        }
        return out;
    }

    boolean hasInstalled() {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT 1 FROM scripts WHERE installed = 1 LIMIT 1", null)) {
            return c.moveToFirst();
        }
    }

    boolean hasReady() {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT 1 FROM scripts WHERE installed = 1 AND enabled = 1 LIMIT 1", null)) {
            return c.moveToFirst();
        }
    }

    int countReady() {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM scripts WHERE installed = 1 AND enabled = 1", null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    void setEnabled(String id, boolean enabled) {
        ContentValues v = new ContentValues();
        v.put("enabled", enabled ? 1 : 0);
        getWritableDatabase().update("scripts", v, "id = ?", new String[]{id});
    }

    /**
     * Records the outcome of a metadata check. {@code error == null} clears the previous
     * error. URL arguments are optional (null keeps the current value).
     */
    void recordCheck(String id, long at, String error, String updateUrl, String downloadUrl) {
        ContentValues v = new ContentValues();
        v.put("last_checked_at", at);
        if (error == null) {
            v.putNull("error");
        } else {
            v.put("error", truncate(error, 1000));
        }
        if (updateUrl != null) {
            v.put("update_url", updateUrl);
        }
        if (downloadUrl != null) {
            v.put("download_url", downloadUrl);
        }
        getWritableDatabase().update("scripts", v, "id = ?", new String[]{id});
    }

    /**
     * Atomically replaces the installed body + requires for a script and persists the
     * metadata parsed from the downloaded source. The {@code enabled} flag (and all GM
     * values) is preserved across upgrades.
     */
    void saveInstalled(Row r, List<RequireRow> requires) {
        SQLiteDatabase db = getWritableDatabase();
        long now = System.currentTimeMillis();
        db.beginTransaction();
        try {
            long previousInstalledAt = 0;
            try (Cursor c = db.rawQuery(
                    "SELECT installed_at FROM scripts WHERE id = ?", new String[]{r.id})) {
                if (c.moveToFirst()) {
                    previousInstalledAt = c.getLong(0);
                }
            }
            ContentValues v = new ContentValues();
            v.put("name", r.name);
            v.put("version", r.version);
            v.put("description", r.description);
            v.put("author", r.author);
            v.put("namespace", r.namespace);
            v.put("run_at", r.runAt);
            v.put("icon", r.icon);
            v.put("license", r.license);
            v.put("homepage", r.homepage);
            v.put("support_url", r.supportUrl);
            v.put("update_url", r.updateUrl);
            v.put("download_url", r.downloadUrl);
            v.put("grant_json", r.grantJson);
            v.put("match_json", r.matchJson);
            v.put("meta_text", r.metaText);
            v.put("code", r.code);
            v.put("installed", 1);
            v.put("last_checked_at", r.lastCheckedAt > 0 ? r.lastCheckedAt : now);
            v.put("installed_at", previousInstalledAt > 0 ? previousInstalledAt : now);
            v.put("updated_at", now);
            v.putNull("error");
            int updated = db.update("scripts", v, "id = ?", new String[]{r.id});
            if (updated == 0) {
                v.put("id", r.id);
                v.put("enabled", 1);
                v.put("ord", r.ord);
                db.insertOrThrow("scripts", null, v);
            }
            db.delete("requires", "script_id = ?", new String[]{r.id});
            for (int i = 0; i < requires.size(); i++) {
                ContentValues rv = new ContentValues();
                rv.put("script_id", r.id);
                rv.put("position", i);
                rv.put("url", requires.get(i).url);
                rv.put("code", requires.get(i).code);
                db.insertOrThrow("requires", null, rv);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    // ------------------------------------------------------------------ GM values

    String getValue(String scriptId, String key) {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT value FROM script_values WHERE script_id = ? AND key = ?",
                new String[]{scriptId, key})) {
            return c.moveToFirst() ? c.getString(0) : null;
        }
    }

    /**
     * Returns raw JSON strings for the requested keys (null means all keys of the script).
     * Missing keys are simply absent from the result map.
     */
    Map<String, String> getValues(String scriptId, List<String> keys) {
        Map<String, String> out = new LinkedHashMap<>();
        SQLiteDatabase db = getReadableDatabase();
        if (keys == null) {
            try (Cursor c = db.rawQuery(
                    "SELECT key, value FROM script_values WHERE script_id = ?",
                    new String[]{scriptId})) {
                while (c.moveToNext()) {
                    out.put(c.getString(0), c.getString(1));
                }
            }
            return out;
        }
        if (keys.isEmpty()) {
            return out;
        }
        final int chunk = 500;
        for (int start = 0; start < keys.size(); start += chunk) {
            int end = Math.min(keys.size(), start + chunk);
            StringBuilder sql = new StringBuilder(
                    "SELECT key, value FROM script_values WHERE script_id = ? AND key IN (");
            String[] args = new String[1 + (end - start)];
            args[0] = scriptId;
            for (int i = start; i < end; i++) {
                if (i > start) {
                    sql.append(',');
                }
                sql.append('?');
                args[1 + (i - start)] = keys.get(i);
            }
            sql.append(')');
            try (Cursor c = db.rawQuery(sql.toString(), args)) {
                while (c.moveToNext()) {
                    out.put(c.getString(0), c.getString(1));
                }
            }
        }
        return out;
    }

    /** Writes a batch of (key, raw JSON) pairs inside one transaction. */
    void putValues(String scriptId, List<String[]> pairs) {
        if (pairs.isEmpty()) {
            return;
        }
        SQLiteDatabase db = getWritableDatabase();
        long now = System.currentTimeMillis();
        db.beginTransaction();
        try {
            SQLiteStatement st = db.compileStatement(
                    "INSERT OR REPLACE INTO script_values (script_id, key, value, updated_at)"
                            + " VALUES (?, ?, ?, ?)");
            try {
                for (String[] p : pairs) {
                    st.clearBindings();
                    st.bindString(1, scriptId);
                    st.bindString(2, p[0]);
                    st.bindString(3, p[1]);
                    st.bindLong(4, now);
                    st.executeInsert();
                }
            } finally {
                st.close();
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void deleteValue(String scriptId, String key) {
        getWritableDatabase().delete("script_values", "script_id = ? AND key = ?",
                new String[]{scriptId, key});
    }

    void deleteValues(String scriptId, List<String> keys) {
        if (keys.isEmpty()) {
            return;
        }
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            final int chunk = 500;
            for (int start = 0; start < keys.size(); start += chunk) {
                int end = Math.min(keys.size(), start + chunk);
                StringBuilder sql = new StringBuilder(
                        "DELETE FROM script_values WHERE script_id = ? AND key IN (");
                String[] args = new String[1 + (end - start)];
                args[0] = scriptId;
                for (int i = start; i < end; i++) {
                    if (i > start) {
                        sql.append(',');
                    }
                    sql.append('?');
                    args[1 + (i - start)] = keys.get(i);
                }
                sql.append(')');
                db.execSQL(sql.toString(), args);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    List<String> listKeys(String scriptId) {
        List<String> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT key FROM script_values WHERE script_id = ? ORDER BY key",
                new String[]{scriptId})) {
            while (c.moveToNext()) {
                out.add(c.getString(0));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers

    private static Row readMetaRow(Cursor c) {
        Row r = new Row();
        r.id = c.getString(0);
        r.ord = c.getInt(1);
        r.name = c.getString(2);
        r.version = c.getString(3);
        r.description = c.getString(4);
        r.author = c.getString(5);
        r.namespace = c.getString(6);
        r.runAt = c.getString(7);
        r.icon = c.getString(8);
        r.license = c.getString(9);
        r.homepage = c.getString(10);
        r.supportUrl = c.getString(11);
        r.updateUrl = c.getString(12);
        r.downloadUrl = c.getString(13);
        r.grantJson = c.getString(14);
        r.matchJson = c.getString(15);
        r.metaText = c.getString(16);
        r.enabled = c.getInt(17) != 0;
        r.installed = c.getInt(18) != 0;
        r.lastCheckedAt = c.getLong(19);
        r.installedAt = c.getLong(20);
        r.updatedAt = c.getLong(21);
        r.error = c.getString(22);
        return r;
    }

    static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
