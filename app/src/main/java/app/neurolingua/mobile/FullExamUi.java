package app.neurolingua.mobile;

import android.app.AlertDialog;
import android.view.View;
import android.widget.*;
import java.util.Arrays;

final class FullExamUi {
    private final MainActivity app;
    private final AssessmentStore store;
    private final MariaVoice voice;
    private String mounted="";
    private LinearLayout panel;
    private TextView prompt, section, progress;
    private boolean fil;
    private long speechVisit;
    private MariaLanguage inputLanguage;
    private AlertDialog dialog;

    FullExamUi(MainActivity app, AssessmentStore store, MariaVoice voice) {
        this.app=app; this.store=store; this.voice=voice;
    }
    void reset() {
        mounted="";
        if (dialog!=null) { dialog.dismiss(); dialog=null; }
    }
    private String t(String en,String tl) { return fil ? tl : en; }
    private TextView label(String text) {
        TextView view=new TextView(app);
        view.setText(text); view.setTextSize(16);
        view.setTextColor(ThemeColors.get(app,R.attr.paletteText));
        int pad=(int)(8*app.getResources().getDisplayMetrics().density);
        view.setPadding(0,pad,0,pad);
        panel.addView(view);
        return view;
    }
    private Button action(String title,Runnable clicked) {
        return action(panel,title,clicked,panel.getChildCount()==0);
    }
    private Button action(LinearLayout parent,String title,Runnable clicked,boolean primary) {
        Button button=styledButton(title,primary);
        button.setOnClickListener(v->clicked.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=Math.round(6*app.getResources().getDisplayMetrics().density);
        parent.addView(button,lp);
        return button;
    }
    private Button styledButton(String title,boolean primary) {
        Button button=new Button(app);
        button.setText(title);button.setAllCaps(false);button.setLetterSpacing(0);button.setTextSize(16);
        button.setMinHeight(Math.round(48*app.getResources().getDisplayMetrics().density));
        button.setTextColor(ThemeColors.get(app,primary?R.attr.paletteOnAccent:R.attr.paletteAccent));
        button.setBackground(ThemeColors.background(app,primary?R.drawable.button_primary:R.drawable.button_outline));
        return button;
    }
    private void refresh() { app.showExam(); }
    private void setStandard(boolean visible) {
        int state=visible ? View.VISIBLE : View.GONE;
        for(int id:new int[]{R.id.turn_hint,R.id.turn_status,R.id.primary_action,R.id.exam_voice_controls,R.id.exam_spiral})
            app.findViewById(id).setVisibility(state);
        for(int id:new int[]{R.id.transcript,R.id.secondary_action,R.id.replay_answer}) app.findViewById(id).setVisibility(View.GONE);
    }
    private boolean mount(Assessment s,String stage,boolean standard) {
        String key=s.id()+"/"+stage;
        if (key.equals(mounted)) return false;
        app.screen("exam",R.layout.screen_exam);
        mounted=key;
        panel=app.findViewById(R.id.exam_panel);
        prompt=app.findViewById(R.id.prompt);
        section=app.findViewById(R.id.exam_section);
        progress=app.findViewById(R.id.question_number);
        setStandard(standard);
        app.findViewById(R.id.home).setOnClickListener(v->app.showHome());
        return true;
    }
    void show(Assessment s) {
        fil=s.visit().filipino();
        if (speechVisit!=s.id()) { speechVisit=s.id();inputLanguage=fil ? MariaLanguage.FIL : MariaLanguage.EN; }
        Assessment.Item item=s.currentItem();
        if (item==null) {
            if (mount(s,"finished",false)) {
                section.setText(t("Visit saved","Naitala ang pagsusuri"));
                prompt.setText(ExamProtocol.Cue.FINISH.text(fil));
                progress.setText("30 / 30 " + t("criteria recorded","pamantayang naitala"));
                if (s.items().stream().anyMatch(point->point.source().equals("unassessed")))
                    label(t("One or more tasks could not be assessed. No complete score is available.","May gawaing hindi nasuri. Walang kabuuang marka para sa pagsusuring ito."));
                action(t("Back to Home","Bumalik sa Home"),app::showHome);
                voice.speakCue(ExamProtocol.Cue.FINISH,fil,false,true);
            }
            return;
        }
        int pos=item.position();
        if (!s.visit().welcomed()) {
            if (mount(s,"welcome",false)) {
                section.setText(t("Before we begin","Bago magsimula"));
                progress.setText(t("Guided visit","May kasamang tagasuri"));
                prompt.setText(ExamProtocol.Cue.WELCOME.text(fil));
                action(t("I’m ready","Handa na ako"),()->{store.full.welcome(s.id());refresh();});
                action(t("Take a break","Magpahinga muna"),()->pause(s));
                voice.speakCue(ExamProtocol.Cue.WELCOME,fil,false,true);
            }
        } else if (pos==13 && s.visit().trials()==0) {
            if (mount(s,"training",false)) learning(s);
        } else if (pos==18 && (s.visit().trials()<0 || (!s.visit().home() && !s.visit().learned()))) {
            if (mount(s,"recall-unavailable",false)) {
                section.setText("Examiner · delayed recall"); progress.setText("13 / 16");
                prompt.setText("Recall could not be assessed");
                label("The three words were not administered or were not acquired under the facility protocol. The visit will retain the observations and have no complete total.");
                action("Record as unassessed",()->{store.full.confirm(s.id(),pos,"Registration words not acquired","unassessed");refresh();});
            }
        } else if (pos>=24) {
            if (!s.visit().handedOver()) {
                if (mount(s,"handoff",false)) {
                    section.setText(t("Spoken tasks complete","Tapos na ang pagsagot")); progress.setText("16 / 16");
                    prompt.setText(ExamProtocol.Cue.HANDOFF.text(fil));
                    action(t("I am the examiner","Ako ang tagasuri"),()->{store.full.handOver(s.id());refresh();});
                    voice.speakCue(ExamProtocol.Cue.HANDOFF,fil,false,true);
                }
            } else if (mount(s,"observe"+pos,false)) observer(s,pos);
        } else {
            boolean needsStimulus=pos==10 || (pos==13 && s.visit().spelling()) || pos==21 || pos==22 || pos==23;
            if (needsStimulus && !s.visit().promptPresented()) {
                if (mount(s,"stimulus"+pos,false)) stimulus(s,item);
                return;
            }
            spoken(s,item,needsStimulus);
        }
    }
    private void stimulus(Assessment s,Assessment.Item item) {
        int pos=item.position();
        section.setText("Examiner · " + ExamProtocol.section(pos)); progress.setText(ExamProtocol.turn(pos)+" / 16");
        prompt.setText("Prepare the next task"); String material=item.reference(),instruction;
        if (pos==10) {
            material=String.join(" · ",s.items().get(10).reference(),s.items().get(11).reference(),s.items().get(12).reference());
            instruction="Say the three words about one second apart. Record the first response before any learning trials.";
        } else if (pos==13) {
            StringBuilder reverse=new StringBuilder();
            for(int i=13;i<18;i++) reverse.append(s.items().get(i).reference());
            material=reverse.reverse().toString();
            instruction="Give the spelling word from the selected form.";
        } else if (pos==23) instruction="Say the exact phrase once. The participant has one trial.";
        else instruction="Show this object without saying or displaying its name to the participant.";
        label(instruction);
        String reference=material;
        action("Show examiner’s material privately",()->message("Examiner only",reference));
        label("Tap the button below before presenting the material. The reference will stay off the participant screen.");
        action("Open participant screen",()->{store.full.presented(s.id(),pos);refresh();});
    }
    private void learning(Assessment s) {
        section.setText("Examiner · registration"); progress.setText("11 / 16");
        prompt.setText("Record learning trials");
        label("The first response is saved. On the facility form, repeat the words orally until all three are learned or six trials have been attempted. On the home form, follow its instructions. Count the first trial.");
        Spinner trials=new Spinner(app);
        String[] options={"Select trial count","1","2","3","4","5","6"};
        trials.setAdapter(new ArrayAdapter<>(app,android.R.layout.simple_spinner_dropdown_item,options));
        panel.addView(trials);
        RadioGroup learned=new RadioGroup(app);
        RadioButton yes=option(learned,"All three learned"), no=option(learned,"Not all learned");
        panel.addView(learned);
        action("Continue to attention",()->{
            int n=trials.getSelectedItemPosition();
            if (n==0 || learned.getCheckedRadioButtonId()==-1) { message("Examiner","Select the trial count and the learning outcome.");return; }
            store.full.registration(s.id(),n,yes.isChecked());refresh();
        });
    }
    private void spoken(Assessment s,Assessment.Item item,boolean examinerStimulus) {
        int pos=item.position();
        ExamProtocol.Cue cue=s.visit().examinerReads() ? ExamProtocol.Cue.LISTEN : ExamProtocol.cue(item.type());
        if (mount(s,"speak"+pos+item.type(),true)) {
            section.setText(ExamProtocol.section(pos));
            app.showProgress(ExamProtocol.turn(pos),16);
            prompt.setText(cue.text(fil));
            voice.bindAssessment((words,keep)->{
                Runnable accept=()->app.reviewReplacement(store.get(s.id()).items().get(pos).answer(),words,accepted->{
                    keep.accept(true);store.saveDraft(s.id(),pos,accepted,"spoken");refresh();
                    voice.speakCue(ExamProtocol.Cue.CHECK,fil,false,false);
                },()->keep.accept(false));
                ExamProtocol.Request request=ExamProtocol.control(words);
                if(request==null) { accept.run();return; }
                dialog=new AlertDialog.Builder(app).setTitle(t("A request for Neo?","May hiling para kay Neo?"))
                        .setMessage(words).setNegativeButton(t("Use as answer","Gamitin bilang sagot"),(d,w)->accept.run())
                        .setPositiveButton(t("Respond to request","Tugunan ang hiling"),(d,w)->{
                            keep.accept(false);
                            switch(request) {
                                case PAUSE -> pause(s);
                                case HELP -> guidance();
                                case REPEAT -> repeatRequest(s,item);
                            }
                        }).setOnCancelListener(d->keep.accept(false)).show();
            },inputLanguage,language->inputLanguage=language,item.type());
            boolean firstPresentation=!s.visit().promptPresented();
            if (firstPresentation && !app.waitingForLocationPermission()) store.full.presented(s.id(),pos);
            if (!app.waitingForLocationPermission() && item.answer().isEmpty() && (firstPresentation || examinerStimulus))
                voice.speakCue(cue,fil,!examinerStimulus && !s.visit().examinerReads(),!examinerStimulus);
            if (examinerStimulus || s.visit().examinerReads()) {
                CheckBox handsFree=app.findViewById(R.id.voice_hands_free);
                handsFree.setVisibility(View.GONE);
            }
            LinearLayout extras=app.findViewById(R.id.exam_extra_actions);
            action(extras,t("Take a break","Magpahinga muna"),()->pause(s),false);
            action(extras,t("How do I answer?","Paano ako sasagot?"),this::guidance,false);
            action(extras,t("Examiner options","Para sa tagasuri"),()->options(store.get(s.id())),false);
        }
        app.renderAnswer(s,item);
        boolean firstTrialSaved=(pos==10 || pos==23) && !item.answer().isEmpty();
        voice.lockCapture(firstTrialSaved);
        if (firstTrialSaved) ((Button)app.findViewById(R.id.secondary_action)).setText(t("Correct transcript","Iwasto ang pagkakasulat"));
        ((TextView)app.findViewById(R.id.turn_hint)).setText(item.answer().isEmpty()
                ? t("Take your time. Tap Speak when you are ready, or enter the response below.","Walang pagmamadali. Pindutin ang Speak kapag handa na, o i-type ang sagot.")
                : firstTrialSaved ? t("First response saved. The examiner can correct its transcription.","Naitala na ang unang sagot. Maaaring iwasto ng tagasuri ang pagkakasulat.")
                : !voice.alternativeFor(item.answer()).isEmpty() ? t("Replay the answer. A second possible transcript is available in Examiner options.",
                        "Pakinggan muli ang sagot. May isa pang posibleng pagkakasulat sa Para sa tagasuri.")
                : reviewable(item) ? t("Use Examiner options to replay and correct the words before continuing.",
                        "Sa Para sa tagasuri, pakinggan muli at iwasto ang pagkakasulat bago magpatuloy.")
                : t("Check the transcript against what was actually said.","Tingnan kung tama ang pagkakasulat sa sinabi."));
    }
    void confirmed(Assessment s,Assessment.Item item) {
        store.full.confirm(s.id(),item.position(),item.answer(),item.source());
        if (ExamProtocol.modelType(item.type()) && store.get(s.id()).items().get(item.position()).suggestion()==null)
            app.requestSuggestion(s.id(),item);
        refresh();
    }
    private void repeatRequest(Assessment s,Assessment.Item item) {
        int pos=item.position();
        if (s.visit().examinerReads() || pos>=10) {
            voice.speakCue(ExamProtocol.Cue.HELP,fil,false,false);
            message(t("Examiner assistance","Tulong ng tagasuri"),t("The examiner will check the form before repeating an instruction. The current response is still open.",
                    "Titingnan muna ng tagasuri ang panuto bago ito ulitin. Maaari pa ring sumagot."));
            return;
        }
        dialog=new AlertDialog.Builder(app).setTitle(t("Examiner","Tagasuri"))
                .setMessage(t("Does your form allow this orientation question to be repeated?","Pinapayagan ba ng inyong form na ulitin ang tanong na ito?"))
                .setNegativeButton(t("Continue","Magpatuloy"),null).setPositiveButton(t("Repeat instruction","Ulitin ang panuto"),
                        (d,w)->voice.speakCue(ExamProtocol.cue(item.type()),fil,true,true)).show();
    }
    private void guidance() {
        voice.speakCue(ExamProtocol.Cue.HELP,fil,false,false);
        message(t("Neo","Neo"),ExamProtocol.Cue.HELP.text(fil));
    }
    boolean paused() {return mounted.endsWith("/paused");}
    void pause(Assessment s) {
        fil=s.visit().filipino();
        mount(s,"paused",false);
        section.setText(t("Paused","Nakapahinga")); progress.setText("");
        prompt.setText(ExamProtocol.Cue.PAUSE.text(fil));
        action(t("Continue","Magpatuloy"),this::refresh);
        action(t("Save and return Home","I-save at bumalik sa Home"),app::showHome);
        voice.speakCue(ExamProtocol.Cue.PAUSE,fil,false,true);
    }
    private boolean reviewable(Assessment.Item item) {
        return (item.type().equals("daypart") || item.type().equals("phregion")) && voice.hasRecordingFor(item.answer());
    }
    private void options(Assessment s) {
        Assessment.Item item=s.currentItem();
        if (item==null) return;
        String other=voice.alternativeFor(item.answer());
        String[] options=item.position()==13 && !s.visit().spelling()
                ? new String[]{"Participant gave no answer","Could not administer this task","Use the spelling alternative"}
                : new String[]{"Participant gave no answer","Could not administer this task"};
        int reviewIndex=options.length;
        String[] entries=options;
        if (reviewable(item)) {
            entries=Arrays.copyOf(options,reviewIndex+1);
            entries[reviewIndex]=t("Review spoken answer","Suriin ang sinabing sagot");
        }
        dialog=new AlertDialog.Builder(app).setTitle(t("Examiner options","Para sa tagasuri")).setItems(entries,(d,index)->{
            if(index==reviewIndex) { reviewTranscript(s,item,other);return; }
            if(index==2) { alternate(s);return; }
            boolean noAnswer=index==0;
            String detail=noAnswer ? "Confirm only if the task was administered and the participant gave no response." :
                    "This task will remain unassessed. A complete 30-point result will be unavailable.";
            dialog=new AlertDialog.Builder(app).setTitle(options[index]).setMessage(detail).setNegativeButton("Cancel",null)
                    .setPositiveButton("Confirm",(d2,w)->{
                        store.full.confirm(s.id(),item.position(),options[index],noAnswer?"no-response":"unassessed");refresh();
                    }).show();
        }).show();
    }
    private void reviewTranscript(Assessment s,Assessment.Item item,String other) {
        String draft=item.answer();
        LinearLayout fields=new LinearLayout(app);
        fields.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(24*app.getResources().getDisplayMetrics().density);
        fields.setPadding(pad,0,pad,0);
        EditText wording=new EditText(app);
        ThemeColors.styleInput(wording);
        wording.setSingleLine(true);
        wording.setContentDescription(t("Transcript from recording","Nakasulat na sagot mula sa rekording"));
        wording.setText(draft);wording.setSelection(draft.length());
        fields.addView(wording);
        if (!other.isEmpty()) {
            Button alternative=styledButton(t("Other possible transcript","Ibang posibleng pagkakasulat")+" · "+other,false);
            alternative.setOnClickListener(v->{wording.setText(other);wording.setSelection(other.length());});
            fields.addView(alternative);
        }
        AlertDialog compare=new AlertDialog.Builder(app)
                .setTitle(t("Review spoken answer","Suriin ang sinabing sagot"))
                .setMessage(t("Replay the recording and enter the words you hear.","Pakinggan muli ang rekording at isulat ang mga salitang narinig."))
                .setView(fields)
                .setNeutralButton(t("Replay","Pakinggan"),null)
                .setNegativeButton(t("Keep current","Panatilihin"),null)
                .setPositiveButton(t("Save transcript","I-save ang pagkakasulat"),null).create();
        dialog=compare;
        compare.show();
        compare.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->voice.replayAnswer());
        compare.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String edited=wording.getText().toString().trim();
            if(edited.isEmpty()) {wording.setError(app.getString(R.string.enter_answer));return;}
            Assessment.Item current=store.get(s.id()).currentItem();
            if(current!=null && current.position()==item.position() && draft.equals(current.answer())
                    && voice.hasRecordingFor(draft) && !edited.equals(draft)) {
                voice.reviewWording(draft,edited);
                store.saveDraft(s.id(),item.position(),edited,"spoken-reviewed");
            }
            compare.dismiss();
            refresh();
        });
    }
    private void alternate(Assessment s) {
        if(store.full.isPhilippine(s.id())) {
            dialog=new AlertDialog.Builder(app).setTitle("Use the spelling alternative?")
                    .setMessage("The spelling task replaces the five subtraction marks for this visit.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Use spelling",(d,w)->{
                        if(store.full.useSpelling(s.id(),"WORLD")) refresh();
                    }).show();
            return;
        }
        EditText word=new EditText(app);word.setSingleLine();word.setHint("Five-letter word from your form");
        AlertDialog ask=new AlertDialog.Builder(app).setTitle("Use spelling instead of subtraction?")
                .setMessage("The spelling task replaces the five subtraction marks and any unconfirmed subtraction draft.")
                .setView(word).setNegativeButton("Cancel",null).setPositiveButton("Use spelling",null).create();
        dialog=ask; ask.show();
        ask.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!store.full.useSpelling(s.id(),word.getText().toString())) {word.setError("Enter the five-letter word from the form.");return;}
            ask.dismiss();refresh();
        });
    }
    private RadioButton option(RadioGroup group,String title) {
        RadioButton rb=new RadioButton(app); rb.setId(View.generateViewId()); rb.setText(title); group.addView(rb); return rb;
    }
    private void observer(Assessment s,int pos) {
        section.setText("Examiner · observed tasks"); progress.setText((pos==24 ? 1 : pos-25)+" / 4");
        String[] titles={"Three-step action","Reading and action","Sentence writing","Figure copying"};
        String[] guide={"Give the paper and administer the full command from your form once. Observe all three parts before marking them.",
                "Show the written card. Observe whether the participant performs its instruction. Keep the words on the card silent.",
                "Offer a pen and blank paper. Review the participant’s own sentence using your form.",
                "Present the form’s figure and blank paper. Examine the copy using the figure criteria for that form."};
        int index=pos==24 ? 0 : pos-26;
        prompt.setText(titles[index]); label(guide[index]);
        int[] marks=new int[pos==24 ? 3 : 1];Arrays.fill(marks,-2);
        Button next=styledButton(pos==29 ? "Finish visit" : "Save observation",true);
        next.setEnabled(false);next.setAlpha(.55f);
        for(int i=0;i<marks.length;i++) {
            int k=i; label(s.items().get(pos+i).prompt());
            RadioGroup group=new RadioGroup(app);
            RadioButton met=option(group,"Met"),unmet=option(group,"Unmet");option(group,"Could not observe");
            group.setOnCheckedChangeListener((g,id)->{
                marks[k]=id==met.getId()?1:id==unmet.getId()?0:-1;
                next.setEnabled(Arrays.stream(marks).noneMatch(m->m== -2));next.setAlpha(next.isEnabled()?1f:.55f);
            });
            panel.addView(group);
        }
        panel.addView(next);next.setOnClickListener(v->{store.full.observe(s.id(),pos,marks);refresh();});
    }
    private void message(String title,String text) {
        dialog=new AlertDialog.Builder(app).setTitle(title).setMessage(text).setPositiveButton("OK",null).show();
    }
}
