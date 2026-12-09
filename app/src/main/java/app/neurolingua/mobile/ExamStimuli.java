package app.neurolingua.mobile;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

final class ExamStimuli {
    record Target(String en, String fil, String cue, int photo, List<String> aliases) {
        String text(boolean filipino) { return filipino ? fil : en; }
        boolean isObject() { return photo != 0; }

        int score(String answer, String reference) {
            if (isObject()) {
                for (String alias : aliases) if (SelfAdministeredScorer.containsWord(answer, alias)) return 1;
                return SelfAdministeredScorer.containsWord(answer, en) || SelfAdministeredScorer.containsWord(answer, fil) ? 1 : 0;
            }
            if (cue.startsWith("phrase_"))
                return SelfAdministeredScorer.normalize(answer).equals(SelfAdministeredScorer.normalize(reference)) ? 1 : 0;
            String[] english = en.split(", "), filipino = fil.split(", ");
            int count = 0;
            for (int i = 0; i < english.length; i++) {
                if (SelfAdministeredScorer.containsWord(answer, english[i])
                        || SelfAdministeredScorer.containsWord(answer, filipino[i])) count++;
            }
            return count;
        }
    }

    private static Target spoken(String en, String fil, String cue) {
        return new Target(en, fil, cue, 0, List.of());
    }

    static final List<Target> WORDS = List.of(
            spoken("Apple, River, Chair", "Mansanas, Ilog, Upuan", "words_1"),
            spoken("Dog, Cloud, Table", "Aso, Ulap, Mesa", "words_2"),
            spoken("Mango, Star, Shoe", "Mangga, Bituin, Sapatos", "words_3"),
            spoken("Bird, Rain, Bed", "Ibon, Ulan, Kama", "words_4"));

    static final List<Target> PHRASES = List.of(
            spoken("The small black dog", "Ang maliit na itim na aso", "phrase_1"),
            spoken("Before you go, close the door.", "Bago ka umalis, isara ang pinto.", "phrase_2"),
            spoken("I heard it, but I did not see it.", "Narinig ko iyon, pero hindi ko nakita.", "phrase_3"),
            spoken("If it rains, we will stay here.", "Kung uulan, mananatili tayo rito.", "phrase_4"));

    private static Target object(String en, String fil, int photo, String... aliases) {
        return new Target(en, fil, "photo", photo, List.of(aliases));
    }

    static final List<Target> OBJECTS = List.of(
            object("pencil", "lapis", R.drawable.exam_pencil),
            object("watch", "relo", R.drawable.exam_watch, "wristwatch", "relos"),
            object("key", "susi", R.drawable.exam_key),
            object("spoon", "kutsara", R.drawable.exam_spoon, "kuchara"),
            object("scissors", "gunting", R.drawable.exam_scissors),
            object("plate", "plato", R.drawable.exam_plate, "pinggan"),
            object("umbrella", "payong", R.drawable.exam_umbrella),
            object("cup", "tasa", R.drawable.exam_cup, "teacup"));

    record Selection(Target words, Target firstObject, Target secondObject, Target phrase) { }

    static Selection draw() {
        var random = ThreadLocalRandom.current();
        int first = random.nextInt(OBJECTS.size());
        int second = (first + 1 + random.nextInt(OBJECTS.size() - 1)) % OBJECTS.size();
        return new Selection(WORDS.get(random.nextInt(WORDS.size())), OBJECTS.get(first),
                OBJECTS.get(second), PHRASES.get(random.nextInt(PHRASES.size())));
    }

    // References are stored with the visit, so resumes and examiner review use the actual targets.
    static Target find(String key, String reference) {
        List<Target> bank = switch (key) {
            case "registration", "recall" -> WORDS;
            case "pencil", "watch" -> OBJECTS;
            case "repetition" -> PHRASES;
            default -> List.of();
        };
        for (Target t : bank) if (reference.equals(t.en) || reference.equals(t.fil)) return t;
        return null;
    }

    static String prompt(String key, boolean filipino) {
        return switch (key) {
            case "registration" -> filipino ? "Pakinggan at ulitin ang tatlong salita." : "Listen and repeat the three words.";
            case "recall" -> filipino ? "Ano ang tatlong salitang pinatandaan ko sa iyo kanina?" : "Which three words did I ask you to remember earlier?";
            case "pencil", "watch" -> filipino ? "Ano ang tawag sa bagay na ito?" : "What do you call this object?";
            case "repetition" -> filipino ? "Ulitin ang sasabihin ko." : "Repeat after me.";
            default -> throw new IllegalArgumentException("Unknown stimulus: " + key);
        };
    }

    private ExamStimuli() { }
}
