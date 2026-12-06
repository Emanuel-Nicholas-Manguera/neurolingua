package app.neurolingua.mobile;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Propose marks only when the confirmed transcript supports an unambiguous comparison. */
final class ExamSuggestions {
    static Integer mark(List<Assessment.Item> group, Assessment.Item item, String answer, String source) {
        if (source.equals("unassessed")) return null;
        if (PhilippineOrientation.placeKey(item.type()) && item.reference().isEmpty()) return null;
        if (source.equals("no-response")) return 0;
        String words=ExamProtocol.normal(answer);
        String expected=ExamProtocol.normal(item.reference());
        if (words.isEmpty() || expected.isEmpty() || answer.matches(".*[-−]\\s*\\d.*")) return null;
        int index=item.position()-group.get(0).position();
        switch (item.type()) {
            case "register", "recall": {
                Set<String> targets=new HashSet<>();
                for (Assessment.Item point : group) targets.add(ExamProtocol.normal(point.reference()));
                Set<String> heard=new HashSet<>();
                String remaining=words;
                while(!remaining.isEmpty()) {
                    List<String> matches=new ArrayList<>();
                    for (String target:targets)
                        if (remaining.equals(target) || remaining.startsWith(target+" ")) matches.add(target);
                    // A correction, unfamiliar word, or overlapping target needs an examiner.
                    if (matches.size()!=1) return null;
                    String target=matches.get(0);
                    heard.add(target);
                    remaining=remaining.substring(target.length()).trim();
                    if (remaining.equals("po") && !targets.contains("po")) break;
                    if (remaining.startsWith("and ") && !targets.contains("and")) remaining=remaining.substring(4);
                    else if (remaining.startsWith("at ") && !targets.contains("at")) remaining=remaining.substring(3);
                }
                return heard.contains(expected) ? 1 : 0;
            }
            case "subtract": {
                if (!words.matches("\\d{1,3}( \\d{1,3}){4}")) return null;
                // The forms differ on credit after an earlier error. Leave that sequence to the examiner.
                String[] numbers=words.split(" ");
                for (int i=0;i<index;i++) if (!numbers[i].equals(group.get(i).reference())) return null;
                return numbers[index].equals(expected) ? 1 : 0;
            }
            case "spell": {
                if (!words.matches("\\p{L}{5}|\\p{L}( \\p{L}){4}")) return null;
                String letters=words.replace(" ","");
                return letters.substring(index,index+1).equals(expected) ? 1 : 0;
            }
            default:
                Integer localized=PhilippineOrientation.suggestion(item.type(),item.reference(),answer);
                if(localized!=null) return localized;
                if (words.equals(expected)) return 1;
                if (item.type().equals("date") && words.matches("[0-9]{1,2}") && Integer.parseInt(words)>=1
                        && Integer.parseInt(words)<=31) return Integer.parseInt(words)==Integer.parseInt(expected) ? 1 : 0;
                return null;
        }
    }
    private ExamSuggestions() {}
}
