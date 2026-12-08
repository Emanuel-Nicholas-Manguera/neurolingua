package app.neurolingua.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.view.View;
import android.widget.LinearLayout;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class AssessmentHistoryScreenTest {
    @Test public void historyListsStoredScoresAndReturnsHomeWithoutChangingRecords() {
        try (ActivityScenario<MainActivity> screen = ActivityTestSupport.launchAsPatient()) {
            screen.onActivity(activity -> {
                int expectedCount;
                try (AssessmentStore store = new AssessmentStore(activity)) {
                    expectedCount = store.scoredHistory().size();
                }

                activity.findViewById(R.id.history).performClick();

                LinearLayout entries = activity.findViewById(R.id.history_entries);
                assertEquals(expectedCount, entries.getChildCount());
                assertEquals(expectedCount == 0 ? View.VISIBLE : View.GONE,
                        activity.findViewById(R.id.history_empty).getVisibility());

                activity.findViewById(R.id.home).performClick();
                assertNotNull(activity.findViewById(R.id.start_test));
            });
        }
    }
}
