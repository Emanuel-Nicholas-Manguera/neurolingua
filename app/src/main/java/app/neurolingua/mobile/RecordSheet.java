package app.neurolingua.mobile;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import java.util.function.BooleanSupplier;

final class RecordSheet {
    static DetailSheet create(Activity activity, AssessmentStore store, Assessment session,
                              Runnable onScored, BooleanSupplier canReview) {
        boolean reviewing = AssessmentStore.PENDING.equals(session.status());
        String title = activity.getString(reviewing ? R.string.review_test : R.string.test_record);
        DetailSheet sheet = new DetailSheet(activity, title, session.displayDate());
        if (reviewing) {
            sheet.add(sheet.text(activity.getString(R.string.mark_instructions), 16, R.attr.paletteText), 12);
        } else {
            int possible = session.totalPoints();
            String result = activity.getResources().getQuantityString(R.plurals.points, possible, session.score(), possible);
            sheet.add(sheet.text(result, 25, R.attr.paletteAccent), 10);
            boolean selfMode = session.items().stream()
                    .anyMatch(item -> item.source().startsWith("self-"));
            if (selfMode) {
                sheet.add(sheet.text("Self-administered assessment", 16, R.attr.paletteMuted), 6);
            }
        }
        Button save = sheet.button(activity.getString(R.string.save_score), true);
        for (Assessment.Item item : session.items()) {
            sheet.divider();
            TextView prompt = sheet.text(item.prompt(), 17, R.attr.paletteText);
            prompt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            sheet.add(prompt, 10);
            sheet.add(sheet.text(activity.getString(R.string.recorded_answer, item.answer()), 16, R.attr.paletteText), 5);
            if (reviewing) {
                sheet.add(sheet.text(activity.getString(R.string.reference_answer, item.reference().isEmpty() ? "Location unavailable at visit start" : item.reference()), 14, R.attr.paletteMuted), 4);
                RadioGroup group = new RadioGroup(activity);
                group.setOrientation(LinearLayout.HORIZONTAL);
                for (int points = 0; points <= item.maxPoints(); points++) {
                    String label = item.maxPoints() == 1
                            ? activity.getString(points == 1 ? R.string.correct : R.string.incorrect)
                            : activity.getString(R.string.item_score_option, points, item.maxPoints());
                    RadioButton choice = option(sheet, group, label);
                    choice.setTag(points);
                    if (item.mark() != null && item.mark() == points) group.check(choice.getId());
                }
                group.setOnCheckedChangeListener((buttons, checked) -> {
                    View selected = buttons.findViewById(checked);
                    if (selected == null) return;
                    if (!canReview.getAsBoolean()) {
                        group.setEnabled(false);
                        save.setEnabled(false);
                        showReviewPermissionDenied(activity);
                        return;
                    }
                    store.setReviewMark(session.id(), item.position(), (int) selected.getTag());
                    enableWhenComplete(save, store.get(session.id()));
                });
                sheet.add(group, 2);
            } else {
                sheet.add(sheet.text(activity.getString(R.string.awarded_points,
                        item.mark(), item.maxPoints()), 15, R.attr.paletteAccent), 3);
                if (item.source().startsWith("self-")) {
                    sheet.add(sheet.text("Digital self-response · " + item.source(), 13, R.attr.paletteMuted), 3);
                }
            }
        }
        if (reviewing) {
            enableWhenComplete(save, session);
            save.setOnClickListener(v -> {
                if (!canReview.getAsBoolean()) {
                    showReviewPermissionDenied(activity);
                    return;
                }
                if (store.finalizeScore(session.id())) {
                    sheet.dialog.dismiss();
                    onScored.run();
                }
            });
            sheet.add(save, 16);
        }
        return sheet;
    }

    private static void showReviewPermissionDenied(Activity activity) {
        new android.app.AlertDialog.Builder(activity).setMessage(R.string.pending_review_permission)
                .setPositiveButton(R.string.close, null).show();
    }

    private static RadioButton option(DetailSheet sheet, RadioGroup group, String label) {
        RadioButton choice = new RadioButton(sheet.activity);
        choice.setId(View.generateViewId());
        choice.setText(label);
        choice.setMinHeight(sheet.dp(48));
        group.addView(choice, new RadioGroup.LayoutParams(0, -2, 1));
        return choice;
    }

    private static void enableWhenComplete(Button save, Assessment session) {
        boolean complete = session.items().stream().allMatch(item -> item.mark() != null);
        save.setEnabled(complete);
        save.setAlpha(complete ? 1f : .55f);
    }
}
