package app.neurolingua.mobile;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class AssessmentStore extends SQLiteOpenHelper {
    static final String ACTIVE = "active";
    static final String PENDING = "pending";
    static final String SCORED = "scored";
    static final String SELF_ADMINISTERED = "self_administered";
    static final String ASSISTED = "assisted";
    private static final int DATABASE_VERSION = 3;

    AssessmentStore(Context context) {
        this(context, "assessments.db");
    }

    AssessmentStore(Context context, String name) {
        super(context, name, null, DATABASE_VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE sessions (id INTEGER PRIMARY KEY, day TEXT NOT NULL, "
                + "status TEXT NOT NULL CHECK(status IN ('active','pending','scored')), "
                + "mode TEXT NOT NULL DEFAULT 'assisted' CHECK(mode IN ('assisted','self_administered')))");
        db.execSQL("CREATE UNIQUE INDEX one_active_test ON sessions(status) WHERE status='active'");
        createItemsTable(db, "items");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion == 1) {
            migrateV1ToV2(db);
            oldVersion = 2;
        }
        if (oldVersion == 2) {
            db.execSQL("ALTER TABLE sessions ADD COLUMN mode TEXT NOT NULL DEFAULT 'assisted'");
        } else if (oldVersion != 3) {
            throw new IllegalStateException("Missing migration from " + oldVersion + " to " + newVersion);
        }
    }

    private void migrateV1ToV2(SQLiteDatabase db) {
        createItemsTable(db, "items_v2");
        db.execSQL("INSERT INTO items_v2(session_id,position,section,input_type,prompt,reference,answer,source,"
                + "confirmed,max_points,mark) SELECT session_id,position,'Orientation','spoken',prompt,"
                + "reference,answer,source,confirmed,1,mark FROM items");
        db.execSQL("DROP TABLE items");
        db.execSQL("ALTER TABLE items_v2 RENAME TO items");
        expandActiveSessions(db);
    }

    long startOrResume(LocalDate day) {
        return startOrResume(day, ASSISTED);
    }

    long startOrResume(LocalDate day, String mode) {
        if (!ASSISTED.equals(mode) && !SELF_ADMINISTERED.equals(mode)) {
            throw new IllegalArgumentException("Unknown assessment mode");
        }
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            long id = latestId(ACTIVE);
            if (id == 0) {
                ContentValues session = new ContentValues();
                session.put("day", day.toString());
                session.put("status", ACTIVE);
                session.put("mode", mode);
                id = db.insertOrThrow("sessions", null, session);
                insertProtocolItems(db, id, day, Collections.emptyMap());
            }
            db.setTransactionSuccessful();
            return id;
        } finally {
            db.endTransaction();
        }
    }

    boolean isSelfAdministered(long id) {
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT mode FROM sessions WHERE id=?",
                new String[]{Long.toString(id)})) {
            return rows.moveToFirst() && SELF_ADMINISTERED.equals(rows.getString(0));
        }
    }

    void setSelfAssessmentLocation(long id, java.util.Map<String, String> location) {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                Assessment current = get(id);
                if (!isSelfAdministered(id) || current == null || !ACTIVE.equals(current.status())) {
                    throw new IllegalStateException("Location can only be set for a new self-administered assessment");
                }
                List<AssessmentProtocol.Prompt> prompts = AssessmentProtocol.prompts(
                        LocalDate.parse(queryDay(db, id)));
                String[] keys = {"state", "county", "city", "building", "floor"};
                String[] values = {
                        location.getOrDefault("region", ""),
                        location.getOrDefault("district", ""),
                        location.getOrDefault("city", ""),
                        location.getOrDefault("building", ""),
                        location.getOrDefault("floor", "")
                };
                for (int i = 0; i < keys.length; i++) {
                    int position = -1;
                    for (int index = 0; index < prompts.size(); index++) {
                        if (prompts.get(index).key().equals(keys[i])) {
                            position = index;
                            break;
                    }
                }
                    if (position < 0 || values[i].isBlank()) {
                        throw new IllegalArgumentException("Complete all expected place answers");
                    }
                    ContentValues reference = new ContentValues();
                    String expected = values[i];
                    if ("building".equals(keys[i]) && expected.contains(" - ")) {
                        expected = expected.substring(0, expected.indexOf(" - ")) + "|" + expected;
                    }
                    reference.put("reference", expected);
                    db.update("items", reference, "session_id=? AND position=?",
                            new String[]{Long.toString(id), Integer.toString(position)});
            }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        }

    private static String queryDay(SQLiteDatabase db, long id) {
        try (Cursor rows = db.rawQuery("SELECT day FROM sessions WHERE id=?",
                new String[]{Long.toString(id)})) {
            if (!rows.moveToFirst()) throw new IllegalArgumentException("Unknown assessment");
            return rows.getString(0);
        }
    }

    void finalizeAutoScore(long id, java.util.Map<Integer, Integer> marks) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            try (Cursor rows = db.rawQuery(
                    "SELECT status,mode FROM sessions WHERE id=?",
                    new String[]{Long.toString(id)})) {
                if (!rows.moveToFirst()) throw new IllegalArgumentException("Unknown assessment");
                if (!SELF_ADMINISTERED.equals(rows.getString(1)) || !ACTIVE.equals(rows.getString(0))) {
                    throw new IllegalStateException("This assessment is not an active self-administered session");
                }
            }
            Assessment assessment = get(id);
            if (assessment == null || assessment.currentItem() != null) {
                throw new IllegalStateException("All assessment responses must be confirmed first");
            }
            for (Assessment.Item item : assessment.items()) {
                Integer mark = marks.get(item.position());
                if (mark == null || mark < 0 || mark > item.maxPoints()) {
                    throw new IllegalArgumentException("Invalid automatic mark for item " + (item.position() + 1));
                }
                ContentValues values = new ContentValues();
                values.put("mark", mark);
                db.update("items", values, "session_id=? AND position=?",
                        new String[]{Long.toString(id), Integer.toString(item.position())});
            }
            ContentValues session = new ContentValues();
            session.put("status", SCORED);
            db.update("sessions", session, "id=? AND status='active'",
                    new String[]{Long.toString(id)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static void createItemsTable(SQLiteDatabase db, String table) {
        db.execSQL("CREATE TABLE " + table + " (session_id INTEGER NOT NULL REFERENCES sessions(id), "
                + "position INTEGER NOT NULL, section TEXT NOT NULL, input_type TEXT NOT NULL "
                + "CHECK(input_type IN ('spoken','examiner')), prompt TEXT NOT NULL, reference TEXT NOT NULL, "
                + "answer TEXT NOT NULL DEFAULT '', source TEXT NOT NULL DEFAULT '', "
                + "confirmed INTEGER NOT NULL DEFAULT 0, max_points INTEGER NOT NULL CHECK(max_points>0), "
                + "mark INTEGER CHECK(mark IS NULL OR (mark>=0 AND mark<=max_points)), "
                + "PRIMARY KEY(session_id, position))");
    }

    private record LegacyAnswer(String answer, String source, boolean confirmed) { }

    private void expandActiveSessions(SQLiteDatabase db) {
        List<Long> activeIds = new ArrayList<>();
        try (Cursor rows = db.rawQuery("SELECT id FROM sessions WHERE status=?", new String[]{ACTIVE})) {
            while (rows.moveToNext()) activeIds.add(rows.getLong(0));
        }
        for (long id : activeIds) {
            LocalDate day;
            try (Cursor rows = db.rawQuery("SELECT day FROM sessions WHERE id=?",
                    new String[]{Long.toString(id)})) {
                if (!rows.moveToFirst()) continue;
                day = LocalDate.parse(rows.getString(0));
            }
            java.util.Map<String, LegacyAnswer> answers = new java.util.HashMap<>();
            try (Cursor rows = db.rawQuery("SELECT position,answer,source,confirmed FROM items "
                    + "WHERE session_id=?", new String[]{Long.toString(id)})) {
                while (rows.moveToNext()) {
                    String key = switch (rows.getInt(0)) {
                        case 0 -> "weekday";
                        case 1 -> "month";
                        case 2 -> "year";
                        default -> null;
                    };
                    if (key != null) {
                        answers.put(key, new LegacyAnswer(rows.getString(1), rows.getString(2),
                                rows.getInt(3) != 0));
                    }
                }
            }
            db.delete("items", "session_id=?", new String[]{Long.toString(id)});
            insertProtocolItems(db, id, day, answers);
        }
    }

    private void insertProtocolItems(SQLiteDatabase db, long id, LocalDate day,
                                     java.util.Map<String, LegacyAnswer> legacyAnswers) {
        List<AssessmentProtocol.Prompt> prompts = AssessmentProtocol.prompts(day);
        for (int position = 0; position < prompts.size(); position++) {
            AssessmentProtocol.Prompt prompt = prompts.get(position);
            addItem(db, id, position, prompt, legacyAnswers.get(prompt.key()));
        }
    }

    private void addItem(SQLiteDatabase db, long id, int position, AssessmentProtocol.Prompt prompt,
                         LegacyAnswer legacyAnswer) {
        ContentValues row = new ContentValues();
        row.put("session_id", id);
        row.put("position", position);
        row.put("section", prompt.section());
        row.put("input_type", prompt.inputType());
        row.put("prompt", prompt.prompt());
        row.put("reference", prompt.reference());
        row.put("max_points", prompt.maxPoints());
        if (legacyAnswer != null) {
            row.put("answer", legacyAnswer.answer());
            row.put("source", legacyAnswer.source());
            row.put("confirmed", legacyAnswer.confirmed() ? 1 : 0);
        }
        db.insertOrThrow("items", null, row);
    }

    long latestId(String status) {
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT id FROM sessions WHERE status=? ORDER BY id DESC LIMIT 1", new String[]{status})) {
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
        try (Cursor rows = db.rawQuery("SELECT position,section,input_type,prompt,reference,answer,source,"
                + "confirmed,max_points,mark "
                + "FROM items WHERE session_id=? ORDER BY position", key)) {
            while (rows.moveToNext()) {
                items.add(new Assessment.Item(rows.getInt(0), rows.getString(1), rows.getString(2),
                        rows.getString(3), rows.getString(4), rows.getString(5), rows.getString(6),
                        rows.getInt(7) != 0, rows.getInt(8), rows.isNull(9) ? null : rows.getInt(9)));
            }
        }
        return new Assessment(id, day, status, Collections.unmodifiableList(items));
    }

    List<Assessment> scoredHistory() {
        return assessmentsWithStatus(SCORED);
    }

    List<Assessment> completedHistory() {
        List<Assessment> completed = new ArrayList<>();
        completed.addAll(assessmentsWithStatus(PENDING));
        completed.addAll(assessmentsWithStatus(SCORED));
        completed.sort((first, second) -> {
            int byDay = second.day().compareTo(first.day());
            return byDay != 0 ? byDay : Long.compare(second.id(), first.id());
        });
        return Collections.unmodifiableList(completed);
    }

    private List<Assessment> assessmentsWithStatus(String status) {
        List<Long> ids = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT id FROM sessions WHERE status=? ORDER BY day DESC,id DESC",
                new String[]{status})) {
            while (rows.moveToNext()) ids.add(rows.getLong(0));
        }
        List<Assessment> history = new ArrayList<>(ids.size());
        for (long id : ids) {
            Assessment session = get(id);
            if (session != null) history.add(session);
        }
        return Collections.unmodifiableList(history);
    }

    void saveDraft(long id, int position, String answer, String source) {
        ContentValues values = new ContentValues();
        values.put("answer", answer.trim());
        values.put("source", source);
        getWritableDatabase().update("items", values, "session_id=? AND position=? AND confirmed=0",
                new String[]{Long.toString(id), Integer.toString(position)});
    }

    void setReviewMark(long id, int position, int mark) {
        int maxPoints;
        try (Cursor rows = getReadableDatabase().rawQuery("SELECT max_points FROM items "
                + "WHERE session_id=? AND position=?",
                new String[]{Long.toString(id), Integer.toString(position)})) {
            if (!rows.moveToFirst()) throw new IllegalArgumentException("Unknown assessment item");
            maxPoints = rows.getInt(0);
        }
        if (mark < 0 || mark > maxPoints) {
            throw new IllegalArgumentException("Mark must be between zero and the item's maximum points");
        }
        ContentValues values = new ContentValues();
        values.put("mark", mark);
        getWritableDatabase().update("items", values, "session_id=? AND position=? AND confirmed=1 "
                        + "AND EXISTS(SELECT 1 FROM sessions WHERE id=items.session_id AND status='pending')",
                new String[]{Long.toString(id), Integer.toString(position)});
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
                    + "AND confirmed=0 AND answer<>'' AND position=(SELECT MIN(position) FROM items "
                    + "WHERE session_id=? AND confirmed=0)", new Object[]{id, position, id});
            db.execSQL("UPDATE sessions SET status=CASE WHEN mode='self_administered' THEN 'active' ELSE 'pending' END "
                    + "WHERE id=? AND status='active' "
                    + "AND NOT EXISTS(SELECT 1 FROM items WHERE session_id=? AND confirmed=0)",
                    new Object[]{sessionId, sessionId});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void confirmNoResponse(long id, int position) {
        SQLiteDatabase db = getWritableDatabase();
        String sessionId = Long.toString(id);
        db.beginTransaction();
        try {
            db.execSQL("UPDATE items SET answer='No response',source='no-response',confirmed=1 "
                    + "WHERE session_id=? AND position=? AND confirmed=0 "
                    + "AND position=(SELECT MIN(position) FROM items WHERE session_id=? AND confirmed=0)",
                    new Object[]{id, position, id});
            db.execSQL("UPDATE sessions SET status=CASE WHEN mode='self_administered' THEN 'active' ELSE 'pending' END "
                    + "WHERE id=? AND status='active' "
                    + "AND NOT EXISTS(SELECT 1 FROM items WHERE session_id=? AND confirmed=0)",
                    new Object[]{sessionId, sessionId});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }
}
