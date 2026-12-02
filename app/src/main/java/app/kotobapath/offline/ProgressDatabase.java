package app.kotobapath.offline;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONObject;

/** Durable state snapshots; never uses a cache directory or WebView storage. */
public final class ProgressDatabase extends SQLiteOpenHelper {
    static final int MAX_BYTES = 5 * 1024 * 1024;

    public ProgressDatabase(Context context) { this(context, "learning-progress.db"); }
    ProgressDatabase(Context context, String name) { super(context, name, null, 1); }

    @Override public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.execSQL("PRAGMA synchronous=FULL");
    }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE snapshots (id INTEGER PRIMARY KEY AUTOINCREMENT, state_json TEXT NOT NULL, saved_at INTEGER NOT NULL)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Future versions must migrate without dropping progress.
        throw new IllegalStateException("Unsupported database migration");
    }
    static void validate(String text) throws Exception {
        if (text == null || text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("백업 파일은 5MB 이하여야 합니다.");
        JSONObject value = new JSONObject(text);
        if (value.optInt("schema", -1) != 1 || !value.has("level")
                || value.optJSONObject("completed") == null || value.optJSONObject("reviews") == null
                || value.optJSONObject("kanji") == null || value.optJSONArray("sessions") == null)
            throw new IllegalArgumentException("지원하는 학습 기록이 아닙니다.");
    }
    public synchronized String load() {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT state_json FROM snapshots ORDER BY id DESC LIMIT 1", null)) {
            return cursor.moveToFirst() ? cursor.getString(0) : null;
        }
    }
    public synchronized void save(String state) throws Exception {
        validate(state);
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues values = new ContentValues();
            values.put("state_json", state);
            values.put("saved_at", System.currentTimeMillis());
            db.insertOrThrow("snapshots", null, values);
            db.execSQL("DELETE FROM snapshots WHERE id NOT IN (SELECT id FROM snapshots ORDER BY id DESC LIMIT 5)");
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    public synchronized void reset(String fresh) throws Exception {
        validate(fresh);
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("snapshots", null, null);
            ContentValues values = new ContentValues();
            values.put("state_json", fresh);
            values.put("saved_at", System.currentTimeMillis());
            db.insertOrThrow("snapshots", null, values);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
}
