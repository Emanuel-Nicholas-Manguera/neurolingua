package app.neurolingua.mobile;

import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

final class ExamSetup {
    private final DetailSheet sheet;
    private final Map<String, EditText> fields=new LinkedHashMap<>();
    private final Spinner form, language, attention, delivery;

    ExamSetup(MainActivity activity, Bundle draft, boolean hasPilot, Consumer<ExamProtocol.Setup> start) {
        sheet=new DetailSheet(activity,"Prepare the visit","Examiner setup · 30 points");
        if (hasPilot) sheet.add(sheet.text("Your earlier three-point visit can be resumed after this visit.",15,R.attr.paletteText),8);
        sheet.add(sheet.text("Keep the phone with you while entering the answer key. Have the matching form, two objects, paper, pen, reading card and copying figure ready.",16,R.attr.paletteText),12);
        form=choice("Form and setting","Facility form","Home form");
        language=choice("Maria’s guidance","English","Filipino");
        delivery=choice("Who gives the scored instructions?","Maria’s research prompts","Examiner reads the exact form");
        attention=choice("Attention task","Serial subtraction","Backwards spelling");
        sheet.add(sheet.text("Use the materials and exact wording of your authorized version, including the Filipino form when administering in Filipino. Maria’s bilingual guidance is for this research prototype.",14,R.attr.paletteMuted),8);
        field("season","Season at this location");
        field("region","State or region");
        field("county","County or province");
        field("city","Town or city");
        field("site","Facility name or whose home");
        field("level","Floor or room");
        field("words","Three different memory words, separated by commas");
        field("word","Five-letter spelling word from the form");
        field("first","First object to show");
        field("second","Second object to show");
        field("phrase","Exact repetition phrase from the form");
        TextView error=sheet.text("",15,R.attr.paletteText);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        sheet.add(error,5);
        Button go=sheet.button("Begin visit",true);
        sheet.add(go,10);
        if (draft!=null) {
            form.setSelection(draft.getInt("form")); language.setSelection(draft.getInt("language"));
            attention.setSelection(draft.getInt("attention"));delivery.setSelection(draft.getInt("delivery"));
            fields.forEach((key,input)->input.setText(draft.getString(key,"")));
        }
        attention.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onNothingSelected(AdapterView<?> parent) {}
            public void onItemSelected(AdapterView<?> parent,View view,int index,long id) {
                fields.get("word").setVisibility(index==1 ? View.VISIBLE : View.GONE);
                ((View)fields.get("word").getTag()).setVisibility(index==1 ? View.VISIBLE : View.GONE);
            }
        });
        go.setOnClickListener(v->{
            ExamProtocol.Setup setup=new ExamProtocol.Setup(form.getSelectedItemPosition()==1,language.getSelectedItemPosition()==1,
                    attention.getSelectedItemPosition()==1,delivery.getSelectedItemPosition()==1,value("season"),value("region"),value("county"),value("city"),
                    value("site"),value("level"),value("words").split(",",-1),value("word"),value("first"),value("second"),value("phrase"));
            try { setup.validate(); } catch(IllegalArgumentException ex) { error.setText(ex.getMessage()); return; }
            sheet.dialog.dismiss();
            start.accept(setup);
        });
    }
    private Spinner choice(String label,String... options) {
        sheet.add(sheet.text(label,16,R.attr.paletteText),12);
        Spinner spinner=new Spinner(sheet.activity);
        spinner.setContentDescription(label);
        spinner.setAdapter(new ArrayAdapter<>(sheet.activity,android.R.layout.simple_spinner_dropdown_item,options));
        spinner.setMinimumHeight(sheet.dp(48));
        sheet.add(spinner,0);
        return spinner;
    }
    private void field(String key,String label) {
        TextView title=sheet.text(label,15,R.attr.paletteText);
        sheet.add(title,8);
        EditText input=new EditText(sheet.activity);
        ThemeColors.styleInput(input);
        input.setSingleLine();
        input.setId(View.generateViewId());
        input.setContentDescription(label);
        input.setTag(title);
        title.setLabelFor(input.getId());
        sheet.add(input,0);
        fields.put(key,input);
    }
    private String value(String key) { return fields.get(key).getText().toString().trim(); }
    Bundle draft() {
        Bundle saved=new Bundle();
        saved.putInt("form",form.getSelectedItemPosition()); saved.putInt("language",language.getSelectedItemPosition());
        saved.putInt("attention",attention.getSelectedItemPosition());saved.putInt("delivery",delivery.getSelectedItemPosition());
        fields.forEach((key,input)->saved.putString(key,input.getText().toString()));
        return saved;
    }
    void show(Runnable dismissed) {
        sheet.dialog.setOnDismissListener(d->dismissed.run());
        sheet.show();
    }
    void close() { sheet.dialog.dismiss(); }
}
