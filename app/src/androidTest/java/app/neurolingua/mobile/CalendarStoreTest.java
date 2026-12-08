package app.neurolingua.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class CalendarStoreTest {
    private HealthStore healthStore;
    private AssessmentStore assessmentStore;

    @Before public void setUp() {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        healthStore = new HealthStore(context, null);
        assessmentStore = new AssessmentStore(context, null);
    }

    @After public void closeStores() {
        healthStore.close();
        assessmentStore.close();
    }

    @Test public void intakeRangeIncludesBothBoundaryDatesAndExcludesOtherDays() {
        LocalDate start = LocalDate.of(2026, 12, 8);
        Medication asNeeded = new Medication(0, "Example medicine", "As directed", "",
                start, null, Medication.Recurrence.AS_NEEDED, null, null, true);
        long medicationId = healthStore.saveMedication(asNeeded);
        LocalDateTime recordedAt = start.atTime(8, 0);
        healthStore.recordIntake(medicationId, start.atTime(9, 0),
                IntakeRecord.Status.TAKEN, recordedAt);
        healthStore.recordIntake(medicationId, start.plusDays(2).atTime(9, 0),
                IntakeRecord.Status.TAKEN, recordedAt.plusDays(2));
        healthStore.recordIntake(medicationId, start.plusDays(4).atTime(9, 0),
                IntakeRecord.Status.TAKEN, recordedAt.plusDays(4));

        List<IntakeRecord> inRange = healthStore.intakeRecords(start.plusDays(2), start.plusDays(4));
        assertEquals(2, inRange.size());
        assertEquals(start.plusDays(2), inRange.get(0).scheduledFor().toLocalDate());
        assertEquals(start.plusDays(4), inRange.get(1).scheduledFor().toLocalDate());
    }

    @Test public void completedAssessmentsIncludesPendingAndScoredButNotActiveSessions() {
        LocalDate today = LocalDate.now();
        long id = assessmentStore.startOrResume(today);
        assertTrue(assessmentStore.completedHistory().isEmpty());

        for (Assessment.Item item : assessmentStore.get(id).items()) {
            assessmentStore.saveDraft(id, item.position(), "Recorded response", "typed");
            assessmentStore.confirm(id, item.position());
        }
        assertEquals(AssessmentStore.PENDING, assessmentStore.completedHistory().get(0).status());

        for (Assessment.Item item : assessmentStore.get(id).items()) {
            assessmentStore.setReviewMark(id, item.position(), 0);
        }
        assertTrue(assessmentStore.finalizeScore(id));
        List<Assessment> completed = assessmentStore.completedHistory();
        assertEquals(1, completed.size());
        assertEquals(AssessmentStore.SCORED, completed.get(0).status());
        assertEquals(today, completed.get(0).day());
    }
}
