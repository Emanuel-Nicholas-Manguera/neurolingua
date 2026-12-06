package app.neurolingua.mobile;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

final class RecordSheet {
    static DetailSheet create(Activity activity, AssessmentStore store, Assessment session, Runnable onScored) {
        boolean reviewing = AssessmentStore.PENDING.equals(session.status());
        String title = activity.getString(reviewing ? R.string.review_test : R.string.test_record);
        DetailSheet sheet = new DetailSheet(activity, title, session.displayDate());
        if (session.full()) {
            Assessment.Visit visit=session.visit();
            String form=store.full.isPhilippine(session.id()) ? "Philippine research adaptation" : (visit.home()?"Home":"Facility")+" form";
            sheet.add(sheet.text(form+" · "+(visit.filipino()?"Filipino":"English")
                    +" guidance · "+(visit.spelling()?"Spelling":"Subtraction")+" · "+(visit.trials()<0 ? "Registration unassessed" : visit.trials()+" registration trial(s)"),14,R.attr.paletteMuted),6);
            if (!reviewing) {
                int spoken=0;
                for (int i=0;i<24;i++) spoken+=session.items().get(i).mark();
                sheet.add(sheet.text("Spoken "+spoken+"/24 · Observed "+(session.score()-spoken)+"/6",17,R.attr.paletteText),8);
            } else if (session.items().stream().anyMatch(i->i.source().equals("unassessed"))) {
                sheet.add(sheet.text("Incomplete visit. At least one task could not be assessed. A total out of 30 is unavailable.",16,R.attr.paletteText),8);
            }
        }
        if (reviewing) {
            sheet.add(sheet.text(activity.getString(R.string.mark_instructions), 16, R.attr.paletteText), 12);
        } else {
            int possible = session.items().size();
            String result = activity.getResources().getQuantityString(R.plurals.points, possible, session.score(), possible);
            sheet.add(sheet.text(result, 25, R.attr.paletteAccent), 10);
        }
        Button save = sheet.button(activity.getString(R.string.save_score), true);
        if (reviewing && session.full()) {
            Button apply=sheet.button("Apply available suggestions",false);
            sheet.add(apply,8);
            apply.setOnClickListener(v->{
                store.acceptSuggestions(session.id());
                Assessment updated=store.get(session.id());
                for (Assessment.Item item:updated.items()) {
                    RadioGroup group=sheet.body.findViewWithTag("mark-"+item.position());
                    if (group!=null && item.mark()!=null && group.getCheckedRadioButtonId()==-1)
                        group.check(group.getChildAt(item.mark()==1 ? 0 : 1).getId());
                }
                enableWhenComplete(save,updated);
            });
        }
        for (Assessment.Item item : session.items()) {
            sheet.divider();
            if (session.full() && (item.position()==0 || !ExamProtocol.section(item.position()).equals(ExamProtocol.section(item.position()-1)))) {
                sheet.add(sheet.text(ExamProtocol.section(item.position()),20,R.attr.paletteAccent),8);
            }
            TextView prompt = sheet.text(item.prompt(), 17, R.attr.paletteText);
            prompt.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            sheet.add(prompt, 10);
            sheet.add(sheet.text(activity.getString(R.string.recorded_answer, item.answer()), 16, R.attr.paletteText), 5);
            if (reviewing && item.source().equals("unassessed")) {
                sheet.add(sheet.text("Unassessed · no mark",15,R.attr.paletteMuted),4);
            } else if (reviewing) {
                String reference=item.reference().isEmpty() && PhilippineOrientation.placeKey(item.type())
                        ? "Phone could not verify this place. The examiner can review the answer."
                        : activity.getString(R.string.reference_answer,item.reference());
                sheet.add(sheet.text(reference, 14, R.attr.paletteMuted), 4);
                TextView suggestion = sheet.text("", 15, R.attr.paletteText);
                suggestion.setTag("suggestion-" + item.position());
                sheet.add(suggestion, 4);
                Button retry = sheet.button("Retry suggestion", false);
                retry.setTag("retry-" + item.position());
                retry.setOnClickListener(v -> {
                    suggestion.setText("Requesting a suggestion…");
                    ((MainActivity) activity).requestSuggestion(session.id(), item);
                });
                sheet.add(retry, 3);
                RadioGroup group = new RadioGroup(activity);
                group.setTag("mark-"+item.position());
                group.setOrientation(LinearLayout.HORIZONTAL);
                RadioButton correct = option(sheet, group, R.string.correct);
                RadioButton incorrect = option(sheet, group, R.string.incorrect);
                if (item.mark() != null) group.check(item.mark() == 1 ? correct.getId() : incorrect.getId());
                group.setOnCheckedChangeListener((buttons, checked) -> {
                    store.setReviewMark(session.id(), item.position(), checked == correct.getId() ? 1 : 0);
                    enableWhenComplete(save, store.get(session.id()));
                    refreshSuggestions(sheet, store.get(session.id()));
                });
                sheet.add(group, 2);
            } else {
                int outcome = item.mark() == 1 ? R.string.awarded : R.string.missed;
                sheet.add(sheet.text(activity.getString(outcome), 15, R.attr.paletteAccent), 3);
            }
        }
        if (reviewing) {
            refreshSuggestions(sheet, session);
            enableWhenComplete(save, session);
            save.setOnClickListener(v -> {
                if (store.finalizeScore(session.id())) {
                    sheet.dialog.dismiss();
                    onScored.run();
                }
            });
            sheet.add(save, 16);
        }
        return sheet;
    }

    static void refreshSuggestions(DetailSheet sheet, Assessment session) {
        for (Assessment.Item item : session.items()) {
            TextView label = sheet.body.findViewWithTag("suggestion-" + item.position());
            if (label == null) continue;
            label.setText(item.source().equals("observed") ? "Marked by the observer." : item.suggestion() == null ? "Examiner review needed."
                    : "Neo suggests " + item.suggestion() + "/1 (" + item.interpretation() + ").");
            View retry = sheet.body.findViewWithTag("retry-" + item.position());
            retry.setVisibility(ExamProtocol.modelType(item.type()) && item.suggestion() == null && item.mark() == null ? View.VISIBLE : View.GONE);
        }
    }

    private static RadioButton option(DetailSheet sheet, RadioGroup group, int label) {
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
