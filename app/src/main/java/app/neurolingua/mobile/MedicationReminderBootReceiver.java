package app.neurolingua.mobile;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public final class MedicationReminderBootReceiver extends BroadcastReceiver {
    private static final String TAG = "MedicationReminder";

    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !isRescheduleAction(intent.getAction())) {
            Log.w(TAG, "Ignoring unexpected reminder reschedule broadcast");
            return;
        }
        MedicationReminderScheduler.rescheduleEnabled(context);
    }

    private boolean isRescheduleAction(String action) {
        return Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action);
    }
}
