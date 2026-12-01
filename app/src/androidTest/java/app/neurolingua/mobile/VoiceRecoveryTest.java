package app.neurolingua.mobile;

import static app.neurolingua.mobile.PhysicalVoiceTest.*;
import static org.junit.Assert.*;
import android.Manifest;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Instrumentation;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.CheckBox;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public class VoiceRecoveryTest {
    final Instrumentation inst = InstrumentationRegistry.getInstrumentation();
    final Context ctx = inst.getTargetContext();

    @Before public void qaOnly() {
        Assume.assumeTrue(ctx.getPackageName().equals("app.neurolingua.mobile.qa")
                && "true".equals(InstrumentationRegistry.getArguments().getString("physical")));
    }

    @Test public void deniedMicKeepsTypedInput() {
        // Revoke the QA package permission via adb before starting this case (revocation kills its process).
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("denied")));
        assertEquals(PackageManager.PERMISSION_DENIED,ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO));
        try (ActivityScenario<MainActivity> app = ActivityScenario.launch(MainActivity.class)) {
            tap(app,R.id.help); tap(app,R.id.voice_action);
            AccessibilityServiceInfo info = inst.getUiAutomation().getServiceInfo();
            info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
            inst.getUiAutomation().setServiceInfo(info);
            waitFor("permission controller",10,() -> {
                AccessibilityNodeInfo root=inst.getUiAutomation().getRootInActiveWindow();
                if(root==null) return false;
                List<AccessibilityNodeInfo> buttons=root.findAccessibilityNodeInfosByViewId("com.android.permissioncontroller:id/permission_deny_button");
                if (buttons.isEmpty()) buttons=root.findAccessibilityNodeInfosByText("Don’t allow");
                for(AccessibilityNodeInfo button:buttons)
                    if(button.isClickable() && button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                return false;
            });
            waitFor("typed fallback",6,() -> text(app,R.id.voice_status).contains("still type"));
            assertTrue(read(app,a -> a.findViewById(R.id.chat_input).isEnabled()));
        }
    }

    @Test public void absentVoicePreservesVisiblePromptAndMic() {
        assertNull(MariaVoice.chooseVoice(Collections.emptySet(),MariaLanguage.FIL));
        AtomicReference<MariaVoice> voice = new AtomicReference<>();
        try (ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
            tap(app,R.id.help);
            app.onActivity(a -> {
                MariaVoice v=new MariaVoice(a); voice.set(v); v.bind(words -> {});
                v.setPlayback("Synthetic approved guidance.",MariaLanguage.FIL);
                v.playWithVoice(null);
            });
            assertTrue(text(app,R.id.voice_status).contains("Voice unavailable"));
            assertTrue(read(app,a -> a.findViewById(R.id.chat_input).isEnabled()));
            assertTrue(read(app,a -> a.findViewById(R.id.voice_action).isEnabled()));
            app.onActivity(a -> voice.get().close());
        }
    }

    @Test public void stopAndNaturalCompletionGateTheMicrophone() {
        inst.getUiAutomation().grantRuntimePermission(ctx.getPackageName(),Manifest.permission.RECORD_AUDIO);
        try (ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
            tap(app,R.id.help);
            AtomicReference<MariaVoice> voice=new AtomicReference<>();
            app.onActivity(a -> {
                MariaVoice v=new MariaVoice(a); voice.set(v); v.bind(words -> {});
                ((CheckBox)a.findViewById(R.id.voice_hands_free)).setChecked(true);
                v.speak("You can change the language using the speech menu. You can also type your words.",MariaLanguage.EN);
                assertFalse(a.findViewById(R.id.voice_action).isEnabled());
            });
            tap(app,R.id.voice_play);
            SystemClock.sleep(800);
            assertEquals("Speak",text(app,R.id.voice_action));
            assertFalse(text(app,R.id.voice_status).contains("Listening"));
            app.onActivity(a -> voice.get().speak("Please speak after this prompt.",MariaLanguage.EN));
            waitFor("microphone after playback",15,() -> text(app,R.id.voice_status).contains("Listening"));
            app.onActivity(a -> voice.get().close());
        }
    }

    @Test public void silentTurnLeavesExistingDraftIntact() throws Exception {
        inst.getUiAutomation().grantRuntimePermission(ctx.getPackageName(),Manifest.permission.RECORD_AUDIO);
        assertEquals("",WhisperInput.transcribe(ctx.getAssets(),new short[0],"tl"));
        assertEquals("",WhisperInput.transcribe(ctx.getAssets(),new short[24000],"tl"));
        short[] background=new short[32000];
        java.util.Random source=new java.util.Random(31);
        for(int i=0;i<background.length;i++)background[i]=(short)(source.nextInt(61)-30);
        assertEquals("",WhisperInput.transcribe(ctx.getAssets(),background,"en"));
        try (ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
            tap(app,R.id.help);
            app.onActivity(a -> ((android.widget.EditText)a.findViewById(R.id.chat_input)).setText("Existing draft"));
            tap(app,R.id.voice_action);
            waitFor("actual microphone input",8,() -> text(app,R.id.voice_status).contains("Listening"));
            SystemClock.sleep(950);
            tap(app,R.id.voice_action);
            waitFor("empty recording feedback",25,() -> !text(app,R.id.voice_status).contains("Listening")
                    && !text(app,R.id.voice_status).contains("Transcribing"));
            assertEquals("Existing draft",text(app,R.id.chat_input));
            String status=text(app,R.id.voice_status);
            if(status.contains("Check the transcript")) {
                PilotJourneyTest.clickLabel(app,"Keep draft",0);
                assertEquals("Existing draft",text(app,R.id.chat_input));
                android.util.Log.i(TAG,"QUIET_CAPTURE background proposed for review; existing draft kept");
            } else {
                assertTrue(status,status.contains("No clear speech"));
                android.util.Log.i(TAG,"QUIET_CAPTURE no speech detected; existing draft kept");
            }
        }
    }

    @Test public void replacementRequiresExplicitConfirmation() {
        try(ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
            tap(app,R.id.help);
            app.onActivity(a -> {
                android.widget.EditText box=a.findViewById(R.id.chat_input);
                box.setText("Original answer");
                a.reviewReplacement("Original answer","Candidate answer",box::setText);
            });
            assertEquals("Original answer",text(app,R.id.chat_input));
            PilotJourneyTest.clickLabel(app,"Keep draft",0);
            assertEquals("Original answer",text(app,R.id.chat_input));
            app.onActivity(a -> a.reviewReplacement("Original answer","Candidate answer",
                    words -> ((android.widget.EditText)a.findViewById(R.id.chat_input)).setText(words)));
            PilotJourneyTest.clickLabel(app,"Use new recording",0);
            assertEquals("Candidate answer",text(app,R.id.chat_input));
        }
    }
}
