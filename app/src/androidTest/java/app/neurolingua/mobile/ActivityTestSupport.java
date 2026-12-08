package app.neurolingua.mobile;

import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;

final class ActivityTestSupport {
    private ActivityTestSupport() { }

    static ActivityScenario<MainActivity> launchAsPatient() {
        DemoWorkspace workspace = new DemoWorkspace(
                InstrumentationRegistry.getInstrumentation().getTargetContext());
        if (workspace.authenticate("patient@gmail.com", "patient") == null) {
            throw new AssertionError("The seeded patient demo account could not sign in.");
        }
        return ActivityScenario.launch(MainActivity.class);
    }
}
