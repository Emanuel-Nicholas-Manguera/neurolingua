package app.neurolingua.mobile;

import java.util.Map;

final class SelfAdministeredPrompts {
    private static final Map<String, String> PROMPTS = Map.ofEntries(
            Map.entry("year", "What year is it right now?"),
            Map.entry("month", "What month is it right now?"),
            Map.entry("date", "What is today's date (day of the month)?"),
            Map.entry("weekday", "What day of the week is it today?"),
            Map.entry("season", "What season is it right now?"),
            Map.entry("state", "What state or region are you in right now?"),
            Map.entry("county", "What county or district are you in?"),
            Map.entry("city", "What city or town are you in?"),
            Map.entry("building", "What is the name of this building or home?"),
            Map.entry("floor", "What floor are you on right now?"),
            Map.entry("registration", "Remember these three words: Apple, River, Chair. Enter or repeat all three words below."),
            Map.entry("subtraction_1", "Subtract 7 from 100. (Subtraction 1 of 5)"),
            Map.entry("subtraction_2", "Subtract 7 again from your previous answer. (Subtraction 2 of 5)"),
            Map.entry("subtraction_3", "Subtract 7 again from your previous answer. (Subtraction 3 of 5)"),
            Map.entry("subtraction_4", "Subtract 7 again from your previous answer. (Subtraction 4 of 5)"),
            Map.entry("subtraction_5", "Subtract 7 one last time from your previous answer. (Subtraction 5 of 5)"),
            Map.entry("recall", "What were the three words you were asked to remember earlier? Enter all words you recall."),
            Map.entry("pencil", "What is this object called?"),
            Map.entry("watch", "What is this object called?"),
            Map.entry("repetition", "Repeat or type this exact phrase: No ifs, ands, or buts."),
            Map.entry("command", "Follow these three steps in order:"),
            Map.entry("reading", "Read the instruction below and follow it:"),
            Map.entry("writing", "Write a complete original sentence below (make sure it has a subject and a verb)."),
            Map.entry("drawing", "Copy the two overlapping five-sided shapes shown below onto the drawing pad."));

    static String forKey(String key, String fallback) {
        return PROMPTS.getOrDefault(key, fallback);
    }

    static boolean isCompactTask(String key) {
        return "command".equals(key) || "reading".equals(key)
                || "writing".equals(key) || "drawing".equals(key);
    }

    private SelfAdministeredPrompts() { }
}
