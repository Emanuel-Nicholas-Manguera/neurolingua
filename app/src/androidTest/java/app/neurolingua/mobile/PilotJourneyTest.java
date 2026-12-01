package app.neurolingua.mobile;

import static app.neurolingua.mobile.PhysicalVoiceTest.*;
import static org.junit.Assert.*;
import android.content.Context;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

public class PilotJourneyTest {
    final Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
    @Before public void isolatedQaOnly() {
        Assume.assumeTrue(ctx.getPackageName().equals("app.neurolingua.mobile.qa") &&
                "true".equals(InstrumentationRegistry.getArguments().getString("physical")));
    }

    static long newVisit(AssessmentStore store, LocalDate date) {
        long prior = store.latestId(AssessmentStore.ACTIVE);
        if (prior != 0) {
            for (Assessment.Item item : store.get(prior).items()) {
                if (!item.confirmed()) {
                    store.saveDraft(prior, item.position(), "Synthetic prior fixture", "typed");
                    store.confirm(prior, item.position());
                }
            }
        }
        return store.startOrResume(date);
    }

    static void visitViews(View view, Predicate<View> test, List<View> out) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (test.test(view)) out.add(view);
        if (view instanceof ViewGroup group)
            for (int i=0; i<group.getChildCount(); i++) visitViews(group.getChildAt(i), test, out);
    }
    static View inDialog(Predicate<View> test, int index) {
        List<View> found = new ArrayList<>();
        List<View> roots = WindowInspector.getGlobalWindowViews();
        for (int i=roots.size()-1; i>=0; i--) {
            visitViews(roots.get(i), test, found);
            if (found.size() > index) return found.get(index);
        }
        throw new AssertionError("Dialog control missing at " + index);
    }
    static void clickLabel(ActivityScenario<MainActivity> screen, String label, int index) {
        screen.onActivity(a -> {
            View v = inDialog(x -> x instanceof TextView t && t.getText().toString().equals(label), index);
            assertTrue(label + " enabled", v.isEnabled());
            boolean handled = v.performClick();
            if (v instanceof RadioButton choice) assertTrue(label,choice.isChecked());
            else assertTrue(label,handled);
        });
    }
    static void saveText(ActivityScenario<MainActivity> screen, String answer, boolean editing) {
        tap(screen, editing ? R.id.secondary_action : R.id.primary_action);
        screen.onActivity(a -> ((EditText) inDialog(v -> v instanceof EditText, 0)).setText(answer));
        clickLabel(screen, "Review answer", 0);
        assertEquals(answer, text(screen,R.id.transcript));
    }
    static void awaitMic(ActivityScenario<MainActivity> screen) {
        waitFor("end of prompt", 18, () -> read(screen,a -> a.findViewById(R.id.voice_action).isEnabled()));
    }
    static String lastReply(ActivityScenario<MainActivity> screen) {
        return read(screen,a -> {
            LinearLayout messages = a.findViewById(R.id.chat_messages);
            if (messages.getChildCount() < 2) return "";
            return ((TextView)messages.getChildAt(messages.getChildCount()-1)).getText().toString();
        });
    }
    static String send(ActivityScenario<MainActivity> screen, String input) {
        screen.onActivity(a -> ((EditText)a.findViewById(R.id.chat_input)).setText(input));
        tap(screen,R.id.chat_send);
        waitFor("answered chat", 65, () -> !lastReply(screen).isEmpty() && !lastReply(screen).equals("Asking Maria…"));
        return lastReply(screen);
    }

    private record SpokenAnswer(String fixture, MariaLanguage language, String words, String writtenNumber) {
        SpokenAnswer(String fixture, MariaLanguage language, String words) { this(fixture, language, words, null); }
        boolean numericRendering(String draft) {
            return writtenNumber != null && PilotJourneyTest.words(draft).equals(PilotJourneyTest.words(writtenNumber));
        }
    }

    @Test public void freshVisitSpokenReviewSaveAndRetrieve() throws Exception {
        boolean finalPass = "3".equals(InstrumentationRegistry.getArguments().getString("pass"));
        List<SpokenAnswer> turns = finalPass ? List.of(
                new SpokenAnswer("mix_tuesday", MariaLanguage.MIX, "Today is Martes po."),
                new SpokenAnswer("fil_month", MariaLanguage.FIL, "Nobyembre po ngayon."),
                new SpokenAnswer("en_year", MariaLanguage.EN, "Twenty twenty six.", "2026")) : List.of(
                new SpokenAnswer("fil_tuesday", MariaLanguage.FIL, "Martes po ngayon."),
                new SpokenAnswer("en_probe", MariaLanguage.EN, "The month is November."),
                new SpokenAnswer("mix_year", MariaLanguage.MIX, "Ang year ay twenty twenty six.", "Ang year ay 2026."));
        turns.get(0).language().select(ctx);
        try (AssessmentStore store = new AssessmentStore(ctx)) {
            long id = newVisit(store, LocalDate.of(2026,11,24));
            try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
                tap(app,R.id.start_test);
                for (int i = 0; i < turns.size(); i++) {
                    SpokenAnswer turn = turns.get(i);
                    awaitMic(app);
                    app.onActivity(a -> ((Spinner) a.findViewById(R.id.voice_language))
                            .setSelection(turn.language().ordinal()));
                    waitFor("selected recording language", 5, () -> MariaLanguage.selected(ctx) == turn.language());
                    captureFixture(app, ctx, turn.fixture());
                    Assessment.Item draft = store.get(id).items().get(i);
                    Log.i(TAG, "JOURNEY_ITEM " + draft.type() + " fixture=" + turn.fixture() + " heard=" + draft.answer());
                    assertFalse(draft.confirmed());
                    assertNull(draft.mark());
                    assertNull(draft.suggestion());
                    if (!draft.answer().isEmpty()) assertEquals("spoken", draft.source());
                    if (turn.numericRendering(draft.answer())) {
                        Log.i(TAG, "JOURNEY_REVIEW " + draft.type() + " accepted number as digits");
                    } else if (!words(draft.answer()).equals(words(turn.words()))) {
                        Log.i(TAG, "JOURNEY_REVIEW " + draft.type() + (draft.answer().isEmpty() ? " typed fallback" : " corrected draft"));
                        saveText(app, turn.words(), !draft.answer().isEmpty());
                    }
                    if (i == 0) {
                        tap(app, R.id.home);
                        tap(app, R.id.start_test);
                        assertEquals(store.get(id).items().get(i).answer(), text(app, R.id.transcript));
                    }
                    tap(app, R.id.primary_action);
                }
                tap(app,R.id.home);
                tap(app,R.id.review);
                waitFor("three proposed marks from the laptop",55,() -> store.get(id).items().stream().allMatch(i -> i.suggestion()!=null));
                for (Assessment.Item item : store.get(id).items()) {
                    assertEquals(Integer.valueOf(1),item.suggestion()); assertNull(item.mark());
                }
                clickLabel(app,"Incorrect",0); clickLabel(app,"Correct",1); clickLabel(app,"Correct",2);
                clickLabel(app,"Save score",0);
                assertEquals(AssessmentStore.SCORED,store.get(id).status()); assertEquals(2,store.get(id).score());
                assertEquals(Integer.valueOf(1),store.get(id).items().get(0).suggestion());
                turns.get(0).language().select(ctx);
                tap(app,R.id.open_record); clickLabel(app,"Ask Maria",0);
                String reply = send(app,finalPass ? "Ano ang last score ko?" : "Ano ang huling marka ko?");
                Log.i(TAG,"JOURNEY final id=" + id + " examiner=2/3 reply=" + reply);
                assertTrue(reply,reply.contains("2") && reply.contains("3"));
            }
        }
    }

    @Test public void spokenHelpInThreeStyles() throws Exception {
        boolean fresh = "3".equals(InstrumentationRegistry.getArguments().getString("pass"));
        int i = 0;
        for (MariaLanguage lang : new MariaLanguage[]{MariaLanguage.EN,MariaLanguage.FIL,MariaLanguage.MIX}) {
            String fixture = (fresh ? new String[]{"en_history","fil_start","mix_start"}
                                    : new String[]{"en_start","fil_history","mix_history"})[i++];
            lang.select(ctx);
            try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
                tap(app,R.id.help); captureFixture(app,ctx,fixture);
                String spoken = text(app,R.id.chat_input);
                assertFalse("No microphone draft for " + fixture, spoken.trim().isEmpty());
                // Test what this speaker actually produced before giving the app any reference words.
                Log.i(TAG, "HELP_SEND_ORIGINAL " + fixture);
                tap(app,R.id.chat_send);
                waitFor("spoken question answer",60, () -> !lastReply(app).isEmpty() && !lastReply(app).equals("Asking Maria…"));
                String reply = lastReply(app);
                Log.i(TAG,"SPOKEN_HELP " + lang + " heard=" + spoken + " reply=" + reply);
                assertTrue(reply,reply.contains(fixture.endsWith("start") ? "Start Test" : "Last scored test"));
                awaitMic(app);
            }
        }
    }

    static String words(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    @Test public void pausedWeekdayCorrectionReachesTheExaminer() throws Exception {
        MariaLanguage.FIL.select(ctx);
        try (AssessmentStore store = new AssessmentStore(ctx)) {
            long id = newVisit(store, LocalDate.of(2026, 11, 24));
            try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
                tap(app, R.id.start_test);
                awaitMic(app);
                tap(app, R.id.voice_action);
                waitFor("physical microphone", 8, () -> text(app, R.id.voice_status).contains("Listening"));
                SystemClock.sleep(500);
                playFixture(ctx, "fil_tuesday");
                SystemClock.sleep(3200);
                String afterPause = text(app, R.id.voice_status);
                Log.i(TAG, "PAUSED_CORRECTION duringPause=" + afterPause);
                assertEquals("Allow the speaker to finish the correction after the pause",
                        "Finish recording", text(app, R.id.voice_action));
                playFixture(ctx, "fil_negation");
                tap(app, R.id.voice_action);
                waitFor("both parts in the draft", 95, () -> !store.get(id).items().get(0).answer().isEmpty());
                Assessment.Item draft = store.get(id).items().get(0);
                Log.i(TAG, "PAUSED_CORRECTION raw=" + draft.answer());
                assertFalse(draft.confirmed());
                assertNull(draft.suggestion());
                assertNull(draft.mark());
                String words = " " + words(draft.answer()) + " ";
                int negative = words.indexOf(" hindi ");
                assertTrue("Both the initial weekday and the later negation must survive: " + words,
                        negative > 0 && words.substring(0, negative).contains(" martes")
                                && words.substring(negative).contains(" martes "));
                assertTrue(read(app, a -> a.findViewById(R.id.replay_answer).isShown()));
                captureFixture(app, ctx, "fil_monday");
                clickLabel(app, "Keep draft", 0);
                assertEquals(draft.answer(), text(app, R.id.transcript));
                String run = InstrumentationRegistry.getArguments().getString("externalRun");
                if (run != null) {
                    Log.i(TAG, "ANSWER_REPLAY run=" + run);
                    SystemClock.sleep(1800);
                }
                app.onActivity(a -> ((CheckBox)a.findViewById(R.id.voice_hands_free)).setChecked(true));
                tap(app, R.id.replay_answer);
                assertEquals("Stop replay", text(app, R.id.replay_answer));
                assertFalse(read(app, a -> a.findViewById(R.id.voice_action).isEnabled()));
                waitFor("original answer playback to finish", 30,
                        () -> text(app, R.id.replay_answer).equals("Replay my answer"));
                assertEquals("Speak", text(app, R.id.voice_action));
                assertTrue(read(app, a -> a.findViewById(R.id.voice_action).isEnabled()));
                app.onActivity(a -> ((CheckBox)a.findViewById(R.id.voice_hands_free)).setChecked(false));
                app.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
                app.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
                assertFalse(read(app, a -> a.findViewById(R.id.replay_answer).isShown()));
                assertEquals(draft.answer(), text(app, R.id.transcript));
                Log.i(TAG, "ANSWER_REVIEW original retained after declining a retake; audio cleared on background, text retained");
                tap(app, R.id.primary_action);
                assertFalse(read(app, a -> a.findViewById(R.id.replay_answer).isShown()));
                waitFor("Wi-Fi interpretation", 55, () -> !store.get(id).items().get(0).interpretation().isEmpty());
                Assessment.Item saved = store.get(id).items().get(0);
                assertEquals(draft.answer(), saved.answer());
                assertEquals("REVIEW", saved.interpretation());
                assertNull(saved.suggestion());
                assertNull(saved.mark());
                Log.i(TAG, "PAUSED_CORRECTION confirmed original, suggestion and examiner mark pending");
            }
        }
    }

    @Test public void unavailableLaptopStillAllowsReviewOverridesAndRetry() {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("offline")));
        MariaLanguage.EN.select(ctx);
        try (AssessmentStore store = new AssessmentStore(ctx)) {
            long id = newVisit(store,LocalDate.of(2026,11,24));
            try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
                tap(app,R.id.start_test);
                for (String sample : new String[]{"Martes po","November","2026"}) {
                    saveText(app,sample,false); tap(app,R.id.primary_action);
                }
                tap(app,R.id.home); tap(app,R.id.review);
                clickLabel(app,"Retry suggestion",0);
                SystemClock.sleep(5700);
                for (Assessment.Item item : store.get(id).items()) { assertNull(item.suggestion()); assertNull(item.mark()); }
                assertEquals("Martes po",store.get(id).items().get(0).answer());
                clickLabel(app,"Correct",0); clickLabel(app,"Incorrect",1); clickLabel(app,"Correct",2);
                clickLabel(app,"Save score",0);
                assertEquals(2,store.get(id).score());
                store.saveInterpretation(id,store.get(id).items().get(1),"November");
                assertNull(store.get(id).items().get(1).suggestion());
                tap(app,R.id.help);
                assertTrue(send(app,"What was my last score?").contains("Laptop unavailable"));
                Log.i(TAG,"CONNECTION_LOSS retained reviewed answers and examiner score 2/3");
                long retryId=newVisit(store,LocalDate.of(2026,11,24));
                String[] retryAnswers={"Martes po ngayon","November po","2026"};
                for(int i=0;i<3;i++){store.saveDraft(retryId,i,retryAnswers[i],"typed");store.confirm(retryId,i);}
                ctx.getSharedPreferences("qa-retry",0).edit().putLong("completed",id).putLong("pending",retryId).commit();
                tap(app,R.id.home);tap(app,R.id.review);clickLabel(app,"Retry suggestion",0);
                SystemClock.sleep(5100);
                assertNull(store.get(retryId).items().get(0).suggestion());
            }
        }
    }

    @Test public void restoredLaptopRetryPreservesTranscriptAndPreviousScore() {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("restored")));
        long id=ctx.getSharedPreferences("qa-retry",0).getLong("pending",0);
        long completed=ctx.getSharedPreferences("qa-retry",0).getLong("completed",0);
        try(AssessmentStore store=new AssessmentStore(ctx);ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
            assertTrue(id>0 && completed>0);assertEquals(id,store.latestId(AssessmentStore.PENDING));
            tap(app,R.id.review);
            for(int i=0;i<3;i++) {
                final String tag="retry-"+i;
                app.onActivity(a -> inDialog(v -> tag.equals(v.getTag()),0).performClick());
            }
            waitFor("retried suggestions",60,() -> store.get(id).items().stream().allMatch(x->Integer.valueOf(1).equals(x.suggestion())));
            assertEquals("Martes po ngayon",store.get(id).items().get(0).answer());
            for(Assessment.Item item:store.get(id).items()) assertNull(item.mark());
            assertEquals(2,store.get(completed).score());
            clickLabel(app,"Correct",0);clickLabel(app,"Correct",1);clickLabel(app,"Correct",2);clickLabel(app,"Save score",0);
            assertEquals(3,store.get(id).score());
            Log.i(TAG,"RESTORED original confirmed answer kept, three suggestions returned, former final 2/3 preserved");
        }
    }

    @Test public void reviewSheetUsesRecordedHostOutputsAndExaminerOverrides() throws Exception {
        // This separate contract test replays a synthetic laptop QA file. It does not test networking.
        java.io.File source=new java.io.File(ctx.getFilesDir(),"qa-server-results.json");
        assertTrue("Provide the synthetic results from scripts/verify-server.py",source.isFile());
        org.json.JSONArray cases = new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(source.toPath()),
                java.nio.charset.StandardCharsets.UTF_8)).getJSONArray("sequential");
        java.util.Map<String,String> values=new java.util.HashMap<>();
        for(int i=0;i<cases.length();i++) {
            org.json.JSONObject row=cases.getJSONObject(i);
            if(row.getBoolean("passed") && row.getString("route").equals("/interpret"))
                values.put(row.getJSONObject("input").getString("text"),row.getString("actual"));
        }
        String[] days={"Martes po ngayon","Lunes po","Lunes o Martes"};
        Integer[] suggestions={1,0,null};
        MariaLanguage.EN.select(ctx);
        for(int n=0;n<days.length;n++) {
            try(AssessmentStore store=new AssessmentStore(ctx)) {
                long id=newVisit(store,LocalDate.of(2026,11,24));
                String[] answers={days[n],"It is November po","Dalawang libo at dalawampu't anim"};
                for(int i=0;i<answers.length;i++) {
                    assertTrue(values.containsKey(answers[i]));
                    store.saveDraft(id,i,answers[i],"spoken-reviewed");
                    store.confirm(id,i);
                    store.saveInterpretation(id,store.get(id).items().get(i),values.get(answers[i]));
                }
                assertEquals(suggestions[n],store.get(id).items().get(0).suggestion());
                try(ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
                    tap(app,R.id.review);
                    String displayed=read(app,a -> ((TextView)inDialog(v -> "suggestion-0".equals(v.getTag()),0)).getText().toString());
                    assertTrue(displayed,suggestions[n]==null ? displayed.contains("review needed") : displayed.contains(suggestions[n]+"/1"));
                    clickLabel(app,"Incorrect",0);clickLabel(app,"Correct",1);clickLabel(app,"Correct",2);clickLabel(app,"Save score",0);
                    assertEquals(2,store.get(id).score());tap(app,R.id.open_record);
                    assertTrue(read(app,a -> inDialog(v -> v instanceof TextView t && t.getText().toString().contains(answers[0]),0)!=null));
                    assertTrue(HelpAnswers.reply("score",MariaLanguage.EN,store).contains("2 out of 3"));
                    Log.i(TAG,"RECORDED_HOST_OUTPUT " + days[n] + " => " + displayed + " examiner=2/3");
                }
            }
        }
    }

    @Test public void actualMicReviewedTuesdayExamplesOverWifi() throws Exception {
        String[] clips={"fil_tuesday","fil_monday","fil_alt"};
        String[] said={"Martes po ngayon","Lunes po","Lunes o Martes"};
        Integer[] marks={1,0,null};
        MariaLanguage.FIL.select(ctx);
        for(int n=0;n<clips.length;n++) {
            try(AssessmentStore store=new AssessmentStore(ctx)) {
                long id=newVisit(store,LocalDate.of(2026,11,24));
                try(ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
                    tap(app,R.id.start_test);awaitMic(app);captureFixture(app,ctx,clips[n]);
                    Assessment.Item draft=store.get(id).items().get(0);
                    assertNull(draft.suggestion());assertFalse(draft.confirmed());
                    String heard=draft.answer().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L} ]","").trim();
                    boolean exact=heard.equals(said[n].toLowerCase(Locale.ROOT));
                    if(!exact)saveText(app,said[n],!draft.answer().isEmpty());
                    tap(app,R.id.primary_action);
                    waitFor("returned Qwen interpretation",55,()->!store.get(id).items().get(0).interpretation().isEmpty());
                    Assessment.Item saved=store.get(id).items().get(0);
                    assertEquals(marks[n],saved.suggestion());assertNull(saved.mark());
                    if(marks[n]==null)assertEquals("REVIEW",saved.interpretation());
                    Log.i(TAG,"MIC_WIFI_TUESDAY "+clips[n]+" raw="+draft.answer()+" review="+
                            (exact?"accepted":draft.answer().isEmpty()?"typed fallback":"corrected")+" suggested="+saved.suggestion());
                }
            }
        }
    }
}
