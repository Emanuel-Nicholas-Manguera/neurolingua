package app.neurolingua.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import java.time.ZonedDateTime;

public final class MainActivity extends Activity {
    private FrameLayout root;
    private AssessmentStore store;
    private MariaService maria;
    private MariaVoice voice;
    private FullExamUi fullExam;
    private ExamSetup setup;
    private VisitLocation visitLocation;
    private MariaChat chat;
    private final java.util.concurrent.ExecutorService requests = java.util.concurrent.Executors.newFixedThreadPool(2);
    private final java.util.HashSet<String> suggestionsInFlight = new java.util.HashSet<>();
    private String spokenItem = "";
    private long sessionId;
    private String page = "home";
    private AlertDialog editor;
    private AlertDialog replacement;
    private EditText answerInput;
    private DetailSheet detail;
    private MariaChat.Conversation conversation;
    private long detailId;
    CustomThemeUi customUi;
    private CustomColorDialog colorPicker;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        AppearanceMode.selected(base).applyTo(this);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorTheme selected = ColorTheme.selected(this);
        setTheme(selected.style);
        if (selected == ColorTheme.CUSTOM) {
            boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            customUi = new CustomThemeUi(this, new CustomPalette(ColorTheme.customColor(this), dark));
        }
        super.onCreate(savedInstanceState);
        if (customUi != null) customUi.window(getWindow());
        root = new FrameLayout(this);
        root.setBackgroundColor(ThemeColors.get(this, R.attr.paletteSurface));
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets space = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(space.left, space.top, space.right, space.bottom);
                return insets;
            });
        }
        setContentView(root);
        store = new AssessmentStore(this);
        maria = new MariaService(this);
        voice = new MariaVoice(this);
        fullExam = new FullExamUi(this,store,voice);
        visitLocation = new VisitLocation(this,store.full);
        visitLocation.permissionPending=savedInstanceState!=null && savedInstanceState.getBoolean("locationPermission");
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
        if (savedInstanceState != null) {
            sessionId = savedInstanceState.getLong("sessionId");
            page = savedInstanceState.getString("page", "home");
        }
        conversation = (MariaChat.Conversation) getLastNonConfigurationInstance();
        if (conversation == null) {
            conversation = new MariaChat.Conversation(savedInstanceState == null ? null : savedInstanceState.getBundle("conversation"));
        }
        if (savedInstanceState != null && savedInstanceState.getBoolean("helpOpen")) {
            // The previous Help sheet saved a single question and its unsent draft.
            page = "maria";
            String last = savedInstanceState.getString("lastQuestion", "");
            if (!last.isEmpty()) conversation.ask(last, store);
            conversation.draft = savedInstanceState.getString("helpDraft", "");
        }
        if ("maria".equals(page)) {
            openHelp();
        } else if ("settings".equals(page)) {
            showSettings();
            Bundle draft = savedInstanceState.getBundle("colorPicker");
            if (draft != null) openColorPicker(draft);
        } else if (!"home".equals(page) && store.get(sessionId) != null) {
            Assessment restored=store.get(sessionId);
            if (restored.full() && savedInstanceState!=null && savedInstanceState.getBoolean("fullPaused")) fullExam.pause(restored);
            else showExam();
            if (savedInstanceState != null && savedInstanceState.containsKey("editing")
                    && "exam".equals(page)) {
                editAnswer(store.get(sessionId).currentItem(), savedInstanceState.getString("editing"));
            }
        } else {
            showHome();
            if (savedInstanceState != null) {
                long recordId = savedInstanceState.getLong("detailId");
                if (recordId != 0) openRecord(recordId);
                Bundle draft=savedInstanceState.getBundle("examSetup");
                if (draft!=null) openSetup(draft);
            }
        }
    }

    void screen(String name, int layout) {
        fullExam.reset();
        if (replacement != null) replacement.dismiss();
        voice.detach();
        spokenItem = "";
        chat = null;
        page = name;
        root.removeAllViews();
        getLayoutInflater().inflate(layout, root, true);
        if (customUi != null) customUi.apply(root.getChildAt(0));
    }

    void showHome() {
        if ("maria".equals(page)) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(), 0);
        }
        screen("home", R.layout.screen_home);
        findViewById(R.id.assessment_card).setClipToOutline(true);
        findViewById(R.id.help).setOnClickListener(v -> openHelp());
        findViewById(R.id.settings).setOnClickListener(v -> showSettings());
        findViewById(R.id.visit_options).setOnClickListener(v -> openSetup(null));
        long active=store.latestId(AssessmentStore.ACTIVE);
        boolean resume=active!=0;
        Button alternate=findViewById(R.id.alternate_visit);
        long parked=store.full.parkedPilot();
        if (resume && !store.full.isPhilippine(active)) {
            ((TextView)findViewById(R.id.visit_length)).setText(store.get(active).full() ? "30 points · Earlier visit" : "3 points · Orientation");
            alternate.setVisibility(View.VISIBLE); alternate.setText(R.string.start_full);
            alternate.setOnClickListener(v->startPhilippine());
        } else if (!resume && parked!=0) {
            alternate.setVisibility(View.VISIBLE);
            alternate.setText(store.get(parked).full() ? R.string.resume_older_full : R.string.resume_pilot);
            alternate.setOnClickListener(v->{if(store.full.resumePilot(parked)) {sessionId=parked;showExam();} else showHome();});
        }
        Button start = findViewById(R.id.start_test);
        start.setText(resume ? R.string.resume : R.string.start);
        start.setOnClickListener(v -> {
            sessionId = store.latestId(AssessmentStore.ACTIVE);
            if (sessionId==0) startPhilippine(); else showExam();
        });
        long pending = store.latestId(AssessmentStore.PENDING);
        if (pending != 0 && !resume) {
            findViewById(R.id.pending).setVisibility(View.VISIBLE);
            Button review = findViewById(R.id.review);
            review.setVisibility(View.VISIBLE);
            review.setOnClickListener(v -> pendingRecords(pending));
        }
        long scored = store.latestId(AssessmentStore.SCORED);
        if (scored != 0 && !resume) {
            Assessment last = store.get(scored);
            findViewById(R.id.last_result).setVisibility(View.GONE);
            View record = findViewById(R.id.open_record);
            record.setVisibility(View.VISIBLE);
            ((TextView) findViewById(R.id.last_date)).setText(last.displayDate());
            ((TextView) findViewById(R.id.last_score)).setText(getString(R.string.score_fraction, last.score(), last.items().size()));
            record.setContentDescription(getString(R.string.score_summary, last.displayDate(), last.score(), last.items().size()));
            record.setOnClickListener(v -> openRecord(scored));
        }
    }

    private void openSetup(Bundle draft) {
        ExamSetup form=new ExamSetup(this,draft);
        setup=form;
        form.show(()->{if(setup==form) setup=null;});
    }

    private void startPhilippine() {
        ExamSetup.Options options=ExamSetup.saved(this);
        sessionId=store.full.startPhilippine(ZonedDateTime.now(PhilippineOrientation.ZONE),
                options.filipino(),options.spelling(),options.examinerReads());
        showExam();
    }

    boolean waitingForLocationPermission() {return visitLocation.permissionPending;}

    private void pendingRecords(long latest) {
        java.util.List<Long> ids=store.full.pendingIds();
        if (ids.size()<2) {openRecord(latest);return;}
        chooseRecord("Visits awaiting review",ids);
    }

    private void chooseRecord(String title,java.util.List<Long> ids) {
        String[] names=new String[ids.size()];
        for(int i=0;i<names.length;i++) {
            Assessment s=store.get(ids.get(i));
            names[i]=s.displayDate()+" · "+s.items().size()+" points · Visit "+s.id();
        }
        new AlertDialog.Builder(this).setTitle(title).setItems(names,(d,i)->openRecord(ids.get(i))).show();
    }
    private void showSettings() {
        screen("settings", R.layout.screen_settings);
        findViewById(R.id.home).setOnClickListener(v -> showHome());
        RadioGroup modes = findViewById(R.id.appearance_options);
        modes.check(AppearanceMode.selected(this).optionId);
        for (AppearanceMode mode : AppearanceMode.values()) {
            modes.findViewById(mode.optionId).setOnClickListener(v -> {
                if (AppearanceMode.selected(this) != mode) {
                    mode.save(this);
                    recreate();
                }
            });
        }

        RadioGroup choices = findViewById(R.id.theme_options);
        choices.check(ColorTheme.selected(this).optionId);
        int size = Math.round(30 * getResources().getDisplayMetrics().density);
        RadioButton custom = choices.findViewById(R.id.theme_custom);
        int seed = ColorTheme.customColor(this);
        GradientDrawable chip = new GradientDrawable();
        chip.setShape(GradientDrawable.OVAL);
        chip.setSize(size, size);
        chip.setColor(seed);
        chip.setStroke(Math.round(getResources().getDisplayMetrics().density), ThemeColors.get(this, R.attr.paletteOutline));
        custom.setCompoundDrawablesRelativeWithIntrinsicBounds(chip, null, custom.getCompoundDrawablesRelative()[2], null);
        if (ColorTheme.selected(this) == ColorTheme.CUSTOM) {
            custom.setText(getString(R.string.custom_color_value, CustomColorDialog.format(seed)));
        }
        custom.setOnClickListener(v -> {
            choices.check(ColorTheme.selected(this).optionId);
            openColorPicker(null);
        });
        for (ColorTheme theme : ColorTheme.presets()) {
            RadioButton option = choices.findViewById(theme.optionId);
            Context palette = new ContextThemeWrapper(this, theme.style);
            GradientDrawable swatch = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{
                    ThemeColors.get(palette, R.attr.spiralFirst), ThemeColors.get(palette, R.attr.spiralSecondLight),
                    ThemeColors.get(palette, R.attr.spiralThird)});
            swatch.setShape(GradientDrawable.OVAL);
            swatch.setSize(size, size);
            option.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    swatch, null, option.getCompoundDrawablesRelative()[2], null);
            option.setOnClickListener(v -> {
                if (ColorTheme.selected(this) != theme) {
                    theme.save(this);
                    recreate();
                }
            });
        }
    }

    private void openColorPicker(Bundle draft) {
        colorPicker = new CustomColorDialog(this, draft, color -> {
            if (ColorTheme.selected(this) != ColorTheme.CUSTOM || ColorTheme.customColor(this) != color) {
                ColorTheme.useCustom(this, color);
                recreate();
            }
        });
        colorPicker.dialog.setOnDismissListener(dialog -> colorPicker = null);
        colorPicker.show();
    }

    private void openRecord(long id) {
        Assessment session = store.get(id);
        if (session == null || AssessmentStore.ACTIVE.equals(session.status())) return;
        detailId = id;
        DetailSheet record = RecordSheet.create(this, store, session, this::showHome);
        if (AssessmentStore.SCORED.equals(session.status())) {
            java.util.List<Long> ids=store.full.idsWithStatus(AssessmentStore.SCORED);
            if (ids.size()>1) {
                Button history=record.button("Choose a scored visit",false);
                record.add(history,8);
                history.setOnClickListener(v->{record.dialog.dismiss();chooseRecord("Scored visits",ids);});
            }
            Button ask = record.button(getString(R.string.ask_maria), true);
            ask.setOnClickListener(v -> {
                record.dialog.dismiss();
                openHelp();
            });
            record.add(ask, 16);
        }
        showDetail(record);
    }

    private void openHelp() {
        detailId = 0;
        screen("maria", R.layout.screen_maria);
        chat = new MariaChat(this, store, conversation);
        voice.bind(words -> reviewReplacement(conversation.draft, words, chat::setDraft));
        if (!conversation.messages.isEmpty()) {
            String latest = conversation.messages.get(conversation.messages.size() - 1);
            voice.setPlayback(latest, MariaLanguage.selected(this).replyLanguage(latest));
        }
        findViewById(R.id.home).setOnClickListener(v -> showHome());
    }

    void askMaria(String question) {
        MariaLanguage language = MariaLanguage.selected(this).replyLanguage(question);
        if (!maria.isPaired()) {
            String intent = question.equalsIgnoreCase(getString(R.string.ask_score)) ? "score"
                    : question.equalsIgnoreCase(getString(R.string.ask_count)) ? "count"
                    : question.equalsIgnoreCase(getString(R.string.ask_missed)) ? "missed" : "other";
            String reply = intent.equals("other") && language == MariaLanguage.EN
                    ? RecordAssistant.reply("", null, false) : HelpAnswers.reply(intent, language, store);
            conversation.messages.add(question);
            conversation.messages.add(reply);
            conversation.suggestionsOpen = false;
            chat.render();
            voice.speak(reply, language);
            return;
        }
        if (conversation.busy) return;
        conversation.busy = true;
        conversation.messages.add(question);
        conversation.messages.add("Asking Neo…");
        conversation.suggestionsOpen = false;
        chat.render();
        requests.execute(() -> {
            String found = null;
            try { found = maria.request("/help", question, null).getString("intent"); }
            catch (Exception ignored) { /* The UI offers a recoverable connection message. */ }
            final String intent = found;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                conversation.busy = false;
                String reply = intent == null ? language.pick("Laptop unavailable. Check the connection and try again.",
                        "Hindi maabot ang laptop. Tingnan ang koneksyon at subukan ulit.",
                        "Hindi ma-reach ang laptop. Check the connection at try again.") : HelpAnswers.reply(intent, language, store);
                conversation.messages.set(conversation.messages.size() - 1, reply);
                if (chat != null) {
                    chat.render();
                    if (hasWindowFocus()) voice.speak(reply, language); else voice.setPlayback(reply, language);
                }
            });
        });
    }

    void requestSuggestion(long id, Assessment.Item item) {
        if (!ExamProtocol.modelType(item.type()) || item.source().equals("unassessed") || item.source().equals("no-response")) return;
        String key = id + "/" + item.position();
        if (!maria.isPaired()) {
            if (detail != null && detailId == id) RecordSheet.refreshSuggestions(detail, store.get(id));
            return;
        }
        if (!suggestionsInFlight.add(key)) return;
        requests.execute(() -> {
            String answer = null;
            try { answer = maria.request("/interpret", item.answer(), item.type()).getString("value"); }
            catch (Exception ignored) { /* Pending items remain available for manual review or retry. */ }
            final String result = answer;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                suggestionsInFlight.remove(key);
                if (result != null) store.saveInterpretation(id, item, result);
                if (detail != null && detailId == id) RecordSheet.refreshSuggestions(detail, store.get(id));
            });
        });
    }

    private void showDetail(DetailSheet sheet) {
        detail = sheet;
        detail.dialog.setOnDismissListener(dialog -> {
            if (detail == sheet) {
                detail = null;
                detailId = 0;
            }
        });
        detail.show();
    }

    void showExam() {
        Assessment session = store.get(sessionId);
        if (session.full()) {
            if (session.currentItem()!=null) visitLocation.begin(sessionId);
            fullExam.show(session);
            return;
        }
        Assessment.Item item = session.currentItem();
        if (item == null) {
            screen("done", R.layout.screen_complete);
            findViewById(R.id.home).setOnClickListener(v -> showHome());
            return;
        }
        if (root.findViewById(R.id.exam_spiral) == null) screen("exam", R.layout.screen_exam);
        findViewById(R.id.home).setOnClickListener(v -> showHome());
        showProgress(item.position() + 1, session.items().size());
        TextView prompt = findViewById(R.id.prompt);
        prompt.setText(item.prompt());
        String key = sessionId + "/" + item.position();
        if (!key.equals(spokenItem)) {
            spokenItem = key;
            voice.bindAssessment((words, keepRecording) -> {
                Assessment.Item current = store.get(session.id()).items().get(item.position());
                reviewReplacement(current.answer(), words, accepted -> {
                    keepRecording.accept(true);
                    store.saveDraft(session.id(), item.position(), accepted, "spoken");
                    showExam();
                }, () -> keepRecording.accept(false));
            });
            voice.setPlayback(item.prompt(), MariaLanguage.EN);
            if (item.answer().isEmpty()) voice.speak(item.prompt(), MariaLanguage.EN);
        }
        renderAnswer(session, item);
    }

    void reviewReplacement(String previous, String candidate, java.util.function.Consumer<String> accept) {
        reviewReplacement(previous, candidate, accept, () -> {});
    }

    void reviewReplacement(String previous, String candidate, java.util.function.Consumer<String> accept,
                                   Runnable discardCandidate) {
        if (previous.trim().isEmpty() || previous.equals(candidate)) {
            accept.accept(candidate);
            return;
        }
        if (replacement != null) replacement.dismiss();
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.replace_transcript)
                .setMessage(getString(R.string.compare_transcript, previous, candidate))
                .setNegativeButton(R.string.keep_draft, null)
                .setPositiveButton(R.string.use_new_words, (d, which) -> accept.accept(candidate)).create();
        replacement = dialog;
        dialog.setOnDismissListener(d -> {
            discardCandidate.run();
            if (replacement == dialog) replacement = null;
        });
        dialog.show();
    }

    void showProgress(int currentQuestion, int questionCount) {
        TextView number = findViewById(R.id.question_number);
        number.setText(getString(R.string.progress_text, currentQuestion, questionCount));
        LinearLayout track = findViewById(R.id.progress);
        track.removeAllViews();
        int gap = Math.round(5 * getResources().getDisplayMetrics().density);
        for (int i = 0; i < questionCount; i++) {
            GradientDrawable fill = new GradientDrawable();
            fill.setColor(ThemeColors.get(this, i < currentQuestion ? R.attr.paletteAccent : R.attr.paletteOutline));
            fill.setCornerRadius(track.getLayoutParams().height / 2f);
            View segment = new View(this);
            segment.setBackground(fill);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) params.setMarginStart(gap);
            track.addView(segment, params);
        }
    }

    void renderAnswer(Assessment session, Assessment.Item item) {
        boolean review = !item.answer().isEmpty();
        TextView status = findViewById(R.id.turn_status);
        TextView hint = findViewById(R.id.turn_hint);
        TextView transcript = findViewById(R.id.transcript);
        Button primary = findViewById(R.id.primary_action);
        Button secondary = findViewById(R.id.secondary_action);
        status.setText(review ? R.string.captured : R.string.ready);
        hint.setText(review ? R.string.check_typed : R.string.type_hint);
        secondary.setVisibility(review ? View.VISIBLE : View.GONE);
        transcript.setVisibility(review ? View.VISIBLE : View.GONE);
        transcript.setText(item.answer());
        if (review) {
            secondary.setText(R.string.edit_answer);
            secondary.setOnClickListener(v -> editAnswer(item, item.answer()));
            boolean last = item.position() + 1 == session.items().size();
            primary.setText(last ? R.string.finish_test : R.string.next_question);
            primary.setOnClickListener(v -> {
                if (session.full()) {fullExam.confirmed(session,item);return;}
                store.confirm(session.id(), item.position());
                requestSuggestion(session.id(), item);
                showExam();
            });
        } else {
            primary.setText(R.string.type_answer);
            primary.setOnClickListener(v -> editAnswer(item, ""));
        }
    }

    private void editAnswer(Assessment.Item item, String initial) {
        FrameLayout fields = new FrameLayout(this);
        int margin = Math.round(24 * getResources().getDisplayMetrics().density);
        fields.setPadding(margin, margin / 2, margin, 0);
        answerInput = new EditText(this);
        ThemeColors.styleInput(answerInput);
        answerInput.setHint(R.string.answer_hint);
        answerInput.setSingleLine(true);
        answerInput.setText(initial);
        answerInput.setSelection(answerInput.length());
        fields.addView(answerInput);
        editor = new AlertDialog.Builder(this).setTitle(R.string.answer_hint).setView(fields)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.review_answer, null).create();
        editor.setOnShowListener(dialog -> {
            if (customUi != null) customUi.dialog(editor, fields);
            editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String text = answerInput.getText().toString().trim();
                if (text.isEmpty()) {
                    answerInput.setError(getString(R.string.enter_answer));
                    return;
                }
                String source = item.source().startsWith("spoken") ? "spoken-reviewed" : "typed";
                store.saveDraft(sessionId, item.position(), text, source);
                editor.dismiss();
                showExam();
            });
            answerInput.requestFocus();
            InputMethodManager keyboard = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            keyboard.showSoftInput(answerInput, InputMethodManager.SHOW_IMPLICIT);
        });
        editor.setOnDismissListener(dialog -> {
            editor = null;
            answerInput = null;
        });
        editor.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        editor.show();
    }

    private void goBack() {
        if ("home".equals(page)) finish();
        else showHome();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code==VisitLocation.PERMISSION) {
            visitLocation.permissionResult(sessionId);
            if ("exam".equals(page) && !fullExam.paused()) {fullExam.reset();showExam();}
        }
        if (code == MariaVoice.MIC_PERMISSION) voice.permissionResult(results.length > 0
                && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED);
    }

    @Override protected void onStop() {
        super.onStop();
        visitLocation.suspend();
        voice.stop();
    }

    @Override protected void onRestart() {
        super.onRestart();
        if ("exam".equals(page) && sessionId!=0) visitLocation.begin(sessionId);
    }

    // Android 8–12 dispatch Back here. The API 33+ callback is registered in onCreate.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        goBack();
    }

    @Override public Object onRetainNonConfigurationInstance() {
        return conversation;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (setup!=null) state.putBundle("examSetup",setup.draft());
        state.putBoolean("locationPermission",visitLocation.permissionPending);
        state.putBoolean("fullPaused",fullExam.paused());
        state.putLong("sessionId", sessionId);
        state.putString("page", page);
        state.putLong("detailId", detailId);
        if (colorPicker != null && colorPicker.dialog.isShowing()) state.putBundle("colorPicker", colorPicker.state());
        state.putBundle("conversation", conversation.savedState());
        if (editor != null && editor.isShowing()) state.putString("editing", answerInput.getText().toString());
    }

    @Override protected void onDestroy() {
        if (conversation.busy && !conversation.messages.isEmpty()) {
            conversation.messages.set(conversation.messages.size()-1, "Connection interrupted. Please ask again.");
            conversation.busy = false;
        }
        requests.shutdownNow();
        visitLocation.close();
        voice.close();
        if (replacement != null) replacement.dismiss();
        if (setup != null) setup.close();
        fullExam.reset();
        if (colorPicker != null) colorPicker.dialog.dismiss();
        if (detail != null) detail.dialog.dismiss();
        if (editor != null) editor.dismiss();
        store.close();
        super.onDestroy();
    }
}
