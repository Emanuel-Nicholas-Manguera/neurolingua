package app.neurolingua.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class HealthStoreTest {
    private HealthStore store;

    @Before public void setUp() {
        store = new HealthStore(InstrumentationRegistry.getInstrumentation().getTargetContext(), null);
    }

    @After public void close() {
        store.close();
    }

    @Test public void savesRecurrenceAndKeepsInactiveMedicationAvailableForHistory() {
        LocalDate start = LocalDate.of(2026, 12, 7);
        Medication weekly = new Medication(0, "Example medicine", "1 tablet", "With food",
                start, start.plusDays(14), Medication.Recurrence.WEEKLY,
                DayOfWeek.MONDAY, LocalTime.of(8, 30), true);

        long id = store.saveMedication(weekly);

        assertEquals(1, store.medications(true).size());
        Medication saved = store.getMedication(id);
        assertEquals(weekly.name(), saved.name());
        assertEquals(weekly.dayOfWeek(), saved.dayOfWeek());
        assertEquals(weekly.time(), saved.time());
        assertTrue(saved.scheduledOn(start));
        assertFalse(saved.scheduledOn(start.plusDays(1)));
        assertFalse(saved.scheduledOn(start.plusDays(21)));

        store.deactivateMedication(id);

        assertTrue(store.medications(true).isEmpty());
        List<Medication> all = store.medications(false);
        assertEquals(1, all.size());
        assertFalse(all.get(0).active());
    }

    @Test public void asNeededMedicationHasNoAutomaticScheduleAndSupportsIntakeHistory() {
        LocalDate start = LocalDate.of(2026, 12, 1);
        Medication asNeeded = new Medication(0, "Example medicine", "As directed", "",
                start, null, Medication.Recurrence.AS_NEEDED, null, null, true);
        long id = store.saveMedication(asNeeded);
        LocalDateTime scheduledFor = LocalDateTime.of(2026, 12, 1, 13, 0);
        LocalDateTime recordedAt = scheduledFor.plusMinutes(5);

        assertFalse(store.getMedication(id).scheduledOn(start));
        long originalRecordId = store.recordIntake(id, scheduledFor, IntakeRecord.Status.TAKEN, recordedAt);
        long correctedRecordId = store.recordIntake(id, scheduledFor,
                IntakeRecord.Status.SKIPPED, recordedAt.plusMinutes(10));

        List<IntakeRecord> records = store.intakeRecords(id);
        assertEquals(1, store.intakeRecords(start).size());
        assertTrue(store.intakeRecords(start.plusDays(1)).isEmpty());
        assertEquals(1, records.size());
        assertEquals(originalRecordId, correctedRecordId);
        assertEquals(correctedRecordId, records.get(0).id());
        assertEquals(IntakeRecord.Status.SKIPPED, records.get(0).status());
        assertEquals(scheduledFor, records.get(0).scheduledFor());
        assertEquals(recordedAt.plusMinutes(10), records.get(0).recordedAt());
    }

    @Test public void missingMedicationReturnsNullWithoutChangingDatabase() {
        assertNull(store.getMedication(42));
        assertTrue(store.medications(false).isEmpty());
    }
}
