package app.neurolingua.mobile;

import android.app.Activity;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.speech.tts.TextToSpeech;
import android.widget.Toast;

import java.io.IOException;
import java.util.Locale;

/** One question at a time. Recorded orientation cues also work without an installed TTS voice. */
final class QuestionVoice {
    private final Activity activity;
    private final AudioAttributes audio = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private MediaPlayer player;
    private TextToSpeech engine;
    private boolean ready, initialized, closed;
    private String pendingText;

    QuestionVoice(Activity activity) { this.activity = activity; }

    void play(String asset, String text) {
        stop();
        if (asset == null) {
            pendingText = text;
            if (engine == null) {
                engine = new TextToSpeech(activity.getApplicationContext(), result ->
                        new android.os.Handler(activity.getMainLooper()).post(() -> {
                            if (closed) return;
                            initialized = true;
                            ready = result == TextToSpeech.SUCCESS && engine.setLanguage(Locale.ENGLISH) >= 0;
                            if (ready) engine.setAudioAttributes(audio);
                            speakPending();
                        }));
            } else if (ready) speakPending();
            else if (initialized) unavailable();
            return;
        }
        try (AssetFileDescriptor file = activity.getAssets().openFd(asset)) {
            player = new MediaPlayer();
            player.setAudioAttributes(audio);
            player.setDataSource(file.getFileDescriptor(), file.getStartOffset(), file.getLength());
            player.setOnPreparedListener(media -> { if (media == player) media.start(); });
            player.setOnCompletionListener(media -> { if (media == player) releasePlayer(); });
            player.setOnErrorListener((media, what, extra) -> {
                if (media == player) { releasePlayer(); unavailable(); }
                return true;
            });
            player.prepareAsync();
        } catch (IOException | RuntimeException error) {
            releasePlayer();
            unavailable();
        }
    }

    private void speakPending() {
        if (pendingText == null) return;
        String text = pendingText;
        pendingText = null;
        if (!ready || engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "exam-question") == TextToSpeech.ERROR)
            unavailable();
    }

    private void unavailable() {
        Toast.makeText(activity, "Question audio unavailable. Tap the speaker to try again.", Toast.LENGTH_LONG).show();
    }

    private void releasePlayer() {
        if (player != null) { player.release(); player = null; }
    }

    void stop() {
        pendingText = null;
        releasePlayer();
        if (ready) engine.stop();
    }

    void close() {
        closed = true;
        stop();
        if (engine != null) engine.shutdown();
    }
}
