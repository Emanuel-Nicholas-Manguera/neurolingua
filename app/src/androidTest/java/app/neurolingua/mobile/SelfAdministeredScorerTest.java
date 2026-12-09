package app.neurolingua.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;

public class SelfAdministeredScorerTest {
    @Test public void scoresSpokenEnglishFilipinoAndMixedAnswers() {
        assertTrue(SelfAdministeredScorer.matchesInteger("twenty twenty six", 2026));
        assertTrue(SelfAdministeredScorer.matchesInteger("dalawang libo at dalawampu't anim", 2026));
        assertTrue(SelfAdministeredScorer.matchesNormalized("today is miyerkules", "Wednesday"));
        assertFalse(SelfAdministeredScorer.matchesNormalized("hindi miyerkules", "Wednesday"));
    }

    @Test public void normalizationMatchesRecallAndRegistrationWords() {
        assertEquals(3, SelfAdministeredScorer.keywordCount(
                "Chair, APPLE! river.",
                java.util.Set.of("apple", "river", "chair")));
        assertEquals(1, SelfAdministeredScorer.keywordCount(
                "apple only",
                java.util.Set.of("apple", "river", "chair")));
        assertTrue(SelfAdministeredScorer.matchesNormalized("  NO, ifs ands OR buts. ",
                "No ifs, ands, or buts"));
    }

    @Test public void dateAndSeasonUseDeterministicLocalDateRules() {
        LocalDate day = LocalDate.of(2026, 12, 9);
        assertTrue(SelfAdministeredScorer.matchesDate("December 10", day));
        assertFalse(SelfAdministeredScorer.matchesDate("December 12", day));
        assertTrue(SelfAdministeredScorer.matchesSeason(
                "Dry season",
                "dry"));
    }

    @Test public void sentenceValidatorRequiresSubjectVerbAndThreeWords() {
        assertTrue(SentenceValidator.isValid("I walk at home."));
        assertFalse(SentenceValidator.isValid("CLOSE YOUR EYES"));
        assertFalse(SentenceValidator.isValid(
                "Write a complete original sentence below (make sure it has a subject and a verb)."));
        assertFalse(SentenceValidator.isValid("I am"));
        assertTrue(SentenceValidator.isValid("My friend is studying."));
    }

    @Test public void selfPromptsAreDirectAndSubtractionStepsAreDistinct() {
        assertEquals(24, AssessmentProtocol.prompts(LocalDate.of(2026, 12, 9)).size());
        for (AssessmentProtocol.Prompt prompt : AssessmentProtocol.prompts(LocalDate.of(2026, 12, 9))) {
            String selfPrompt = SelfAdministeredPrompts.forKey(prompt.key(), prompt.prompt());
            assertFalse(selfPrompt.contains("Examiner:"));
            assertFalse(selfPrompt.contains("participant"));
            assertFalse(selfPrompt.contains("Record the next answer"));
        }
        assertEquals("Subtract 7 again from your previous answer. (Subtraction 2 of 5)",
                SelfAdministeredPrompts.forKey("subtraction_2", ""));
        assertFalse(SelfAdministeredPrompts.forKey("subtraction_2", "")
                .equals(SelfAdministeredPrompts.forKey("subtraction_3", "")));
        assertTrue(SelfAdministeredScorer.matchesPlace("NCR", "National Capital Region (NCR)"));
    }
}
