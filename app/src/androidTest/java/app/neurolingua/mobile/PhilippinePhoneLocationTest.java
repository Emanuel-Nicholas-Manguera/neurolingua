package app.neurolingua.mobile;

import static org.junit.Assert.*;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Assume;
import org.junit.Test;

public class PhilippinePhoneLocationTest {
    /** Opt-in physical check. Report availability only, never the tester's coordinates or address. */
    @Test public void realStartUsesThisPhonesLocation() {
        Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Assume.assumeTrue(ctx.getPackageName().endsWith(".part1.qa") &&
                "true".equals(InstrumentationRegistry.getArguments().getString("physicalLocation")));
        try(AssessmentStore store=new AssessmentStore(ctx); ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
            assertEquals("Use a fresh disposable QA visit",0,store.latestId(AssessmentStore.ACTIVE));
            app.onActivity(a->assertTrue(a.findViewById(R.id.start_test).performClick()));
            long id=store.latestId(AssessmentStore.ACTIVE);
            assertTrue(store.full.isPhilippine(id));
            long deadline=SystemClock.elapsedRealtime()+60_000;
            while(store.full.pendingLocation(id)!=0 && SystemClock.elapsedRealtime()<deadline) SystemClock.sleep(500);
            assertEquals("Location capture must settle",0,store.full.pendingLocation(id));
            Assessment s=store.get(id);
            StringBuilder available=new StringBuilder();
            for(int n=5;n<10;n++) {
                Assessment.Item item=s.items().get(n);
                available.append(item.prompt()).append('=').append(item.reference().isEmpty()?"review":"resolved").append(' ');
            }
            Bundle report=new Bundle();report.putString("availability",available.toString());
            InstrumentationRegistry.getInstrumentation().sendStatus(0,report);
            assertFalse("No country resolved from the live fix",s.items().get(5).reference().isEmpty());
        }
    }
}
