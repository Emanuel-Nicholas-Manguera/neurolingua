package app.neurolingua.mobile;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

final class AssessmentStore extends SQLiteOpenHelper {
    static final String ACTIVE = "active";
    static final String PENDING = "pending";
    static final String SCORED = "scored";

    final FullVisits full = new FullVisits(this);

    AssessmentStore(Context context) {
        this(context, "assessments.db");
    }

    AssessmentStore(Context context, String name) {
        super(context, name, null, 6);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE sessions (id INTEGER PRIMARY KEY, day TEXT NOT NULL, "
                + "status TEXT NOT NULL CHECK(status IN ('active','pending','scored')), parked INTEGER NOT NULL DEFAULT 0)");
        createActiveIndex(db);
        db.execSQL("CREATE TABLE items (session_id INTEGER NOT NULL REFERENCES sessions(id), "
                + "position INTEGER NOT NULL, prompt TEXT NOT NULL, reference TEXT NOT NULL, "
                + "answer TEXT NOT NULL DEFAULT '', source TEXT NOT NULL DEFAULT '', "
                + "confirmed INTEGER NOT NULL DEFAULT 0, mark INTEGER CHECK(mark IN (0,1)), "
                + "interpretation TEXT NOT NULL DEFAULT '', suggestion INTEGER CHECK(suggestion IN (0,1)), "
                + "criterion TEXT NOT NULL DEFAULT '', PRIMARY KEY(session_id, position))");
        FullVisits.create(db);
        FullVisits.createOrientation(db);
    }

