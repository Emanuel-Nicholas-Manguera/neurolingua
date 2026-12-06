package app.neurolingua.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.TextView;

final class ExamSetup {
    record Options(boolean filipino,boolean spelling,boolean examinerReads) {}
    private final DetailSheet sheet;
    private final Spinner language,attention,delivery;
    private static SharedPreferences prefs(Context context) {return context.getSharedPreferences("visit_options",Context.MODE_PRIVATE);}
    static Options saved(Context context) {
        SharedPreferences p=prefs(context);
        return new Options(p.getBoolean("filipino",false),p.getBoolean("spelling",false),p.getBoolean("examinerReads",false));
    }

    ExamSetup(MainActivity activity,Bundle draft) {
        sheet=new DetailSheet(activity,"Visit options","For your next 30-point visit");
        Options options=saved(activity);
        language=choice("Neo’s guidance","English","Filipino");
        attention=choice("Attention task","Serial subtraction","Spell WORLD backwards");
        delivery=choice("Who gives the instructions?","Neo","Examiner");
        language.setSelection((draft==null ? options.filipino() : draft.getBoolean("filipino")) ? 1 : 0);
        attention.setSelection((draft==null ? options.spelling() : draft.getBoolean("spelling")) ? 1 : 0);
        delivery.setSelection((draft==null ? options.examinerReads() : draft.getBoolean("examinerReads")) ? 1 : 0);
        sheet.add(sheet.text("The visit uses Philippine time and your phone’s location. If a place is uncertain, the examiner reviews that answer.",14,R.attr.paletteMuted),12);
        Button save=sheet.button("Save options",true);
        sheet.add(save,12);
        save.setOnClickListener(v->{
            prefs(activity).edit().putBoolean("filipino",language.getSelectedItemPosition()==1)
                    .putBoolean("spelling",attention.getSelectedItemPosition()==1)
                    .putBoolean("examinerReads",delivery.getSelectedItemPosition()==1).apply();
            sheet.dialog.dismiss();
        });
        TextView credit=sheet.text("Venue maps © OpenStreetMap contributors · Map credits",13,R.attr.paletteMuted);
        credit.setOnClickListener(v->new android.app.AlertDialog.Builder(activity).setTitle("Map credits")
                .setMessage("Philippine boundaries: Faeldon’s Philippine Administrative Boundaries, PSGC 3Q 2026 (MIT). Congressional districts: DPWH / NAMRIA. Landmark footprints: © OpenStreetMap contributors, openstreetmap.org/copyright (ODbL 1.0).")
                .setPositiveButton("Close",null).show());
        sheet.add(credit,14);
    }
    private Spinner choice(String label,String... options) {
        sheet.add(sheet.text(label,16,R.attr.paletteText),10);
        Spinner spinner=new Spinner(sheet.activity);
        spinner.setContentDescription(label);
        spinner.setAdapter(new ArrayAdapter<>(sheet.activity,android.R.layout.simple_spinner_dropdown_item,options));
        spinner.setMinimumHeight(sheet.dp(48));
        sheet.add(spinner,0);
        return spinner;
    }
    Bundle draft() {
        Bundle out=new Bundle();
        out.putBoolean("filipino",language.getSelectedItemPosition()==1);
        out.putBoolean("spelling",attention.getSelectedItemPosition()==1);
        out.putBoolean("examinerReads",delivery.getSelectedItemPosition()==1);
        return out;
    }
    void show(Runnable dismissed) {sheet.dialog.setOnDismissListener(d->dismissed.run());sheet.show();}
    void close() {sheet.dialog.dismiss();}
}
