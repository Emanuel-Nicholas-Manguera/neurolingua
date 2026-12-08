package app.neurolingua.mobile;

import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class AssessmentPdfTest {
    @Test public void createsAReadablePdfForACompletedAssessment() throws IOException {
        Assessment assessment = new Assessment(7, LocalDate.of(2026, 12, 6),
                AssessmentStore.SCORED, List.of(
                new Assessment.Item(0, "Time orientation", AssessmentProtocol.SPOKEN,
                        "Question one", "reference", "answer", "typed", true, 1, 1),
                new Assessment.Item(1, "Time orientation", AssessmentProtocol.SPOKEN,
                        "Question two", "reference", "answer", "typed", true, 1, 0)));

        byte[] pdf = AssessmentPdf.create(
                InstrumentationRegistry.getInstrumentation().getTargetContext(), List.of(assessment));

        assertTrue(pdf.length > 500);
        assertTrue(new String(pdf, 0, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF"));
    }
}
