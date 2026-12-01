package app.neurolingua.mobile;

import static org.junit.Assert.*;
import android.Manifest;
import android.app.Instrumentation;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import java.io.File;
import java.util.Locale;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/** Acoustic tests use an ordinary microphone. The fixture is played aloud; PCM is never injected. */
public class PhysicalVoiceTest {
    static final String TAG = "MariaQA";
    private static final AtomicInteger externalSequence = new AtomicInteger();
    final Instrumentation inst = InstrumentationRegistry.getInstrumentation();
    final Context ctx = inst.getTargetContext();

    @Before public void qaDevice() {
        Assume.assumeTrue(ctx.getPackageName().endsWith(".qa") &&
                "true".equals(InstrumentationRegistry.getArguments().getString("physical")));
        inst.getUiAutomation().grantRuntimePermission(ctx.getPackageName(), Manifest.permission.RECORD_AUDIO);
    }

    static void waitFor(String what, int seconds, BooleanSupplier predicate) {
        long end = SystemClock.elapsedRealtime() + seconds * 1000L;
        do {
            if (predicate.getAsBoolean()) return;
            SystemClock.sleep(140);
        } while (SystemClock.elapsedRealtime() < end);
        fail("Timed out waiting for " + what);
    }

    static <T> T read(ActivityScenario<MainActivity> screen, Function<MainActivity,T> fn) {
        AtomicReference<T> result = new AtomicReference<>();
        screen.onActivity(a -> result.set(fn.apply(a)));
        return result.get();
    }

    static String text(ActivityScenario<MainActivity> screen, int id) {
        return read(screen, a -> ((TextView) a.findViewById(id)).getText().toString());
    }

    static void tap(ActivityScenario<MainActivity> screen, int id) {
        screen.onActivity(a -> {
            a.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            android.view.View widget = a.findViewById(id);
            assertNotNull("Missing widget " + id, widget);
            assertTrue("Disabled widget " + id, widget.isEnabled());
            assertTrue(widget.performClick());
        });
    }

    static void playFixture(Context context, String name) throws Exception {
        File wav = new File(context.getFilesDir(), "voice-fixtures/" + name + ".wav");
        assertTrue(wav.getName() + " must be synthesized first", wav.length() > 200);
        if ("true".equals(InstrumentationRegistry.getArguments().getString("external"))) {
            String run = InstrumentationRegistry.getArguments().getString("externalRun");
            if (run == null) {
                Log.i(TAG, "EXTERNAL_FIXTURE " + name);
                SystemClock.sleep(3900);
                return;
            }
            assertTrue("Expected a QA playback run identifier", run.matches("[0-9a-f]{32}"));
            int sequence = externalSequence.incrementAndGet();
            File done = new File(context.getCacheDir(), "maria-playback-" + run + "-" + sequence);
            Log.i(TAG, "EXTERNAL_FIXTURE " + name + " run=" + run + " seq=" + sequence);
            try {
                waitFor("Windows to finish the test phrase", 12, done::isFile);
                SystemClock.sleep(220);
            } finally {
                if (done.exists() && !done.delete()) Log.w(TAG, "Could not remove the QA playback signal");
            }
            return;
        }
        MediaPlayer player = new MediaPlayer();
        try {
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            player.setDataSource(wav.getAbsolutePath());
            player.prepare();
            boolean slow = "true".equals(InstrumentationRegistry.getArguments().getString("slowTestSpeech"));
            float pace = slow ? 0.78f : 1.0f;
            if (slow) player.setPlaybackParams(new android.media.PlaybackParams().setSpeed(pace).setPitch(1.0f));
            player.start();
            SystemClock.sleep((long)(player.getDuration() / pace) + 100L);
        } finally { player.release(); }
    }

    static void captureFixture(ActivityScenario<MainActivity> screen, Context ctx, String sample) throws Exception {
        tap(screen, R.id.voice_action);
        waitFor("microphone ready", 5, () -> text(screen, R.id.voice_status).contains("Listening"));
        SystemClock.sleep(500);
        playFixture(ctx, sample);
        if ("Finish recording".equals(text(screen, R.id.voice_action))) tap(screen, R.id.voice_action);
        AtomicReference<String> previous = new AtomicReference<>("");
        waitFor("Whisper return", 95, () -> {
            String status = text(screen, R.id.voice_status);
            if (!status.equals(previous.getAndSet(status))) Log.i(TAG, "CAPTURE_STATE " + sample + " " + status);
            return status.contains("transcript") || status.contains("clear speech") || status.contains("unavailable");
        });
    }

