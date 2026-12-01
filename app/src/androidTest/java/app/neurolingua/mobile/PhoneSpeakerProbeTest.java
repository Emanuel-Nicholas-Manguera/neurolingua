package app.neurolingua.mobile;

import static app.neurolingua.mobile.PhysicalVoiceTest.*;
import static org.junit.Assert.*;
import android.Manifest;
import android.content.Context;
import android.media.*;
import android.os.SystemClock;
import android.util.Log;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Assume;
import org.junit.Test;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** Physical microphone probe. No playback capture API or injected input is used. */
public class PhoneSpeakerProbeTest {
    final Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
    static final int RATE=16000;

    static double[][] features(short[] pcm,boolean trim) {
        int lo=0,hi=pcm.length;
        if(trim) {
            int peak=1;for(short x:pcm)peak=Math.max(peak,Math.abs((int)x));
            while(lo<hi && Math.abs(pcm[lo])<peak*.035)lo++;
            while(hi>lo && Math.abs(pcm[hi-1])<peak*.035)hi--;
            lo=Math.max(0,lo-160);hi=Math.min(pcm.length,hi+160);
        }
        int n=Math.max(0,(hi-lo-400)/160+1);
        double[][] bands=new double[n][16];
        double[] window=new double[400];for(int k=0;k<400;k++)window[k]=.5-.5*Math.cos(2*Math.PI*k/399);
        for(int b=0;b<16;b++){
            double freq=220*Math.pow(1.21,b);
            double coeff=2*Math.cos(2*Math.PI*freq/RATE);
            for(int i=0;i<n;i++){
                double a=0,c=0;
                for(int j=0;j<400;j++){double next=pcm[lo+160*i+j]*window[j]+coeff*a-c;c=a;a=next;}
                bands[i][b]=Math.log(1+a*a+c*c-coeff*a*c);
            }
        }
        return bands;
    }

    static double atRate(double[][] ref,double[][] mic) {
        double best=0;
        for(int offset=0;offset+ref.length<=mic.length;offset+=2){
            double xy=0,xx=0,yy=0;
            for(int b=0;b<16;b++){
                double sx=0,sy=0,sxy=0,sxx=0,syy=0;
                for(int i=0;i<ref.length;i++){
                    double x=ref[i][b],y=mic[offset+i][b]; sx+=x;sy+=y;sxy+=x*y;sxx+=x*x;syy+=y*y;
                }
                xy+=sxy-sx*sy/ref.length;xx+=sxx-sx*sx/ref.length;yy+=syy-sy*sy/ref.length;
            }
            best=Math.max(best,xy/Math.sqrt(xx*yy+1e-10));
        }
        return best;
    }

    static double match(double[][] ref,double[][] mic) {
        // Streaming TTS and file synthesis can differ slightly in speaking rate. Apply the same
        // alignment search to all candidate phrases and keep the original decision thresholds.
        double best=0;
        for(int percent=88;percent<=112;percent+=3) {
            int frames=ref.length*percent/100;
            if(frames<1 || frames>mic.length)continue;
            double[][] aligned=new double[frames][];
            for(int i=0;i<frames;i++)aligned[i]=ref[Math.min(ref.length-1,i*100/percent)];
            best=Math.max(best,atRate(aligned,mic));
        }
        return best;
    }

