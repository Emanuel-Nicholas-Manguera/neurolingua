package app.neurolingua.mobile;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import java.time.LocalDateTime;

public final class MedicationReminderReceiver extends BroadcastReceiver {
    private static final String TAG = "MedicationReminder";
    private static final String CHANNEL_ID = "medication_reminders";

    @Override public void onReceive(Context context, Intent intent) {
        long medicationId = MedicationReminderScheduler.medicationId(intent);
        LocalDateTime scheduledFor = MedicationReminderScheduler.scheduledFor(intent);
        if (medicationId <= 0 || scheduledFor == null) {
            Log.w(TAG, "Ignoring reminder with missing medication or schedule");
            return;
        }

        HealthStore store = new HealthStore(context);
        Medication medication;
        try {
            medication = store.getMedication(medicationId);
        } finally {
            store.close();
        }
        if (medication == null || !MedicationReminderScheduler.enabled(context, medicationId)
                || !medication.active() || medication.time() == null
                || !medication.time().equals(scheduledFor.toLocalTime())
                || !medication.scheduledOn(scheduledFor.toLocalDate())) return;

        if (Build.VERSION.SDK_INT < 33
                || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            NotificationManager notifications = context.getSystemService(NotificationManager.class);
            notifications.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                    context.getString(R.string.medication_reminder_channel),
                    NotificationManager.IMPORTANCE_DEFAULT));
            Intent openApp = new Intent(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("open_medications", true);
            PendingIntent content = PendingIntent.getActivity(context, 0, openApp,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification notification = new Notification.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(context.getString(R.string.medication_reminder_title))
                    .setContentText(context.getString(R.string.medication_reminder_message))
                    .setContentIntent(content)
                    .setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_REMINDER)
                    .build();
            notifications.notify((int) (medicationId % Integer.MAX_VALUE), notification);
        }
        MedicationReminderScheduler.scheduleNext(context, medication);
    }
}
