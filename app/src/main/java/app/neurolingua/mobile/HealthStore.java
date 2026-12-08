package app.neurolingua.mobile;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class HealthStore extends SQLiteOpenHelper {
    private static final String DATABASE_NAME = "health.db";
    private static final int DATABASE_VERSION = 1;

    HealthStore(Context context) {
        this(context, DATABASE_NAME);
    }

    HealthStore(Context context, String name) {
        super(context, name, null, DATABASE_VERSION);
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE medications ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "name TEXT NOT NULL CHECK(length(trim(name))>0), "
                + "dose TEXT NOT NULL CHECK(length(trim(dose))>0), "
                + "instructions TEXT NOT NULL DEFAULT '', "
                + "start_date TEXT NOT NULL, "
                + "end_date TEXT CHECK(end_date IS NULL OR end_date>=start_date), "
                + "recurrence TEXT NOT NULL CHECK(recurrence IN ('daily','weekly','as_needed')), "
                + "weekday INTEGER CHECK(weekday BETWEEN 1 AND 7), "
                + "hour INTEGER CHECK(hour BETWEEN 0 AND 23), "
                + "minute INTEGER CHECK(minute BETWEEN 0 AND 59), "
                + "active INTEGER NOT NULL DEFAULT 1 CHECK(active IN (0,1)), "
                + "CHECK((recurrence='daily' AND weekday IS NULL AND hour IS NOT NULL AND minute IS NOT NULL) "
                + "OR (recurrence='weekly' AND weekday IS NOT NULL AND hour IS NOT NULL AND minute IS NOT NULL) "
                + "OR (recurrence='as_needed' AND weekday IS NULL AND hour IS NULL AND minute IS NULL)))");
        db.execSQL("CREATE INDEX medications_active_start ON medications(active,start_date,end_date)");
        db.execSQL("CREATE TABLE intake_records ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "medication_id INTEGER NOT NULL REFERENCES medications(id) ON DELETE RESTRICT, "
                + "scheduled_for TEXT NOT NULL, "
                + "status TEXT NOT NULL CHECK(status IN ('taken','skipped')), "
                + "recorded_at TEXT NOT NULL, "
                + "UNIQUE(medication_id,scheduled_for))");
        db.execSQL("CREATE INDEX intake_records_scheduled_for ON intake_records(scheduled_for)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Missing health-data migration from " + oldVersion + " to " + newVersion);
    }

    long saveMedication(Medication medication) {
        ContentValues values = medicationValues(medication);
        SQLiteDatabase db = getWritableDatabase();
        if (medication.id() == 0) return db.insertOrThrow("medications", null, values);
        int updated = db.update("medications", values, "id=?",
                new String[]{Long.toString(medication.id())});
        if (updated != 1) throw new IllegalStateException("Medication no longer exists: " + medication.id());
        return medication.id();
    }

    private ContentValues medicationValues(Medication medication) {
        ContentValues values = new ContentValues();
        values.put("name", medication.name().trim());
        values.put("dose", medication.dose().trim());
        values.put("instructions", medication.instructions().trim());
        values.put("start_date", medication.startDate().toString());
        if (medication.endDate() == null) values.putNull("end_date");
        else values.put("end_date", medication.endDate().toString());
        values.put("recurrence", medication.recurrence().storageValue);
        if (medication.dayOfWeek() == null) values.putNull("weekday");
        else values.put("weekday", medication.dayOfWeek().getValue());
        if (medication.time() == null) {
            values.putNull("hour");
            values.putNull("minute");
        } else {
            values.put("hour", medication.time().getHour());
            values.put("minute", medication.time().getMinute());
        }
        values.put("active", medication.active() ? 1 : 0);
        return values;
    }

    Medication getMedication(long id) {
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT id,name,dose,instructions,start_date,end_date,recurrence,weekday,hour,minute,active "
                        + "FROM medications WHERE id=?",
                new String[]{Long.toString(id)})) {
            return rows.moveToFirst() ? readMedication(rows) : null;
        }
    }

    List<Medication> medications(boolean activeOnly) {
        String selection = activeOnly ? "WHERE active=1 " : "";
        List<Medication> medications = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT id,name,dose,instructions,start_date,end_date,recurrence,weekday,hour,minute,active "
                        + "FROM medications " + selection + "ORDER BY active DESC,name COLLATE NOCASE,id",
                null)) {
            while (rows.moveToNext()) medications.add(readMedication(rows));
        }
        return Collections.unmodifiableList(medications);
    }

    private Medication readMedication(Cursor rows) {
        LocalDate endDate = rows.isNull(5) ? null : LocalDate.parse(rows.getString(5));
        DayOfWeek weekday = rows.isNull(7) ? null : DayOfWeek.of(rows.getInt(7));
        LocalTime time = rows.isNull(8) ? null : LocalTime.of(rows.getInt(8), rows.getInt(9));
        return new Medication(rows.getLong(0), rows.getString(1), rows.getString(2), rows.getString(3),
                LocalDate.parse(rows.getString(4)), endDate,
                Medication.Recurrence.fromStorage(rows.getString(6)), weekday, time, rows.getInt(10) != 0);
    }

    void deactivateMedication(long id) {
        ContentValues values = new ContentValues();
        values.put("active", 0);
        if (getWritableDatabase().update("medications", values, "id=? AND active=1",
                new String[]{Long.toString(id)}) != 1) {
            throw new IllegalStateException("Active medication no longer exists: " + id);
        }
    }

    long recordIntake(long medicationId, LocalDateTime scheduledFor,
                      IntakeRecord.Status status, LocalDateTime recordedAt) {
        if (scheduledFor == null || status == null || recordedAt == null) {
            throw new IllegalArgumentException("Intake time, status, and recorded time are required");
        }
        ContentValues values = new ContentValues();
        values.put("medication_id", medicationId);
        values.put("scheduled_for", scheduledFor.toString());
        values.put("status", status.storageValue);
        values.put("recorded_at", recordedAt.toString());
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues correction = new ContentValues();
            correction.put("status", status.storageValue);
            correction.put("recorded_at", recordedAt.toString());
            String[] key = {Long.toString(medicationId), scheduledFor.toString()};
            int updated = db.update("intake_records", correction,
                    "medication_id=? AND scheduled_for=?", key);
            long id;
            if (updated == 0) {
                id = db.insertOrThrow("intake_records", null, values);
            } else {
                if (updated != 1) throw new IllegalStateException("Duplicate scheduled intake records");
                try (Cursor rows = db.rawQuery(
                        "SELECT id FROM intake_records WHERE medication_id=? AND scheduled_for=?", key)) {
                    if (!rows.moveToFirst()) throw new IllegalStateException("Updated intake record disappeared");
                    id = rows.getLong(0);
                }
            }
            db.setTransactionSuccessful();
            return id;
        } finally {
            db.endTransaction();
        }
    }

    List<IntakeRecord> intakeRecords(long medicationId) {
        List<IntakeRecord> records = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT id,medication_id,scheduled_for,status,recorded_at "
                        + "FROM intake_records WHERE medication_id=? ORDER BY scheduled_for DESC,id DESC",
                new String[]{Long.toString(medicationId)})) {
            while (rows.moveToNext()) {
                records.add(new IntakeRecord(rows.getLong(0), rows.getLong(1),
                        LocalDateTime.parse(rows.getString(2)),
                        IntakeRecord.Status.fromStorage(rows.getString(3)),
                        LocalDateTime.parse(rows.getString(4))));
            }
        }
        return Collections.unmodifiableList(records);
    }

    List<IntakeRecord> intakeRecords(LocalDate day) {
        return intakeRecords(day, day);
    }

    List<IntakeRecord> intakeRecords(LocalDate from, LocalDate through) {
        if (from == null || through == null || through.isBefore(from)) {
            throw new IllegalArgumentException("A valid intake date range is required");
        }
        List<IntakeRecord> records = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery(
                "SELECT id,medication_id,scheduled_for,status,recorded_at "
                        + "FROM intake_records WHERE substr(scheduled_for,1,10) BETWEEN ? AND ? "
                        + "ORDER BY scheduled_for,id",
                new String[]{from.toString(), through.toString()})) {
            while (rows.moveToNext()) {
                records.add(new IntakeRecord(rows.getLong(0), rows.getLong(1),
                        LocalDateTime.parse(rows.getString(2)),
                        IntakeRecord.Status.fromStorage(rows.getString(3)),
                        LocalDateTime.parse(rows.getString(4))));
            }
        }
        return Collections.unmodifiableList(records);
    }
}