    int probeSource() {
        AudioManager manager=ctx.getSystemService(AudioManager.class);
        boolean raw="true".equals(manager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED));
        boolean camera="true".equals(InstrumentationRegistry.getArguments().getString("cameraMic"));
        return camera?MediaRecorder.AudioSource.CAMCORDER:raw?MediaRecorder.AudioSource.UNPROCESSED:MediaRecorder.AudioSource.MIC;
    }

    short[] capture(int source, CountDownLatch ready, int requiredSamples) throws Exception {
        AudioRecord recorder=new AudioRecord(source,RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,
                Math.max(16000,AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)*2));
        try {
            assertEquals(AudioRecord.STATE_INITIALIZED,recorder.getState());recorder.startRecording();
            short[] samples=new short[requiredSamples];int n=0;
            while (n < samples.length) {
                int got = recorder.read(samples, n, Math.min(800, samples.length - n));
                assertTrue(got > 0);
                if (n == 0) {
                    AudioDeviceInfo device = recorder.getRoutedDevice();
                    assertNotNull("Active input route", device);
                    assertEquals(AudioDeviceInfo.TYPE_BUILTIN_MIC, device.getType());
                    Log.i(TAG, "SPEAKER_PROBE physical built-in microphone source=" + source);
                    ready.countDown();
                }
                n += got;
            }
            return samples;
        } finally {if(recorder.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING)recorder.stop();recorder.release();}
    }

    private static double rmsDb(short[] samples, int start, int end) {
        double power = 0;
        for (int i = start; i < end; i++) power += (double) samples[i] * samples[i];
        return 10 * Math.log10(Math.max(1, power / (end - start)) / (32768.0 * 32768.0));
    }

    // Apply the same speech-band filter to each captured sample for comparison only.
    private static short[] removeRumble(short[] samples) {
        double alpha = 1.0 / (1.0 + 2.0 * Math.PI * 180.0 / RATE);
        double previous = 0, high = 0, highTwice = 0;
        short[] filtered = new short[samples.length];
        for (int i = 0; i < samples.length; i++) {
            double next = alpha * (high + samples[i] - previous);
            highTwice = alpha * (highTwice + next - high);
            filtered[i] = (short) Math.round(Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, highTwice)));
            previous = samples[i];
            high = next;
        }
        return filtered;
    }

    private boolean evaluateNegation(int source, String processing, short[] samples, double[][][] reference)
            throws Exception {
        double quiet = rmsDb(samples, RATE / 8, RATE / 2);
        double during = rmsDb(samples, RATE, 3 * RATE);
        double[][] spectrum = features(samples, false);
        double[] scores = new double[reference.length];
        for (int i = 0; i < scores.length; i++) scores[i] = match(reference[i], spectrum);
        String words = WhisperInput.transcribe(ctx.getAssets(), samples, "tl");
        boolean hindi = WhisperReferenceTest.containsWord(words, "hindi");
        boolean martes = WhisperReferenceTest.containsWord(words, "martes");
        Log.i(TAG, String.format(Locale.ROOT,
                "QUIET_SOURCE source=%d processing=%s baselineDbfs=%.1f duringDbfs=%.1f fingerprint=%s hindi=%s martes=%s",
                source, processing, quiet, during, Arrays.toString(scores), hindi, martes));
        return hindi && martes;
    }

    @Test public void compareMicrophoneSourcesForQuietNegation() throws Exception {
        Assume.assumeTrue(ctx.getPackageName().endsWith(".qa")
                && "true".equals(InstrumentationRegistry.getArguments().getString("compareMicrophones")));
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(ctx.getPackageName(), Manifest.permission.RECORD_AUDIO);
        AudioManager manager = ctx.getSystemService(AudioManager.class);
        assertEquals("Use the agreed quiet media level", 4, manager.getStreamVolume(AudioManager.STREAM_MUSIC));
        String[] fixtures = {"fil_negation", "fil_tuesday", "fil_alt"};
        double[][][] reference = new double[fixtures.length][][];
        for (int i = 0; i < fixtures.length; i++) {
            reference[i] = features(WhisperReferenceTest.reference(ctx, fixtures[i]), true);
        }
        int[] sources = {MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_RECOGNITION};
        boolean recovered = false;
        try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
            tap(app, R.id.help);
            for (int source : sources) {
                CountDownLatch firstFrame = new CountDownLatch(1);
                FutureTask<short[]> capture = new FutureTask<>(() -> capture(source, firstFrame, 5 * RATE));
                new Thread(capture, "synthetic-input-comparison").start();
                if (!firstFrame.await(4, TimeUnit.SECONDS)) {
                    if (capture.isDone()) capture.get();
                    fail("Microphone did not deliver samples for source " + source);
                }
                SystemClock.sleep(650);
                playFixture(ctx, fixtures[0]);
                short[] samples = capture.get(10, TimeUnit.SECONDS);
                short[] filtered = removeRumble(samples);
                try {
                    recovered |= evaluateNegation(source, "original", samples, reference);
                    recovered |= evaluateNegation(source, "highpass180", filtered, reference);
                } finally {
                    Arrays.fill(samples, (short) 0);
                    Arrays.fill(filtered, (short) 0);
                }
            }
        }
        assertTrue("No microphone source retained both required words in the quiet spoken answer", recovered);
    }

    @Test public void compareExternalSpeechAcrossMicrophoneSources() throws Exception {
        Assume.assumeTrue(ctx.getPackageName().endsWith(".qa")
                && "true".equals(InstrumentationRegistry.getArguments().getString("external")));
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(ctx.getPackageName(), Manifest.permission.RECORD_AUDIO);
        int[] sources = {MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.VOICE_COMMUNICATION};
        String[] fixtures = {"fil_negation", "fil_alt", "mix_history"};
        String[] expected = {"hindi po martes ang sagot ko", "lunes o martes", "saan ko makikita ang last result ko"};
        double[][][] references = new double[fixtures.length][][];
        for (int i = 0; i < fixtures.length; i++) {
            references[i] = features(WhisperReferenceTest.reference(ctx, fixtures[i]), true);
        }

        int[] verbatim = new int[sources.length];
        try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
            tap(app, R.id.help);
            for (int fixture = 0; fixture < fixtures.length; fixture++) {
                // Rotate the sequence so each source is tested first, middle and last.
                for (int order = 0; order < sources.length; order++) {
                    int index = (order + fixture) % sources.length;
                    int source = sources[index];
                    CountDownLatch ready = new CountDownLatch(1);
                    FutureTask<short[]> recording = new FutureTask<>(() -> capture(source, ready, 5 * RATE));
                    new Thread(recording, "synthetic-external-microphone").start();
                    if (!ready.await(6, TimeUnit.SECONDS)) {
                        if (recording.isDone()) recording.get();
                        fail("No physical samples from microphone source " + source);
                    }
                    SystemClock.sleep(650);
                    playFixture(ctx, fixtures[fixture]);
                    short[] pcm = recording.get(10, TimeUnit.SECONDS);
                    try {
                        String draft = WhisperInput.transcribe(ctx.getAssets(), pcm, "tl");
                        String words = draft.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
                        if (expected[fixture].equals(words)) verbatim[index]++;
                        double[][] recorded = features(pcm, false);
                        double[] matches = new double[references.length];
                        for (int i = 0; i < references.length; i++) matches[i] = match(references[i], recorded);
                        Log.i(TAG, String.format(Locale.ROOT,
                                "EXTERNAL_SOURCE source=%d fixture=%s baselineDbfs=%.1f duringDbfs=%.1f matches=%s draft=%s",
                                source, fixtures[fixture], rmsDb(pcm, RATE / 8, RATE / 2),
                                rmsDb(pcm, RATE, 2 * RATE), Arrays.toString(matches), draft));
                    } finally {
                        Arrays.fill(pcm, (short) 0);
                    }
                }
            }
        }
        assertEquals("Exact drafts by microphone source " + Arrays.toString(verbatim),
                fixtures.length, Arrays.stream(verbatim).max().getAsInt());
    }

    @Test public void identifyThreeSyntheticUtterancesFromTheBuiltInMicrophone() throws Exception {
        Assume.assumeTrue(ctx.getPackageName().endsWith(".qa") &&
                "true".equals(InstrumentationRegistry.getArguments().getString("physical")));
        InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(ctx.getPackageName(),Manifest.permission.RECORD_AUDIO);
        boolean shortProbe="true".equals(InstrumentationRegistry.getArguments().getString("shortProbe"));
        String[] refs=shortProbe?new String[]{"en_probe","fil_tuesday","mix_tuesday"}
                :new String[]{"approved_en","approved_fil","approved_mix"};
        MariaLanguage[] langs={MariaLanguage.EN,MariaLanguage.FIL,MariaLanguage.MIX};
        String[] intents={"history","voice","start"};
        String[] shortText={"The month is November.","Martes po ngayon.","Today is Martes po."};
        double[][][] expected=new double[3][][];
        int[] lengths=new int[3];
        for(int i=0;i<3;i++){
            short[] source=WhisperReferenceTest.reference(ctx,refs[i]);
            expected[i]=features(source,true);lengths[i]=source.length+2*RATE;
        }
        int windowLength=Arrays.stream(lengths).max().getAsInt();
        List<String> failures=new ArrayList<>();
        try(ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
            tap(app,R.id.help);AtomicReference<MariaVoice> voice=new AtomicReference<>();
            app.onActivity(a->{MariaVoice v=new MariaVoice(a);v.bind(s->{});voice.set(v);});
            try {
                for(int i=0;i<3;i++) {
                    final int idx=i;
                    boolean verified=false;
                    for(int trial=1;trial<=2 && !verified;trial++) {
                        CountDownLatch ready=new CountDownLatch(1);
                        FutureTask<short[]> recording=new FutureTask<>(()->capture(probeSource(),ready,windowLength));
                        new Thread(recording,"synthetic-acoustic-probe").start();
                        assertTrue(ready.await(4,TimeUnit.SECONDS));SystemClock.sleep(450);
                        app.onActivity(a->voice.get().speak(shortProbe?shortText[idx]:HelpAnswers.reply(intents[idx],langs[idx],null),langs[idx]));
                        short[] samples=recording.get(30,TimeUnit.SECONDS);
                        double[][] spectral=features(samples,false);Arrays.fill(samples,(short)0);
                        double[] scores=new double[3];for(int k=0;k<3;k++)scores[k]=match(expected[k],spectral);
                        Log.i(TAG,"SPEAKER_FINGERPRINT "+refs[i]+" trial="+trial+" compared EN/FIL/MIX="+Arrays.toString(scores));
                        double competitor=Math.max(scores[(i+1)%3],scores[(i+2)%3]);
                        verified=scores[i]>=.35 && scores[i]-competitor>=.08;
                    }
                    if(!verified)failures.add(refs[i]);
                }
            } finally {app.onActivity(a->voice.get().close());}
        }
        assertTrue("Unconfirmed acoustic output "+failures,failures.isEmpty());
    }
}
