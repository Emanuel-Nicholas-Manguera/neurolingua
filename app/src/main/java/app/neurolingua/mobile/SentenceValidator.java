package app.neurolingua.mobile;

import java.util.Locale;
import java.util.Set;

final class SentenceValidator {
    private static final Set<String> SUBJECTS = Set.of(
            "i", "you", "we", "they", "he", "she", "it",
            "person", "people", "mother", "father", "child", "children",
            "family", "home", "dog", "cat", "friend", "student", "teacher",
            "doctor", "nurse", "boy", "girl", "man", "woman");
    private static final Set<String> VERBS = Set.of(
            "am", "is", "are", "was", "were", "be", "been", "being", "have", "has", "had",
            "go", "goes", "went", "gone", "come", "came", "eat", "ate", "drink", "drank",
            "walk", "walked", "run", "ran", "sleep", "slept", "work", "worked", "read",
            "write", "wrote", "make", "made", "take", "took", "give", "gave", "say", "said",
            "see", "saw", "know", "knew", "think", "thought", "feel", "felt", "play",
            "played", "study", "studied", "live", "lived", "help", "helped", "likes",
            "like", "loves", "love", "wants", "want", "needs", "need");

    private static final String WRITING_PROMPT =
            "write a complete original sentence below make sure it has a subject and a verb";

    static boolean isValid(String text) {
        if (text == null) return false;
        String normalized = text.toLowerCase(Locale.ENGLISH)
                .replaceAll("[^a-z0-9]+", " ").trim();
        String[] words = normalized.isEmpty() ? new String[0] : normalized.split("\\s+");
        if (words.length < 3) return false;
        if (normalized.equals(WRITING_PROMPT)
                || normalized.contains("no ifs ands or buts")
                || normalized.equals("close your eyes")) return false;

        boolean subject = false;
        boolean verb = false;
        for (String word : words) {
            if (SUBJECTS.contains(word) || word.matches(".{3,}(er|or|ist|ian)$")) subject = true;
            if (VERBS.contains(word)
                    || word.matches(".{3,}(ed|ing)$")
                    || word.matches(".{3,}s$")) verb = true;
        }
        return subject && verb;
    }

    private SentenceValidator() { }
}
