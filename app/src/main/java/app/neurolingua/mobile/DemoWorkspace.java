package app.neurolingua.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class DemoWorkspace {
    static final String GROUP_THREAD = "group";

    enum Role {
        PATIENT("patient"), CAREGIVER("caregiver"), DOCTOR("doctor");

        final String value;

        Role(String value) {
            this.value = value;
        }

        static Role fromValue(String value) {
            for (Role role : values()) if (role.value.equals(value)) return role;
            throw new IllegalArgumentException("Unknown demo account role: " + value);
        }
    }

    enum Permission {
        VIEW_DATA("view_data"),
        MANAGE_MEDICATIONS("manage_medications"),
        COMPLETE_ASSESSMENTS("complete_assessments"),
        REVIEW_ASSESSMENTS("review_assessments");

        final String value;

        Permission(String value) {
            this.value = value;
        }

        static Permission fromValue(String value) {
            for (Permission permission : values()) {
                if (permission.value.equals(value)) return permission;
            }
            throw new IllegalArgumentException("Unknown demo access permission: " + value);
        }
    }

    static final class User {
        final String id;
        final String name;
        final String email;
        final Role role;

        User(String id, String name, String email, Role role) {
            this.id = id;
            this.name = name;
            this.email = email;
            this.role = role;
        }
    }

    private record SeedAccount(String id, String name, String email, Role role, String password) { }

    static final class Message {
        final String senderEmail;
        final String senderName;
        final String text;
        final LocalDateTime sentAt;

        Message(String senderEmail, String senderName, String text, LocalDateTime sentAt) {
            this.senderEmail = senderEmail;
            this.senderName = senderName;
            this.text = text;
            this.sentAt = sentAt;
        }
    }

    static final class Notice {
        final String text;
        final LocalDateTime createdAt;

        Notice(String text, LocalDateTime createdAt) {
            this.text = text;
            this.createdAt = createdAt;
        }
    }

    private static final String PREFS = "demo_workspace";
    private static final String CURRENT_EMAIL = "current_email";
    private static final String REGISTERED_EMAILS = "registered_emails";
    private static final int MAX_MESSAGES_PER_THREAD = 100;
    private static final List<SeedAccount> SEEDED_ACCOUNTS = List.of(
            new SeedAccount("patient@gmail.com", "Demo Patient", "patient@gmail.com",
                    Role.PATIENT, "patient"),
            new SeedAccount("caregiver@gmail.com", "Demo Caregiver", "caregiver@gmail.com",
                    Role.CAREGIVER, "caregiver"),
            new SeedAccount("doctor@gmail.com", "Demo Doctor", "doctor@gmail.com",
                    Role.DOCTOR, "doctor"));

    private final SharedPreferences preferences;

    DemoWorkspace(Context context) {
        preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    User authenticate(String email, String password) {
        String normalizedEmail = normalizeEmail(email);
        if (normalizedEmail.isEmpty() || password == null) return null;
        User user = findUser(normalizedEmail);
        if (user == null || !passwordMatches(normalizedEmail, password)) return null;
        preferences.edit().putString(CURRENT_EMAIL, normalizedEmail).apply();
        return user;
    }

    User register(String name, String email, String password, Role role) {
        String cleanName = name == null ? "" : name.trim();
        String normalizedEmail = normalizeEmail(email);
        if (cleanName.isEmpty() || normalizedEmail.isEmpty() || password == null || role == null) {
            throw new IllegalArgumentException("Complete every registration field.");
        }
        if (!normalizedEmail.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }
        if (password.length() < 6) throw new IllegalArgumentException("Use at least 6 characters for the password.");
        if (findUser(normalizedEmail) != null) throw new IllegalArgumentException("An account already uses this email.");

        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        JSONObject account = new JSONObject();
        try {
            account.put("id", normalizedEmail);
            account.put("name", cleanName);
            account.put("role", role.value);
            account.put("salt", Base64.encodeToString(salt, Base64.NO_WRAP));
            account.put("hash", passwordHash(salt, password));
        } catch (JSONException error) {
            throw new IllegalStateException("Could not save the demo account.", error);
        }

        Set<String> emails = new HashSet<>(preferences.getStringSet(REGISTERED_EMAILS, Collections.emptySet()));
        emails.add(normalizedEmail);
        preferences.edit()
                .putString(accountKey(normalizedEmail), account.toString())
                .putStringSet(REGISTERED_EMAILS, emails)
                .putString(CURRENT_EMAIL, normalizedEmail)
                .apply();
        return new User(normalizedEmail, cleanName, normalizedEmail, role);
    }

    User currentUser() {
        String email = preferences.getString(CURRENT_EMAIL, null);
        return email == null ? null : findUser(normalizeEmail(email));
    }

    void signOut() {
        preferences.edit().remove(CURRENT_EMAIL).apply();
    }

    User updateEmail(User user, String newEmail, String currentPassword) {
        requireCurrentAccount(user);
        String normalizedEmail = normalizeEmail(newEmail);
        if (!normalizedEmail.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }
        if (!passwordMatches(user.email, currentPassword)) {
            throw new IllegalArgumentException("The current password is incorrect.");
        }
        if (normalizedEmail.equals(user.email)) {
            throw new IllegalArgumentException("Enter a different email address.");
        }
        if (findUser(normalizedEmail) != null) {
            throw new IllegalArgumentException("An account already uses this email.");
        }

        String oldEmail = user.email;
        SeedAccount seed = seededAccountById(user.id);
        SharedPreferences.Editor editor = preferences.edit();
        if (seed != null) {
            JSONObject profile = seededProfile(seed);
            try {
                profile.put("email", normalizedEmail);
            } catch (JSONException error) {
                throw new IllegalStateException("Could not update the demo account.", error);
            }
            editor.putString(seedAccountKey(seed.id), profile.toString());
        } else {
            JSONObject account = registeredAccount(oldEmail);
            if (account == null) throw new IllegalStateException("The signed-in account no longer exists.");
            try {
                account.put("id", user.id);
            } catch (JSONException error) {
                throw new IllegalStateException("Could not update the demo account.", error);
            }
            editor.remove(accountKey(oldEmail)).putString(accountKey(normalizedEmail), account.toString());
            Set<String> emails = new HashSet<>(
                    preferences.getStringSet(REGISTERED_EMAILS, Collections.emptySet()));
            emails.remove(oldEmail);
            emails.add(normalizedEmail);
            editor.putStringSet(REGISTERED_EMAILS, emails);
        }
        migrateEmailReferences(oldEmail, normalizedEmail, editor);
        editor.putString(CURRENT_EMAIL, normalizedEmail).apply();
        return findUser(normalizedEmail);
    }

    void changePassword(User user, String currentPassword, String newPassword) {
        requireCurrentAccount(user);
        if (!passwordMatches(user.email, currentPassword)) {
            throw new IllegalArgumentException("The current password is incorrect.");
        }
        if (newPassword == null || newPassword.length() < 6) {
            throw new IllegalArgumentException("Use at least 6 characters for the new password.");
        }

        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        SeedAccount seed = seededAccountById(user.id);
        JSONObject account = seed == null ? registeredAccount(user.email) : seededProfile(seed);
        if (account == null) throw new IllegalStateException("The signed-in account no longer exists.");
        try {
            account.put("salt", Base64.encodeToString(salt, Base64.NO_WRAP));
            account.put("hash", passwordHash(salt, newPassword));
            if (seed != null) preferences.edit().putString(seedAccountKey(seed.id), account.toString()).apply();
            else preferences.edit().putString(accountKey(user.email), account.toString()).apply();
        } catch (JSONException error) {
            throw new IllegalStateException("Could not update the demo password.", error);
        }
    }

    List<User> users() {
        List<User> users = new ArrayList<>();
        for (SeedAccount seed : SEEDED_ACCOUNTS) users.add(seededUser(seed));
        for (String email : preferences.getStringSet(REGISTERED_EMAILS, Collections.emptySet())) {
            User user = findRegisteredUser(normalizeEmail(email));
            if (user != null) users.add(user);
        }
        users.sort(Comparator.comparing((User user) -> user.role.ordinal())
                .thenComparing(user -> user.name.toLowerCase(java.util.Locale.ROOT)));
        return Collections.unmodifiableList(users);
    }

    List<User> careTeamUsers() {
        List<User> users = new ArrayList<>();
        for (User user : users()) {
            if (user.role == Role.CAREGIVER || user.role == Role.DOCTOR) users.add(user);
        }
        return Collections.unmodifiableList(users);
    }

    boolean canAccessPatientData(User user) {
        if (!isSignedInAs(user)) return false;
        if (user.role == Role.PATIENT) return true;
        String patientEmail = currentPatientEmail(user);
        return patientEmail != null && hasPermission(patientEmail, user.email, Permission.VIEW_DATA);
    }

    boolean hasGrantedAccess(String patientEmail, String recipientEmail) {
        return hasPermission(patientEmail, recipientEmail, Permission.VIEW_DATA);
    }

    Set<Permission> permissions(String patientEmail, String recipientEmail) {
        User patient = findUser(normalizeEmail(patientEmail));
        User recipient = findUser(normalizeEmail(recipientEmail));
        if (patient == null || patient.role != Role.PATIENT || recipient == null
                || (recipient.role != Role.CAREGIVER && recipient.role != Role.DOCTOR)) {
            return Collections.emptySet();
        }
        String saved = preferences.getString(permissionsKey(patient.id, recipient.id), null);
        if (saved == null) {
            return preferences.getBoolean(accessKey(patient.email, recipient.email), false)
                    ? Collections.unmodifiableSet(EnumSet.of(Permission.VIEW_DATA))
                    : Collections.emptySet();
        }
        JSONArray values;
        try {
            values = new JSONArray(saved);
        } catch (JSONException error) {
            throw new IllegalStateException("Saved patient permissions are invalid.", error);
        }
        EnumSet<Permission> result = EnumSet.noneOf(Permission.class);
        for (int i = 0; i < values.length(); i++) {
            String value = values.optString(i, "");
            try {
                result.add(Permission.fromValue(value));
            } catch (IllegalArgumentException error) {
                throw new IllegalStateException("Saved patient permissions are invalid.", error);
            }
        }
        if (!result.contains(Permission.VIEW_DATA) && result.size() > 0) {
            throw new IllegalStateException("Management permissions require patient-data access.");
        }
        return Collections.unmodifiableSet(result);
    }

    boolean hasPermission(String patientEmail, String recipientEmail, Permission permission) {
        return permissions(patientEmail, recipientEmail).contains(permission);
    }

    void setPatientDataAccess(User patient, User recipient, boolean granted) {
        Set<Permission> selected = permissions(patient == null ? null : patient.email,
                recipient == null ? null : recipient.email);
        EnumSet<Permission> updated = selected.isEmpty()
                ? EnumSet.noneOf(Permission.class) : EnumSet.copyOf(selected);
        if (granted) updated.add(Permission.VIEW_DATA);
        else updated.clear();
        setPatientPermissions(patient, recipient, updated);
    }

    void setPatientPermissions(User patient, User recipient, Set<Permission> selected) {
        if (patient == null || patient.role != Role.PATIENT) {
            throw new IllegalStateException("Only a patient can change health-data access.");
        }
        if (recipient == null || (recipient.role != Role.CAREGIVER && recipient.role != Role.DOCTOR)) {
            throw new IllegalArgumentException("Health data can only be shared with a caregiver or doctor.");
        }
        if (!isSignedInAs(patient)) {
            throw new IllegalStateException("Only the signed-in patient can change health-data access.");
        }
        User storedRecipient = findUser(recipient.email);
        if (storedRecipient == null || !storedRecipient.id.equals(recipient.id)
                || storedRecipient.role != recipient.role) {
            throw new IllegalArgumentException("Choose a registered caregiver or doctor.");
        }
        EnumSet<Permission> updated = selected == null || selected.isEmpty()
                ? EnumSet.noneOf(Permission.class) : EnumSet.copyOf(selected);
        if (!updated.isEmpty() && !updated.contains(Permission.VIEW_DATA)) {
            throw new IllegalArgumentException("Management access requires permission to view patient data.");
        }
        Set<Permission> previous = permissions(patient.email, recipient.email);
        if (previous.equals(updated)) return;

        JSONArray saved = new JSONArray();
        for (Permission permission : updated) saved.put(permission.value);
        preferences.edit()
                .putString(permissionsKey(patient.id, recipient.id), saved.toString())
                .putBoolean(accessKey(patient.email, recipient.email),
                        updated.contains(Permission.VIEW_DATA))
                .apply();
        addNotice(recipient.email, updated.contains(Permission.VIEW_DATA)
                ? "The patient updated this account’s health-data permissions."
                : "The patient removed this account’s health-data access.");
    }

    void setPatientPermissions(User patient, List<User> recipients, Set<Permission> selected) {
        if (recipients == null) throw new IllegalArgumentException("Choose at least one recipient.");
        for (User recipient : recipients) setPatientPermissions(patient, recipient, selected);
    }

    boolean canManageMedications(User user) {
        return hasCurrentPermission(user, Permission.MANAGE_MEDICATIONS);
    }

    boolean canCompleteAssessments(User user) {
        return hasCurrentPermission(user, Permission.COMPLETE_ASSESSMENTS);
    }

    boolean canReviewAssessments(User user) {
        return hasCurrentPermission(user, Permission.REVIEW_ASSESSMENTS);
    }

    List<User> sharedPatients(User recipient) {
        if (recipient == null || recipient.role == Role.PATIENT) return Collections.emptyList();
        List<User> patients = new ArrayList<>();
        for (User user : users()) {
            if (user.role == Role.PATIENT
                    && hasPermission(user.email, recipient.email, Permission.VIEW_DATA)) patients.add(user);
        }
        return Collections.unmodifiableList(patients);
    }

    String currentPatientEmail(User user) {
        if (user == null) return null;
        if (user.role == Role.PATIENT) return user.email;
        List<User> patients = sharedPatients(user);
        if (patients.isEmpty()) return null;
        String selected = preferences.getString(selectedPatientKey(user.email), null);
        for (User patient : patients) {
            if (patient.id.equals(selected) || patient.email.equals(selected)) return patient.email;
        }
        if (patients.size() == 1) {
            preferences.edit().putString(selectedPatientKey(user.email), patients.get(0).id).apply();
            return patients.get(0).email;
        }
        return null;
    }

    void selectPatientWorkspace(User recipient, String patientEmail) {
        User patient = findUser(normalizeEmail(patientEmail));
        if (!isSignedInAs(recipient) || recipient.role == Role.PATIENT
                || patient == null || patient.role != Role.PATIENT
                || !hasGrantedAccess(patient.email, recipient.email)) {
            throw new IllegalStateException("The selected patient has not granted this account access.");
        }
        preferences.edit().putString(selectedPatientKey(recipient.email),
                patient.id).apply();
    }

    private boolean isSignedInAs(User user) {
        User signedIn = currentUser();
        return user != null && signedIn != null && signedIn.id.equals(user.id)
                && signedIn.role == user.role && signedIn.email.equals(normalizeEmail(user.email));
    }

    private boolean hasCurrentPermission(User user, Permission permission) {
        if (!isSignedInAs(user)) return false;
        if (user.role == Role.PATIENT) return true;
        String patientEmail = currentPatientEmail(user);
        return patientEmail != null && canAccessPatientData(user)
                && hasPermission(patientEmail, user.email, permission);
    }

    String assessmentDatabaseName(String patientEmail) {
        return databaseName("assessments", patientEmail);
    }

    String healthDatabaseName(String patientEmail) {
        return databaseName("health", patientEmail);
    }

    List<Message> messages(String threadId) {
        JSONArray saved = readArray(messagesKey(threadId));
        List<Message> messages = new ArrayList<>();
        for (int i = 0; i < saved.length(); i++) {
            JSONObject row = saved.optJSONObject(i);
            if (row == null) continue;
            try {
                messages.add(new Message(row.getString("senderEmail"), row.getString("senderName"),
                        row.getString("text"), LocalDateTime.parse(row.getString("sentAt"))));
            } catch (JSONException | DateTimeParseException error) {
                throw new IllegalStateException("A saved demo message could not be read.", error);
            }
        }
        return Collections.unmodifiableList(messages);
    }

    void sendMessage(String threadId, User sender, String text) {
        if (sender == null) throw new IllegalStateException("Sign in before sending a message.");
        String cleanText = text == null ? "" : text.trim();
        if (cleanText.isEmpty() || cleanText.length() > 1000) {
            throw new IllegalArgumentException("Messages must contain 1 to 1000 characters.");
        }
        if (threadId == null || (!GROUP_THREAD.equals(threadId) && !threadId.startsWith("direct:"))) {
            throw new IllegalArgumentException("Choose a valid conversation.");
        }
        List<String> recipients = threadMembers(threadId);
        JSONArray saved = readArray(messagesKey(threadId));
        JSONObject row = new JSONObject();
        LocalDateTime sentAt = LocalDateTime.now();
        try {
            row.put("senderEmail", sender.email);
            row.put("senderName", sender.name);
            row.put("text", cleanText);
            row.put("sentAt", sentAt.toString());
            saved.put(row);
        } catch (JSONException error) {
            throw new IllegalStateException("Could not save the demo message.", error);
        }
        JSONArray bounded = new JSONArray();
        int first = Math.max(0, saved.length() - MAX_MESSAGES_PER_THREAD);
        for (int i = first; i < saved.length(); i++) bounded.put(saved.opt(i));
        preferences.edit().putString(messagesKey(threadId), bounded.toString()).apply();
        for (String recipient : recipients) {
            if (!sender.email.equals(recipient)) {
                addNotice(recipient, sender.name + " sent you a message.");
            }
        }
    }

    List<Notice> notifications(String email) {
        String normalizedEmail = normalizeEmail(email);
        JSONArray saved = readArray(noticesKey(normalizedEmail));
        List<Notice> notices = new ArrayList<>();
        for (int i = 0; i < saved.length(); i++) {
            JSONObject row = saved.optJSONObject(i);
            if (row == null) continue;
            try {
                notices.add(new Notice(row.getString("text"),
                        LocalDateTime.parse(row.getString("createdAt"))));
            } catch (JSONException | DateTimeParseException error) {
                throw new IllegalStateException("A saved demo notification could not be read.", error);
            }
        }
        notices.sort(Comparator.comparing((Notice notice) -> notice.createdAt).reversed());
        return Collections.unmodifiableList(notices);
    }

    static String directThread(String firstEmail, String secondEmail) {
        String first = normalizeEmail(firstEmail);
        String second = normalizeEmail(secondEmail);
        if (first.isEmpty() || second.isEmpty() || first.equals(second)) {
            throw new IllegalArgumentException("A direct conversation needs two different accounts.");
        }
        return "direct:" + (first.compareTo(second) < 0 ? first + "|" + second : second + "|" + first);
    }

    private boolean passwordMatches(String email, String password) {
        if (password == null) return false;
        User seededUser = findSeededUser(email);
        if (seededUser != null) {
            SeedAccount seed = seededAccountById(seededUser.id);
            JSONObject profile = seededProfile(seed);
            String savedHash = profile.optString("hash", null);
            if (savedHash == null) return MessageDigest.isEqual(
                    seed.password.getBytes(StandardCharsets.UTF_8), password.getBytes(StandardCharsets.UTF_8));
            try {
                byte[] salt = Base64.decode(profile.getString("salt"), Base64.NO_WRAP);
                byte[] expected = Base64.decode(savedHash, Base64.NO_WRAP);
                byte[] actual = Base64.decode(passwordHash(salt, password), Base64.NO_WRAP);
                return MessageDigest.isEqual(expected, actual);
            } catch (JSONException | IllegalArgumentException error) {
                throw new IllegalStateException("Could not verify the local demo account.", error);
            }
        }
        JSONObject account = registeredAccount(email);
        if (account == null) return false;
        try {
            byte[] salt = Base64.decode(account.getString("salt"), Base64.NO_WRAP);
            byte[] expected = Base64.decode(account.getString("hash"), Base64.NO_WRAP);
            byte[] actual = Base64.decode(passwordHash(salt, password), Base64.NO_WRAP);
            return MessageDigest.isEqual(expected, actual);
        } catch (JSONException | IllegalArgumentException error) {
            throw new IllegalStateException("Could not verify the local demo account.", error);
        }
    }

    private User findUser(String email) {
        String normalizedEmail = normalizeEmail(email);
        User seeded = findSeededUser(normalizedEmail);
        return seeded == null ? findRegisteredUser(normalizedEmail) : seeded;
    }

    private User findSeededUser(String email) {
        String normalizedEmail = normalizeEmail(email);
        for (SeedAccount seed : SEEDED_ACCOUNTS) {
            User user = seededUser(seed);
            if (user.email.equals(normalizedEmail)) return user;
        }
        return null;
    }

    private User seededUser(SeedAccount seed) {
        JSONObject profile = seededProfile(seed);
        String email = normalizeEmail(profile.optString("email", seed.email));
        return new User(seed.id, seed.name, email, seed.role);
    }

    private SeedAccount seededAccountById(String id) {
        for (SeedAccount seed : SEEDED_ACCOUNTS) if (seed.id.equals(id)) return seed;
        return null;
    }

    private JSONObject seededProfile(SeedAccount seed) {
        String saved = preferences.getString(seedAccountKey(seed.id), null);
        if (saved == null) return new JSONObject();
        try {
            return new JSONObject(saved);
        } catch (JSONException error) {
            throw new IllegalStateException("A saved demo account could not be read.", error);
        }
    }

    private User findRegisteredUser(String email) {
        JSONObject account = registeredAccount(email);
        if (account == null) return null;
        try {
            return new User(account.optString("id", email), account.getString("name"), email,
                    Role.fromValue(account.getString("role")));
        } catch (JSONException error) {
            throw new IllegalStateException("A saved demo account could not be read.", error);
        }
    }

    private JSONObject registeredAccount(String email) {
        String saved = preferences.getString(accountKey(email), null);
        if (saved == null) return null;
        try {
            return new JSONObject(saved);
        } catch (JSONException error) {
            throw new IllegalStateException("A saved demo account is invalid.", error);
        }
    }

    private String passwordHash(byte[] salt, String password) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt);
            return Base64.encodeToString(digest.digest(password.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is unavailable on this device.", error);
        }
    }

    private void requireCurrentAccount(User user) {
        if (!isSignedInAs(user)) throw new IllegalStateException("Sign in to the account you want to update.");
    }

    private void migrateEmailReferences(String oldEmail, String newEmail, SharedPreferences.Editor editor) {
        for (String key : preferences.getAll().keySet()) {
            if (key.startsWith("shared.")) {
                String[] pair = decodePreferenceKey(key, "shared.").split("\n", -1);
                if (pair.length != 2) throw new IllegalStateException("Saved sharing access is invalid.");
                boolean changed = pair[0].equals(oldEmail) || pair[1].equals(oldEmail);
                if (changed) {
                    if (pair[0].equals(oldEmail)) pair[0] = newEmail;
                    if (pair[1].equals(oldEmail)) pair[1] = newEmail;
                    editor.putBoolean(accessKey(pair[0], pair[1]),
                            preferences.getBoolean(key, false)).remove(key);
                }
            } else if (key.startsWith("selected_patient.")) {
                String ownerEmail = decodePreferenceKey(key, "selected_patient.");
                String selected = preferences.getString(key, null);
                String updatedOwner = ownerEmail.equals(oldEmail) ? newEmail : ownerEmail;
                String updatedSelection = oldEmail.equals(selected) ? newEmail : selected;
                if (!updatedOwner.equals(ownerEmail) || !java.util.Objects.equals(updatedSelection, selected)) {
                    String updatedKey = selectedPatientKey(updatedOwner);
                    if (updatedSelection != null) editor.putString(updatedKey, updatedSelection);
                    if (!updatedKey.equals(key)) editor.remove(key);
                }
            } else if (key.startsWith("notices.")) {
                String ownerEmail = decodePreferenceKey(key, "notices.");
                if (ownerEmail.equals(oldEmail)) {
                    String updatedKey = noticesKey(newEmail);
                    JSONArray oldNotices = readArray(key);
                    JSONArray merged = appendArrays(readArray(updatedKey), oldNotices);
                    editor.putString(updatedKey, merged.toString()).remove(key);
                }
            } else if (key.startsWith("messages.")) {
                String threadId = decodePreferenceKey(key, "messages.");
                String updatedThread = replaceEmailInThread(threadId, oldEmail, newEmail);
                JSONArray oldMessages = readArray(key);
                JSONArray updatedMessages = new JSONArray();
                boolean senderUpdated = false;
                for (int i = 0; i < oldMessages.length(); i++) {
                    JSONObject row = oldMessages.optJSONObject(i);
                    if (row == null) continue;
                    if (oldEmail.equals(normalizeEmail(row.optString("senderEmail", "")))) {
                        try {
                            row.put("senderEmail", newEmail);
                            senderUpdated = true;
                        } catch (JSONException error) {
                            throw new IllegalStateException("A saved demo message could not be updated.", error);
                        }
                    }
                    updatedMessages.put(row);
                }
                String updatedKey = messagesKey(updatedThread);
                if (!updatedKey.equals(key) || senderUpdated) {
                    if (updatedKey.equals(key)) {
                        editor.putString(updatedKey, updatedMessages.toString());
                    } else {
                        JSONArray merged = appendArrays(readArray(updatedKey), updatedMessages);
                        editor.putString(updatedKey, merged.toString()).remove(key);
                    }
                }
            }
        }
    }

    private static String replaceEmailInThread(String threadId, String oldEmail, String newEmail) {
        if (!threadId.startsWith("direct:")) return threadId;
        String[] participants = threadId.substring("direct:".length()).split("\\|", -1);
        if (participants.length != 2) return threadId;
        if (participants[0].equals(oldEmail)) participants[0] = newEmail;
        if (participants[1].equals(oldEmail)) participants[1] = newEmail;
        return "direct:" + (participants[0].compareTo(participants[1]) < 0
                ? participants[0] + "|" + participants[1]
                : participants[1] + "|" + participants[0]);
    }

    private static JSONArray appendArrays(JSONArray first, JSONArray second) {
        JSONArray result = new JSONArray();
        for (int i = 0; i < first.length(); i++) result.put(first.opt(i));
        for (int i = 0; i < second.length(); i++) result.put(second.opt(i));
        return result;
    }

    private static String decodePreferenceKey(String key, String prefix) {
        try {
            return new String(Base64.decode(key.substring(prefix.length()),
                    Base64.URL_SAFE | Base64.NO_WRAP), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException error) {
            throw new IllegalStateException("Saved local account data is invalid.", error);
        }
    }

    private void addNotice(String email, String text) {
        JSONArray saved = readArray(noticesKey(email));
        JSONObject row = new JSONObject();
        try {
            row.put("text", text);
            row.put("createdAt", LocalDateTime.now().toString());
            saved.put(row);
        } catch (JSONException error) {
            throw new IllegalStateException("Could not save the demo notification.", error);
        }
        preferences.edit().putString(noticesKey(email), saved.toString()).apply();
    }

    private List<String> threadMembers(String threadId) {
        List<String> members = new ArrayList<>();
        if (GROUP_THREAD.equals(threadId)) {
            for (User user : users()) members.add(user.email);
            return members;
        }
        String[] parts = threadId.substring("direct:".length()).split("\\|", -1);
        if (parts.length != 2 || findUser(parts[0]) == null || findUser(parts[1]) == null) {
            throw new IllegalArgumentException("The selected conversation is invalid.");
        }
        members.add(parts[0]);
        members.add(parts[1]);
        return members;
    }

    private JSONArray readArray(String key) {
        String value = preferences.getString(key, "[]");
        try {
            return new JSONArray(value);
        } catch (JSONException error) {
            throw new IllegalStateException("Saved local demo data is invalid.", error);
        }
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static String accountKey(String email) {
        return "account." + Base64.encodeToString(email.getBytes(StandardCharsets.UTF_8), Base64.URL_SAFE | Base64.NO_WRAP);
    }

    private static String seedAccountKey(String id) {
        return "seeded." + Base64.encodeToString(id.getBytes(StandardCharsets.UTF_8),
                Base64.URL_SAFE | Base64.NO_WRAP);
    }

    private static String accessKey(String patientEmail, String recipientEmail) {
        String pair = normalizeEmail(patientEmail) + "\n" + normalizeEmail(recipientEmail);
        return "shared." + Base64.encodeToString(pair.getBytes(StandardCharsets.UTF_8),
                Base64.URL_SAFE | Base64.NO_WRAP);
    }

    private static String permissionsKey(String patientId, String recipientId) {
        String pair = patientId + "\n" + recipientId;
        return "permissions." + Base64.encodeToString(pair.getBytes(StandardCharsets.UTF_8),
                Base64.URL_SAFE | Base64.NO_WRAP);
    }

    private String selectedPatientKey(String recipientEmail) {
        return "selected_patient." + Base64.encodeToString(normalizeEmail(recipientEmail)
                .getBytes(StandardCharsets.UTF_8), Base64.URL_SAFE | Base64.NO_WRAP);
    }

    private String databaseName(String prefix, String patientEmail) {
        String normalized = normalizeEmail(patientEmail);
        User patient = findUser(normalized);
        String stableId = patient == null ? normalized : patient.id;
        if ("patient@gmail.com".equals(stableId)) return prefix + ".db";
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(stableId.getBytes(StandardCharsets.UTF_8));
            String suffix = Base64.encodeToString(digest, Base64.URL_SAFE | Base64.NO_WRAP)
                    .substring(0, 20);
            return prefix + "_" + suffix + ".db";
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is unavailable on this device.", error);
        }
    }

    private static String messagesKey(String threadId) {
        return "messages." + Base64.encodeToString(threadId.getBytes(StandardCharsets.UTF_8), Base64.URL_SAFE | Base64.NO_WRAP);
    }

    private static String noticesKey(String email) {
        return "notices." + Base64.encodeToString(normalizeEmail(email).getBytes(StandardCharsets.UTF_8),
                Base64.URL_SAFE | Base64.NO_WRAP);
    }
}
