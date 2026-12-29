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
 * SQLite persistence for installed userscripts, their {@code @require} and {@code @resource}
 * bodies and the per-script GM value store. All mutations happen inside transactions so an interrupted
 * install can never leave a half-written script next to a previous good version.
 *
 * <p>The store is a process-wide singleton: multiple {@link UserscriptEngine} instances
 * (e.g. after the WebView renderer is recreated) share one database connection. Since
 * 1.2.0 the script bodies themselves come from APK assets (see {@link BuiltinSeeder});
 * this store is the mutable copy that WebView injection reads.</p>
 */
final class ScriptStore extends SQLiteOpenHelper
        implements BuiltinSeeder.Store, MetaUpdateChecker.Store {

    private static final String DB_NAME = "mwi_userscripts.db";
    private static final int DB_VERSION = 3;

    /**
     * v3 table for {@code @resource} bodies. Kept as one constant so {@link #onCreate} and
     * {@link #onUpgrade} create the exact same schema incrementally.
     */
    private static final String RESOURCES_TABLE_SQL = "CREATE TABLE IF NOT EXISTS resources ("
            + "script_id TEXT NOT NULL,"
            + "position INTEGER NOT NULL,"
            + "name TEXT NOT NULL,"
            + "url TEXT NOT NULL,"
            + "code TEXT NOT NULL,"
            + "PRIMARY KEY (script_id, position)"
            + ")";

    private static final String META_COLUMNS =
            "id, ord, name, version, description, author, namespace, run_at, icon, license, "
                    + "homepage, support_url, update_url, download_url, grant_json, match_json, "
                    + "meta_text, enabled, installed, last_checked_at, installed_at, updated_at, error, "
                    + "bundle_hash";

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
                + "error TEXT,"
                + "bundle_hash TEXT"
                + ")");
        db.execSQL("CREATE TABLE requires ("
                + "script_id TEXT NOT NULL,"
                + "position INTEGER NOT NULL,"
                + "url TEXT NOT NULL,"
                + "code TEXT NOT NULL,"
                + "PRIMARY KEY (script_id, position)"
                + ")");
        db.execSQL(RESOURCES_TABLE_SQL);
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
        // Migrate in place: enabled flags, script order and the whole GM value store of an
        // existing 1.1.x install must survive the upgrade to the bundled scripts.
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE scripts ADD COLUMN bundle_hash TEXT");
        }
        if (oldVersion < 3) {
            // v3: @resource bodies get their own additive table; scripts, requires and
            // script_values keep all existing rows.
            db.execSQL(RESOURCES_TABLE_SQL);
        }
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

    public List<ScriptRow> loadAllMeta() {
        List<ScriptRow> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT " + META_COLUMNS + " FROM scripts ORDER BY ord ASC", null)) {
            while (c.moveToNext()) {
                out.add(readMetaRow(c));
            }
        }
        return out;
    }

    public ScriptRow loadMeta(String id) {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT " + META_COLUMNS + " FROM scripts WHERE id = ?", new String[]{id})) {
            if (c.moveToFirst()) {
                return readMetaRow(c);
            }
        }
        return null;
    }

    /**
     * Android's CursorWindow is ~2MB. The bundled MWITools is 2.1MB after the mwi-ui
     * changes, so a plain {@code SELECT code} throws SQLiteBlobTooBigException. Read the
     * text in {@link #TEXT_CHUNK_CHARS}-character pieces via length() + substr() instead
     * (SQLite substr() is 1-based and counts characters, so multi-byte text is not split
     * mid-character and the result is byte-for-byte the stored string).
     */
    String loadCode(String id) {
        SQLiteDatabase db = getReadableDatabase();
        long length;
        try (Cursor c = db.rawQuery(
                "SELECT length(code) FROM scripts WHERE id = ? AND installed = 1",
                new String[]{id})) {
            if (!c.moveToFirst()) {
                return null;
            }
            if (c.isNull(0)) {
                return null;
            }
            length = c.getLong(0);
        }
        return readChunkedText(db,
                "SELECT substr(code, ?, ?) FROM scripts WHERE id = ? AND installed = 1",
                new String[]{id}, length);
    }

    /**
     * Same CursorWindow-safe read for {@code @require} bodies (the URL is small and is
     * read normally; each code body is read in chunks in position ASC order).
     */
    List<RequireRow> loadRequires(String id) {
        List<RequireRow> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        List<Object[]> rows = new ArrayList<>();
        try (Cursor c = db.rawQuery(
                "SELECT position, url, length(code) FROM requires WHERE script_id = ?"
                        + " ORDER BY position ASC", new String[]{id})) {
            while (c.moveToNext()) {
                rows.add(new Object[]{c.getInt(0), c.getString(1),
                        c.isNull(2) ? -1L : c.getLong(2)});
            }
        }
        for (Object[] r : rows) {
            int position = (Integer) r[0];
            String url = (String) r[1];
            long length = (Long) r[2];
            String code = readChunkedText(db,
                    "SELECT substr(code, ?, ?) FROM requires"
                            + " WHERE script_id = ? AND position = ?",
                    new String[]{id, Integer.toString(position)}, length);
            out.add(new RequireRow(url, code));
        }
        return out;
    }

    /**
     * Same CursorWindow-safe read for {@code @resource} bodies (name/url are small and are
     * read normally; each code body is read in chunks in position ASC order).
     */
    List<ResourceRow> loadResources(String id) {
        List<ResourceRow> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        List<Object[]> rows = new ArrayList<>();
        try (Cursor c = db.rawQuery(
                "SELECT position, name, url, length(code) FROM resources WHERE script_id = ?"
                        + " ORDER BY position ASC", new String[]{id})) {
            while (c.moveToNext()) {
                rows.add(new Object[]{c.getInt(0), c.getString(1), c.getString(2),
                        c.isNull(3) ? -1L : c.getLong(3)});
            }
        }
        for (Object[] r : rows) {
            int position = (Integer) r[0];
            String name = (String) r[1];
            String url = (String) r[2];
            long length = (Long) r[3];
            String code = readChunkedText(db,
                    "SELECT substr(code, ?, ?) FROM resources"
                            + " WHERE script_id = ? AND position = ?",
                    new String[]{id, Integer.toString(position)}, length);
            out.add(new ResourceRow(name, url, code));
        }
        return out;
    }

    /** 256K characters per read keeps every CursorWindow row far below the ~2MB limit. */
    private static final int TEXT_CHUNK_CHARS = 256 * 1024;

    /**
     * Reads a long TEXT value through a sequence of substr() queries. {@code sql} must
     * start with two placeholders for (1-based offset, character count) followed by
     * {@code trailingArgs}. {@code lengthChars < 0} means SQL NULL.
     */
    private static String readChunkedText(SQLiteDatabase db, String sql, String[] trailingArgs,
                                          long lengthChars) {
        if (lengthChars < 0) {
            return null;
        }
        if (lengthChars == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder((int) Math.min(lengthChars, 16L * 1024 * 1024));
        for (long offset = 0; offset < lengthChars; offset += TEXT_CHUNK_CHARS) {
            String[] args = new String[2 + trailingArgs.length];
            args[0] = Long.toString(offset + 1); // SQLite substr() is 1-based
            args[1] = Integer.toString(TEXT_CHUNK_CHARS);
            System.arraycopy(trailingArgs, 0, args, 2, trailingArgs.length);
            String part;
            try (Cursor c = db.rawQuery(sql, args)) {
                if (!c.moveToFirst() || c.isNull(0)) {
                    break;
                }
                part = c.getString(0);
            }
            if (part == null) {
                break;
            }
            sb.append(part);
        }
        return sb.toString();
    }

    List<ScriptRow> loadEnabledInstalled() {
        List<ScriptRow> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT " + META_COLUMNS + " FROM scripts"
                        + " WHERE installed = 1 AND enabled = 1 ORDER BY ord ASC", null)) {
            while (c.moveToNext()) {
                out.add(readMetaRow(c));
            }
        }
        return out;
    }

    public boolean hasInstalled() {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT 1 FROM scripts WHERE installed = 1 LIMIT 1", null)) {
            return c.moveToFirst();
        }
    }

    public boolean hasReady() {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT 1 FROM scripts WHERE installed = 1 AND enabled = 1 LIMIT 1", null)) {
            return c.moveToFirst();
        }
    }

    public int countReady() {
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
    public void recordCheck(String id, long at, String error, String updateUrl, String downloadUrl) {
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
     * Atomically replaces the installed body + requires + resources for a script and persists its
     * metadata + bundle fingerprint (1.2.0: called by {@link BuiltinSeeder} only; the
     * source of truth is the APK bundle). The caller carries the {@code enabled} flag and
     * order forward in {@code r}; the separate GM value table is never touched here.
     */
    public void saveInstalled(ScriptRow r, List<RequireRow> requires,
                              List<ResourceRow> resources) {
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
            v.put("ord", r.ord);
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
            v.put("bundle_hash", r.bundleHash);
            v.put("enabled", r.enabled ? 1 : 0);
            v.put("installed", 1);
            v.put("last_checked_at", r.lastCheckedAt);
            v.put("installed_at", previousInstalledAt > 0 ? previousInstalledAt : now);
            v.put("updated_at", now);
            v.putNull("error");
            int updated = db.update("scripts", v, "id = ?", new String[]{r.id});
            if (updated == 0) {
                v.put("id", r.id);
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
            db.delete("resources", "script_id = ?", new String[]{r.id});
            for (int i = 0; i < resources.size(); i++) {
                ContentValues rv = new ContentValues();
                rv.put("script_id", r.id);
                rv.put("position", i);
                rv.put("name", resources.get(i).name);
                rv.put("url", resources.get(i).url);
                rv.put("code", resources.get(i).code);
                db.insertOrThrow("resources", null, rv);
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

    private static ScriptRow readMetaRow(Cursor c) {
        ScriptRow r = new ScriptRow();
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
        r.bundleHash = c.getString(23);
        return r;
    }

    static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
