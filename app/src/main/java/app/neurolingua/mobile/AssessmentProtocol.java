package app.neurolingua.mobile;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class AssessmentProtocol {
    static final int MAX_POINTS = 30;
    static final String SPOKEN = "spoken";
    static final String EXAMINER = "examiner";

    record Prompt(String key, String section, String prompt, String reference,
                  int maxPoints, String inputType) { }

    record OrientationQuestion(String key, String english, String filipino) { }
    static final List<OrientationQuestion> ORIENTATION = List.of(
            new OrientationQuestion("date", "What day of the month is it?", "Ika-ilan ngayon ng buwan?"),
            new OrientationQuestion("month", "Which month are we in?", "Anong buwan na ngayon?"),
            new OrientationQuestion("year", "What year are we in?", "Anong taon na ngayon?"),
            new OrientationQuestion("weekday", "Which day of the week is today?", "Anong araw ng linggo ngayon?"),
            new OrientationQuestion("daypart", "What part of the day is it now?", "Anong bahagi ng araw ngayon?"),
            new OrientationQuestion("country", "What country are we in?", "Saang bansa tayo ngayon?"),
            new OrientationQuestion("phregion", "What region are we in?", "Saang rehiyon tayo ngayon?"),
            new OrientationQuestion("phcity", "What city are we in?", "Saang lungsod tayo ngayon?"),
            new OrientationQuestion("district", "What congressional district are we in?", "Saang distrito ng kongreso tayo ngayon?"),
            new OrientationQuestion("venue", "Where are we right now? What is the name or kind of place?", "Nasaan tayo ngayon? Ano ang pangalan o uri ng lugar na ito?"));

    static List<Prompt> phoneOrientation(java.time.ZonedDateTime start) {
        var local = start.withZoneSameInstant(PhilippineOrientation.ZONE);
        List<Prompt> rows = new ArrayList<>();
        for (OrientationQuestion question : ORIENTATION) {
            String reference = switch (question.key()) {
                case "date" -> Integer.toString(local.getDayOfMonth());
                case "month" -> local.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
                case "year" -> Integer.toString(local.getYear());
                case "weekday" -> local.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
                case "daypart" -> PhilippineOrientation.daypart(local.getHour());
                default -> "";
            };
            rows.add(new Prompt(question.key(), rows.size() < 5 ? "Time orientation" : "Place orientation",
                    question.english(), reference, 1, SPOKEN));
        }
        return rows;
    }

    static List<Prompt> prompts(LocalDate day) {
        List<Prompt> prompts = new ArrayList<>();
        add(prompts, "year", "Time orientation", "What is the current year?",
                Integer.toString(day.getYear()), 1, SPOKEN);
        add(prompts, "month", "Time orientation", "What month are we in?",
                day.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH), 1, SPOKEN);
        add(prompts, "date", "Time orientation", "What is the date today? Give the day of the month.",
                Integer.toString(day.getDayOfMonth()), 1, SPOKEN);
        add(prompts, "weekday", "Time orientation", "What day of the week is it?",
                day.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH), 1, SPOKEN);
        add(prompts, "season", "Time orientation", "What season are we in?",
                "Use the expected season for the assessment location.", 1, SPOKEN);

        add(prompts, "state", "Place orientation", "Which state or region are we in?",
                "Verify against the actual assessment location.", 1, SPOKEN);
        add(prompts, "county", "Place orientation", "Which county or district are we in?",
                "Verify against the actual assessment location.", 1, SPOKEN);
        add(prompts, "city", "Place orientation", "Which city or town are we in?",
                "Verify against the actual assessment location.", 1, SPOKEN);
        add(prompts, "building", "Place orientation", "What is the name of this place?",
                "Verify against the actual assessment location.", 1, SPOKEN);
        add(prompts, "floor", "Place orientation", "Which floor are we on?",
                "Verify against the actual assessment location.", 1, SPOKEN);

        add(prompts, "registration", "Registration",
                "Examiner: read these words aloud; do not show them to the participant. "
                        + "Ask for an immediate repetition. apple, river, chair.",
                "Award up to 1 point for each target word repeated: apple, river, chair.",
                3, SPOKEN);

        for (int step = 1; step <= 5; step++) {
            String prompt = step == 1
                    ? "Start at 100 and subtract 7. Record the first answer, then ask the participant "
                            + "to keep subtracting 7 from each answer."
                    : "Record the next answer after asking the participant to continue subtracting 7 "
                            + "from the previous answer.";
            add(prompts, "subtraction_" + step, "Attention", prompt,
                    "Award 1 point if this answer is 7 below the prior numeric answer; start at 100.",
                    1, SPOKEN);
        }

        add(prompts, "recall", "Delayed recall",
                "Ask the participant to recall the three words introduced earlier. Record all words recalled.",
                "Award up to 1 point for each target word recalled: apple, river, chair.",
                3, SPOKEN);
        add(prompts, "pencil", "Object naming",
                "Show the participant a pencil and ask what it is called.",
                "Expected object: pencil.", 1, SPOKEN);
        add(prompts, "watch", "Object naming",
                "Show the participant a watch and ask what it is called.",
                "Expected object: watch.", 1, SPOKEN);
        add(prompts, "repetition", "Repetition",
                "Read this phrase aloud and ask the participant to repeat it: "
                        + "No ifs, ands, or buts.",
                "Expected phrase: No ifs, ands, or buts.", 1, SPOKEN);

        add(prompts, "command", "Three-step command",
                "Examiner: read the complete instruction first, then hand the participant a sheet of paper. "
                        + "Ask them to take it with their right hand, fold it in half, and put it on the floor.",
                "Award up to 1 point each: took paper with right hand; folded it in half; placed it on the floor.",
                3, EXAMINER);
        add(prompts, "reading", "Reading",
                "Examiner: show the written instruction “Close your eyes.” Ask the participant to read and "
                        + "follow it. Note whether they close their eyes.",
                "Award 1 point if the participant closes their eyes after reading.", 1, EXAMINER);
        add(prompts, "writing", "Writing",
                "Examiner: ask the participant to write an original sentence. Check that it makes sense and "
                        + "contains a subject and a verb.",
                "Award 1 point for a meaningful sentence with a subject and a verb.", 1, EXAMINER);
        add(prompts, "drawing", "Drawing",
                "Examiner: show the intersecting pentagons from the authorized reference form and ask the "
                        + "participant to copy them.",
                "Award 1 point if both shapes have five corners and their overlap forms a four-sided figure.",
                1, EXAMINER);

        return List.copyOf(prompts);
    }

    private static void add(List<Prompt> prompts, String key, String section, String prompt,
                            String reference, int maxPoints, String inputType) {
        prompts.add(new Prompt(key, section, prompt, reference, maxPoints, inputType));
    }

    private AssessmentProtocol() { }
}
