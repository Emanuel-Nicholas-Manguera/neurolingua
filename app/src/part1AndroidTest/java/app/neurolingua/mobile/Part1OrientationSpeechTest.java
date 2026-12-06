package app.neurolingua.mobile;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipFile;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;
import static org.junit.Assert.*;

public class Part1OrientationSpeechTest {
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private static short[] pcm(InputStream input) throws Exception {
        try (input) {
            byte[] data=input.readAllBytes();
            short[] audio=new short[data.length/2];
            ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(audio);
            return audio;
        }
    }

    // Offline synthetic recordings from two voices. Only the instrumentation APK carries these fixtures.
    static short[] fixture(String name) throws Exception {
        Context tests=InstrumentationRegistry.getInstrumentation().getContext();
        return pcm(tests.getAssets().open("short-orientation/"+name+".pcm"));
    }

    private WhisperInput.Hearing hear(String name,String question) throws Exception {
        return WhisperInput.hear(app.getAssets(),fixture(name),"auto",question);
    }

    @Test public void recognizesLetterNamesAndKeepsUncertainShortWordsReviewable() throws Exception {
        for (String speaker:new String[]{"david","zira"}) {
            assertEquals(speaker,"NCR",hear(speaker+"_ncr","phregion").text());
            WhisperInput.Hearing evening=hear(speaker+"_evening","daypart");
            assertTrue(speaker+" "+evening,"evening".equals(evening.text()) || "evening".equals(evening.alternative()));
        }
        assertEquals("evening",hear("david_evening","daypart").text());
        for (String name:new String[]{"david_giving","zira_living","zira_not-evening"})
            assertNotEquals(name,"evening",hear(name,"daypart").text());
        assertNotEquals("NCR",hear("david_letters-other","phregion").text());
        short[] clip=fixture("david_ncr");
        short[] padded=new short[clip.length+20800];
        System.arraycopy(clip,0,padded,4800,clip.length);
        assertEquals("NCR",WhisperInput.hear(app.getAssets(),padded,"en","phregion").text());
        String original=WhisperInput.transcribe(app.getAssets(),clip,"en");
        for(String criterion:new String[]{"","phcity","weekday","recall"}) {
            assertEquals(WhisperInput.Hearing.plain(original),WhisperInput.hear(app.getAssets(),clip,"en",criterion));
        }
        assertEquals(WhisperInput.Hearing.plain(""),WhisperInput.hear(app.getAssets(),new short[16000],"tl","daypart"));
    }

    @Test public void keepsNegationsLongAnswersAndDisagreementOutOfAutomaticChanges() {
        OrientationSpeech.Match yes=new OrientationSpeech.Match("evening","having",30,30);
        OrientationSpeech.Match different=new OrientationSpeech.Match("morning","morning",30,30);
        for(String raw:new String[]{"not evening","hindi gabi","morning or evening","I really just want to get home now"})
            assertEquals(WhisperInput.Hearing.plain(raw),OrientationSpeech.choose(raw,false,yes,yes));
        assertEquals(WhisperInput.Hearing.plain("giving"),OrientationSpeech.choose("giving",false,yes,different));
        assertEquals(new WhisperInput.Hearing("having","evening"),OrientationSpeech.choose("having",false,yes,yes));
    }

