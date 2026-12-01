package app.neurolingua.mobile;

import static org.junit.Assert.*;
import android.content.Context;
import android.util.Log;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Assume;
import org.junit.Test;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Digital reference for separating recognition errors from acoustic test-fixture errors. */
public class WhisperReferenceTest {
    static boolean containsWord(String transcript, String word) {
        return Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])" + Pattern.quote(word)
                + "(?![\\p{L}\\p{N}])").matcher(transcript).find();
    }

    @Test public void physicalSpeechChecksRequireStandaloneWords() {
        assertTrue(containsWord("Hindi po MARTES, ang sagot ko.", "martes"));
        assertFalse(containsWord("Hindi pumartes ang sagut ko.", "martes"));
        assertFalse(containsWord("Lunes po, Martes.", "o"));
    }

    @Test public void quietPauseDoesNotEndAManualAnswerOrATypicalHandsFreeCorrection() {
        int rate = WhisperInput.RATE;
        // Two seconds of speech followed by 3.2 seconds of true silence.
        assertFalse("Manual capture must wait for Finish recording",
                WhisperInput.endsOnSilence(52 * rate / 10, 2 * rate, false));
        assertFalse("Allow a pause before a hands-free correction",
                WhisperInput.endsOnSilence(52 * rate / 10, 2 * rate, true));
        assertTrue("Hands-free turns still end after sustained silence",
                WhisperInput.endsOnSilence(10 * rate, 2 * rate, true));
        assertTrue("An empty hands-free turn ends",
                WhisperInput.endsOnSilence(8 * rate, 0, true));
        assertFalse("A manually opened microphone can wait for the first words",
                WhisperInput.endsOnSilence(8 * rate, 0, false));
    }

    private static double[] lowPassKernel(double cutoff, int radius, double fraction) {
        double[] weights = new double[2 * radius + 1];
        double sum = 0;
        for (int tap = -radius; tap <= radius; tap++) {
            double distance = tap - fraction;
            if (Math.abs(distance) >= radius) continue;
            double angle = Math.PI * distance / radius;
            double window = .42 + .5 * Math.cos(angle) + .08 * Math.cos(2 * angle);
            double sinc = distance == 0 ? cutoff : Math.sin(Math.PI * cutoff * distance) / (Math.PI * distance);
            weights[tap + radius] = window * sinc;
            sum += weights[tap + radius];
        }
        for (int i = 0; i < weights.length; i++) weights[i] /= sum;
        return weights;
    }

    // TTS WAVs on the pilot phone are 24 kHz. Filter before decimating so energy
    // above the 8 kHz output limit cannot alias into the reference speech.
    static short[] toWhisperRate(short[] source, int sourceRate) {
        final int rate = WhisperInput.RATE;
        if (sourceRate == rate) return source;
        double cutoff = .96 * Math.min(1.0, (double) rate / sourceRate);
        int radius = (int) Math.ceil(16 / cutoff);
        double[][] kernels = new double[256][];
        short[] output = new short[Math.toIntExact((long) source.length * rate / sourceRate)];
        for (int i = 0; i < output.length; i++) {
            long position = (long) i * sourceRate;
            int center = (int) (position / rate);
            int phase = (int) (position % rate * kernels.length / rate);
            if (kernels[phase] == null) kernels[phase] = lowPassKernel(cutoff, radius, (double) phase / kernels.length);
            double sample = 0;
            int first = Math.max(-radius, -center);
            int last = Math.min(radius, source.length - 1 - center);
            for (int tap = first; tap <= last; tap++) sample += source[center + tap] * kernels[phase][tap + radius];
            output[i] = (short) Math.round(Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sample)));
        }
        return output;
    }

    @Test public void resamplingPreservesSpeechBandAndRejectsAliasedHighFrequencies() {
        int rate = 24000;
        for (int frequency : new int[]{1000, 10000}) {
            short[] tone = new short[rate / 4];
            for (int i = 0; i < tone.length; i++)
                tone[i] = (short) Math.round(10000 * Math.sin(2 * Math.PI * frequency * i / rate));
            short[] result = toWhisperRate(tone, rate);
            assertEquals(4000, result.length);
            double sum = 0;
            for (int i = 64; i < result.length - 64; i++) sum += (double) result[i] * result[i];
            double gain = Math.sqrt(2 * sum / (result.length - 128)) / 10000;
            if (frequency == 1000) assertEquals("1 kHz amplitude", 1.0, gain, .02);
            else assertTrue("10 kHz must not fold into 6 kHz, gain=" + gain, gain < .01);
        }
    }

    static short[] reference(Context ctx,String name) throws Exception {
        ByteBuffer bytes=ByteBuffer.wrap(Files.readAllBytes(new File(ctx.getFilesDir(),"voice-fixtures/"+name+".wav").toPath()))
                .order(ByteOrder.LITTLE_ENDIAN);
        bytes.position(12);
        int hz=0;
        while(bytes.remaining()>=8) {
            byte[] tag=new byte[4];bytes.get(tag);int len=bytes.getInt();int start=bytes.position();
            String id=new String(tag,StandardCharsets.US_ASCII);
            if(id.equals("fmt ")) {
                assertEquals(1,bytes.getShort());assertEquals(1,bytes.getShort());hz=bytes.getInt();
                bytes.position(start+14);assertEquals(16,bytes.getShort());
            }
            if(id.equals("data")) {
                assertTrue(hz>0);int frames=Math.min(len,bytes.remaining())/2;
                short[] pcm = new short[frames];
                for (int i = 0; i < pcm.length; i++) pcm[i] = bytes.getShort();
                return toWhisperRate(pcm, hz);
            }
            bytes.position(start+len+(len%2));
        }
        throw new IllegalStateException("Invalid synthetic WAV");
    }
    @Test public void cleanSourcesRetainTheWordsAndNegation() throws Exception {
        Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Assume.assumeTrue(ctx.getPackageName().endsWith(".qa") && "true".equals(InstrumentationRegistry.getArguments().getString("physical")));
        String[][] samples = {
                {"en_start", "en", "how do i start the assessment"},
                {"fil_tuesday", "tl", "martes po ngayon"},
                {"fil_monday", "tl", "lunes po"},
                {"fil_alt", "tl", "lunes o martes"},
                {"fil_negation", "tl", "hindi po martes ang sagot ko"},
                {"mix_history", "tl", "saan ko makikita ang last result ko"}
        };
        List<String> errors=new ArrayList<>();
        for(String[] sample:samples) {
            short[] pcm=reference(ctx,sample[0]);
            String text=WhisperInput.transcribe(ctx.getAssets(),pcm,sample[1]).toLowerCase(Locale.ROOT);
            Log.i("MariaQA","DIGITAL_REFERENCE "+sample[0]+" => "+text);
            String normalized = text.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
            if (!sample[2].equals(normalized)) errors.add(sample[0] + " produced “" + normalized + "”");
        }
        assertTrue(errors.toString(),errors.isEmpty());
    }

    @Test public void quietMarginsPreserveTheSpokenWeekdayAndNegation() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Assume.assumeTrue(ctx.getPackageName().endsWith(".qa")
                && "true".equals(InstrumentationRegistry.getArguments().getString("physical")));
        String[][] cases = {{"fil_tuesday", "martes po ngayon"}, {"fil_alt", "lunes o martes"},
                {"fil_negation", "hindi po martes ang sagot ko"}, {"mix_history", "saan ko makikita ang last result ko"}};
        List<String> failed = new ArrayList<>();
        for (String[] sample : cases) {
            short[] reference = reference(ctx, sample[0]);
            int lead = WhisperInput.RATE * 65 / 100;
            short[] padded = new short[Math.max(5 * WhisperInput.RATE, lead + reference.length + WhisperInput.RATE)];
            System.arraycopy(reference, 0, padded, lead, reference.length);
            String draft = WhisperInput.transcribe(ctx.getAssets(), padded, "tl");
            String words = draft.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
            Log.i("MariaQA", "DIGITAL_MARGINS " + sample[0] + " => " + words);
            if (!sample[1].equals(words)) failed.add(sample[0] + " produced " + words);
        }
        assertTrue(failed.toString(), failed.isEmpty());
    }
}
