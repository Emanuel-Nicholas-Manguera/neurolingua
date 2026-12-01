package app.neurolingua.mobile;

import static org.junit.Assert.*;
import android.content.Context;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.util.Log;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Generates only the fixed artificial prompts used during acoustic device QA. */
public class VoiceInventoryTest {
    @Test public void inspectInstalledVoicesAndMakeFixtures() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        org.junit.Assume.assumeTrue(ctx.getPackageName().equals("app.neurolingua.mobile.qa"));
        File dir = new File(ctx.getFilesDir(), "voice-fixtures");
        assertTrue(dir.mkdirs() || dir.isDirectory());
        for (String engine : new String[]{"com.samsung.SMT", "com.google.android.tts", "com.reecedunn.espeak"}) {
            CountDownLatch ready = new CountDownLatch(1);
            AtomicInteger initialized = new AtomicInteger(-1);
            TextToSpeech tts = new TextToSpeech(ctx, code -> { initialized.set(code); ready.countDown(); }, engine);
            try {
                if (!ready.await(10, TimeUnit.SECONDS) || initialized.get() != TextToSpeech.SUCCESS) continue;
                if (tts.getEngines().stream().noneMatch(info -> info.name.equals(engine))) continue;
                for (MariaLanguage style : new MariaLanguage[]{MariaLanguage.EN, MariaLanguage.FIL, MariaLanguage.MIX}) {
                    Voice voice = MariaVoice.chooseVoice(tts.getVoices(), style);
                    Log.i("MariaQA", "VOICE " + engine + " " + style + " " + (voice == null ? "unavailable" : voice.getName()));
                    if (voice == null) continue;
                    assertEquals(TextToSpeech.SUCCESS, tts.setVoice(voice));
                    String[][] samples = switch (style) {
                        case EN -> new String[][]{{"en_start","How do I start the assessment?"},{"en_year","Twenty twenty six."},{"en_history","Where do I see my saved results?"},{"en_tuesday","It is Tuesday today."},{"en_probe","The month is November."},
                                {"full_season","Winter."}, {"full_date","Twenty four."}, {"full_region","East."},
                                {"full_county","Lake."}, {"full_city","Boston."}, {"full_site","City hospital."},
                                {"full_floor","Second floor."}, {"full_register","River, table, leaf."},
                                {"full_subtract","Ninety-three, eighty-six, seventy-nine, seventy-two, sixty-five."},
                                {"full_recall","River and leaf."}, {"full_clock","Clock."}, {"full_brush","Brush."},
                                {"full_repeat","The birds are singing."}};
                        case FIL -> new String[][]{{"fil_start","Paano ko sisimulan ang pagsusuri?"},{"fil_tuesday","Martes po ngayon."},{"fil_monday","Lunes po."},{"fil_alt","Lunes o Martes."},{"fil_negation","Hindi po Martes ang sagot ko."},{"fil_month","Nobyembre po ngayon."},{"fil_history","Saan ko makikita ang aking resulta?"}};
                        default -> new String[][]{{"mix_start","Paano mag-start ng assessment?"},{"mix_tuesday","Today is Martes po."},{"mix_history","Saan ko makikita ang last result ko?"},{"mix_year","Ang year ay twenty twenty six."}};
                    };
                    String helpIntent = style == MariaLanguage.EN ? "history" : style == MariaLanguage.FIL ? "voice" : "start";
                    String[][] extended = java.util.Arrays.copyOf(samples, samples.length + 1);
                    extended[samples.length] = new String[]{"approved_" + style.name().toLowerCase(Locale.ROOT),
                            HelpAnswers.reply(helpIntent,style,null)};
                    for (String[] sample : extended) {
                        File file = new File(dir, sample[0] + ".wav");
                        if (file.isFile() && file.length() > 200) continue;
                        CountDownLatch done = new CountDownLatch(1);
                        AtomicInteger status = new AtomicInteger(-1);
                        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                            public void onStart(String id) {}
                            public void onDone(String id) { status.set(0); done.countDown(); }
                            public void onError(String id) { done.countDown(); }
                        });
                        int start = tts.synthesizeToFile(sample[1], new Bundle(), file, sample[0]);
                        if (start == TextToSpeech.SUCCESS && done.await(8, TimeUnit.SECONDS) && status.get() == 0)
                            Log.i("MariaQA", "FIXTURE " + sample[0] + " " + file.length());
                    }
                }
            } finally { tts.shutdown(); }
        }
        assertTrue(new File(dir, "en_start.wav").length() > 200);
    }
}
