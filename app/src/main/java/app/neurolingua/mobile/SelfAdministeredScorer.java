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
            String key = assessment.key(position);
            if (assessment.phoneOrientation() && position < 10) {
                Integer score;
                if ("no-response".equals(item.source())) score = 0;
                else if ("year".equals(key)) score = matchesInteger(answer, day.getYear()) ? 1 : 0;
                else score = PhilippineOrientation.suggestion(key, item.reference(), answer);
                if (score != null) marks.put(position, score);
                continue;
            }
            ExamStimuli.Target target = ExamStimuli.find(key, item.reference());
            if (target != null) {
                marks.put(position, target.score(answer, item.reference()));
                continue;
            }
            switch (key) {
                case "year" -> mark = matchesInteger(answer, day.getYear()) ? 1 : 0;
                case "month" -> mark = matchesNormalized(answer,
                        day.getMonth().getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)) ? 1 : 0;
                case "date" -> mark = matchesDate(answer, day) ? 1 : 0;
                case "weekday" -> mark = matchesNormalized(answer,
                        day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)) ? 1 : 0;
                case "season" -> mark = matchesSeason(bilingualWords(answer), season(day)) ? 1 : 0;
                case "state", "county", "city", "building", "floor" ->
                        mark = matchesPlace(answer, item.reference()) ? 1 : 0;
                case "registration", "recall" -> mark = keywordCount(bilingualWords(answer),
                        Set.of("apple", "river", "chair"));
                case "pencil" -> mark = containsWord(bilingualWords(answer), "pencil") ? 1 : 0;
                case "watch" -> mark = containsWord(bilingualWords(answer), "watch") ? 1 : 0;
                case "repetition" -> mark = normalize(answer).contains(
                        "no ifs ands or buts") ? 1 : 0;
                case "command" -> mark = parseCommandPoints(answer);
                case "reading" -> mark = answer.trim().toLowerCase(Locale.ENGLISH).startsWith("confirmed") ? 1 : 0;
                case "writing" -> mark = SentenceValidator.isValid(item.answer()) ? 1 : 0;
                case "drawing" -> mark = answer.contains("1 point") ? 1 : 0;
                default -> {
                    if (key.startsWith("subtraction_")) mark = scoreSubtraction(assessment, position);
                }
            }
            marks.put(position, Math.min(mark, item.maxPoints()));
        }
        return marks;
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

    private static String bilingualWords(String answer) {
        String[] filipino = {"linggo","lunes","martes","miyerkules","huwebes","biyernes","sabado",
                "enero","pebrero","marso","abril","mayo","hunyo","hulyo","agosto","setyembre",
                "septiyembre","oktubre","nobyembre","disyembre","mansanas","ilog","upuan","lapis","relo","taginit","tagulan"};
        String[] english = {"sunday","monday","tuesday","wednesday","thursday","friday","saturday",
                "january","february","march","april","may","june","july","august","september",
                "september","october","november","december","apple","river","chair","pencil","watch","dry","wet"};
        String text = normalize(answer).replace("tag init","taginit").replace("tag ulan","tagulan");
        String[] words = text.split(" ");
        for (int i=0;i<words.length;i++) {
            int index=java.util.Arrays.asList(filipino).indexOf(words[i]);
            if(index>=0) words[i]=english[index];
        }
        return String.join(" ",words);
    }

    static boolean matchesNormalized(String answer, String reference) {
        return bilingualWords(answer).replaceFirst("^(ngayon ay |araw ng |today is |it is )", "").equals(normalize(reference));
    }

    static boolean matchesSeason(String answer, String expected) {
        return normalize(answer).replaceAll("\\bseason\\b", "").trim()
                .equals(normalize(expected));
    }

    static boolean matchesInteger(String answer, int expected) {
        Integer spoken = numeric(answer);
        if (spoken != null) return spoken == expected;
        String digits = answer.replaceAll("[^0-9-]", "").trim();
        try {
            return Integer.parseInt(digits) == expected;
        } catch (NumberFormatException error) {
            return false;
        }
    }

    static boolean matchesDate(String answer, LocalDate day) {
        Integer spoken = numeric(answer);
        if (spoken != null && spoken >= 1 && spoken <= 31) return Math.abs(spoken-day.getDayOfMonth()) <= 1;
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
        Pattern word = Pattern.compile("(^|\\s)" + Pattern.quote(normalize(target)) + "(\\s|$)");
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

    private static final Map<String,Integer> SPOKEN_NUMBERS = spokenNumbers();

    private static Map<String,Integer> spokenNumbers() {
        Map<String,Integer> forms = new HashMap<>();
        String[] units = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(" ");
        String[] tens = "zero ten twenty thirty forty fifty sixty seventy eighty ninety".split(" ");
        String[] fil = "sero isa dalawa tatlo apat lima anim pito walo siyam".split(" ");
        String[] filTens = "sero sampu dalawampu tatlumpu apatnapu limampu animnapu pitumpu walumpu siyamnapu".split(" ");
        String[] teens = "sampu labing-isa labindalawa labintatlo labing-apat labinlima labing-anim labimpito labing-walo labinsiyam".split(" ");
        for (int i=0;i<100;i++) {
            String tail = i%10==0 ? "" : " "+units[i%10];
            String en = i<20 ? units[i] : tens[i/10]+tail;
            String tl = i<10 ? fil[i] : i<20 ? normalize(teens[i-10])
                    : filTens[i/10]+(i%10==0 ? "" : "t "+fil[i%10]);
            forms.put(en,i);
            forms.put(tl,i);
            forms.put("two thousand "+en,2000+i);
            forms.put("twenty "+en,2000+i);
            forms.put("dalawang libo at "+tl,2000+i);
        }
        return forms;
    }

    private static Integer numeric(String text) {
        if (text == null) return null;
        String number = normalize(text.replace("'", "").replace("\u2019", ""));
        Integer spoken = SPOKEN_NUMBERS.get(number);
        if (spoken != null) return spoken;
        String digits = text.replaceAll("[^0-9-]", "").trim();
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