    private void createActiveIndex(SQLiteDatabase db) {
        db.execSQL("CREATE UNIQUE INDEX one_active_test ON sessions(status) WHERE status='active' AND parked=0");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 6) FullVisits.createOrientation(db);
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE items ADD COLUMN interpretation TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE items ADD COLUMN suggestion INTEGER CHECK(suggestion IN (0,1))");
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE items ADD COLUMN criterion TEXT NOT NULL DEFAULT ''");
            FullVisits.create(db);
        } else if (oldVersion == 3) {
            db.execSQL("ALTER TABLE full_visits ADD COLUMN examiner_reads INTEGER NOT NULL DEFAULT 0");
        }
        if (oldVersion<5) {
            db.execSQL("ALTER TABLE sessions ADD COLUMN parked INTEGER NOT NULL DEFAULT 0");
            db.execSQL("DROP INDEX IF EXISTS one_active_test");
            createActiveIndex(db);
        }
    }

    long startOrResume(LocalDate day) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            long id = latestId(ACTIVE);
            if (id == 0) {
                ContentValues session = new ContentValues();
                session.put("day", day.toString());
                session.put("status", ACTIVE);
                id = db.insertOrThrow("sessions", null, session);
                addItem(db, id, 0, "What day of the week is it?",
                        day.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH));
                addItem(db, id, 1, "What month is it?",
                        day.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH));
                addItem(db, id, 2, "What year is it?", Integer.toString(day.getYear()));
            }
            db.setTransactionSuccessful();
            return id;
        } finally {
            db.endTransaction();
        }
    }

    private void addItem(SQLiteDatabase db, long id, int position, String prompt, String reference) {
        ContentValues row = new ContentValues();
        row.put("session_id", id);
        row.put("position", position);
        row.put("prompt", prompt);
        row.put("reference", reference);
        db.insertOrThrow("items", null, row);
    }

    long latestId(String status) {
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT id FROM sessions WHERE status=? AND parked=0 ORDER BY id DESC LIMIT 1", new String[]{status})) {
            return rows.moveToFirst() ? rows.getLong(0) : 0;
        }
    }

    Assessment get(long id) {
        String[] key = {Long.toString(id)};
        SQLiteDatabase db = getReadableDatabase();
        LocalDate day;
        String status;
        try (Cursor rows = db.rawQuery("SELECT day,status FROM sessions WHERE id=?", key)) {
            if (!rows.moveToFirst()) return null;
            day = LocalDate.parse(rows.getString(0));
            status = rows.getString(1);
        }
        List<Assessment.Item> items = new ArrayList<>();
        try (Cursor rows = db.rawQuery("SELECT position,prompt,reference,answer,source,confirmed,mark,interpretation,suggestion,criterion "
                + "FROM items WHERE session_id=? ORDER BY position", key)) {
            while (rows.moveToNext()) {
                items.add(new Assessment.Item(rows.getInt(0), rows.getString(1), rows.getString(2),
                        rows.getString(3), rows.getString(4), rows.getInt(5) != 0,
                        rows.isNull(6) ? null : rows.getInt(6), rows.getString(7),
                        rows.isNull(8) ? null : rows.getInt(8), rows.getString(9)));
            }
        }
        return new Assessment(id, day, status, Collections.unmodifiableList(items), full.visit(id));
    }

    void saveDraft(long id, int position, String answer, String source) {
        ContentValues values = new ContentValues();
        values.put("answer", answer.trim());
        values.put("source", source);
        getWritableDatabase().update("items", values, "session_id=? AND position=? AND confirmed=0 "
                        + "AND (criterion NOT IN ('register','repeat') OR answer='' OR ?<>'spoken') "
                        + "AND EXISTS(SELECT 1 FROM sessions WHERE id=items.session_id AND status='active' AND parked=0)",
                new String[]{Long.toString(id),Integer.toString(position),source});
    }

    void acceptSuggestions(long id) {
        getWritableDatabase().execSQL("UPDATE items SET mark=suggestion WHERE session_id=? AND confirmed=1 "
                + "AND mark IS NULL AND suggestion IS NOT NULL AND source NOT IN ('observed','unassessed') "
                + "AND EXISTS(SELECT 1 FROM sessions WHERE id=items.session_id AND status='pending')",new Object[]{id});
    }

    void setReviewMark(long id, int position, int mark) {
        if (mark != 0 && mark != 1) throw new IllegalArgumentException("Expected a binary mark");
        ContentValues values = new ContentValues();
        values.put("mark", mark);
        getWritableDatabase().update("items", values, "session_id=? AND position=? AND confirmed=1 AND source<>'unassessed' "
                        + "AND EXISTS(SELECT 1 FROM sessions WHERE id=items.session_id AND status='pending')",
                new String[]{Long.toString(id), Integer.toString(position)});
    }

    void saveInterpretation(long id, Assessment.Item requested, String value) {
        if (!ExamProtocol.modelType(requested.type())) return;
        boolean valid = switch (requested.type()) {
            case "weekday" -> java.util.Arrays.stream(java.time.DayOfWeek.values()).anyMatch(d -> d.name().equalsIgnoreCase(value));
            case "month" -> java.util.Arrays.stream(java.time.Month.values()).anyMatch(m -> m.name().equalsIgnoreCase(value));
            default -> value.matches("[1-9][0-9]{3}");
        };
        ContentValues values = new ContentValues();
        values.put("interpretation", valid ? value : "REVIEW");
        if (valid) values.put("suggestion", requested.reference().equalsIgnoreCase(value) ? 1 : 0);
        getWritableDatabase().update("items", values,
                "session_id=? AND position=? AND confirmed=1 AND answer=? AND mark IS NULL AND suggestion IS NULL "
                        + "AND EXISTS(SELECT 1 FROM sessions WHERE id=items.session_id AND status<>'scored')",
                new String[]{Long.toString(id), Integer.toString(requested.position()), requested.answer()});
    }

    boolean finalizeScore(long id) {
        ContentValues values = new ContentValues();
        values.put("status", SCORED);
        return getWritableDatabase().update("sessions", values, "id=? AND status='pending' "
                        + "AND NOT EXISTS(SELECT 1 FROM items WHERE session_id=sessions.id AND mark IS NULL)",
                new String[]{Long.toString(id)}) == 1;
    }

    void confirm(long id, int position) {
        SQLiteDatabase db = getWritableDatabase();
        String sessionId = Long.toString(id);
        db.beginTransaction();
        try {
            db.execSQL("UPDATE items SET confirmed=1 WHERE session_id=? AND position=? "
                    + "AND EXISTS(SELECT 1 FROM sessions WHERE id=items.session_id AND status='active' AND parked=0) "
                    + "AND criterion='' AND confirmed=0 AND answer<>'' AND position=(SELECT MIN(position) FROM items "
                    + "WHERE session_id=? AND confirmed=0)", new Object[]{id, position, id});
            db.execSQL("UPDATE sessions SET status='pending' WHERE id=? AND status='active' "
                    + "AND NOT EXISTS(SELECT 1 FROM items WHERE session_id=? AND confirmed=0)",
                    new Object[]{sessionId, sessionId});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }
}
