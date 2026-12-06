package app.neurolingua.mobile;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import java.util.Arrays;

/** Owns the original microphone samples for one assessment answer under review. */
final class AnswerRecording {
    private short[] samples;
    private AudioTrack player;

    boolean available() { return samples != null; }

    void replace(short[] next) {
        clear();
        samples = next;
    }

    void clear() {
        stopPlayback();
        if (samples != null) Arrays.fill(samples, (short) 0);
        samples = null;
    }

    void stopPlayback() {
        if (player == null) return;
        AudioTrack old = player;
        player = null;
        old.release();
    }

    void play(Handler main, Runnable finished) {
        if (samples == null) throw new IllegalStateException("No answer to replay");
        stopPlayback();
        AudioFormat format = new AudioFormat.Builder().setSampleRate(WhisperInput.RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build();
        player = new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(format).setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.length * Short.BYTES).build();
        if (player.write(samples, 0, samples.length) != samples.length) {
            throw new IllegalStateException("Incomplete answer playback");
        }
        player.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener() {
            @Override public void onMarkerReached(AudioTrack track) {
                if (player == track) finished.run();
            }
            @Override public void onPeriodicNotification(AudioTrack track) { }
        }, main);
        if (player.setNotificationMarkerPosition(samples.length) != AudioTrack.SUCCESS) {
            throw new IllegalStateException("Could not monitor answer playback");
        }
        player.play();
    }
}
