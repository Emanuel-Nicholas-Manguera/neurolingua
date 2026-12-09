package app.neurolingua.mobile;

import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.Assume;
import java.nio.file.*;
import java.nio.*;
import static org.junit.Assert.*;

public class EBranchSpeechTest {
    @Test public void microphoneAnswerShowsTranscriptAndSuggestedScore() throws Exception {
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Context ctx=inst.getTargetContext();
        Path clip=ctx.getCacheDir().toPath().resolve("speech-parity/fil.pcm");
        Assume.assumeTrue("Run in isolated speech trial with test audio",ctx.getPackageName().endsWith(".speechtrial") && Files.exists(clip));
        DemoWorkspace workspace=new DemoWorkspace(ctx);
        DemoWorkspace.User user=workspace.authenticate("patient@gmail.com","patient");
        String db=workspace.assessmentDatabaseName(workspace.currentPatientEmail(user));
        try(AssessmentStore store=new AssessmentStore(ctx,db)) {
            long session = store.startOrResume(java.time.LocalDate.now());
            assertEquals(0, store.get(session).currentItem().position());
            store.saveDraft(session, 0, "", "");
        }
        try(androidx.test.core.app.ActivityScenario<MainActivity> screen=ActivityTestSupport.launchAsPatient()) {
            screen.onActivity(a->{
                a.findViewById(R.id.start_test).performClick();
                a.findViewById(R.id.voice_speak).performClick();
            });
            Thread.sleep(450);
            byte[] pcm=Files.readAllBytes(clip);
            android.media.AudioTrack speaker=new android.media.AudioTrack(android.media.AudioManager.STREAM_MUSIC,
                    16000,android.media.AudioFormat.CHANNEL_OUT_MONO,android.media.AudioFormat.ENCODING_PCM_16BIT,
                    pcm.length,android.media.AudioTrack.MODE_STATIC);
            try {
                speaker.write(pcm,0,pcm.length);
                speaker.play();
                Thread.sleep(pcm.length/32+250);
            } finally { speaker.release(); }
            screen.onActivity(a -> {
                try {
                    java.lang.reflect.Field capture=MainActivity.class.getDeclaredField("spokenAnswer");
                    capture.setAccessible(true);
                    java.lang.reflect.Field dialog=SpokenAnswer.class.getDeclaredField("dialog");
                    dialog.setAccessible(true);
                    android.app.AlertDialog recording=(android.app.AlertDialog) dialog.get(capture.get(a));
                    assertTrue("Recording dialog must be visible",recording.isShowing());
                    recording.getButton(-1).performClick();
                } catch(ReflectiveOperationException e){throw new AssertionError(e);}
            });
            java.util.concurrent.atomic.AtomicReference<String> captured=new java.util.concurrent.atomic.AtomicReference<>("");
            for(int i=0;i<80 && captured.get().isEmpty();i++) {
                Thread.sleep(200);
                screen.onActivity(a->captured.set(((android.widget.TextView)a.findViewById(R.id.transcript)).getText().toString()));
            }
            assertFalse("Microphone received no recognizable speech",captured.get().isEmpty());
            screen.onActivity(a->assertEquals("Suggested score: 0 / 1",
                    ((android.widget.TextView)a.findViewById(R.id.voice_status)).getText().toString()));
            android.util.Log.i("EBranchSpeechTest","Live microphone transcript: "+captured.get());
            try (AssessmentStore store=new AssessmentStore(ctx,db)) {
                store.saveDraft(store.latestId(AssessmentStore.ACTIVE),0,"","");
            }
        }
    }

    @Test public void matchesReferenceDecoderOnThreeLanguages() throws Exception {
        Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Path dir=ctx.getCacheDir().toPath().resolve("speech-parity");
        Assume.assumeTrue("Supply paired PCM16 and desktop-reference files in speech-parity",Files.isDirectory(dir));
        for(String lang:new String[]{"fil","en","mixed"}) {
            ShortBuffer pcm=ByteBuffer.wrap(Files.readAllBytes(dir.resolve(lang+".pcm")))
                    .order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
            float[] audio=new float[pcm.remaining()];
            for(int i=0;i<audio.length;i++) audio[i]=pcm.get()/32768f;
            String actual=EBranchSpeech.transcribe(ctx,audio);
            String expected=new String(Files.readAllBytes(dir.resolve(lang+".txt")),java.nio.charset.StandardCharsets.UTF_8);
            assertEquals(lang,expected,actual);
        }
    }
}

