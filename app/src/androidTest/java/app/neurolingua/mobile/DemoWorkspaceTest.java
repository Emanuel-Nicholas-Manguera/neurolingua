package app.neurolingua.mobile;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.EnumSet;
import java.util.List;

public class DemoWorkspaceTest {
    private Context context;
    private SharedPreferences preferences;

    @Before public void clearDemoState() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = context.getSharedPreferences("demo_workspace", Context.MODE_PRIVATE);
        preferences.edit().clear().commit();
    }

    @After public void removeDemoState() {
        preferences.edit().clear().commit();
    }

    @Test public void seededAccountsAreRoleSpecificAndPatientConsentIsPerPatientAndRecipient() {
        DemoWorkspace workspace = new DemoWorkspace(context);
        DemoWorkspace.User patient = workspace.authenticate("patient@gmail.com", "patient");
        DemoWorkspace.User caregiver = workspace.authenticate("caregiver@gmail.com", "caregiver");
        DemoWorkspace.User doctor = workspace.authenticate("doctor@gmail.com", "doctor");
        assertEquals(DemoWorkspace.Role.PATIENT, patient.role);
        assertEquals(DemoWorkspace.Role.CAREGIVER, caregiver.role);
        assertEquals(DemoWorkspace.Role.DOCTOR, doctor.role);
        assertNull(workspace.authenticate("doctor@gmail.com", "wrong"));
        assertFalse(workspace.canAccessPatientData(caregiver));
        assertFalse(workspace.canAccessPatientData(doctor));

        try {
            workspace.setPatientDataAccess(patient, caregiver, true);
            fail("A different signed-in account must not grant patient access.");
        } catch (IllegalStateException expected) {
            // Expected: consent must be changed by the signed-in patient.
        }
        assertFalse(workspace.hasGrantedAccess(patient.email, caregiver.email));

        patient = workspace.authenticate("patient@gmail.com", "patient");
        workspace.setPatientDataAccess(patient, caregiver, true);
        assertTrue(workspace.canAccessPatientData(patient));
        assertFalse(workspace.canAccessPatientData(caregiver));

        caregiver = workspace.authenticate("caregiver@gmail.com", "caregiver");
        assertTrue(workspace.canAccessPatientData(caregiver));
        assertFalse(workspace.canAccessPatientData(doctor));
        assertEquals(1, workspace.sharedPatients(caregiver).size());
        assertEquals(patient.email, workspace.sharedPatients(caregiver).get(0).email);

        DemoWorkspace.User secondPatient = workspace.register(
                "Another Patient", "second.patient@example.com", "localpass", DemoWorkspace.Role.PATIENT);
        assertFalse(workspace.hasGrantedAccess(secondPatient.email, caregiver.email));
        assertNotEquals(workspace.assessmentDatabaseName(patient.email),
                workspace.assessmentDatabaseName(secondPatient.email));
        assertNotEquals(workspace.healthDatabaseName(patient.email),
                workspace.healthDatabaseName(secondPatient.email));
        try {
            workspace.selectPatientWorkspace(caregiver, patient.email);
            fail("A different signed-in account must not select a patient workspace.");
        } catch (IllegalStateException expected) {
            // Expected: workspace selection must belong to the signed-in recipient.
        }

        patient = workspace.authenticate("patient@gmail.com", "patient");
        workspace.setPatientDataAccess(patient, caregiver, false);
        caregiver = workspace.authenticate("caregiver@gmail.com", "caregiver");
        assertFalse(workspace.canAccessPatientData(caregiver));
        assertTrue(workspace.notifications(caregiver.email).size() >= 2);
    }

    @Test public void registrationPersistsRoleWithoutSavingThePlaintextPassword() {
        DemoWorkspace workspace = new DemoWorkspace(context);
        DemoWorkspace.User registered = workspace.register(
                "Alex Care", "alex@example.com", "private-demo-password", DemoWorkspace.Role.CAREGIVER);
        assertEquals(DemoWorkspace.Role.CAREGIVER, registered.role);
        String saved = preferences.getAll().toString();
        assertFalse(saved.contains("private-demo-password"));

        DemoWorkspace.User signedIn = new DemoWorkspace(context)
                .authenticate("alex@example.com", "private-demo-password");
        assertNotNull(signedIn);
        assertEquals("Alex Care", signedIn.name);
        assertEquals(DemoWorkspace.Role.CAREGIVER, signedIn.role);
    }

    @Test public void directAndGroupMessagesPersistLocallyAndNotifyOtherMembers() {
        DemoWorkspace workspace = new DemoWorkspace(context);
        DemoWorkspace.User patient = workspace.authenticate("patient@gmail.com", "patient");
        DemoWorkspace.User doctor = workspace.authenticate("doctor@gmail.com", "doctor");
        String direct = DemoWorkspace.directThread(patient.email, doctor.email);
        workspace.sendMessage(direct, patient, "Please review my progress.");
        assertEquals(1, workspace.messages(direct).size());
        assertEquals("Please review my progress.", workspace.messages(direct).get(0).text);
        assertEquals(1, workspace.notifications(doctor.email).size());

        workspace.sendMessage(DemoWorkspace.GROUP_THREAD, doctor, "Care-team update.");
        assertEquals(1, workspace.messages(DemoWorkspace.GROUP_THREAD).size());
        assertEquals(1, workspace.notifications(patient.email).size());
    }

    @Test public void patientCanGrantDistinctManagementRightsIndividuallyOrToAllCurrentContacts() {
        DemoWorkspace workspace = new DemoWorkspace(context);
        DemoWorkspace.User patient = workspace.authenticate("patient@gmail.com", "patient");
        DemoWorkspace.User caregiver = workspace.authenticate("caregiver@gmail.com", "caregiver");
        DemoWorkspace.User doctor = workspace.authenticate("doctor@gmail.com", "doctor");
        patient = workspace.authenticate("patient@gmail.com", "patient");

        EnumSet<DemoWorkspace.Permission> allPermissions = EnumSet.of(
                DemoWorkspace.Permission.VIEW_DATA,
                DemoWorkspace.Permission.MANAGE_MEDICATIONS,
                DemoWorkspace.Permission.COMPLETE_ASSESSMENTS,
                DemoWorkspace.Permission.REVIEW_ASSESSMENTS);
        workspace.setPatientPermissions(patient, List.of(caregiver, doctor), allPermissions);
        assertEquals(allPermissions, workspace.permissions(patient.email, caregiver.email));
        assertEquals(allPermissions, workspace.permissions(patient.email, doctor.email));

        caregiver = workspace.authenticate("caregiver@gmail.com", "caregiver");
        assertTrue(workspace.canAccessPatientData(caregiver));
        assertTrue(workspace.canManageMedications(caregiver));
        assertTrue(workspace.canCompleteAssessments(caregiver));
        assertTrue(workspace.canReviewAssessments(caregiver));

        patient = workspace.authenticate("patient@gmail.com", "patient");
        workspace.setPatientPermissions(patient, doctor, EnumSet.of(DemoWorkspace.Permission.VIEW_DATA));
        doctor = workspace.authenticate("doctor@gmail.com", "doctor");
        assertTrue(workspace.canAccessPatientData(doctor));
        assertFalse(workspace.canManageMedications(doctor));
        assertFalse(workspace.canCompleteAssessments(doctor));
        assertFalse(workspace.canReviewAssessments(doctor));

        DemoWorkspace.User newCaregiver = workspace.register(
                "New Caregiver", "new.caregiver@example.com", "demo-pass", DemoWorkspace.Role.CAREGIVER);
        assertTrue(workspace.permissions(patient.email, newCaregiver.email).isEmpty());
    }

    @Test public void changingSeededEmailAndPasswordKeepsWorkspaceAndDirectMessages() {
        DemoWorkspace workspace = new DemoWorkspace(context);
        DemoWorkspace.User patient = workspace.authenticate("patient@gmail.com", "patient");
        DemoWorkspace.User caregiver = workspace.authenticate("caregiver@gmail.com", "caregiver");
        patient = workspace.authenticate("patient@gmail.com", "patient");
        workspace.setPatientPermissions(patient, caregiver,
                EnumSet.of(DemoWorkspace.Permission.VIEW_DATA, DemoWorkspace.Permission.MANAGE_MEDICATIONS));
        workspace.sendMessage(DemoWorkspace.directThread(patient.email, caregiver.email),
                patient, "Please keep this conversation.");
        String oldDatabase = workspace.healthDatabaseName(patient.email);

        DemoWorkspace.User updated = workspace.updateEmail(patient, "patient.neo@example.com", "patient");
        assertEquals(patient.id, updated.id);
        assertEquals(oldDatabase, workspace.healthDatabaseName(updated.email));
        assertNull(workspace.authenticate("patient@gmail.com", "patient"));
        updated = workspace.authenticate("patient.neo@example.com", "patient");
        assertNotNull(updated);
        assertTrue(workspace.hasGrantedAccess(updated.email, caregiver.email));
        List<DemoWorkspace.Message> migrated = workspace.messages(
                DemoWorkspace.directThread(updated.email, caregiver.email));
        assertEquals(1, migrated.size());
        assertEquals(updated.email, migrated.get(0).senderEmail);

        workspace.changePassword(updated, "patient", "new-demo-password");
        assertNull(workspace.authenticate(updated.email, "patient"));
        assertNotNull(workspace.authenticate(updated.email, "new-demo-password"));
    }
}
