package app.neurolingua.mobile;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.filters.SdkSuppress;
import org.junit.Test;
import java.util.List;

@SdkSuppress(minSdkVersion = 29)
public class ExamFlowTest {
    @Test public void assistedExamThroughCompletion() { walkExam(false); }
    @Test public void selfExamThroughCompletion() { walkExam(true); }

    private void walkExam(boolean self) {
        Context context = getInstrumentation().getTargetContext();
        new DemoWorkspace(context).register("Exam UI", "exam" + System.nanoTime() + "@example.test",
                "test-only", DemoWorkspace.Role.PATIENT);
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> a.findViewById(R.id.start_test).performClick());
            screen.onActivity(a -> {
                if (self) {
                    RadioGroup modes = first(dialog(), RadioGroup.class);
                    modes.check(modes.getChildAt(1).getId());
                }
                dialog().findViewById(android.R.id.button1).performClick();
            });
            for (int step = 1; step <= 24; step++) {
                final int number = step;
                settle();
                if (number == 11 || (number >= 17 && number <= 20)) {
                    verifyStimulusScreen(screen, number, context);
                }
                screen.onActivity(a -> {
                    TextView progress = a.findViewById(R.id.question_number);
                    assertEquals("Step " + number + " of 24", progress.getText().toString());
                    assertFooter(a);
                    if (number <= 10) {
                        var question = AssessmentProtocol.ORIENTATION.get(number - 1);
                        Button language = a.findViewById(R.id.question_language);
                        TextView prompt = a.findViewById(R.id.prompt);
                        if (language.getText().equals("English")) language.performClick();
                        assertEquals(question.english(), prompt.getText().toString());
                        language.performClick();
                        assertEquals(question.filipino(), prompt.getText().toString());
                        assertTrue(a.findViewById(R.id.voice_read).performClick());
                    }
                    Button primary = a.findViewById(R.id.primary_action);
                    Button secondary = a.findViewById(R.id.secondary_action);
                    if (self && number >= 21) {
                        if (number == 21) {
                            ThreeStepCommandView command = first(a.findViewById(R.id.exam_scroll), ThreeStepCommandView.class);
                            gesture(command, .14f, .60f, .14f, .60f);
                            gesture(command, .5f, .60f, .85f, .70f);
                            assertTrue(command.observationSummary().contains("square=1"));
                            secondary.performClick();
                            assertTrue(command.observationSummary().contains("circle=0, square=0"));
                        }
                        if (number == 24) {
                            PentagonDrawingView pad = first(a.findViewById(R.id.exam_scroll), PentagonDrawingView.class);
                            gesture(pad, .30f, .52f, .40f, .85f);
                            assertEquals(1, pad.strokes().size());
                            assertTrue(pad.strokes().get(0).points.size() >= 3);
                            secondary.performClick();
                            assertTrue(pad.strokes().isEmpty());
                        }
                        if (number == 23) {
                            primary.performClick();
                            EditText sentence = first(a.findViewById(R.id.exam_scroll), EditText.class);
                            assertNotNull(sentence.getError());
                            sentence.setText("Ako ay masaya.");
                        }
                        primary.performClick();
                    } else if (number == 2) {
                        secondary.performClick();
                    } else {
                        primary.performClick();
                    }
                });
                if (number == 2 || (self && number >= 21)) continue;
                settle();
                screen.onActivity(a -> {
                    first(dialog(), EditText.class).setText("Example answer " + number);
                    dialog().findViewById(android.R.id.button1).performClick();
                });
                settle();
                screen.onActivity(a -> {
                    assertFooter(a);
                    TextView transcript = a.findViewById(R.id.transcript);
                    assertTrue("Review transcript for step " + number, transcript.isShown());
                    assertTrue(transcript.length() > 0);
                });
                if (number == 1) {
                    screen.onActivity(a -> a.findViewById(R.id.secondary_action).performClick());
                    settle();
                    screen.onActivity(a -> {
                        first(dialog(), EditText.class).setText("Edited answer");
                        dialog().findViewById(android.R.id.button1).performClick();
                        assertEquals("Edited answer", ((TextView) a.findViewById(R.id.transcript)).getText().toString());
                    });
                }
                screen.onActivity(a -> {
                    a.findViewById(R.id.primary_action).performClick();
                });
            }
            settle();
            screen.onActivity(a -> {
                assertTrue(a.findViewById(R.id.completion_text).isShown());
                a.findViewById(R.id.home).performClick();
                assertTrue(a.findViewById(R.id.start_test).isShown());
            });
        }
    }

    private static void verifyStimulusScreen(ActivityScenario<MainActivity> screen, int number, Context ctx) {
        var workspace = new DemoWorkspace(ctx);
        try (var db = new AssessmentStore(ctx, workspace.assessmentDatabaseName(workspace.currentUser().email))) {
            long id = db.latestId(AssessmentStore.ACTIVE);
            Assessment initial = db.get(id);
            int position = number - 1;
            String key = initial.key(position);
            var target = ExamStimuli.find(key, initial.items().get(position).reference());
            assertNotNull(target);
            if (number == 17)
                assertEquals(target, ExamStimuli.find("registration", initial.items().get(10).reference()));
            if (number == 19)
                assertNotEquals(target, ExamStimuli.find("pencil", initial.items().get(17).reference()));
            for (boolean fil : new boolean[]{false, true}) {
                screen.onActivity(a -> {
                    Button language = a.findViewById(R.id.question_language);
                    assertTrue(language.isShown());
                    if (language.getText().equals(fil ? "Filipino" : "English")) language.performClick();
                    assertEquals(ExamStimuli.prompt(key, fil), ((TextView)a.findViewById(R.id.prompt)).getText().toString());
                    assertEquals(target.text(fil), db.get(id).items().get(position).reference());
                    if (target.isObject()) {
                        ImageView photo = a.findViewById(R.id.exam_scroll).findViewWithTag("self_task");
                        assertTrue(photo.isShown());
                        var displayed = (android.graphics.drawable.BitmapDrawable) photo.getDrawable();
                        var expected = (android.graphics.drawable.BitmapDrawable) a.getDrawable(target.photo());
                        assertTrue(displayed.getBitmap().sameAs(expected.getBitmap()));
                    }
                    a.findViewById(R.id.voice_read).performClick();
                });
                var audio = ctx.getSystemService(android.media.AudioManager.class);
                long until = android.os.SystemClock.elapsedRealtime() + 3000;
                while (!audio.isMusicActive() && android.os.SystemClock.elapsedRealtime() < until)
                    android.os.SystemClock.sleep(30);
                assertTrue("Question playback at step " + number, audio.isMusicActive());
            }
            if (number == 11) {
                screen.recreate();
                settle();
                assertEquals(target, ExamStimuli.find(key, db.get(id).items().get(position).reference()));
            }
        }
    }

    @Test public void livePhoneLocationAvailability() {
        org.junit.Assume.assumeTrue("true".equals(androidx.test.platform.app.InstrumentationRegistry
                .getArguments().getString("physicalLocation")));
        Context context = getInstrumentation().getTargetContext();
        DemoWorkspace workspace = new DemoWorkspace(context);
        String email = "location" + System.nanoTime() + "@example.test";
        workspace.register("Location check", email, "test-only", DemoWorkspace.Role.PATIENT);
        try (AssessmentStore store = new AssessmentStore(context, workspace.assessmentDatabaseName(email));
             ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> a.findViewById(R.id.start_test).performClick());
            settle();
            screen.onActivity(a -> dialog().findViewById(android.R.id.button1).performClick());
            long id = store.latestId(AssessmentStore.ACTIVE);
            assertTrue(store.get(id).phoneOrientation());
            long deadline = android.os.SystemClock.elapsedRealtime() + 60000;
            while (store.pendingLocation(id) != 0 && android.os.SystemClock.elapsedRealtime() < deadline)
                android.os.SystemClock.sleep(500);
            assertEquals(0, store.pendingLocation(id));
            var session = store.get(id);
            android.os.Bundle report = new android.os.Bundle();
            for (int i = 5; i < 10; i++) report.putBoolean(session.key(i), !session.items().get(i).reference().isEmpty());
            getInstrumentation().sendStatus(0, report);
        }
    }

    private static void assertFooter(MainActivity a) {
        Button secondary = a.findViewById(R.id.secondary_action);
        Button primary = a.findViewById(R.id.primary_action);
        Rect left = new Rect(), right = new Rect(), scroll = new Rect();
        assertTrue(secondary.getGlobalVisibleRect(left));
        assertTrue(primary.getGlobalVisibleRect(right));
        assertTrue(a.findViewById(R.id.exam_scroll).getGlobalVisibleRect(scroll));
        assertTrue(scroll.bottom <= left.top);
        assertEquals(scroll.left, left.left);
        assertEquals(scroll.right, right.right);
        assertTrue(left.right < right.left);
        assertEquals(left.top, right.top);
        assertEquals(left.bottom, right.bottom);
        assertTrue(Math.abs(left.width() - right.width()) <= 1);
        assertTrue(left.height() >= 48 * a.getResources().getDisplayMetrics().density);
    }

    private static void gesture(View target, float x1, float y1, float x2, float y2) {
        View root = target.getRootView();
        int[] position = new int[2];
        target.getLocationInWindow(position);
        long start = android.os.SystemClock.uptimeMillis();
        for (int i = 0; i <= 5; i++) {
            float t = i / 5f;
            int action = i == 0 ? MotionEvent.ACTION_DOWN : i == 5 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            MotionEvent event = MotionEvent.obtain(start, start + i * 10, action,
                    position[0] + target.getWidth() * (x1 + (x2 - x1) * t),
                    position[1] + target.getHeight() * (y1 + (y2 - y1) * t), 0);
            root.dispatchTouchEvent(event);
            event.recycle();
        }
    }

    private static void settle() {
        android.os.SystemClock.sleep(90);
        getInstrumentation().waitForIdleSync();
    }

    private static View dialog() {
        List<View> windows = WindowInspector.getGlobalWindowViews();
        for (int i = windows.size() - 1; i >= 0; i--) {
            if (windows.get(i).findViewById(android.R.id.button1) != null) return windows.get(i);
        }
        throw new AssertionError("Expected an exam dialog");
    }

    private static <T extends View> T first(View parent, Class<T> type) {
        if (type.isInstance(parent)) return type.cast(parent);
        if (parent instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                T found = first(group.getChildAt(i), type);
                if (found != null) return found;
            }
        }
        return null;
    }
}
