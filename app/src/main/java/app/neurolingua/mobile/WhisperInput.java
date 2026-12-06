package app.neurolingua.mobile;

import android.annotation.SuppressLint;
import android.content.res.AssetManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** One bounded, temporary PCM turn. Audio never leaves the device. */
final class WhisperInput {
    static final int RATE = 16000;
    record Hearing(String text, String alternative) {
        static Hearing plain(String text) { return new Hearing(text,""); }
    }
    private volatile boolean finish;
    private volatile boolean cancelled;

    void finish() { finish = true; }
    void cancel() { cancelled = true; finish = true; }

    static boolean endsOnSilence(int length, int lastSpeech, boolean handsFree) {
        if (!handsFree) return false;
        int quietLimit = (lastSpeech == 0 ? 8 : 6) * RATE;
        return length - lastSpeech >= quietLimit;
    }

    short[] capture() throws IOException {
        return capture(false, () -> {});
    }

    @SuppressLint("MissingPermission") // The activity requests permission immediately before starting a turn.
    short[] capture(boolean handsFree, Runnable ready) throws IOException {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) throw new IOException("Microphone unavailable");
        AudioRecord mic = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min * 2, RATE));
        short[] buffer = new short[25 * RATE];
        int length = 0, lastSpeech = 0;
        try {
            if (mic.getState() != AudioRecord.STATE_INITIALIZED) throw new IOException("Microphone unavailable");
            mic.startRecording();
            if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IOException("Microphone did not start");
            while (!finish && length + 800 <= buffer.length) {
                int n = mic.read(buffer, length, 800);
                if (n <= 0) throw new IOException("Recording interrupted");
                if (length == 0 && !cancelled) ready.run();
                double energy = 0;
                for (int i = length; i < length + n; i++) energy += (double) buffer[i] * buffer[i];
                length += n;
                if (energy / n > 65 * 65) lastSpeech = length;
                if (endsOnSilence(length, lastSpeech, handsFree)) break;
            }
            // Quiet utterances still go to Silero. The energy threshold only determines when to stop listening.
            if (cancelled) return new short[0];
            return Arrays.copyOf(buffer, length);
        } finally {
            if (mic.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) mic.stop();
            mic.release();
            Arrays.fill(buffer, (short) 0);
        }
    }

    static String transcribe(AssetManager assets, short[] pcm, String language) throws IOException {
        if (pcm.length < RATE / 4) return "";
        System.loadLibrary("maria_speech");
        byte[] raw = VoiceDecoder.transcribe(assets, pcm, language);
        if (raw == null) throw new IOException("The speech recognizer could not transcribe this turn.");
        String text = new String(raw, StandardCharsets.UTF_8).trim();
        if (text.matches("(?is)^[\\s\\p{Punct}]*$|^[\\[(].*[\\])]$")) return "";
        return text;
    }

    static native byte[] decode(AssetManager assets, short[] pcm, String language);

    static Hearing hear(AssetManager assets, short[] pcm, String language, String criterion) throws IOException {
        String original = transcribe(assets, pcm, language);
        if (original.isEmpty() || !("daypart".equals(criterion) || "phregion".equals(criterion)))
            return Hearing.plain(original);
        try {
            return VoiceDecoder.reviewOrientation(assets, pcm, criterion, original);
        } catch (IOException | RuntimeException | UnsatisfiedLinkError e) {
            android.util.Log.w("Neurolingua", "Orientation comparison unavailable", e);
            return Hearing.plain(original);
        }
    }
}
