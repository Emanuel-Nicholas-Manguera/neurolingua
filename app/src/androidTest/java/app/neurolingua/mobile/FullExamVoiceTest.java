package app.neurolingua.mobile;

import static org.junit.Assert.*;
import static app.neurolingua.mobile.PilotJourneyTest.*;
import static app.neurolingua.mobile.PhysicalVoiceTest.*;
import android.content.Context;
import android.os.SystemClock;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Assume;
import org.junit.Test;

public class FullExamVoiceTest {
    @Test public void spokenYearAndPause() throws Exception {
        Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Assume.assumeTrue(ctx.getPackageName().endsWith(".qa") && "true".equals(
                InstrumentationRegistry.getArguments().getString("physical")));
        try(AssessmentStore store=new AssessmentStore(ctx)) {
            long id=store.full.start(FullAssessmentTest.DAY,FullAssessmentTest.setup(false,false,false));
            store.full.welcome(id);
            try(ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
                tap(app,R.id.start_test);
                awaitMic(app);
                capture(app,ctx,"en_break");
                waitFor("spoken request",100,()->{
                    try { return read(app,a->inDialog(v->v instanceof TextView t && t.getText().toString().equals("Respond to request"),0)!=null); }
                    catch(AssertionError e) { return false; }
                });
                clickLabel(app,"Respond to request",0);
                assertTrue(text(app,R.id.prompt).contains("Take your time"));assertEquals("",store.get(id).currentItem().answer());
                app.recreate();assertTrue(text(app,R.id.prompt).contains("Take your time"));clickLabel(app,"Continue",0);
                awaitMic(app);capture(app,ctx,"en_year");
                waitFor("reviewable spoken year",100,()->!store.get(id).currentItem().answer().isEmpty());
                String heard=store.get(id).currentItem().answer();
                android.util.Log.i("MariaQA","MMSE30 synthetic year draft: "+heard);
                assertEquals("spoken",store.get(id).currentItem().source());
                String normalized=ExamProtocol.normal(heard);
                if (!normalized.contains("2026") && !normalized.contains("twenty twenty six") && !normalized.contains("two thousand twenty six")) {
                    assertNull(store.get(id).currentItem().mark());assertNull(store.get(id).currentItem().suggestion());
                    tap(app,R.id.replay_answer);
                    saveText(app,"2026",true);
                    assertEquals("spoken-reviewed",store.get(id).currentItem().source());
                }
                tap(app,R.id.primary_action);
                waitFor("confirmed spoken year suggestion",60,()->store.get(id).items().get(0).suggestion()!=null);
                assertEquals(Integer.valueOf(1),store.get(id).items().get(0).suggestion());
                assertNull(store.get(id).items().get(0).mark());
            }
        }
    }
    @Test public void uncertainMonthAndExaminerCorrectionStayDistinct() throws Exception {
        Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Assume.assumeTrue(ctx.getPackageName().endsWith(".qa") && "true".equals(
                InstrumentationRegistry.getArguments().getString("physical")));
        MariaService service=new MariaService(ctx);
        assertEquals("REVIEW",service.request("/interpret","Nobyembe po ngayon.","month").getString("value"));
        assertEquals("November",service.request("/interpret","Nobyembre po ngayon.","month").getString("value"));
    }

    @Test public void recordedAnswersCoverEverySpokenTurnAndRemainReviewable() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Assume.assumeTrue(ctx.getPackageName().equals("app.neurolingua.mobile.qa") && "true".equals(
                InstrumentationRegistry.getArguments().getString("fullAudio")));
        String[] recordings = {"en_year", "full_season", "full_date", "mix_tuesday", "fil_month",
                "full_region", "full_county", "full_city", "full_site", "full_floor", "full_register",
                "full_subtract", "full_recall", "full_clock", "full_brush", "full_repeat"};
        ExamProtocol.Setup setup = new ExamProtocol.Setup(false, false, false, false, "Winter", "East", "Lake",
                "Boston", "City hospital", "Second floor", new String[]{"river", "table", "leaf"}, "bread",
                "clock", "brush", "The birds are singing");
        MariaService service = new MariaService(ctx);
        assertTrue("Run on the paired QA phone", service.isPaired());
        try (AssessmentStore store = new AssessmentStore(ctx, null)) {
            long visit = store.full.start(FullAssessmentTest.DAY, setup);
            store.full.welcome(visit);
            for (String recording : recordings) {
                Assessment.Item item = store.get(visit).currentItem();
                int position = item.position();
                if (position == 13) store.full.registration(visit, 1, true);
                String language = recording.equals("mix_tuesday") || recording.equals("fil_month") ? "tl" : "en";
                short[] pcm = WhisperReferenceTest.reference(ctx, recording);
                String draft;
                try { draft = WhisperInput.transcribe(ctx.getAssets(), pcm, language); }
                finally { Arrays.fill(pcm, (short) 0); }
                assertFalse("No transcript for " + recording, draft.isBlank());
                store.saveDraft(visit, position, draft, "spoken");
                store.full.confirm(visit, position, draft, "spoken");
                Assessment.Item saved = store.get(visit).items().get(position);
                assertTrue(recording, saved.confirmed());
                if (ExamProtocol.modelType(saved.type()) && saved.suggestion() == null) {
                    String value = service.request("/interpret", draft, saved.type()).getString("value");
                    store.saveInterpretation(visit, saved, value);
                }
                List<String> suggestions = new ArrayList<>();
                for (Assessment.Item point : store.get(visit).items().subList(position, position + ExamProtocol.count(position))) {
                    assertNull(recording, point.mark());
                    suggestions.add(point.suggestion() == null ? "review" : point.suggestion().toString());
                }
                android.util.Log.i("MariaQA", "FULL_AUDIO " + recording + " heard=" + draft
                        + " suggestions=" + String.join(",", suggestions));
            }
            assertEquals(24, store.get(visit).currentItem().position());
            store.full.handOver(visit);
            store.full.observe(visit, 24, new int[]{1, 0, 1});
            store.full.observe(visit, 27, new int[]{1});
            store.full.observe(visit, 28, new int[]{0});
            store.full.observe(visit, 29, new int[]{1});
            assertFalse(store.finalizeScore(visit));

            // The synthetic speaker omits only the second delayed-recall word, table (position 19).
            // Keep the untouched suggestions and any disagreements visible before examiner review.
            List<Integer> disagreements = new ArrayList<>();
            store.acceptSuggestions(visit);
            for (Assessment.Item point : store.get(visit).items().subList(0, 24)) {
                int expected = point.position() == 19 ? 0 : 1;
                if (point.mark() != null && point.mark() != expected) disagreements.add(point.position());
                if (point.mark() == null || point.mark() != expected) store.setReviewMark(visit, point.position(), expected);
            }
            assertTrue(store.finalizeScore(visit));
            assertEquals(27, store.get(visit).score());
            assertTrue("Suggestions contrary to the prerecorded answers at positions " + disagreements, disagreements.isEmpty());
        }
    }

    private void capture(ActivityScenario<MainActivity> app,Context ctx,String fixture) throws Exception {
        tap(app,R.id.voice_action);
        waitFor("microphone active",10,()->text(app,R.id.voice_status).contains("Listening"));
        SystemClock.sleep(450);playFixture(ctx,fixture);
        if("Finish recording".equals(text(app,R.id.voice_action))) tap(app,R.id.voice_action);
    }
}
