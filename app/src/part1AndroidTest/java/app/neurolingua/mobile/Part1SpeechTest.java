package app.neurolingua.mobile;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class Part1SpeechTest {
    @Test public void replayFrozenCheckpointThroughAppSpeechInput() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals("app.neurolingua.mobile.part1", app.getPackageName());
        File root = new File(app.getFilesDir(), "part1-audio-test");
        JSONArray cases = new JSONArray(new String(Files.readAllBytes(new File(root, "cases.json").toPath()),
                java.nio.charset.StandardCharsets.UTF_8));
        assertTrue(cases.length() > 0);
        for (int i = 0; i < cases.length(); i++) {
            JSONObject item = cases.getJSONObject(i);
            byte[] bytes = Files.readAllBytes(new File(root, item.getString("pcm")).toPath());
            StringBuilder digest = new StringBuilder();
            for (byte b : java.security.MessageDigest.getInstance("SHA-256").digest(bytes)) {
                digest.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
            }
            assertEquals(item.getString("pcm_sha256"), digest.toString());
            short[] pcm = new short[bytes.length / 2];
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
            long start = SystemClock.elapsedRealtime();
            String draft = WhisperInput.transcribe(app.getAssets(), pcm, item.getString("language"));
            Log.i("Part1Trial", item.getString("id") + " (" + (SystemClock.elapsedRealtime() - start) + " ms): " + draft);
            assertEquals(item.getString("id"), item.getString("checkpoint_transcript"), draft);
        }
        assertEquals("", WhisperInput.transcribe(app.getAssets(), new short[16000], "tl"));
        assertEquals("", WhisperInput.transcribe(app.getAssets(), new short[799], "en"));
    }
}
