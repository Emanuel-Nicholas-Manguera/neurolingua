package app.neurolingua.mobile;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

record Assessment(long id, LocalDate day, String status, List<Item> items, boolean phoneOrientation) {
    Assessment(long id, LocalDate day, String status, List<Item> items) {
        this(id, day, status, items, false);
    }

    String key(int position) {
        if (phoneOrientation && position < AssessmentProtocol.ORIENTATION.size()) {
            return AssessmentProtocol.ORIENTATION.get(position).key();
        }
        return AssessmentProtocol.prompts(day).get(position).key();
    }

    record Item(int position, String section, String inputType, String prompt, String reference,
                String answer, String source, boolean confirmed, int maxPoints, Integer mark) { }

    String displayDate() {
        return day.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH));
    }

    int score() {
        if (!AssessmentStore.SCORED.equals(status)) throw new IllegalStateException("Score pending");
        int points = 0;
        for (Item item : items) points += item.mark();
        return points;
    }

    int totalPoints() {
        int points = 0;
        for (Item item : items) points += item.maxPoints();
        return points;
    }

    Item currentItem() {
        for (Item item : items) {
            if (!item.confirmed()) return item;
        }
        return null;
    }
}
