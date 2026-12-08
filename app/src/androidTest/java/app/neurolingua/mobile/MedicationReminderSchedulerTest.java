package app.neurolingua.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@RunWith(AndroidJUnit4.class)
public class MedicationReminderSchedulerTest {
    @Test public void dailyReminderUsesNextOccurrenceAndRespectsEndDate() {
        LocalDate day = LocalDate.of(2026, 12, 6);
        Medication medication = new Medication(1, "Medicine", "1 tablet", "",
                day, day.plusDays(1), Medication.Recurrence.DAILY, null, LocalTime.of(8, 0), true);

        assertEquals(day.atTime(8, 0), MedicationReminderScheduler.nextOccurrence(
                medication, day.atTime(7, 0)));
        assertEquals(day.plusDays(1).atTime(8, 0), MedicationReminderScheduler.nextOccurrence(
                medication, day.atTime(8, 0)));
        assertNull(MedicationReminderScheduler.nextOccurrence(
                medication, day.plusDays(1).atTime(8, 0)));
    }

    @Test public void weeklyReminderMovesToTheNextConfiguredWeekday() {
        LocalDate sunday = LocalDate.of(2026, 12, 6);
        Medication medication = new Medication(2, "Medicine", "1 tablet", "",
                sunday, null, Medication.Recurrence.WEEKLY, DayOfWeek.MONDAY, LocalTime.of(9, 0), true);

        assertEquals(sunday.plusDays(1).atTime(9, 0), MedicationReminderScheduler.nextOccurrence(
                medication, sunday.atTime(20, 0)));
        assertEquals(sunday.plusDays(8).atTime(9, 0), MedicationReminderScheduler.nextOccurrence(
                medication, sunday.plusDays(1).atTime(9, 0)));
    }
}
