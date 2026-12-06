package app.neurolingua.mobile;

import android.content.res.AssetManager;
import java.io.IOException;

final class VoiceDecoder {
    static WhisperInput.Hearing reviewOrientation(AssetManager assets, short[] pcm, String criterion, String original) throws IOException {
        return WhisperInput.Hearing.plain(original);
    }
    private VoiceDecoder() {}

    static byte[] transcribe(AssetManager assets, short[] pcm, String language) {
        return WhisperInput.decode(assets, pcm, language);
    }
}
