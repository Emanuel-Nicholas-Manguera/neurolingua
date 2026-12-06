package app.neurolingua.mobile;

import android.content.Context;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.ZonedDateTime;
import org.junit.Assume;
import org.junit.Test;
import static app.neurolingua.mobile.PhysicalVoiceTest.*;
import static org.junit.Assert.*;

public class Part1OrientationReviewTest {
    // Inject a finished recording at the microphone delivery boundary, through the regular exam callback.
    private static void deliver(MainActivity activity,short[] pcm,WhisperInput.Hearing heard) {
        try {
            Field field=MainActivity.class.getDeclaredField("voice");
            field.setAccessible(true);
            MariaVoice voice=(MariaVoice)field.get(activity);
            Field question=MariaVoice.class.getDeclaredField("speechCriterion");
            question.setAccessible(true);
            assertEquals("daypart",question.get(voice));
            Field sequence=MariaVoice.class.getDeclaredField("sequence");
            sequence.setAccessible(true);
            Method method=MariaVoice.class.getDeclaredMethod("received",int.class,WhisperInput.Hearing.class,short[].class);
            method.setAccessible(true);
            method.invoke(voice,sequence.getInt(voice),heard,pcm);
        } catch(ReflectiveOperationException e) {throw new AssertionError(e);}
    }

    @Test public void examinerCanKeepReplayOrChangeTheDraftBeforeItIsScored() throws Exception {
        Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Assume.assumeTrue(ctx.getPackageName().equals("app.neurolingua.mobile.part1.qa"));
        short[] pcm=Part1OrientationSpeechTest.fixture("zira_evening");
        WhisperInput.Hearing heard=WhisperInput.hear(ctx.getAssets(),pcm,"en","daypart");
        assertEquals("evening",heard.alternative());
        short[] living=Part1OrientationSpeechTest.fixture("zira_living");
        WhisperInput.Hearing misheard=WhisperInput.hear(ctx.getAssets(),living,"en","daypart");
        assertTrue(misheard.alternative().isEmpty());
        try(AssessmentStore store=new AssessmentStore(ctx)) {
            assertEquals("Use an isolated QA install with a free visit slot",0,store.latestId(AssessmentStore.ACTIVE));
            long id=store.full.startPhilippine(ZonedDateTime.parse("2026-12-02T09:00:00+08:00"),false,false,false);
            store.full.settleLocation(id,new PhilippineOrientation.Place("","","","",""));
            for(int i=0;i<4;i++) store.full.confirm(id,i,store.get(id).items().get(i).reference(),"typed");
            store.full.presented(id,4);
            try(ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
                tap(app,R.id.start_test);
                FullExamJourneyTest ui=new FullExamJourneyTest();
                app.onActivity(a->deliver(a,living,misheard));
                assertEquals(misheard.text(),text(app,R.id.transcript));
                ui.press(app,"Examiner options");ui.press(app,"Review spoken answer");
                ui.field(app,"Transcript from recording","living");ui.press(app,"Save transcript");
                assertEquals("living",store.get(id).currentItem().answer());
                app.onActivity(a->deliver(a,pcm,heard));
                ui.press(app,ctx.getString(R.string.use_new_words));
                assertEquals(heard.text(),text(app,R.id.transcript));
                assertTrue(text(app,R.id.turn_hint).contains("Examiner options"));
                ui.press(app,"Examiner options");ui.press(app,"Review spoken answer");ui.press(app,"Keep current");
                assertEquals(heard.text(),store.get(id).currentItem().answer());
                ui.press(app,"Examiner options");ui.press(app,"Review spoken answer");ui.press(app,"Replay");
                ui.press(app,"Other possible transcript · evening");ui.press(app,"Save transcript");
                assertEquals("evening",text(app,R.id.transcript));
                Assessment.Item draft=store.get(id).currentItem();
                assertEquals("Morning",draft.reference());
                assertEquals("spoken-reviewed",draft.source());
                assertNull(draft.suggestion());assertFalse(draft.confirmed());
                tap(app,R.id.primary_action);
                Assessment.Item reviewed=store.get(id).items().get(4);
                assertTrue(reviewed.confirmed());assertEquals(Integer.valueOf(0),reviewed.suggestion());assertNull(reviewed.mark());
                assertEquals("country",store.get(id).currentItem().type());
                assertFalse(text(app,R.id.turn_hint).contains("Examiner options"));
            } finally {
                FullAssessmentTest visit=new FullAssessmentTest();
                visit.store=store;
                visit.finishSpoken(id,true,true);
                visit.observed(id,new int[]{0,0,0},0,0,0);
            }
        }
    }
}
