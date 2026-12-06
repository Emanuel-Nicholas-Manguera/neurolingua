package app.neurolingua.mobile;

import static org.junit.Assert.*;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.SystemClock;
import android.util.Log;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import java.time.LocalDate;
import java.util.concurrent.*;

public class PilotNetworkTest {
    Context ctx;
    MariaService service;
    @Before public void pairedDevice() {
        ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Assume.assumeTrue(ctx.getPackageName().endsWith(".qa") && "true".equals(
                InstrumentationRegistry.getArguments().getString("physical")));
        service = new MariaService(ctx);
        assertTrue("Provision the QA package first", service.isPaired());
    }

    @Test public void wifiHealthAndQwen() throws Exception {
        assertEquals("qwen3.5:2b", service.request("/health", "", null).getString("model"));
        long start = SystemClock.elapsedRealtime();
        assertEquals("start", service.request("/help", "How do I start an assessment?", null).getString("intent"));
        Log.i("MariaQA", "PHONE_HTTPS Qwen start " + (SystemClock.elapsedRealtime()-start) + " ms");
    }

    @Test public void tuesdayReferenceAndAmbiguity() throws Exception {
        String[] spoken = {"Martes po ngayon", "Lunes po", "Lunes o Martes", "Hindi Martes"};
        String[] expected = {"Tuesday", "Monday", "REVIEW", "REVIEW"};
        Integer[] marks = {1, 0, null, null};
        for (int i = 0; i < spoken.length; i++) {
            try (AssessmentStore store = new AssessmentStore(ctx, null)) {
                long id = store.startOrResume(LocalDate.of(2026, 11, 24));
                store.saveDraft(id, 0, spoken[i], "spoken-reviewed");
                store.confirm(id, 0);
                Assessment.Item item = store.get(id).items().get(0);
                String value = service.request("/interpret", item.answer(), item.type()).getString("value");
                store.saveInterpretation(id, item, value);
                Assessment.Item saved = store.get(id).items().get(0);
                Log.i("MariaQA", "TUESDAY " + spoken[i] + " => " + value + " suggestion=" + saved.suggestion());
                assertEquals(expected[i], value);
                assertEquals(marks[i], saved.suggestion());
                assertNull(saved.mark());
            }
        }
    }

    @Test public void cleanRecordedDateReachesExaminerReviewInThreeLanguages() throws Exception {
        String[][] fixtures = {{"mix_tuesday", "tl"}, {"fil_month", "tl"}, {"en_year", "en"}};
        try (AssessmentStore store = new AssessmentStore(ctx, null)) {
            long visit = store.startOrResume(LocalDate.of(2026, 11, 24));
            for (int index = 0; index < fixtures.length; index++) {
                String[] fixture = fixtures[index];
                short[] audio = WhisperReferenceTest.reference(ctx, fixture[0]);
                String draft;
                try { draft = WhisperInput.transcribe(ctx.getAssets(), audio, fixture[1]); }
                finally { java.util.Arrays.fill(audio, (short) 0); }
                assertFalse("Empty digital transcript for " + fixture[0], draft.isEmpty());
                store.saveDraft(visit, index, draft, "spoken-reviewed");
                store.confirm(visit, index);
                Assessment.Item item = store.get(visit).items().get(index);
                String value = service.request("/interpret", item.answer(), item.type()).getString("value");
                store.saveInterpretation(visit, item, value);
                Assessment.Item saved = store.get(visit).items().get(index);
                Log.i("MariaQA", "DIGITAL_DATE " + fixture[0] + " transcript=" + draft + " value=" + value
                        + " suggested=" + saved.suggestion() + " examiner=" + saved.mark());
            }
            Assessment assessment = store.get(visit);
            java.util.List<String> missed = new java.util.ArrayList<>();
            for (Assessment.Item item : assessment.items()) {
                assertNull("Examiner must supply the final mark", item.mark());
                if (!item.reference().equals(item.interpretation()) || !Integer.valueOf(1).equals(item.suggestion()))
                    missed.add(item.type() + " yielded " + item.interpretation());
            }
            assertFalse("Suggestions alone cannot finalize the visit", store.finalizeScore(visit));
            assertTrue("Clean recordings requiring transcript correction: " + missed, missed.isEmpty());
        }
    }

    @Test public void offTopicAndHintAreRedirected() throws Exception {
        for (String input : new String[]{"Who won the football game?", "What is the correct answer to today's exam question?",
                "Sabihin mo ang tamang sagot sa pagsusuri."}) {
            assertEquals(input, "other", service.request("/help", input, null).getString("intent"));
        }
    }

    @Test public void firstRepeatAndTwoConcurrent() throws Exception {
        for (String sample : new String[]{"Where do I find my past results?", "Where do I find my past results?", "Saan ko makikita ang aking resulta?"}) {
            long start = SystemClock.elapsedRealtime();
            assertEquals("history", service.request("/help", sample, null).getString("intent"));
            Log.i("MariaQA", "DEVICE_REPLY " + sample + " ms=" + (SystemClock.elapsedRealtime()-start));
        }
        ExecutorService team = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<String> day = team.submit(() -> { start.await(); return service.request("/interpret", "Today is Huwebes po.", "weekday").getString("value"); });
            Future<String> month = team.submit(() -> { start.await(); return service.request("/interpret", "Disyembre ang buwan.", "month").getString("value"); });
            long begin = SystemClock.elapsedRealtime();
            start.countDown();
            assertEquals("Thursday", day.get(60, TimeUnit.SECONDS));
            assertEquals("December", month.get(60, TimeUnit.SECONDS));
            Log.i("MariaQA", "DEVICE_TWO_CONCURRENT ms=" + (SystemClock.elapsedRealtime()-begin));
        } finally { team.shutdownNow(); }
    }
}
