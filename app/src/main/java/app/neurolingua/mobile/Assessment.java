package app.neurolingua.mobile;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

record Assessment(long id, LocalDate day, String status, List<Item> items, Visit visit) {
    record Visit(boolean home, boolean filipino, boolean spelling, int trials, boolean learned,
                 boolean handedOver, boolean welcomed, boolean promptPresented, boolean examinerReads) {}
    Assessment(long id, LocalDate day, String status, List<Item> items) {
        this(id, day, status, items, null);
    }
    boolean full() { return visit != null; }
    record Item(int position, String prompt, String reference, String answer,
                String source, boolean confirmed, Integer mark, String interpretation, Integer suggestion, String criterion) {
        Item(int position, String prompt, String reference, String answer, String source, boolean confirmed, Integer mark) {
            this(position, prompt, reference, answer, source, confirmed, mark, "", null, "");
        }
        String type() { return criterion.isEmpty() ? new String[]{"weekday", "month", "year"}[position] : criterion; }
    }

    String displayDate() {
        return day.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH));
    }

    int score() {
        if (!AssessmentStore.SCORED.equals(status)) throw new IllegalStateException("Score pending");
        int points = 0;
        for (Item item : items) points += item.mark();
        return points;
    }

    Item currentItem() {
        for (Item item : items) {
            if (!item.confirmed()) return item;
        }
        return null;
    }
}