    @Test public void englishMic() throws Exception { microphone(MariaLanguage.EN); }
    @Test public void playForIndependentLaptopMicrophone() throws Exception {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("externalOutput")));
        boolean approved = "true".equals(InstrumentationRegistry.getArguments().getString("approvedOutput"));
        String captureRun = InstrumentationRegistry.getArguments().getString("captureRun", "");
        String[] names=approved ? new String[]{"approved_en","approved_fil","approved_mix"}
                : new String[]{"en_probe","fil_tuesday","mix_tuesday"};
        String[] words={"The month is November.","Martes po ngayon.","Today is Martes po."};
        String[] intents={"history", "voice", "start"};
        MariaLanguage[] langs={MariaLanguage.EN,MariaLanguage.FIL,MariaLanguage.MIX};
        try(ActivityScenario<MainActivity> screen=ActivityScenario.launch(MainActivity.class)) {
            tap(screen,R.id.help);
            AtomicReference<MariaVoice> voice=new AtomicReference<>();
            screen.onActivity(a->{MariaVoice v=new MariaVoice(a);v.bind(s -> {});voice.set(v);});
            try {
                for(int i=0;i<names.length;i++) {
                    final int idx=i;
                    Log.i(TAG,"EXTERNAL_CAPTURE " + names[i] + " run=" + captureRun);
                    SystemClock.sleep(1300);
                    String phrase = approved ? HelpAnswers.reply(intents[idx], langs[idx], null) : words[idx];
                    screen.onActivity(a -> voice.get().speak(phrase,langs[idx]));
                    waitFor("TTS finished",12,() -> !text(screen,R.id.voice_status).contains("Reading"));
                    assertFalse(text(screen,R.id.voice_status).contains("unavailable"));
                    SystemClock.sleep(4200);
                }
            } finally {screen.onActivity(a -> voice.get().close());}
        }
    }
    @Test public void filipinoMic() throws Exception { microphone(MariaLanguage.FIL); }
    @Test public void taglishMic() throws Exception { microphone(MariaLanguage.MIX); }
    @Test public void englishSpeaker() throws Exception { speaker(MariaLanguage.EN); }
    @Test public void filipinoSpeaker() throws Exception { speaker(MariaLanguage.FIL); }
    @Test public void taglishSpeaker() throws Exception { speaker(MariaLanguage.MIX); }
    @Test public void mixedAlternativesAndSpokenNegationRemainInDraft() throws Exception {
        MariaLanguage.FIL.select(ctx);
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            tap(screen, R.id.help);
            captureFixture(screen,ctx,"fil_alt");
            String alternatives=text(screen,R.id.chat_input).toLowerCase(Locale.ROOT);
            Log.i(TAG,"ALTERNATIVES " + alternatives);
            screen.onActivity(a -> ((EditText)a.findViewById(R.id.chat_input)).setText(""));
            captureFixture(screen,ctx,"fil_negation");
            String negative=text(screen,R.id.chat_input).toLowerCase(Locale.ROOT);
            Log.i(TAG,"NEGATION " + negative);
            assertTrue(alternatives, WhisperReferenceTest.containsWord(alternatives, "lunes")
                    && WhisperReferenceTest.containsWord(alternatives, "o")
                    && WhisperReferenceTest.containsWord(alternatives, "martes"));
            assertTrue(negative, WhisperReferenceTest.containsWord(negative, "hindi")
                    && WhisperReferenceTest.containsWord(negative, "martes"));
            assertEquals("lunes o martes", alternatives.replaceAll("[^\\p{L}\\p{N}]+", " ").trim());
            assertEquals("hindi po martes ang sagot ko", negative.replaceAll("[^\\p{L}\\p{N}]+", " ").trim());
        }
    }

    private void microphone(MariaLanguage lang) throws Exception {
            lang.select(ctx);
            try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
                tap(screen, R.id.help);
                String file = switch (lang) { case EN -> "en_start"; case FIL -> "fil_tuesday"; default -> "mix_history"; };
                long start = SystemClock.elapsedRealtime();
                captureFixture(screen, ctx, file);
                String result = text(screen, R.id.chat_input);
                Log.i(TAG, "ACOUSTIC_INPUT " + lang + " fixture=" + file + " transcript=" + result
                        + " ms=" + (SystemClock.elapsedRealtime() - start));
                String lower = result.toLowerCase(Locale.ROOT);
                boolean correct = switch (lang) {
                    case EN -> WhisperReferenceTest.containsWord(lower, "start")
                            && (WhisperReferenceTest.containsWord(lower, "test") || WhisperReferenceTest.containsWord(lower, "assessment"));
                    case FIL -> WhisperReferenceTest.containsWord(lower, "martes") && !lower.matches(".*\\b(o|hindi|lunes|mayo)\\b.*");
                    default -> WhisperReferenceTest.containsWord(lower, "result")
                            && (WhisperReferenceTest.containsWord(lower, "ko") || WhisperReferenceTest.containsWord(lower, "saan"));
                };
                assertTrue("Spoken content must survive review: " + result, correct);
            }
    }
    private void speaker(MariaLanguage lang) throws Exception {
            lang.select(ctx);
            try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
                tap(screen, R.id.help);
                // A second ordinary AudioRecord independently listens to the real production TTS playback.
                String phrase = switch (lang) { case EN -> "The month is November."; case FIL -> "Martes po ngayon."; default -> "Today is Martes po."; };
                AtomicReference<MariaVoice> voice = new AtomicReference<>();
                screen.onActivity(a -> {
                    MariaVoice controller = new MariaVoice(a);
                    controller.bind(words -> {});
                    voice.set(controller);
                });
                WhisperInput probe = new WhisperInput();
                FutureTask<short[]> heard = new FutureTask<>(probe::capture);
                Thread thread = new Thread(heard, "synthetic-output-check");
                thread.start();
                try {
                    SystemClock.sleep(700);
                    screen.onActivity(a -> voice.get().speak(phrase, lang));
                    waitFor("playback completion", 12, () -> !text(screen, R.id.voice_status).contains("Reading"));
                    String feedback = text(screen, R.id.voice_status);
                    assertFalse(feedback, feedback.contains("unavailable"));
                    SystemClock.sleep(450);
                    probe.finish();
                    short[] pcm = heard.get(33, java.util.concurrent.TimeUnit.SECONDS);
                    String output;
                    try { output = WhisperInput.transcribe(ctx.getAssets(), pcm, lang.whisper); }
                    finally { java.util.Arrays.fill(pcm, (short)0); }
                    Log.i(TAG, "ACOUSTIC_OUTPUT " + lang + " samples=" + pcm.length + " heard=" + output);
                    String expected = lang == MariaLanguage.EN ? "november" : "martes";
                    assertTrue("Physical speaker verification: " + output, WhisperReferenceTest.containsWord(output, expected));
                } finally {
                    probe.cancel();
                    screen.onActivity(a -> voice.get().close());
                }
            }
    }
}
