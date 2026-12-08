package app.neurolingua.mobile;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

final class MedicationReminderScheduler {
    private static final String PREFERENCES = "medication_reminders";
    private static final String ACTION_REMINDER = "app.neurolingua.mobile.MEDICATION_REMINDER";
    private static final String EXTRA_MEDICATION_ID = "medication_id";
    private static final String EXTRA_SCHEDULED_FOR = "scheduled_for";

    private MedicationReminderScheduler() { }

    static boolean enabled(Context context, long medicationId) {
        return preferences(context).getBoolean(key(medicationId), false);
    }

    static void setEnabled(Context context, Medication medication, boolean enabled) {
        boolean scheduled = enabled && medication.active()
                && medication.recurrence() != Medication.Recurrence.AS_NEEDED;
        if (!preferences(context).edit().putBoolean(key(medication.id()), scheduled).commit()) {
            throw new IllegalStateException("Could not save medication reminder preference");
        }
        if (scheduled) scheduleNext(context, medication);
        else cancel(context, medication.id());
    }

    static void scheduleNext(Context context, Medication medication) {
        cancel(context, medication.id());
        if (!MedicationReminderScheduler.enabled(context, medication.id()) || !medication.active()
                || medication.recurrence() == Medication.Recurrence.AS_NEEDED) return;
        LocalDateTime next = nextOccurrence(medication, LocalDateTime.now());
        if (next == null) return;

        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                pendingIntent(context, medication.id(), next));
    }

    static void cancel(Context context, long medicationId) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pending = pendingIntent(context, medicationId, null);
        alarms.cancel(pending);
        pending.cancel();
    }

    static LocalDateTime nextOccurrence(Medication medication, LocalDateTime after) {
        if (!medication.active() || medication.time() == null
                || medication.recurrence() == Medication.Recurrence.AS_NEEDED) return null;
        LocalDate date = after.toLocalDate().isBefore(medication.startDate())
                ? medication.startDate() : after.toLocalDate();
        if (medication.recurrence() == Medication.Recurrence.WEEKLY) {
            int daysUntil = (medication.dayOfWeek().getValue() - date.getDayOfWeek().getValue() + 7) % 7;
            date = date.plusDays(daysUntil);
        }
        LocalDateTime occurrence = date.atTime(medication.time());
        if (!occurrence.isAfter(after)) {
            date = medication.recurrence() == Medication.Recurrence.DAILY
                    ? date.plusDays(1) : date.plusWeeks(1);
            occurrence = date.atTime(medication.time());
        }
        if (medication.endDate() != null && occurrence.toLocalDate().isAfter(medication.endDate())) return null;
        return occurrence;
    }

    static void rescheduleEnabled(Context context) {
        HealthStore store = new HealthStore(context);
        try {
            for (Medication medication : store.medications(true)) {
                if (enabled(context, medication.id())) scheduleNext(context, medication);
            }
        } finally {
            store.close();
        }
    }

    static Intent reminderIntent(Context context, long medicationId, LocalDateTime scheduledFor) {
        Intent intent = new Intent(context, MedicationReminderReceiver.class)
                .setAction(ACTION_REMINDER)
                .setData(Uri.parse("neurolingua://medication-reminder/" + medicationId))
                .putExtra(EXTRA_MEDICATION_ID, medicationId);
        if (scheduledFor != null) intent.putExtra(EXTRA_SCHEDULED_FOR, scheduledFor.toString());
        return intent;
    }

    static long medicationId(Intent intent) {
        return intent.getLongExtra(EXTRA_MEDICATION_ID, 0);
    }

    static LocalDateTime scheduledFor(Intent intent) {
        String value = intent.getStringExtra(EXTRA_SCHEDULED_FOR);
        return value == null ? null : LocalDateTime.parse(value);
    }

    private static PendingIntent pendingIntent(Context context, long medicationId, LocalDateTime scheduledFor) {
        return PendingIntent.getBroadcast(context, 0, reminderIntent(context, medicationId, scheduledFor),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    private static String key(long medicationId) {
        return "enabled_" + medicationId;
    }
}
