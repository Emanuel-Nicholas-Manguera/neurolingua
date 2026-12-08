package app.neurolingua.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class SelfAdministeredScorer {
    static final String PROFILE_PREFERENCES = "self_assessment_profile";

    static Map<Integer, Integer> score(Assessment assessment) {
        Map<Integer, Integer> marks = new HashMap<>();
        LocalDate day = assessment.day();
        for (Assessment.Item item : assessment.items()) {
            int mark = 0;
            String answer = item.answer();
            int position = item.position();
            String key = protocolKey(assessment, position);
            switch (key) {
                case "year" -> mark = matchesInteger(answer, day.getYear()) ? 1 : 0;
                case "month" -> mark = matchesNormalized(answer,
                        day.getMonth().getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)) ? 1 : 0;
                case "date" -> mark = matchesDate(answer, day) ? 1 : 0;
                case "weekday" -> mark = matchesNormalized(answer,
                        day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)) ? 1 : 0;
                case "season" -> mark = matchesSeason(answer, season(day)) ? 1 : 0;
                case "state", "county", "city", "building", "floor" ->
                        mark = matchesPlace(answer, item.reference()) ? 1 : 0;
                case "registration", "recall" -> mark = keywordCount(answer,
                        Set.of("apple", "river", "chair"));
                case "pencil" -> mark = containsWord(answer, "pencil") ? 1 : 0;
                case "watch" -> mark = containsWord(answer, "watch") ? 1 : 0;
                case "repetition" -> mark = normalize(answer).contains(
                        "no ifs ands or buts") ? 1 : 0;
                case "command" -> mark = parseCommandPoints(answer);
                case "reading" -> mark = answer.trim().toLowerCase(Locale.ENGLISH).startsWith("confirmed") ? 1 : 0;
                case "writing" -> mark = SentenceValidator.isValid(answer) ? 1 : 0;
                case "drawing" -> mark = answer.contains("1 point") ? 1 : 0;
                default -> {
                    if (key.startsWith("subtraction_")) mark = scoreSubtraction(assessment, position);
                }
            }
            marks.put(position, Math.min(mark, item.maxPoints()));
        }
        return marks;
    }

    private static String protocolKey(Assessment assessment, int position) {
        // The prompt position is stable; derive the exact protocol key by matching prompts.
        try {
            return AssessmentProtocol.prompts(assessment.day()).get(position).key();
        } catch (IndexOutOfBoundsException error) {
            return "";
        }
    }

    static Map<String, String> profile(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PROFILE_PREFERENCES, Context.MODE_PRIVATE);
        Map<String, String> profile = new HashMap<>();
        profile.put("region", prefs.getString("region", ""));
        profile.put("district", prefs.getString("district", ""));
        profile.put("city", prefs.getString("city", ""));
        profile.put("building", prefs.getString("building", ""));
        profile.put("floor", prefs.getString("floor", ""));
        return profile;
    }

    static void saveProfile(Context context, String region, String district, String city,
                            String building, String floor) {
        context.getSharedPreferences(PROFILE_PREFERENCES, Context.MODE_PRIVATE).edit()
                .putString("region", region.trim())
                .putString("district", district.trim())
                .putString("city", city.trim())
                .putString("building", building.trim())
                .putString("floor", floor.trim())
                .apply();
    }

    static String normalize(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.ENGLISH)
                .replaceAll("[^a-z0-9]+", " ")
                .trim().replaceAll("\\s+", " ");
    }

    static boolean matchesNormalized(String answer, String reference) {
        return normalize(answer).equals(normalize(reference));
    }

    static boolean matchesSeason(String answer, String expected) {
        return normalize(answer).replaceAll("\\bseason\\b", "").trim()
                .equals(normalize(expected));
    }

    static boolean matchesInteger(String answer, int expected) {
        String digits = answer.replaceAll("[^0-9-]", "").trim();
        try {
            return Integer.parseInt(digits) == expected;
        } catch (NumberFormatException error) {
            return false;
        }
    }

    static boolean matchesDate(String answer, LocalDate day) {
        java.util.regex.Matcher numbers = Pattern.compile("\\d+").matcher(answer);
        try {
            while (numbers.find()) {
                int date = Integer.parseInt(numbers.group());
                if (date >= 1 && date <= 31 && Math.abs(date - day.getDayOfMonth()) <= 1) return true;
            }
            return false;
        } catch (NumberFormatException error) {
            return false;
        }
    }

    static String season(LocalDate day) {
        int month = day.getMonthValue();
        return (month <= 5 || month == 12) ? "dry" : "wet";
    }

    static boolean matchesPlace(String answer, String profileValue) {
        if (profileValue == null || profileValue.trim().isEmpty()) return false;
        String normalizedAnswer = normalize(answer);
        if (normalizedAnswer.isEmpty()) return false;
        for (String expected : profileValue.split("\\s*\\|\\s*")) {
            String normalizedProfile = normalize(expected);
            if (normalizedAnswer.equals(normalizedProfile)) return true;
            int open = expected.indexOf('(');
            int close = expected.indexOf(')', open + 1);
            if (open >= 0 && close > open) {
                String alias = expected.substring(open + 1, close);
                if (normalizedAnswer.equals(normalize(alias))
                        || normalizedAnswer.equals(normalize(expected.substring(0, open)))) return true;
            }
        }
        return false;
    }

    static int keywordCount(String answer, Set<String> targets) {
        Set<String> words = new HashSet<>(java.util.Arrays.asList(normalize(answer).split("\\s+")));
        int count = 0;
        for (String target : targets) if (words.contains(target)) count++;
        return count;
    }

    static boolean containsWord(String answer, String target) {
        Pattern word = Pattern.compile("(^|\\s)" + Pattern.quote(target) + "(\\s|$)");
        return word.matcher(normalize(answer)).find();
    }

    private static int parseCommandPoints(String answer) {
        String normalized = normalize(answer);
        int points = 0;
        if (normalized.contains("circle 1")) points++;
        if (normalized.contains("square 1")) points++;
        if (normalized.contains("complete 1")) points++;
        return Math.min(points, 3);
    }

    private static int scoreSubtraction(Assessment assessment, int position) {
        Integer[] result = subtractionAnswer(assessment, position);
        int step = result[0];
        int answer = result[1];
        if (step == 1) return answer == 93 ? 1 : 0;
        Assessment.Item previous = assessment.items().get(position - 1);
        Integer previousValue = numeric(previous.answer());
        if (previousValue == null) return 0;
        return answer == previousValue - 7 ? 1 : 0;
    }

    private static Integer[] subtractionAnswer(Assessment assessment, int position) {
        Integer step = null;
        try {
            String key = AssessmentProtocol.prompts(assessment.day()).get(position).key();
            step = Integer.parseInt(key.substring("subtraction_".length()));
        } catch (Exception ignored) {
            step = position - 10;
        }
        Integer answer = numeric(assessment.items().get(position).answer());
        return new Integer[]{step == null ? 1 : step, answer == null ? Integer.MIN_VALUE : answer};
    }

    private static Integer numeric(String text) {
        String digits = text == null ? "" : text.replaceAll("[^0-9-]", "").trim();
        try {
            return digits.isEmpty() ? null : Integer.valueOf(digits);
        } catch (NumberFormatException error) {
            return null;
        }
    }

    static boolean isValidSentence(String text) {
        return SentenceValidator.isValid(text);
    }

    private SelfAdministeredScorer() { }
}
