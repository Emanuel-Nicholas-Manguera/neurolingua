package app.neurolingua.mobile;

/** Approved app guide and record presentation. Only the intent comes from the server. */
final class HelpAnswers {
    static String reply(String intent, MariaLanguage lang, AssessmentStore store) {
        return switch (intent) {
            case "start" -> lang.pick("On Home, tap Start Test. Tap Resume test to continue an unfinished assessment.",
                    "Sa Home, pindutin ang Start Test. Piliin ang Resume test para ituloy ang nasimulan.",
                    "Sa Home, tap Start Test. Para ituloy ang assessment, tap Resume test.");
            case "history" -> lang.pick("On Home, open Last scored test to see the latest finalized result.",
                    "Sa Home, buksan ang Last scored test para makita ang huling naitalang resulta.",
                    "Sa Home, open Last scored test para makita ang latest result.");
            case "review" -> lang.pick("After finishing, the examiner opens Review answers on Home, checks each mark, then taps Save score.",
                    "Pagkatapos ng pagsusuri, bubuksan ng tagasuri ang Review answers sa Home at pipindutin ang Save score kapag tapos na.",
                    "After the test, tap Review answers sa Home. Check each mark, then tap Save score.");
            case "voice" -> lang.pick("Choose a speech language, tap Speak, then check the words on screen. You can also type.",
                    "Pumili ng wika, pindutin ang Speak, at suriin ang mga salitang lumabas. Maaari ring mag-type.",
                    "Choose a language, tap Speak, tapos check ang transcript. Pwede ring mag-type.");
            case "settings" -> lang.pick("Use the gear on Home for appearance and colors. Use the selector beside Speak for speech.",
                    "Pindutin ang gear sa Home para sa kulay at itsura. Nasa tabi ng Speak ang pagpili ng wika.",
                    "Tap the gear sa Home for colors and appearance. Piliin ang voice language beside Speak.");
            case "score", "missed", "count" -> record(intent, lang, store);
            default -> lang.pick("I can help with using Neurolingua or finding your finalized results.",
                    "Maaari kitang tulungan sa paggamit ng Neurolingua o sa paghahanap ng iyong resulta.",
                    "I can help sa Neurolingua app at sa finalized results mo.");
        };
    }

    private static String record(String intent, MariaLanguage lang, AssessmentStore store) {
        if (store.latestId(AssessmentStore.ACTIVE) != 0)
            return lang.pick("Saved record details are available after the active assessment.",
                    "Makikita ang mga detalye ng resulta pagkatapos ng kasalukuyang pagsusuri.",
                    "Available ang saved record details after the assessment.");
        long id = store.latestId(AssessmentStore.SCORED);
        boolean pending = store.latestId(AssessmentStore.PENDING) > id;
        Assessment result = id == 0 ? null : store.get(id);
        if (lang == MariaLanguage.EN || lang == MariaLanguage.AUTO) {
            String question = intent.equals("score") ? "last score" : intent.equals("count") ? "how many wrong" : "missed";
            return RecordAssistant.reply(question, result, pending);
        }
        if (result == null) return pending ? "Hinihintay pa ang marka ng tagasuri." : "Wala pang pagsusuring may pinal na marka.";
        String prefix = pending ? "Hinihintay pa ang marka ng bagong pagsusuri. " : "";
        int total = result.items().size(), missed = total - result.score();
        return prefix + switch (intent) {
            case "score" -> lang.pick("", "Ang huling marka mo ay " + result.score() + " sa " + total + ".",
                    "Your last score ay " + result.score() + " out of " + total + ".");
            case "count" -> result.full() ? "May " + missed + " na puntos na hindi nakuha sa " + total + "."
                    : "May " + missed + " na maling sagot sa " + total + ".";
            default -> {
                if (missed == 0) yield "Tama ang lahat ng iyong sagot.";
                StringBuilder list = new StringBuilder("Mga tanong na minarkahang mali:");
                for (Assessment.Item item : result.items()) if (item.mark() == 0) list.append("\n").append(item.prompt());
                yield list.toString();
            }
        };
    }
    private HelpAnswers() { }
}
