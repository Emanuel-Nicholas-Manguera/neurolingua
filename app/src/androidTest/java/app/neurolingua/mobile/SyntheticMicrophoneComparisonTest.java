package app.neurolingua.mobile;

import static app.neurolingua.mobile.PhysicalVoiceTest.playFixture;
import static app.neurolingua.mobile.PhysicalVoiceTest.waitFor;
import static org.junit.Assert.*;

import android.Manifest;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.Assume;
import org.junit.Test;

/** Hands the Windows comparator one temporary take per fixed synthetic phrase. */
public class SyntheticMicrophoneComparisonTest {
    @Test public void collectFixedPhrases() throws Exception {
        Instrumentation inst = InstrumentationRegistry.getInstrumentation();
        Context context = inst.getTargetContext();
        Bundle args = InstrumentationRegistry.getArguments();
        Assume.assumeTrue(context.getPackageName().equals("app.neurolingua.mobile.qa")
                && "true".equals(args.getString("external"))
                && "true".equals(args.getString("collectSynthetic")));
        String run = args.getString("externalRun", "");
        assertTrue(run.matches("[0-9a-f]{32}"));
        inst.getUiAutomation().grantRuntimePermission(context.getPackageName(), Manifest.permission.RECORD_AUDIO);
        String[] phrases = {"en_start","fil_tuesday","mix_history","fil_monday","fil_alt","fil_negation",
                "fil_history","mix_start","en_year","fil_start","mix_tuesday","fil_month","en_history","mix_year","en_probe"};
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            PhysicalVoiceTest.tap(screen, R.id.help);
            for (String phrase : phrases) collect(context, run, phrase);
        }
    }

    private static void collect(Context context, String run, String phrase) throws Exception {
        WhisperInput microphone = new WhisperInput();
        CountDownLatch ready = new CountDownLatch(1);
        FutureTask<short[]> recording = new FutureTask<>(() -> microphone.capture(false, ready::countDown));
        new Thread(recording, "synthetic-phrase-microphone").start();
        File file = new File(context.getCacheDir(), "qa-precision-" + run + "-" + phrase + ".pcm");
        short[] samples = null;
        try {
            assertTrue("Physical microphone ready", ready.await(5, TimeUnit.SECONDS));
            SystemClock.sleep(500);
            playFixture(context, phrase);
            microphone.finish();
            samples = recording.get(10, TimeUnit.SECONDS);
            assertTrue(samples.length >= WhisperInput.RATE / 4 && samples.length <= 8 * WhisperInput.RATE);
            ByteBuffer bytes = ByteBuffer.allocate(samples.length * 2).order(ByteOrder.LITTLE_ENDIAN);
            bytes.asShortBuffer().put(samples);
            try {
                Files.write(file.toPath(), bytes.array());
            } finally {
                Arrays.fill(bytes.array(), (byte) 0);
            }
            Log.i(PhysicalVoiceTest.TAG, "SYNTHETIC_TAKE " + phrase + " run=" + run + " samples=" + samples.length);
            waitFor("Windows to receive the temporary synthetic take", 12, () -> !file.exists());
        } finally {
            microphone.cancel();
            if (samples != null) Arrays.fill(samples, (short) 0);
            Files.deleteIfExists(file.toPath());
        }
    }
}
