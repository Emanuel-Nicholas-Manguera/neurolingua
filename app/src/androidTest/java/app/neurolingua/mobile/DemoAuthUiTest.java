package app.neurolingua.mobile;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;

public class DemoAuthUiTest {
    private SharedPreferences preferences;

    @Before public void clearDemoSession() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = context.getSharedPreferences("demo_workspace", Context.MODE_PRIVATE);
        preferences.edit().clear().commit();
    }

    @After public void clearDemoSessionAfter() {
        preferences.edit().clear().commit();
    }

    @Test public void seededLoginOpensDashboardAndMainNavigation() {
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(activity -> {
                assertNotNull(activity.findViewById(R.id.login_email));
                ((EditText) activity.findViewById(R.id.login_email)).setText("patient@gmail.com");
                ((EditText) activity.findViewById(R.id.login_password)).setText("patient");
                activity.findViewById(R.id.sign_in).performClick();
                assertNotNull(activity.findViewById(R.id.start_test));
                View homeTab = activity.findViewById(R.id.main_nav_home);
                assertNotNull(homeTab);
                assertEquals(activity.getString(R.string.nav_home_accessibility),
                        homeTab.getContentDescription().toString());
                float density = activity.getResources().getDisplayMetrics().density;
                float scaledDensity = activity.getResources().getDisplayMetrics().scaledDensity;
                assertTrue(homeTab.getMinimumHeight() >= 64 * density);
                ViewGroup homeContents = (ViewGroup) homeTab;
                assertTrue(homeContents.getChildAt(0).getLayoutParams().width >= 32 * density);
                assertTrue(((TextView) homeContents.getChildAt(1)).getTextSize() >= 13 * scaledDensity);
                assertNotNull(activity.findViewById(R.id.main_nav_chats));
                assertNotNull(activity.findViewById(R.id.main_nav_people));
                assertNotNull(activity.findViewById(R.id.main_nav_notifications));
                assertNotNull(activity.findViewById(R.id.main_nav_menu));
                activity.findViewById(R.id.main_nav_people).performClick();
                assertNotNull(activity.findViewById(R.id.people_apply_all_button));
                assertNotNull(activity.findViewById(R.id.share_caregiver_access));
                assertNotNull(activity.findViewById(R.id.share_doctor_access));
                assertNotNull(activity.findViewById(R.id.manage_caregiver_permissions));
                assertNotNull(activity.findViewById(R.id.manage_doctor_permissions));
                activity.findViewById(R.id.main_nav_home).performClick();
                assertNotNull(activity.findViewById(R.id.start_test));
            });
        }
    }

    @Test public void registrationRoleAndForgotPasswordStayClearlyDemoOnly() {
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(activity -> {
                activity.findViewById(R.id.open_registration).performClick();
                ((EditText) activity.findViewById(R.id.register_name)).setText("New Doctor");
                ((EditText) activity.findViewById(R.id.register_email)).setText("new.doctor@example.com");
                ((EditText) activity.findViewById(R.id.register_password)).setText("demo-pass");
                ((EditText) activity.findViewById(R.id.register_confirm_password)).setText("demo-pass");
                activity.findViewById(R.id.register_doctor).performClick();
                activity.findViewById(R.id.create_account).performClick();
                TextView title = activity.findViewById(R.id.hub_title);
                assertEquals(activity.getString(R.string.dashboard_main_title), title.getText().toString());
                assertTrue(activity.findViewById(R.id.hub_body).isShown());
                assertEquals(View.VISIBLE, activity.findViewById(R.id.main_nav_people).getVisibility());
            });
        }
    }

    @Test public void caregiverStartsWithNoHealthDataUntilPatientGrantsAccess() {
        DemoWorkspace workspace = new DemoWorkspace(
                InstrumentationRegistry.getInstrumentation().getTargetContext());
        assertNotNull(workspace.authenticate("caregiver@gmail.com", "caregiver"));
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(activity -> {
                assertEquals(activity.getString(R.string.dashboard_main_title),
                        ((TextView) activity.findViewById(R.id.hub_title)).getText().toString());
                assertNotNull(activity.findViewById(R.id.main_nav_home));
                assertNotNull(activity.findViewById(R.id.main_nav_people));
                assertNull(activity.findViewById(R.id.medication_entries));
                assertNull(activity.findViewById(R.id.history_entries));
            });
        }
    }

    @Test public void menuContainsCareToolsAndCalendarMarksTakenMedicationAndCompletedAssessment() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        DemoWorkspace workspace = new DemoWorkspace(context);
        DemoWorkspace.User patient = workspace.register("Calendar Patient",
                "calendar.patient@example.com", "calendar-pass", DemoWorkspace.Role.PATIENT);
        String healthDatabase = workspace.healthDatabaseName(patient.email);
        String assessmentDatabase = workspace.assessmentDatabaseName(patient.email);
        LocalDate today = LocalDate.now();

        HealthStore health = new HealthStore(context, healthDatabase);
        AssessmentStore assessments = new AssessmentStore(context, assessmentDatabase);
        try {
            long medicationId = health.saveMedication(new Medication(0, "Test medicine", "1 tablet", "",
                    today, null, Medication.Recurrence.AS_NEEDED, null, null, true));
            LocalDateTime doseTime = today.atTime(9, 0);
            health.recordIntake(medicationId, doseTime, IntakeRecord.Status.TAKEN, doseTime.plusMinutes(2));

            long assessmentId = assessments.startOrResume(today);
            for (Assessment.Item item : assessments.get(assessmentId).items()) {
                assessments.saveDraft(assessmentId, item.position(), "Recorded response", "typed");
                assessments.confirm(assessmentId, item.position());
            }
        } finally {
            health.close();
            assessments.close();
        }

        try {
            try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
                screen.onActivity(activity -> {
                    activity.findViewById(R.id.main_nav_menu).performClick();
                    assertNotNull(activity.findViewById(R.id.menu_home_button));
                    assertNotNull(activity.findViewById(R.id.menu_medications_button));
                    assertNotNull(activity.findViewById(R.id.menu_calendar_button));
                    assertNotNull(activity.findViewById(R.id.menu_history_button));
                    assertNotNull(activity.findViewById(R.id.menu_export_button));
                    assertNotNull(activity.findViewById(R.id.menu_change_email_button));
                    assertNotNull(activity.findViewById(R.id.menu_change_password_button));
                    assertNotNull(activity.findViewById(R.id.menu_appearance_button));

                    activity.findViewById(R.id.menu_calendar_button).performClick();
                    TextView month = activity.findViewById(R.id.calendar_month_title);
                    assertNotNull(month);
                    android.widget.LinearLayout weeks =
                            activity.findViewById(R.id.calendar_month_grid);
                    assertEquals(6, weeks.getChildCount());
                    View todayCell = null;
                    for (int week = 0; week < weeks.getChildCount(); week++) {
                        android.view.ViewGroup row = (android.view.ViewGroup) weeks.getChildAt(week);
                        assertEquals(7, row.getChildCount());
                        for (int day = 0; day < row.getChildCount(); day++) {
                            View cell = row.getChildAt(day);
                            if (today.toString().equals(cell.getTag())) todayCell = cell;
                        }
                    }
                    assertNotNull(todayCell);
                    assertTrue(todayCell.getContentDescription().toString()
                            .contains(activity.getString(R.string.calendar_activity_medication)));
                    assertTrue(todayCell.getContentDescription().toString()
                            .contains(activity.getString(R.string.calendar_activity_assessment)));
                });
            }
        } finally {
            context.deleteDatabase(healthDatabase);
            context.deleteDatabase(assessmentDatabase);
        }
    }

    @Test public void careTeamViewsDataAndCanManageOnlyActionsGrantedByPatient() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        DemoWorkspace workspace = new DemoWorkspace(context);
        DemoWorkspace.User patient = workspace.register("Shared Patient",
                "shared.patient@example.com", "patient-pass", DemoWorkspace.Role.PATIENT);
        DemoWorkspace.User caregiver = workspace.register("Shared Caregiver",
                "shared.caregiver@example.com", "caregiver-pass", DemoWorkspace.Role.CAREGIVER);
        DemoWorkspace.User doctor = workspace.register("Shared Doctor",
                "shared.doctor@example.com", "doctor-pass", DemoWorkspace.Role.DOCTOR);
        String healthDatabase = workspace.healthDatabaseName(patient.email);
        String assessmentDatabase = workspace.assessmentDatabaseName(patient.email);
        HealthStore health = new HealthStore(context, healthDatabase);
        try {
            health.saveMedication(new Medication(0, "Shared test medicine", "1 tablet", "",
                    LocalDate.now(), null, Medication.Recurrence.AS_NEEDED, null, null, true));
        } finally {
            health.close();
        }

        patient = workspace.authenticate(patient.email, "patient-pass");
        workspace.setPatientPermissions(patient, caregiver,
                EnumSet.of(DemoWorkspace.Permission.VIEW_DATA));
        workspace.setPatientPermissions(patient, doctor, EnumSet.of(
                DemoWorkspace.Permission.VIEW_DATA,
                DemoWorkspace.Permission.MANAGE_MEDICATIONS,
                DemoWorkspace.Permission.COMPLETE_ASSESSMENTS,
                DemoWorkspace.Permission.REVIEW_ASSESSMENTS));

        try {
            workspace.authenticate(caregiver.email, "caregiver-pass");
            try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
                screen.onActivity(activity -> {
                    View medicationButton = findButton(activity.findViewById(R.id.hub_body),
                            activity.getString(R.string.dashboard_medication_tracker));
                    assertNotNull(medicationButton);
                    medicationButton.performClick();
                    assertTrue(containsText(activity.findViewById(R.id.hub_body), "Shared test medicine"));
                    assertNull(activity.findViewById(R.id.add_medication));
                    assertNull(activity.findViewById(R.id.start_shared_assessment));
                });
            }

            workspace.authenticate(doctor.email, "doctor-pass");
            try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
                screen.onActivity(activity -> {
                    View medicationButton = findButton(activity.findViewById(R.id.hub_body),
                            activity.getString(R.string.dashboard_medication_tracker));
                    assertNotNull(medicationButton);
                    medicationButton.performClick();
                    assertNotNull(activity.findViewById(R.id.add_medication));
                    activity.findViewById(R.id.medications_home).performClick();
                    assertNotNull(activity.findViewById(R.id.start_shared_assessment));
                    activity.findViewById(R.id.start_shared_assessment).performClick();
                    assertNotNull(activity.findViewById(R.id.question_section));
                });
            }
        } finally {
            context.deleteDatabase(healthDatabase);
            context.deleteDatabase(assessmentDatabase);
        }
    }

    private static View findButton(View view, String text) {
        if (view instanceof android.widget.Button
                && text.contentEquals(((android.widget.Button) view).getText())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findButton(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean containsText(View view, String expected) {
        if (view instanceof TextView && expected.contentEquals(((TextView) view).getText())) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsText(group.getChildAt(i), expected)) return true;
            }
        }
        return false;
    }
}