    @Test public void checkPhysicalMicrophoneWithScriptedPlayback() throws Exception {
        var arguments=InstrumentationRegistry.getArguments();
        boolean external="true".equals(arguments.getString("external"));
        Assume.assumeTrue(app.getPackageName().endsWith(".qa") && (!external || arguments.containsKey("externalRun"))
                && "true".equals(arguments.getString("orientationMic")));
        String[] fixtures={"orientation_ncr","orientation_evening","orientation_evening_human"};
        JSONArray checks=new JSONArray();
        try(ActivityScenario<MainActivity> visible=ActivityScenario.launch(MainActivity.class)) {
            var worker=Executors.newSingleThreadExecutor();
            try {
                for(String fixture:fixtures) {
                    boolean region=fixture.endsWith("ncr");
                    String expected=region ? "NCR" : "evening";
                    WhisperInput recording=new WhisperInput();
                    CountDownLatch ready=new CountDownLatch(1);
                    Handler limit=new Handler(Looper.getMainLooper());
                    var result=worker.submit(()->recording.capture(false,ready::countDown));
                    try {
                        assertTrue("Microphone ready",ready.await(3,TimeUnit.SECONDS));
                        limit.postDelayed(recording::finish,external ? 6500 : 4000);
                        SystemClock.sleep(240);
                        PhysicalVoiceTest.playFixture(app,fixture);
                        SystemClock.sleep(220);
                    } finally {recording.finish();limit.removeCallbacksAndMessages(null);}
                    short[] pcm=result.get(4,TimeUnit.SECONDS);
                    try {
                        double energy=0;
                        for(short sample:pcm) energy+=(double)sample*sample;
                        var heard=WhisperInput.hear(app.getAssets(),pcm,"en",region ? "phregion" : "daypart");
                        short[] source;
                        try(InputStream wav=Files.newInputStream(new File(app.getFilesDir(),"voice-fixtures/"+fixture+".wav").toPath())) {
                            wav.skipNBytes(44); // External QA driver writes mono 16 kHz PCM with the standard WAV header.
                            source=pcm(wav);
                        }
                        checks.put(new JSONObject().put("fixture",fixture).put("ms",pcm.length/16)
                                .put("rms",Math.round(Math.sqrt(energy/Math.max(1,pcm.length))))
                                .put("envelopeCorrelation",envelopeCorrelation(pcm,source))
                                .put("primary",expected.equalsIgnoreCase(heard.text()))
                                .put("alternative",expected.equalsIgnoreCase(heard.alternative())));
                    } finally {Arrays.fill(pcm,(short)0);}
                }
            } finally {worker.shutdownNow();}
        }
        Files.write(new File(app.getFilesDir(),"orientation-microphone-check.json").toPath(),
                checks.toString().getBytes(StandardCharsets.UTF_8));
        assertEquals(fixtures.length,checks.length());
    }

    private static double[] envelope(short[] signal) {
        double[] values=new double[signal.length/160];
        for(int i=0;i<values.length;i++) {
            double energy=0;
            for(int j=i*160;j<(i+1)*160;j++) energy+=(double)signal[j]*signal[j];
            values[i]=Math.log1p(Math.sqrt(energy/160));
        }
        return values;
    }

    // Distinguish the scripted playback pattern from a loud room. No microphone audio is written to disk.
    private static double envelopeCorrelation(short[] captured,short[] reference) {
        double[] recording=envelope(captured),target=envelope(reference);
        double best=0;
        for(int offset=0;offset+target.length<=recording.length;offset++) {
            double x=0,y=0,xx=0,yy=0,xy=0;
            for(int i=0;i<target.length;i++) {
                double a=recording[offset+i],b=target[i];
                x+=a;y+=b;xx+=a*a;yy+=b*b;xy+=a*b;
            }
            double n=target.length;
            double magnitude=Math.sqrt(Math.max(0,(xx-x*x/n)*(yy-y*y/n)));
            if(magnitude>0) best=Math.max(best,(xy-x*y/n)/magnitude);
        }
        return best;
    }

    // Optional private evaluation set on a physical QA install. Source recordings stay out of the APK.
    @Test public void replayPrivateEvaluationSet() throws Exception {
        Assume.assumeTrue(app.getPackageName().endsWith(".qa") &&
                "true".equals(InstrumentationRegistry.getArguments().getString("orientationEvaluation")));
        File archive=new File(app.getFilesDir(),"orientation-evaluation.zip");
        JSONArray results=new JSONArray();
        try(ZipFile zip=new ZipFile(archive)) {
            JSONArray rows;
            try(InputStream in=zip.getInputStream(zip.getEntry("cases.json"))) {
                rows=new JSONArray(new String(in.readAllBytes(),StandardCharsets.UTF_8));
            }
            for(int i=0;i<rows.length();i++) {
                JSONObject row=rows.getJSONObject(i);
                short[] audio=pcm(zip.getInputStream(zip.getEntry(row.getString("id")+".pcm")));
                String base=WhisperInput.transcribe(app.getAssets(),audio,"auto");
                long begin=SystemClock.elapsedRealtime();
                WhisperInput.Hearing heard=WhisperInput.hear(app.getAssets(),audio,"auto",row.getString("criterion"));
                results.put(row.put("original",base).put("text",heard.text()).put("alternative",heard.alternative())
                        .put("ms",SystemClock.elapsedRealtime()-begin));
                Arrays.fill(audio,(short)0);
            }
        }
        Files.write(new File(app.getFilesDir(),"orientation-results.json").toPath(),results.toString().getBytes(StandardCharsets.UTF_8));
        assertTrue(results.length()>0);
    }
}
