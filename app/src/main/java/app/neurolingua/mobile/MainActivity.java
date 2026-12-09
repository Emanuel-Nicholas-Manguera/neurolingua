package app.neurolingua.mobile;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.TimePicker;
import android.window.OnBackInvokedDispatcher;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.time.temporal.WeekFields;

public final class MainActivity extends Activity {
    private static final int NOTIFICATION_PERMISSION_REQUEST = 702;
    private static final int PDF_EXPORT_REQUEST = 703;
    private FrameLayout root;
    private AssessmentStore store;
    private HealthStore healthStore;
    private DemoWorkspace demoWorkspace;
    private DemoWorkspace.User currentUser;
    private String activePatientEmail;
    private long sessionId;
    private long editingMedicationId;
    private LocalDate medicationStartDate;
    private LocalDate medicationEndDate;
    private LocalDate calendarDate;
    private boolean pendingReminderSave;
    private byte[] pendingPdfExport;
    private long[] pendingPdfAssessmentIds;
    private String page = "login";
    private AlertDialog editor;
    private EditText answerInput;
    private SpokenAnswer spokenAnswer;
    private QuestionVoice questionVoice;
    private VisitLocation visitLocation;
    private boolean activityResumed;
    private boolean filipinoQuestions;
    private long narratedSession;
    private int narratedPosition = -1;

    private static final int MICROPHONE_REQUEST = 818;

    private void speakAnswer(Assessment session, Assessment.Item item) {
        if (!requireManagementPermission(DemoWorkspace.Permission.COMPLETE_ASSESSMENTS)) return;
        questionVoice.stop();
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, MICROPHONE_REQUEST);
            return;
        }
        spokenAnswer = new SpokenAnswer(this, text -> {
            Assessment.Item current = store.get(session.id()).currentItem();
            if (!"exam".equals(page) || sessionId != session.id() || current == null ||
                    current.position() != item.position() ||
                    !requireManagementPermission(DemoWorkspace.Permission.COMPLETE_ASSESSMENTS)) return;
            store.saveDraft(session.id(), item.position(), text, "ebranchformer");
            showExam();
        });
        spokenAnswer.start();
    }

    @Override protected void onResume() {
        super.onResume();
        activityResumed = true;
        if ("exam".equals(page) && visitLocation != null) visitLocation.begin(sessionId);
    }

    @Override protected void onPause() {
        activityResumed = false;
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && "exam".equals(page) && store != null && editor == null) narrateIfNew();
    }

    @Override protected void onStop() {
        if (visitLocation != null) visitLocation.suspend();
        if (questionVoice != null) questionVoice.stop();
        if (spokenAnswer != null) spokenAnswer.cancel();
        super.onStop();
    }
    private DetailSheet detail;
    private NeoChat.Conversation conversation;
    private String activeThreadId;
    private long detailId;
    private String settingsReturnPage = "home";
    CustomThemeUi customUi;
    private CustomColorDialog colorPicker;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        AppearanceMode.selected(base).applyTo(this);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorTheme selected = ColorTheme.selected(this);
        setTheme(selected.style);
        if (selected == ColorTheme.CUSTOM) {
            boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            customUi = new CustomThemeUi(this, new CustomPalette(ColorTheme.customColor(this), dark));
        }
        super.onCreate(savedInstanceState);
        questionVoice = new QuestionVoice(this);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        filipinoQuestions = getPreferences(MODE_PRIVATE).getBoolean("filipino_questions", false);
        if (customUi != null) customUi.window(getWindow());
        root = new FrameLayout(this);
        root.setBackgroundColor(ThemeColors.get(this, R.attr.paletteSurface));
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets space = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(space.left, space.top, space.right, space.bottom);
                return insets;
            });
        }
        setContentView(root);
        demoWorkspace = new DemoWorkspace(this);
        currentUser = demoWorkspace.currentUser();
        bindWorkspaceForCurrentUser();
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
        if (savedInstanceState != null) {
            sessionId = savedInstanceState.getLong("sessionId");
            page = savedInstanceState.getString("page", "home");
            settingsReturnPage = savedInstanceState.getString("settingsReturnPage", "home");
            pendingReminderSave = savedInstanceState.getBoolean("pendingReminderSave");
            pendingPdfAssessmentIds = savedInstanceState.getLongArray("pendingPdfAssessmentIds");
        }
        conversation = (NeoChat.Conversation) getLastNonConfigurationInstance();
        if (conversation == null) {
            conversation = new NeoChat.Conversation(savedInstanceState == null ? null : savedInstanceState.getBundle("conversation"));
        }
        activeThreadId = savedInstanceState == null ? null : savedInstanceState.getString("threadId");
        if (savedInstanceState != null && savedInstanceState.getBoolean("helpOpen")) {
            // The previous Help sheet saved a single question and its unsent draft.
            page = "neo";
            String last = savedInstanceState.getString("lastQuestion", "");
            if (!last.isEmpty() && store != null && demoWorkspace.canAccessPatientData(currentUser)) {
                conversation.ask(last, store);
            }
            conversation.draft = savedInstanceState.getString("helpDraft", "");
        }
        if (currentUser == null) {
            showLogin();
            return;
        }
        if (savedInstanceState == null || "login".equals(page)) {
            showHome();
            return;
        }
        if (getIntent().getBooleanExtra("open_medications", false)) {
            showMedications();
        } else if ("neo".equals(page)) {
            openHelp();
        } else if ("settings".equals(page)) {
            showSettings();
            Bundle draft = savedInstanceState.getBundle("colorPicker");
            if (draft != null) openColorPicker(draft);
        } else if ("history".equals(page)) {
            showHistory();
            long recordId = savedInstanceState.getLong("detailId");
            if (recordId != 0) openRecord(recordId);
        } else if ("medications".equals(page)) {
            showMedications();
        } else if ("calendar".equals(page)) {
            showCalendar(savedInstanceState.getString("calendarDate") == null
                    ? LocalDate.now() : LocalDate.parse(savedInstanceState.getString("calendarDate")));
        } else if ("medication_form".equals(page)) {
            editingMedicationId = savedInstanceState.getLong("editingMedicationId");
            showMedicationForm(editingMedicationId, savedInstanceState);
        } else if ("chat_thread".equals(page) && activeThreadId != null) {
            showThread(activeThreadId, threadTitle(activeThreadId));
        } else if ("chats".equals(page)) {
            showChats();
        } else if ("people".equals(page)) {
            showPeople();
        } else if ("notifications".equals(page)) {
            showNotifications();
        } else if ("menu".equals(page)) {
            showMenu();
        } else if ("risk_dashboard".equals(page)) {
            showRiskDashboard();
        } else if ("medication_view".equals(page)) {
            showReadOnlyMedicationTracker();
        } else if ("exam".equals(page) && store != null && store.get(sessionId) != null) {
            if (AssessmentStore.ACTIVE.equals(store.get(sessionId).status()))
                sessionId = store.startPhoneVisit(java.time.Instant.now(), store.isSelfAdministered(sessionId) ? AssessmentStore.SELF_ADMINISTERED : AssessmentStore.ASSISTED);
            showExam();
            if (savedInstanceState != null && savedInstanceState.containsKey("editing")
                    && "exam".equals(page)) {
                editAnswer(store.get(sessionId).currentItem(), savedInstanceState.getString("editing"));
            }
        } else {
            showHome();
            if (savedInstanceState != null) {
                long recordId = savedInstanceState.getLong("detailId");
                if (recordId != 0) openRecord(recordId);
            }
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.getBooleanExtra("open_medications", false)) {
            if (currentUser == null) showLogin();
            else showMedications();
        }
    }

    private void showMedications() {
        if (!requirePatientDataAccess()) return;
        boolean canManage = demoWorkspace.canManageMedications(currentUser);
        if (!canManage && currentUser.role != DemoWorkspace.Role.PATIENT) {
            showReadOnlyMedicationTracker();
            return;
        }
        screen("medications", R.layout.screen_medications);
        findViewById(R.id.medications_home).setOnClickListener(v -> showHome());
        View addMedication = findViewById(R.id.add_medication);
        addMedication.setVisibility(canManage ? View.VISIBLE : View.GONE);
        addMedication.setOnClickListener(v -> showMedicationForm(0, null));
        LinearLayout entries = findViewById(R.id.medication_entries);
        List<Medication> medications = healthStore.medications(false);
        findViewById(R.id.medication_empty).setVisibility(medications.isEmpty() ? View.VISIBLE : View.GONE);
        for (Medication medication : medications) {
            View entry = getLayoutInflater().inflate(R.layout.item_medication, entries, false);
            ((TextView) entry.findViewById(R.id.medication_item_name)).setText(medication.name());
            ((TextView) entry.findViewById(R.id.medication_item_dose)).setText(medication.dose());
            ((TextView) entry.findViewById(R.id.medication_item_schedule)).setText(medicationSchedule(medication));
            TextView instructions = entry.findViewById(R.id.medication_item_instructions);
            if (!medication.instructions().isEmpty()) {
                instructions.setText(medication.instructions());
                instructions.setVisibility(View.VISIBLE);
            }
            if (!medication.active()) entry.findViewById(R.id.medication_item_status).setVisibility(View.VISIBLE);
            Button log = entry.findViewById(R.id.log_medication_intake);
            log.setVisibility(canManage && canLogIntake(medication) ? View.VISIBLE : View.GONE);
            log.setOnClickListener(v -> chooseIntakeStatus(medication));
            entry.findViewById(R.id.view_medication_intake)
                    .setOnClickListener(v -> showIntakeHistory(medication));
            View edit = entry.findViewById(R.id.edit_medication);
            edit.setVisibility(canManage ? View.VISIBLE : View.GONE);
            edit.setOnClickListener(v -> showMedicationForm(medication.id(), null));
            entries.addView(entry);
        }
    }

    private void showCalendar(LocalDate date) {
        if (!requirePatientDataAccess()) return;
        calendarDate = date;
        screen("calendar", R.layout.screen_calendar);
        findViewById(R.id.calendar_home).setOnClickListener(v -> showHome());
        findViewById(R.id.calendar_previous).setOnClickListener(v ->
                showCalendar(calendarDate.withDayOfMonth(1).minusMonths(1)));
        findViewById(R.id.calendar_next).setOnClickListener(v ->
                showCalendar(calendarDate.withDayOfMonth(1).plusMonths(1)));
        findViewById(R.id.calendar_date).setOnClickListener(v -> new DatePickerDialog(this,
                (picker, year, month, day) -> showCalendar(LocalDate.of(year, month + 1, day)),
                calendarDate.getYear(), calendarDate.getMonthValue() - 1, calendarDate.getDayOfMonth()).show());

        ((TextView) findViewById(R.id.calendar_month_title)).setText(calendarDate
                .format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault())));
        ((Button) findViewById(R.id.calendar_date)).setText(R.string.calendar_date_picker);
        renderCalendarMonth();
        renderCalendarAgenda();
    }

    private void renderCalendarMonth() {
        LinearLayout weekdays = findViewById(R.id.calendar_weekdays);
        LinearLayout grid = findViewById(R.id.calendar_month_grid);
        weekdays.removeAllViews();
        grid.removeAllViews();
        DayOfWeek firstDay = WeekFields.of(Locale.getDefault()).getFirstDayOfWeek();
        DateTimeFormatter weekdayFormat = DateTimeFormatter.ofPattern("EEEEE", Locale.getDefault());
        LocalDate gridStart = calendarDate.withDayOfMonth(1).with(TemporalAdjusters.previousOrSame(firstDay));
        for (int column = 0; column < 7; column++) {
            TextView label = hubText(gridStart.plusDays(column).format(weekdayFormat), false);
            label.setGravity(Gravity.CENTER);
            weekdays.addView(label, new LinearLayout.LayoutParams(0, dp(30), 1));
        }

        LocalDate gridEnd = gridStart.plusDays(41);
        Map<LocalDate, boolean[]> activity = new HashMap<>();
        for (IntakeRecord intake : healthStore.intakeRecords(gridStart, gridEnd)) {
            if (intake.status() == IntakeRecord.Status.TAKEN) {
                activity.computeIfAbsent(intake.scheduledFor().toLocalDate(), ignored -> new boolean[2])[0] = true;
            }
        }
        for (Assessment assessment : store.completedHistory()) {
            if (!assessment.day().isBefore(gridStart) && !assessment.day().isAfter(gridEnd)) {
                activity.computeIfAbsent(assessment.day(), ignored -> new boolean[2])[1] = true;
            }
        }

        LocalDate firstOfMonth = calendarDate.withDayOfMonth(1);
        for (int week = 0; week < 6; week++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int day = 0; day < 7; day++) {
                LocalDate date = gridStart.plusDays(week * 7L + day);
                boolean inMonth = date.getYear() == firstOfMonth.getYear()
                        && date.getMonth() == firstOfMonth.getMonth();
                boolean[] markers = activity.getOrDefault(date, new boolean[2]);
                row.addView(createCalendarDay(date, inMonth, markers[0], markers[1]),
                        new LinearLayout.LayoutParams(0, dp(52), 1));
            }
            grid.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        }
    }

    private View createCalendarDay(LocalDate date, boolean inMonth,
                                   boolean medicationTaken, boolean assessmentCompleted) {
        LinearLayout cell = new LinearLayout(this);
        cell.setGravity(Gravity.CENTER);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setPadding(dp(2), dp(2), dp(2), dp(2));
        cell.setTag(date.toString());
        cell.setClickable(inMonth);
        cell.setFocusable(inMonth);
        cell.setAlpha(inMonth ? 1f : .25f);

        GradientDrawable background = new GradientDrawable();
        background.setColor(ThemeColors.get(this, date.equals(calendarDate)
                ? R.attr.paletteSurfaceVariant : R.attr.paletteSurface));
        background.setCornerRadius(dp(10));
        if (date.equals(calendarDate) || date.equals(LocalDate.now())) {
            background.setStroke(dp(1), ThemeColors.get(this, R.attr.paletteAccent));
        }
        cell.setBackground(background);

        TextView number = hubText(Integer.toString(date.getDayOfMonth()), true);
        number.setGravity(Gravity.CENTER);
        number.setTextSize(14);
        cell.addView(number, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout markers = new LinearLayout(this);
        markers.setGravity(Gravity.CENTER);
        markers.addView(calendarMarker(ThemeColors.get(this, R.attr.paletteAccent), medicationTaken));
        markers.addView(calendarMarker(Color.rgb(46, 125, 50), assessmentCompleted));
        cell.addView(markers, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8)));

        StringBuilder description = new StringBuilder(
                date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.getDefault())));
        if (medicationTaken) description.append(". ").append(getString(R.string.calendar_activity_medication));
        if (assessmentCompleted) {
            description.append(". ").append(getString(R.string.calendar_activity_assessment));
        }
        cell.setContentDescription(description.toString());
        if (inMonth) cell.setOnClickListener(v -> showCalendar(date));
        return cell;
    }

    private View calendarMarker(int color, boolean visible) {
        View marker = new View(this);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color);
        marker.setBackground(dot);
        marker.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(6), dp(6));
        params.setMargins(dp(2), 0, dp(2), 0);
        marker.setLayoutParams(params);
        return marker;
    }

    private void renderCalendarAgenda() {
        LinearLayout entries = findViewById(R.id.calendar_entries);
        entries.removeAllViews();
        ((TextView) findViewById(R.id.calendar_selected_date)).setText(getString(
                R.string.calendar_selected_date,
                calendarDate.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.getDefault()))));
        List<CalendarEvent> events = new ArrayList<>();
        List<IntakeRecord> dailyIntakes = healthStore.intakeRecords(calendarDate);
        Set<Long> displayedIntakes = new HashSet<>();
        Map<Long, Medication> medications = new HashMap<>();
        for (Medication medication : healthStore.medications(false)) {
            medications.put(medication.id(), medication);
            if (!medication.scheduledOn(calendarDate)) continue;
            LocalDateTime scheduledFor = calendarDate.atTime(medication.time());
            IntakeRecord intake = null;
            for (IntakeRecord candidate : dailyIntakes) {
                if (candidate.medicationId() == medication.id()
                        && candidate.scheduledFor().equals(scheduledFor)) {
                    intake = candidate;
                    displayedIntakes.add(candidate.id());
                    break;
                }
            }
            String state = intake == null ? getString(R.string.calendar_dose_scheduled)
                    : getString(intake.status() == IntakeRecord.Status.TAKEN
                            ? R.string.intake_taken : R.string.intake_skipped);
            events.add(new CalendarEvent(medication.time(),
                    getString(R.string.calendar_medication_title, medication.name(), medication.dose()),
                    getString(R.string.calendar_medication_detail,
                            medication.time().format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())),
                            state), 0, false));
        }
        for (IntakeRecord intake : dailyIntakes) {
            if (displayedIntakes.contains(intake.id())) continue;
            Medication medication = medications.get(intake.medicationId());
            String name = medication == null ? getString(R.string.calendar_medication_generic) : medication.name();
            String state = getString(intake.status() == IntakeRecord.Status.TAKEN
                    ? R.string.intake_taken : R.string.intake_skipped);
            events.add(new CalendarEvent(intake.scheduledFor().toLocalTime(),
                    getString(R.string.calendar_logged_intake, name),
                    getString(R.string.calendar_medication_detail,
                            intake.scheduledFor().format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())),
                            state), 0, false));
        }
        for (Assessment assessment : store.completedHistory()) {
            if (assessment.day().equals(calendarDate)) {
                String detail = AssessmentStore.PENDING.equals(assessment.status())
                        ? getString(R.string.calendar_assessment_pending)
                        : getString(R.string.calendar_assessment_score,
                                assessment.score(), assessment.totalPoints());
                events.add(new CalendarEvent(LocalTime.MIDNIGHT,
                        getString(R.string.calendar_assessment_title), detail, assessment.id(),
                        !AssessmentStore.PENDING.equals(assessment.status())
                                || demoWorkspace.canReviewAssessments(currentUser)));
            }
        }
        events.sort(Comparator.comparing(CalendarEvent::time).thenComparing(CalendarEvent::title));
        findViewById(R.id.calendar_empty).setVisibility(events.isEmpty() ? View.VISIBLE : View.GONE);
        for (CalendarEvent event : events) {
            View row = getLayoutInflater().inflate(R.layout.item_calendar_event, entries, false);
            ((TextView) row.findViewById(R.id.calendar_event_title)).setText(event.title());
            ((TextView) row.findViewById(R.id.calendar_event_detail)).setText(event.detail());
            if (event.assessmentId() != 0 && event.openable()) {
                row.setClickable(true);
                row.setFocusable(true);
                row.setOnClickListener(v -> openRecord(event.assessmentId()));
            }
            entries.addView(row);
        }
    }

    private record CalendarEvent(LocalTime time, String title, String detail, long assessmentId,
                                 boolean openable) { }

    private String medicationSchedule(Medication medication) {
        DateTimeFormatter dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault());
        String dates = medication.endDate() == null
                ? getString(R.string.medication_starts_no_end, medication.startDate().format(dateFormat))
                : getString(R.string.medication_date_range, medication.startDate().format(dateFormat),
                        medication.endDate().format(dateFormat));
        String schedule;
        if (medication.recurrence() == Medication.Recurrence.AS_NEEDED) {
            schedule = getString(R.string.as_needed_schedule);
        } else {
            String time = medication.time().format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()));
            if (medication.recurrence() == Medication.Recurrence.DAILY) {
                schedule = getString(R.string.daily_schedule, time);
            } else {
                String weekday = getResources().getStringArray(R.array.weekdays)[medication.dayOfWeek().getValue() - 1];
                schedule = getString(R.string.weekly_schedule, weekday, time);
            }
        }
        return schedule + "\n" + dates;
    }

    private void showMedicationForm(long medicationId, Bundle draft) {
        if (!requireManagementPermission(DemoWorkspace.Permission.MANAGE_MEDICATIONS)) return;
        Medication existing = medicationId == 0 ? null : healthStore.getMedication(medicationId);
        if (medicationId != 0 && existing == null) {
            throw new IllegalStateException("Medication no longer exists: " + medicationId);
        }
        editingMedicationId = medicationId;
        medicationStartDate = existing == null ? LocalDate.now() : existing.startDate();
        medicationEndDate = existing == null ? null : existing.endDate();
        screen("medication_form", R.layout.screen_medication_form);
        ((TextView) findViewById(R.id.medication_form_title))
                .setText(existing == null ? R.string.add_medication : R.string.edit_medication);

        EditText name = findViewById(R.id.medication_name);
        EditText dose = findViewById(R.id.medication_dose);
        EditText instructions = findViewById(R.id.medication_instructions);
        RadioGroup recurrence = findViewById(R.id.medication_recurrence);
        Spinner weekday = findViewById(R.id.medication_weekday);
        TimePicker time = findViewById(R.id.medication_time);
        CheckBox noEndDate = findViewById(R.id.medication_no_end_date);
        CheckBox active = findViewById(R.id.medication_active);
        CheckBox reminders = findViewById(R.id.medication_reminders);
        Button startButton = findViewById(R.id.medication_start);
        Button endButton = findViewById(R.id.medication_end);
        Button deactivate = findViewById(R.id.deactivate_medication);

        ArrayAdapter<CharSequence> weekdays = ArrayAdapter.createFromResource(this, R.array.weekdays,
                android.R.layout.simple_spinner_item);
        weekdays.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        weekday.setAdapter(weekdays);

        if (existing != null) {
            name.setText(existing.name());
            dose.setText(existing.dose());
            instructions.setText(existing.instructions());
            recurrence.check(recurrenceId(existing.recurrence()));
            if (existing.dayOfWeek() != null) weekday.setSelection(existing.dayOfWeek().getValue() - 1);
            if (existing.time() != null) {
                time.setHour(existing.time().getHour());
                time.setMinute(existing.time().getMinute());
            }
            active.setChecked(existing.active());
            reminders.setChecked(MedicationReminderScheduler.enabled(this, existing.id()));
            deactivate.setVisibility(existing.active() ? View.VISIBLE : View.GONE);
        } else {
            recurrence.check(R.id.medication_daily);
            active.setChecked(true);
            active.setVisibility(View.GONE);
            reminders.setChecked(false);
            deactivate.setVisibility(View.GONE);
        }
        reminders.setEnabled(active.isChecked());
        noEndDate.setChecked(medicationEndDate == null);

        if (draft != null && draft.containsKey("medication_name_draft")) {
            name.setText(draft.getString("medication_name_draft", ""));
            dose.setText(draft.getString("medication_dose_draft", ""));
            instructions.setText(draft.getString("medication_instructions_draft", ""));
            medicationStartDate = LocalDate.parse(draft.getString("medication_start_draft"));
            String savedEnd = draft.getString("medication_end_draft");
            medicationEndDate = savedEnd == null ? null : LocalDate.parse(savedEnd);
            recurrence.check(draft.getInt("medication_recurrence_draft", R.id.medication_daily));
            weekday.setSelection(draft.getInt("medication_weekday_draft", 0));
            time.setHour(draft.getInt("medication_hour_draft", 8));
            time.setMinute(draft.getInt("medication_minute_draft", 0));
            noEndDate.setChecked(draft.getBoolean("medication_no_end_draft", true));
            active.setChecked(draft.getBoolean("medication_active_draft", true));
            reminders.setChecked(draft.getBoolean("medication_reminders_draft", false));
        } else if (existing == null) {
            time.setHour(8);
            time.setMinute(0);
        }
        if (!noEndDate.isChecked() && medicationEndDate == null) {
            medicationEndDate = medicationStartDate;
        }

        updateMedicationDateButtons(startButton, endButton, noEndDate);
        recurrence.setOnCheckedChangeListener((group, checkedId) -> updateMedicationScheduleFields(checkedId));
        active.setOnCheckedChangeListener((button, checked) -> reminders.setEnabled(checked));
        noEndDate.setOnCheckedChangeListener((button, checked) -> {
            if (!checked && medicationEndDate == null) medicationEndDate = medicationStartDate;
            updateMedicationDateButtons(startButton, endButton, noEndDate);
        });
        startButton.setOnClickListener(v -> chooseMedicationDate(true, startButton, endButton, noEndDate));
        endButton.setOnClickListener(v -> chooseMedicationDate(false, startButton, endButton, noEndDate));
        findViewById(R.id.medications_back).setOnClickListener(v -> showMedications());
        updateMedicationScheduleFields(recurrence.getCheckedRadioButtonId());
        findViewById(R.id.save_medication).setOnClickListener(v -> saveMedicationForm());
        deactivate.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.confirm_deactivate_title)
                .setMessage(R.string.confirm_deactivate_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.confirm_deactivate_action, (dialog, which) -> {
                    Medication medication = healthStore.getMedication(editingMedicationId);
                    if (medication == null) {
                        throw new IllegalStateException("Medication no longer exists: " + editingMedicationId);
                    }
                    if (!requireManagementPermission(DemoWorkspace.Permission.MANAGE_MEDICATIONS)) return;
                    MedicationReminderScheduler.setEnabled(this, medication, false);
                    healthStore.deactivateMedication(editingMedicationId);
                    showMedications();
                }).show());
    }

    private int recurrenceId(Medication.Recurrence recurrence) {
        return switch (recurrence) {
            case DAILY -> R.id.medication_daily;
            case WEEKLY -> R.id.medication_weekly;
            case AS_NEEDED -> R.id.medication_as_needed;
        };
    }

    private void updateMedicationScheduleFields(int recurrenceId) {
        boolean weekly = recurrenceId == R.id.medication_weekly;
        boolean scheduled = recurrenceId != R.id.medication_as_needed;
        findViewById(R.id.weekday_label).setVisibility(weekly ? View.VISIBLE : View.GONE);
        findViewById(R.id.medication_weekday).setVisibility(weekly ? View.VISIBLE : View.GONE);
        findViewById(R.id.time_label).setVisibility(scheduled ? View.VISIBLE : View.GONE);
        findViewById(R.id.medication_time).setVisibility(scheduled ? View.VISIBLE : View.GONE);
        CheckBox reminders = findViewById(R.id.medication_reminders);
        reminders.setVisibility(scheduled ? View.VISIBLE : View.GONE);
        findViewById(R.id.reminder_notice).setVisibility(scheduled ? View.VISIBLE : View.GONE);
        if (!scheduled) reminders.setChecked(false);
    }

    private void updateMedicationDateButtons(Button startButton, Button endButton, CheckBox noEndDate) {
        DateTimeFormatter format = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault());
        startButton.setText(medicationStartDate.format(format));
        endButton.setText(medicationEndDate == null
                ? getString(R.string.medication_end_label)
                : medicationEndDate.format(format));
        endButton.setError(null);
        endButton.setVisibility(noEndDate.isChecked() ? View.GONE : View.VISIBLE);
    }

    private void chooseMedicationDate(boolean start, Button startButton, Button endButton, CheckBox noEndDate) {
        LocalDate initial = start ? medicationStartDate
                : medicationEndDate == null ? medicationStartDate : medicationEndDate;
        new DatePickerDialog(this, (picker, year, month, day) -> {
            LocalDate selected = LocalDate.of(year, month + 1, day);
            if (start) medicationStartDate = selected;
            else medicationEndDate = selected;
            updateMedicationDateButtons(startButton, endButton, noEndDate);
        }, initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth()).show();
    }

    private void saveMedicationForm() {
        if (!requireManagementPermission(DemoWorkspace.Permission.MANAGE_MEDICATIONS)) return;
        EditText name = findViewById(R.id.medication_name);
        EditText dose = findViewById(R.id.medication_dose);
        EditText instructions = findViewById(R.id.medication_instructions);
        String medicationName = name.getText().toString().trim();
        String medicationDose = dose.getText().toString().trim();
        if (medicationName.isEmpty()) {
            name.setError(getString(R.string.medication_name_required));
            return;
        }
        if (medicationDose.isEmpty()) {
            dose.setError(getString(R.string.medication_dose_required));
            return;
        }
        CheckBox noEndDate = findViewById(R.id.medication_no_end_date);
        LocalDate endDate = noEndDate.isChecked() ? null : medicationEndDate;
        if (endDate != null && endDate.isBefore(medicationStartDate)) {
            ((Button) findViewById(R.id.medication_end)).setError(getString(R.string.medication_end_before_start));
            return;
        }
        CheckBox reminders = findViewById(R.id.medication_reminders);
        if (reminders.isChecked() && Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingReminderSave = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    NOTIFICATION_PERMISSION_REQUEST);
            return;
        }
        RadioGroup recurrenceGroup = findViewById(R.id.medication_recurrence);
        int checkedRecurrence = recurrenceGroup.getCheckedRadioButtonId();
        Medication.Recurrence recurrence;
        if (checkedRecurrence == R.id.medication_daily) recurrence = Medication.Recurrence.DAILY;
        else if (checkedRecurrence == R.id.medication_weekly) recurrence = Medication.Recurrence.WEEKLY;
        else if (checkedRecurrence == R.id.medication_as_needed) recurrence = Medication.Recurrence.AS_NEEDED;
        else throw new IllegalStateException("A medication schedule must be selected");
        Spinner weekday = findViewById(R.id.medication_weekday);
        DayOfWeek dayOfWeek = recurrence == Medication.Recurrence.WEEKLY
                ? DayOfWeek.of(weekday.getSelectedItemPosition() + 1) : null;
        TimePicker timePicker = findViewById(R.id.medication_time);
        LocalTime time = recurrence == Medication.Recurrence.AS_NEEDED ? null
                : LocalTime.of(timePicker.getHour(), timePicker.getMinute());
        CheckBox active = findViewById(R.id.medication_active);
        Medication medication = new Medication(editingMedicationId, medicationName, medicationDose,
                instructions.getText().toString().trim(), medicationStartDate, endDate,
                recurrence, dayOfWeek, time, active.isChecked());
        long savedId = healthStore.saveMedication(medication);
        Medication saved = healthStore.getMedication(savedId);
        MedicationReminderScheduler.setEnabled(this, saved, reminders.isChecked());
        showMedications();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == VisitLocation.PERMISSION) {
            if (visitLocation != null && visitLocation.permissionPending) visitLocation.permissionResult(sessionId);
            if (hasWindowFocus() && "exam".equals(page)) narrateIfNew();
            return;
        }
        if (requestCode == MICROPHONE_REQUEST) {
            if ("exam".equals(page) && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Assessment session = store.get(sessionId);
                if (session.currentItem() != null) speakAnswer(session, session.currentItem());
            } else {
                android.widget.Toast.makeText(this, "Microphone permission is needed to speak an answer.", android.widget.Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (requestCode != NOTIFICATION_PERMISSION_REQUEST || !pendingReminderSave) return;
        pendingReminderSave = false;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            saveMedicationForm();
            return;
        }
        ((CheckBox) findViewById(R.id.medication_reminders)).setChecked(false);
        new AlertDialog.Builder(this).setTitle(R.string.notification_permission_title)
                .setMessage(R.string.notification_permission_message)
                .setPositiveButton(R.string.close, null).show();
    }

    private void chooseIntakeStatus(Medication medication) {
        if (!requireManagementPermission(DemoWorkspace.Permission.MANAGE_MEDICATIONS)) return;
        String[] statuses = {getString(R.string.intake_taken), getString(R.string.intake_skipped)};
        new AlertDialog.Builder(this).setTitle(R.string.log_intake_title).setItems(statuses, (dialog, which) -> {
            if (!requireManagementPermission(DemoWorkspace.Permission.MANAGE_MEDICATIONS)) return;
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime scheduledFor;
            if (medication.time() == null) {
                scheduledFor = now;
            } else if (medication.recurrence() == Medication.Recurrence.WEEKLY) {
                int daysSinceDoseDay = (now.getDayOfWeek().getValue()
                        - medication.dayOfWeek().getValue() + 7) % 7;
                scheduledFor = now.toLocalDate().minusDays(daysSinceDoseDay).atTime(medication.time());
            } else {
                scheduledFor = now.toLocalDate().atTime(medication.time());
            }
            IntakeRecord.Status status = which == 0
                    ? IntakeRecord.Status.TAKEN : IntakeRecord.Status.SKIPPED;
            healthStore.recordIntake(medication.id(), scheduledFor, status, now);
            showMedications();
        }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private boolean canLogIntake(Medication medication) {
        if (!demoWorkspace.canManageMedications(currentUser)) return false;
        LocalDate today = LocalDate.now();
        if (!medication.active() || today.isBefore(medication.startDate())
                || (medication.endDate() != null && today.isAfter(medication.endDate()))) return false;
        return medication.recurrence() == Medication.Recurrence.AS_NEEDED || medication.scheduledOn(today);
    }

    private void showIntakeHistory(Medication medication) {
        if (!requirePatientDataAccess()) return;
        List<IntakeRecord> records = healthStore.intakeRecords(medication.id());
        if (records.isEmpty()) {
            new AlertDialog.Builder(this).setTitle(R.string.intake_history_title)
                    .setMessage(R.string.intake_history_empty).setPositiveButton(R.string.close, null).show();
            return;
        }
        DateTimeFormatter format = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.getDefault());
        StringBuilder history = new StringBuilder();
        for (IntakeRecord record : records) {
            String status = getString(record.status() == IntakeRecord.Status.TAKEN
                    ? R.string.intake_taken : R.string.intake_skipped);
            history.append(getString(R.string.intake_history_row, status,
                    record.recordedAt().format(format))).append('\n');
        }
        new AlertDialog.Builder(this).setTitle(R.string.intake_history_title)
                .setMessage(history.toString().trim()).setPositiveButton(R.string.close, null).show();
    }

    private void showHistory() {
        if (!requirePatientDataAccess()) return;
        screen("history", R.layout.screen_history);
        findViewById(R.id.home).setOnClickListener(v -> showHome());
        LinearLayout entries = findViewById(R.id.history_entries);
        List<Assessment> history = store.scoredHistory();
        findViewById(R.id.history_empty).setVisibility(history.isEmpty() ? View.VISIBLE : View.GONE);
        Button export = findViewById(R.id.export_history_pdf);
        Button print = findViewById(R.id.print_history);
        export.setEnabled(!history.isEmpty());
        print.setEnabled(!history.isEmpty());
        export.setOnClickListener(v -> exportAssessments(history, "Neurolingua-assessment-history.pdf"));
        print.setOnClickListener(v -> printAssessments(history, "Neurolingua assessment history"));
        for (Assessment session : history) {
            View entry = getLayoutInflater().inflate(R.layout.item_assessment_history, entries, false);
            TextView date = entry.findViewById(R.id.history_date);
            TextView score = entry.findViewById(R.id.history_score);
            date.setText(session.displayDate());
            score.setText(getString(R.string.score_fraction, session.score(), session.totalPoints()));
            entry.setContentDescription(getString(R.string.history_entry_description,
                    session.displayDate(), session.score(), session.totalPoints()));
            entry.setOnClickListener(v -> openRecord(session.id()));
            entries.addView(entry);
        }
    }

    private void screen(String name, int layout) {
        if ("exam".equals(page) && !"exam".equals(name)) {
            questionVoice.stop();
            narratedPosition = -1;
        }
        page = name;
        root.removeAllViews();
        View content = getLayoutInflater().inflate(layout, root, false);
        if (hasBottomNavigation(name)) {
            LinearLayout shell = new LinearLayout(this);
            shell.setOrientation(LinearLayout.VERTICAL);
            shell.addView(content, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            shell.addView(createBottomNavigation(name), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(68)));
            root.addView(shell, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            root.addView(content);
        }
        if (customUi != null) customUi.apply(root.getChildAt(0));
    }

    private void bindWorkspaceForCurrentUser() {
        closePatientWorkspace();
        if (currentUser == null) return;
        String patientEmail = demoWorkspace.currentPatientEmail(currentUser);
        if (patientEmail == null) return;
        activePatientEmail = patientEmail;
        store = new AssessmentStore(this, demoWorkspace.assessmentDatabaseName(patientEmail));
        visitLocation = new VisitLocation(this, store);
        healthStore = new HealthStore(this, demoWorkspace.healthDatabaseName(patientEmail));
    }

    private void closePatientWorkspace() {
        if (visitLocation != null) { visitLocation.close(); visitLocation = null; }
        if (store != null) {
            store.close();
            store = null;
        }
        if (healthStore != null) {
            healthStore.close();
            healthStore = null;
        }
        activePatientEmail = null;
    }

    private boolean requirePatientDataAccess() {
        if (currentUser == null) {
            showLogin();
            return false;
        }
        if (!demoWorkspace.canAccessPatientData(currentUser)) {
            showCareDashboard();
            return false;
        }
        String patientEmail = demoWorkspace.currentPatientEmail(currentUser);
        if (patientEmail == null) {
            showCareDashboard();
            return false;
        }
        if (store == null || healthStore == null || !patientEmail.equals(activePatientEmail)) {
            bindWorkspaceForCurrentUser();
        }
        if (store == null || healthStore == null) {
            showCareDashboard();
            return false;
        }
        return true;
    }

    private boolean requireManagementPermission(DemoWorkspace.Permission permission) {
        if (!requirePatientDataAccess()) return false;
        boolean allowed;
        switch (permission) {
            case MANAGE_MEDICATIONS:
                allowed = demoWorkspace.canManageMedications(currentUser);
                break;
            case COMPLETE_ASSESSMENTS:
                allowed = demoWorkspace.canCompleteAssessments(currentUser);
                break;
            case REVIEW_ASSESSMENTS:
                allowed = demoWorkspace.canReviewAssessments(currentUser);
                break;
            case VIEW_DATA:
                allowed = demoWorkspace.canAccessPatientData(currentUser);
                break;
            default:
                throw new IllegalStateException("Unsupported patient permission.");
        }
        if (!allowed) {
            new AlertDialog.Builder(this).setMessage(R.string.management_permission_required)
                    .setPositiveButton(R.string.close, null).show();
        }
        return allowed;
    }

    private boolean hasBottomNavigation(String screen) {
        return "home".equals(screen) || "care_dashboard".equals(screen)
                || "chats".equals(screen) || "chat_thread".equals(screen)
                || "people".equals(screen) || "notifications".equals(screen)
                || "menu".equals(screen);
    }

    private LinearLayout createBottomNavigation(String screen) {
        LinearLayout navigation = new LinearLayout(this);
        navigation.setGravity(Gravity.CENTER);
        navigation.setOrientation(LinearLayout.HORIZONTAL);
        navigation.setPadding(dp(2), dp(3), dp(2), dp(3));
        navigation.setMinimumHeight(dp(72));
        GradientDrawable background = new GradientDrawable();
        background.setColor(ThemeColors.get(this, R.attr.paletteSurface));
        background.setStroke(dp(1), ThemeColors.get(this, R.attr.paletteOutline));
        navigation.setBackground(background);
        navigation.setElevation(dp(3));

        int selected = selectedNavigationItem(screen);
        int[] icons = {R.drawable.ic_nav_home, R.drawable.ic_nav_chat, R.drawable.ic_nav_people,
                R.drawable.ic_nav_notifications, R.drawable.ic_nav_menu};
        int[] labels = {R.string.nav_home, R.string.nav_chats, R.string.nav_people,
                R.string.nav_notifications, R.string.nav_menu};
        int[] tabIds = {R.id.main_nav_home, R.id.main_nav_chats, R.id.main_nav_people,
                R.id.main_nav_notifications, R.id.main_nav_menu};
        for (int i = 0; i < labels.length; i++) {
            final int item = i;
            LinearLayout tab = new LinearLayout(this);
            tab.setId(tabIds[i]);
            tab.setGravity(Gravity.CENTER);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setClickable(true);
            tab.setFocusable(true);
            tab.setMinimumHeight(dp(64));
            tab.setPadding(dp(2), dp(4), dp(2), dp(4));
            tab.setContentDescription(getString(item == 0
                    ? R.string.nav_home_accessibility : labels[i]));
            int color = ThemeColors.get(this, selected == i ? R.attr.paletteAccent : R.attr.paletteMuted);
            ImageView icon = new ImageView(this);
            icon.setImageResource(icons[i]);
            icon.setImageTintList(ColorStateList.valueOf(color));
            icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            tab.addView(icon, new LinearLayout.LayoutParams(dp(32), dp(32)));
            TextView label = new TextView(this);
            label.setText(labels[i]);
            label.setTextColor(color);
            label.setTextSize(13);
            label.setGravity(Gravity.CENTER);
            label.setTypeface(android.graphics.Typeface.DEFAULT,
                    selected == i ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            labelParams.topMargin = dp(2);
            tab.addView(label, labelParams);
            tab.setOnClickListener(v -> selectNavigationItem(item));
            navigation.addView(tab, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        return navigation;
    }

    private int selectedNavigationItem(String screen) {
        if ("home".equals(screen) || "care_dashboard".equals(screen)) return 0;
        if ("chats".equals(screen) || "chat_thread".equals(screen)) return 1;
        if ("people".equals(screen)) return 2;
        if ("notifications".equals(screen)) return 3;
        if ("menu".equals(screen)) return 4;
        return -1;
    }

    private void selectNavigationItem(int item) {
        switch (item) {
            case 0: showHome(); break;
            case 1: showChats(); break;
            case 2: showPeople(); break;
            case 3: showNotifications(); break;
            case 4: showMenu(); break;
            default: throw new IllegalArgumentException("Unknown main navigation item: " + item);
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showLogin() {
        closePatientWorkspace();
        currentUser = null;
        screen("login", R.layout.screen_login);
        EditText email = findViewById(R.id.login_email);
        EditText password = findViewById(R.id.login_password);
        TextView error = findViewById(R.id.login_error);
        findViewById(R.id.sign_in).setOnClickListener(v -> {
            DemoWorkspace.User user = demoWorkspace.authenticate(
                    email.getText().toString(), password.getText().toString());
            if (user == null) {
                error.setText(R.string.auth_invalid_credentials);
                error.setVisibility(View.VISIBLE);
                return;
            }
            currentUser = user;
            bindWorkspaceForCurrentUser();
            showHome();
        });
        password.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE && actionId != EditorInfo.IME_ACTION_GO) return false;
            findViewById(R.id.sign_in).performClick();
            return true;
        });
        findViewById(R.id.open_registration).setOnClickListener(v -> showRegistration());
        findViewById(R.id.forgot_password).setOnClickListener(v -> showPasswordReset());
    }

    private void showRegistration() {
        screen("register", R.layout.screen_register);
        findViewById(R.id.register_back).setOnClickListener(v -> showLogin());
        findViewById(R.id.create_account).setOnClickListener(v -> {
            EditText name = findViewById(R.id.register_name);
            EditText email = findViewById(R.id.register_email);
            EditText password = findViewById(R.id.register_password);
            EditText confirmation = findViewById(R.id.register_confirm_password);
            RadioGroup roles = findViewById(R.id.register_role);
            TextView error = findViewById(R.id.register_error);
            if (TextUtils.isEmpty(name.getText()) || TextUtils.isEmpty(email.getText())
                    || TextUtils.isEmpty(password.getText()) || TextUtils.isEmpty(confirmation.getText())) {
                error.setText(R.string.auth_required_fields);
                error.setVisibility(View.VISIBLE);
                return;
            }
            if (!password.getText().toString().equals(confirmation.getText().toString())) {
                error.setText(R.string.auth_password_mismatch);
                error.setVisibility(View.VISIBLE);
                return;
            }
            DemoWorkspace.Role role;
            int selected = roles.getCheckedRadioButtonId();
            if (selected == R.id.register_patient) role = DemoWorkspace.Role.PATIENT;
            else if (selected == R.id.register_caregiver) role = DemoWorkspace.Role.CAREGIVER;
            else if (selected == R.id.register_doctor) role = DemoWorkspace.Role.DOCTOR;
            else {
                error.setText(R.string.auth_required_fields);
                error.setVisibility(View.VISIBLE);
                return;
            }
            try {
                currentUser = demoWorkspace.register(name.getText().toString(),
                        email.getText().toString(), password.getText().toString(), role);
                bindWorkspaceForCurrentUser();
                showHome();
            } catch (IllegalArgumentException invalid) {
                error.setText(invalid.getMessage());
                error.setVisibility(View.VISIBLE);
            }
        });
    }

    private void showPasswordReset() {
        screen("forgot_password", R.layout.screen_forgot_password);
        EditText email = findViewById(R.id.reset_email);
        TextView message = findViewById(R.id.reset_message);
        findViewById(R.id.forgot_back).setOnClickListener(v -> showLogin());
        findViewById(R.id.reset_submit).setOnClickListener(v -> {
            String address = email.getText().toString().trim();
            if (!address.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
                email.setError(getString(R.string.auth_invalid_email));
                return;
            }
            message.setText(R.string.auth_reset_complete);
            message.setVisibility(View.VISIBLE);
        });
    }

    private void showHubPage(String name, String title, String subtitle) {
        screen(name, R.layout.screen_hub);
        ((TextView) findViewById(R.id.hub_title)).setText(title);
        ((TextView) findViewById(R.id.hub_subtitle)).setText(subtitle);
    }

    private LinearLayout hubBody() {
        return findViewById(R.id.hub_body);
    }

    private TextView hubText(String text, boolean emphasized) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(ThemeColors.get(this, emphasized ? R.attr.paletteText : R.attr.paletteMuted));
        view.setTextSize(emphasized ? 17 : 15);
        if (emphasized) view.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        return view;
    }

    private void addHubText(String text, boolean emphasized) {
        TextView view = hubText(text, emphasized);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(12);
        hubBody().addView(view, params);
    }

    private Button addHubButton(String text, boolean primary, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setMinHeight(dp(50));
        button.setTextSize(16);
        button.setTextColor(ThemeColors.get(this, primary ? R.attr.paletteOnAccent : R.attr.paletteAccent));
        button.setBackground(ThemeColors.background(this,
                primary ? R.drawable.button_primary : R.drawable.button_outline));
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        hubBody().addView(button, params);
        return button;
    }

    private void addHubCard(String title, String message) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(ThemeColors.get(this, R.attr.paletteSurfaceVariant));
        surface.setCornerRadius(dp(14));
        surface.setStroke(dp(1), ThemeColors.get(this, R.attr.paletteOutline));
        card.setBackground(surface);
        TextView heading = hubText(title, true);
        TextView body = hubText(message, false);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyParams.topMargin = dp(6);
        card.addView(heading);
        card.addView(body, bodyParams);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.topMargin = dp(12);
        hubBody().addView(card, cardParams);
    }

    private void showCareDashboard() {
        if (currentUser == null) {
            showLogin();
            return;
        }
        showHubPage("care_dashboard", getString(R.string.dashboard_main_title),
                getString(R.string.dashboard_role_subtitle, currentUser.name));
        List<DemoWorkspace.User> sharedPatients = demoWorkspace.sharedPatients(currentUser);
        String selectedPatient = demoWorkspace.currentPatientEmail(currentUser);
        if (sharedPatients.size() > 1 && selectedPatient == null) {
            addHubText(getString(R.string.patient_workspace_select), true);
            for (DemoWorkspace.User patient : sharedPatients) {
                addHubButton(patient.name, false, () -> {
                    demoWorkspace.selectPatientWorkspace(currentUser, patient.email);
                    bindWorkspaceForCurrentUser();
                    showCareDashboard();
                });
            }
            return;
        }
        if (!demoWorkspace.canAccessPatientData(currentUser)) {
            addHubCard(getString(R.string.people_access_denied),
                    getString(R.string.dashboard_shared_locked));
            addHubButton(getString(R.string.nav_people), false, this::showPeople);
            addHubButton(getString(R.string.people_message), false, this::openPatientConversation);
            return;
        }
        if (store == null || healthStore == null || !selectedPatient.equals(activePatientEmail)) {
            bindWorkspaceForCurrentUser();
        }

        List<Medication> active = healthStore.medications(true);
        int scoredTests = store.scoredHistory().size();
        int recordedDoses = healthStore.intakeRecords(LocalDate.now()).size();
        addHubCard(getString(R.string.dashboard_shared_title),
                getString(R.string.dashboard_shared_notice));
        addHubCard(getString(R.string.dashboard_medication_tracker),
                getString(R.string.shared_summary, active.size(), recordedDoses, scoredTests));
        addHubButton(getString(R.string.dashboard_medication_tracker), false,
                demoWorkspace.canManageMedications(currentUser)
                        ? this::showMedications : this::showReadOnlyMedicationTracker);
        addHubButton(getString(R.string.dashboard_progress_timeline), false, this::showHistory);
        addHubButton(getString(R.string.dashboard_risk), false, this::showRiskDashboard);
        addHubButton(getString(R.string.dashboard_export), false, this::exportSharedReport);
        addHubButton(getString(R.string.people_message), false, this::openPatientConversation);
        if (demoWorkspace.canCompleteAssessments(currentUser)) {
            boolean resumeAssessment = store.latestId(AssessmentStore.ACTIVE) != 0;
            addHubButton(getString(resumeAssessment ? R.string.resume : R.string.dashboard_assessment),
                    true, this::startAssessment).setId(R.id.start_shared_assessment);
        }
        if (demoWorkspace.canReviewAssessments(currentUser)) {
            long pendingAssessment = store.latestId(AssessmentStore.PENDING);
            if (pendingAssessment != 0) {
                addHubButton(getString(R.string.review_pending_assessment), false,
                        () -> openRecord(pendingAssessment)).setId(R.id.review_shared_assessment);
            }
        }
        if (currentUser.role == DemoWorkspace.Role.CAREGIVER) {
            addHubText(getString(R.string.caregiver_manage_notice), false);
        }
    }

    private void showRiskDashboard() {
        if (!requirePatientDataAccess()) return;
        showHubPage("risk_dashboard", getString(R.string.risk_title),
                getString(R.string.risk_notice));
        addHubButton(getString(R.string.back_home), false, this::showHome);
        List<Assessment> history = store.scoredHistory();
        if (history.isEmpty()) {
            addHubCard(getString(R.string.dashboard_progress_timeline), getString(R.string.risk_empty));
            return;
        }
        for (Assessment assessment : history) {
            addHubCard(assessment.displayDate(),
                    getString(R.string.shared_score_summary, assessment.score(), assessment.totalPoints()));
        }
    }

    private void showPeople() {
        if (currentUser == null) {
            showLogin();
            return;
        }
        String subtitle = currentUser.role == DemoWorkspace.Role.PATIENT
                ? getString(R.string.people_patient_subtitle)
                : getString(R.string.people_contact_subtitle);
        showHubPage("people", getString(R.string.people_title), subtitle);
        if (currentUser.role == DemoWorkspace.Role.PATIENT) {
            List<DemoWorkspace.User> careTeam = demoWorkspace.careTeamUsers();
            if (careTeam.isEmpty()) {
                addHubCard(getString(R.string.people_title), getString(R.string.people_no_contacts));
                return;
            }
            addHubText(getString(R.string.people_local_notice), false);
            addHubButton(getString(R.string.people_apply_to_all), false,
                    () -> showPermissionEditor(careTeam, true)).setId(R.id.people_apply_all_button);
            for (DemoWorkspace.User member : careTeam) addCareTeamAccessSwitch(member);
        } else {
            List<DemoWorkspace.User> sharedPatients = demoWorkspace.sharedPatients(currentUser);
            if (sharedPatients.isEmpty()) {
                addHubCard(getString(R.string.people_access_denied),
                        getString(R.string.people_request_access));
            } else {
                addHubCard(getString(R.string.people_access_granted),
                        getString(R.string.people_access_granted_notice));
                if (sharedPatients.size() > 1 && demoWorkspace.currentPatientEmail(currentUser) == null) {
                    for (DemoWorkspace.User patient : sharedPatients) {
                        addHubButton(patient.name, false, () -> {
                            demoWorkspace.selectPatientWorkspace(currentUser, patient.email);
                            bindWorkspaceForCurrentUser();
                            showPeople();
                        });
                    }
                }
            }
            addHubButton(getString(R.string.people_message), true, this::openPatientConversation);
        }
    }

    private void addCareTeamAccessSwitch(DemoWorkspace.User member) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(14), dp(10), dp(10), dp(10));
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(ThemeColors.get(this, R.attr.paletteSurfaceVariant));
        surface.setCornerRadius(dp(14));
        surface.setStroke(dp(1), ThemeColors.get(this, R.attr.paletteOutline));
        row.setBackground(surface);

        LinearLayout description = new LinearLayout(this);
        description.setOrientation(LinearLayout.VERTICAL);
        TextView name = hubText(member.name, true);
        TextView role = hubText(getString(member.role == DemoWorkspace.Role.DOCTOR
                ? R.string.role_doctor : R.string.role_caregiver), false);
        TextView email = hubText(member.email, false);
        description.addView(name);
        description.addView(role);
        description.addView(email);
        row.addView(description, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        Switch access = new Switch(this);
        if (member.role == DemoWorkspace.Role.CAREGIVER
                && "caregiver@gmail.com".equals(member.email)) access.setId(R.id.share_caregiver_access);
        else if (member.role == DemoWorkspace.Role.DOCTOR
                && "doctor@gmail.com".equals(member.email)) access.setId(R.id.share_doctor_access);
        access.setText(R.string.people_share_switch);
        access.setTextColor(ThemeColors.get(this, R.attr.paletteText));
        access.setTextSize(12);
        access.setChecked(demoWorkspace.hasGrantedAccess(currentUser.email, member.email));
        access.setContentDescription(member.name + " " + getString(R.string.people_share_switch));
        access.setOnCheckedChangeListener((button, enabled) -> {
            String title = getString(enabled ? R.string.people_share_title : R.string.people_revoke_title);
            String message = getString(enabled ? R.string.people_share_confirmation
                    : R.string.people_revoke_confirmation, member.name);
            new AlertDialog.Builder(this).setTitle(title).setMessage(message)
                    .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                        demoWorkspace.setPatientDataAccess(currentUser, member, enabled);
                        showPeople();
                    })
                    .setNegativeButton(android.R.string.cancel, (dialog, which) -> showPeople())
                    .show();
        });
        row.addView(access);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        hubBody().addView(row, params);
        Button permissions = addHubButton(
                getString(R.string.people_manage_permissions, member.name), false,
                () -> showPermissionEditor(java.util.Collections.singletonList(member), false));
        if (member.role == DemoWorkspace.Role.CAREGIVER
                && "caregiver@gmail.com".equals(member.email)) {
            permissions.setId(R.id.manage_caregiver_permissions);
        } else if (member.role == DemoWorkspace.Role.DOCTOR
                && "doctor@gmail.com".equals(member.email)) {
            permissions.setId(R.id.manage_doctor_permissions);
        }
        addHubButton(getString(R.string.people_message), false,
                () -> openDirectConversation(member));
    }

    private void showPermissionEditor(List<DemoWorkspace.User> recipients, boolean bulk) {
        if (currentUser == null || currentUser.role != DemoWorkspace.Role.PATIENT) return;
        if (recipients == null || recipients.isEmpty()) return;

        Set<DemoWorkspace.Permission> initial = EnumSet.noneOf(DemoWorkspace.Permission.class);
        initial.addAll(demoWorkspace.permissions(currentUser.email, recipients.get(0).email));
        for (int i = 1; i < recipients.size(); i++) {
            initial.retainAll(demoWorkspace.permissions(currentUser.email, recipients.get(i).email));
        }

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(12), dp(20), 0);
        if (bulk) {
            TextView note = hubText(getString(R.string.people_bulk_permissions_notice), false);
            form.addView(note);
        }
        CheckBox viewData = permissionOption(form, R.id.permission_view_data,
                R.string.permission_view_data, initial.contains(DemoWorkspace.Permission.VIEW_DATA));
        CheckBox manageMedication = permissionOption(form, R.id.permission_manage_medications,
                R.string.permission_manage_medications,
                initial.contains(DemoWorkspace.Permission.MANAGE_MEDICATIONS));
        CheckBox completeAssessment = permissionOption(form, R.id.permission_complete_assessments,
                R.string.permission_complete_assessments,
                initial.contains(DemoWorkspace.Permission.COMPLETE_ASSESSMENTS));
        CheckBox reviewAssessment = permissionOption(form, R.id.permission_review_assessments,
                R.string.permission_review_assessments,
                initial.contains(DemoWorkspace.Permission.REVIEW_ASSESSMENTS));
        viewData.setOnCheckedChangeListener((button, checked) -> {
            if (!checked) {
                manageMedication.setChecked(false);
                completeAssessment.setChecked(false);
                reviewAssessment.setChecked(false);
            }
        });

        String title = bulk ? getString(R.string.people_permissions_all_title)
                : getString(R.string.people_permissions_for, recipients.get(0).name);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(form)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.people_save_permissions, null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    EnumSet<DemoWorkspace.Permission> selected =
                            EnumSet.noneOf(DemoWorkspace.Permission.class);
                    if (viewData.isChecked()) selected.add(DemoWorkspace.Permission.VIEW_DATA);
                    if (manageMedication.isChecked()) selected.add(DemoWorkspace.Permission.MANAGE_MEDICATIONS);
                    if (completeAssessment.isChecked()) selected.add(DemoWorkspace.Permission.COMPLETE_ASSESSMENTS);
                    if (reviewAssessment.isChecked()) selected.add(DemoWorkspace.Permission.REVIEW_ASSESSMENTS);
                    try {
                        demoWorkspace.setPatientPermissions(currentUser, recipients, selected);
                    } catch (IllegalArgumentException invalid) {
                        new AlertDialog.Builder(this).setMessage(invalid.getMessage())
                                .setPositiveButton(R.string.close, null).show();
                        return;
                    }
                    dialog.dismiss();
                    showPeople();
                }));
        dialog.show();
    }

    private CheckBox permissionOption(LinearLayout parent, int id, int label, boolean checked) {
        CheckBox option = new CheckBox(this);
        option.setId(id);
        option.setText(label);
        option.setTextColor(ThemeColors.get(this, R.attr.paletteText));
        option.setChecked(checked);
        parent.addView(option, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return option;
    }

    private void openPatientConversation() {
        DemoWorkspace.User patient = null;
        if (activePatientEmail != null) {
            for (DemoWorkspace.User user : demoWorkspace.users()) {
                if (user.email.equals(activePatientEmail)) {
                    patient = user;
                    break;
                }
            }
        }
        for (DemoWorkspace.User user : demoWorkspace.users()) {
            if (patient == null && user.role == DemoWorkspace.Role.PATIENT
                    && !user.email.equals(currentUser.email)) {
                patient = user;
                break;
            }
        }
        if (patient == null) {
            addHubText(getString(R.string.chat_patient_unavailable), false);
            return;
        }
        openDirectConversation(patient);
    }

    private void openDirectConversation(DemoWorkspace.User other) {
        if (currentUser == null || other == null) return;
        activeThreadId = DemoWorkspace.directThread(currentUser.email, other.email);
        showThread(activeThreadId, other.name);
    }

    private void showReadOnlyMedicationTracker() {
        if (!requirePatientDataAccess()) return;
        if (demoWorkspace.canManageMedications(currentUser)) {
            showMedications();
            return;
        }
        showHubPage("medication_view", getString(R.string.dashboard_medication_tracker),
                getString(R.string.doctor_medication_notice));
        addHubButton(getString(R.string.back_home), false, this::showHome);
        List<Medication> medications = healthStore.medications(false);
        if (medications.isEmpty()) {
            addHubCard(getString(R.string.dashboard_medication_tracker), getString(R.string.medication_empty));
            return;
        }
        for (Medication medication : medications) {
            StringBuilder details = new StringBuilder(medication.dose())
                    .append(" · ").append(medicationSchedule(medication));
            for (IntakeRecord record : healthStore.intakeRecords(medication.id())) {
                details.append("\n").append(record.scheduledFor().toLocalDate())
                        .append(" · ").append(getString(record.status() == IntakeRecord.Status.TAKEN
                                ? R.string.intake_taken : R.string.intake_skipped));
            }
            addHubCard(medication.name(), details.toString());
        }
    }

    private void showChats() {
        if (currentUser == null) {
            showLogin();
            return;
        }
        showHubPage("chats", getString(R.string.chats_title), getString(R.string.chats_subtitle));
        Button group = addHubButton(getString(R.string.chats_group), true,
                () -> showThread(DemoWorkspace.GROUP_THREAD, getString(R.string.message_group_title)));
        group.setId(R.id.open_group_chat);
        for (DemoWorkspace.User user : demoWorkspace.users()) {
            if (user.email.equals(currentUser.email)) continue;
            addHubButton(getString(R.string.chat_participant, user.name,
                    getString(roleString(user.role))), false, () -> openDirectConversation(user));
        }
        addHubText(getString(R.string.chats_empty), false);
    }

    private int roleString(DemoWorkspace.Role role) {
        switch (role) {
            case PATIENT: return R.string.role_patient;
            case CAREGIVER: return R.string.role_caregiver;
            case DOCTOR: return R.string.role_doctor;
            default: throw new IllegalStateException("Unsupported demo account role.");
        }
    }

    private void showThread(String threadId, String title) {
        activeThreadId = threadId;
        screen("chat_thread", R.layout.screen_thread);
        ((TextView) findViewById(R.id.thread_title)).setText(title);
        findViewById(R.id.thread_back).setOnClickListener(v -> showChats());
        EditText input = findViewById(R.id.thread_input);
        Button send = findViewById(R.id.thread_send);
        send.setOnClickListener(v -> sendThreadMessage(input, threadId, title));
        input.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEND) return false;
            send.performClick();
            return true;
        });
        populateThread(threadId);
    }

    private String threadTitle(String threadId) {
        if (DemoWorkspace.GROUP_THREAD.equals(threadId)) return getString(R.string.message_group_title);
        if (threadId == null || !threadId.startsWith("direct:")) return getString(R.string.chats_title);
        String[] members = threadId.substring("direct:".length()).split("\\|", -1);
        for (DemoWorkspace.User user : demoWorkspace.users()) {
            if (members.length == 2 && !user.email.equals(currentUser.email)
                    && (user.email.equals(members[0]) || user.email.equals(members[1]))) {
                return user.name;
            }
        }
        return getString(R.string.chats_title);
    }

    private void sendThreadMessage(EditText input, String threadId, String title) {
        String message = input.getText().toString();
        if (message.trim().isEmpty()) return;
        try {
            demoWorkspace.sendMessage(threadId, currentUser, message);
            input.setText("");
            showThread(threadId, title);
        } catch (IllegalArgumentException invalid) {
            input.setError(invalid.getMessage());
        }
    }

    private void populateThread(String threadId) {
        LinearLayout messages = findViewById(R.id.thread_messages);
        List<DemoWorkspace.Message> history = demoWorkspace.messages(threadId);
        if (history.isEmpty()) {
            TextView empty = hubText(getString(R.string.message_empty), false);
            messages.addView(empty);
            return;
        }
        DateTimeFormatter time = DateTimeFormatter.ofPattern("MMM d · h:mm a", Locale.getDefault());
        for (DemoWorkspace.Message message : history) {
            boolean mine = message.senderEmail.equals(currentUser.email);
            LinearLayout bubble = new LinearLayout(this);
            bubble.setOrientation(LinearLayout.VERTICAL);
            bubble.setPadding(dp(12), dp(9), dp(12), dp(9));
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(ThemeColors.get(this, mine
                    ? R.attr.paletteAccent : R.attr.paletteSurfaceVariant));
            shape.setCornerRadius(dp(14));
            bubble.setBackground(shape);
            TextView sender = new TextView(this);
            sender.setText(mine ? getString(R.string.chat_you) : message.senderName);
            sender.setTextSize(12);
            sender.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
            sender.setTextColor(ThemeColors.get(this,
                    mine ? R.attr.paletteOnAccent : R.attr.paletteText));
            TextView body = new TextView(this);
            body.setText(message.text);
            body.setTextSize(15);
            body.setTextColor(ThemeColors.get(this,
                    mine ? R.attr.paletteOnAccent : R.attr.paletteText));
            TextView timestamp = new TextView(this);
            timestamp.setText(message.sentAt.format(time));
            timestamp.setTextSize(10);
            timestamp.setTextColor(ThemeColors.get(this,
                    mine ? R.attr.paletteOnAccent : R.attr.paletteMuted));
            bubble.addView(sender);
            bubble.addView(body);
            bubble.addView(timestamp);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.gravity = mine ? Gravity.END : Gravity.START;
            params.topMargin = dp(8);
            params.leftMargin = dp(4);
            params.rightMargin = dp(4);
            messages.addView(bubble, params);
        }
        ScrollView scroll = findViewById(R.id.thread_scroll);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void showNotifications() {
        if (currentUser == null) {
            showLogin();
            return;
        }
        showHubPage("notifications", getString(R.string.notifications_title),
                getString(R.string.notifications_subtitle));
        List<DemoWorkspace.Notice> notices = demoWorkspace.notifications(currentUser.email);
        if (notices.isEmpty()) {
            addHubCard(getString(R.string.notifications_title), getString(R.string.notifications_empty));
            return;
        }
        DateTimeFormatter time = DateTimeFormatter.ofPattern("MMM d · h:mm a", Locale.getDefault());
        for (DemoWorkspace.Notice notice : notices) addHubCard(
                notice.createdAt.format(time), notice.text);
    }

    private void showMenu() {
        if (currentUser == null) {
            showLogin();
            return;
        }
        showHubPage("menu", getString(R.string.menu_title),
                getString(R.string.dashboard_role_subtitle, currentUser.name));
        addHubCard(currentUser.name, currentUser.email + "\n"
                + getString(roleString(currentUser.role)));
        addHubButton(getString(R.string.menu_home), false, this::showHome)
                .setId(R.id.menu_home_button);
        addHubCard(getString(R.string.menu_post_care_title),
                getString(R.string.menu_post_care_notice));
        addHubButton(getString(R.string.menu_medications), false, this::showMedications)
                .setId(R.id.menu_medications_button);
        addHubButton(getString(R.string.menu_calendar), false, () -> showCalendar(LocalDate.now()))
                .setId(R.id.menu_calendar_button);
        addHubButton(getString(R.string.menu_history), false, this::showHistory)
                .setId(R.id.menu_history_button);
        addHubButton(getString(R.string.menu_export), false, this::exportSharedReport)
                .setId(R.id.menu_export_button);
        if (currentUser.role == DemoWorkspace.Role.PATIENT) {
            addHubButton(getString(R.string.menu_manage_access), false, this::showPeople);
        }
        addHubCard(getString(R.string.menu_account_title),
                getString(R.string.change_account_demo_notice));
        addHubButton(getString(R.string.menu_change_email), false, this::showChangeEmailDialog)
                .setId(R.id.menu_change_email_button);
        addHubButton(getString(R.string.menu_change_password), false, this::showChangePasswordDialog)
                .setId(R.id.menu_change_password_button);
        addHubButton(getString(R.string.menu_settings), false, this::showSettings)
                .setId(R.id.menu_appearance_button);
        addHubCard(getString(R.string.local_demo_notice), getString(R.string.local_demo_detail));
        addHubButton(getString(R.string.menu_sign_out), true, () -> {
            demoWorkspace.signOut();
            currentUser = null;
            activeThreadId = null;
            showLogin();
        });
    }

    private void showChangeEmailDialog() {
        if (currentUser == null) return;
        LinearLayout form = accountForm();
        EditText password = accountField(R.id.account_current_password,
                R.string.current_password, android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        EditText email = accountField(R.id.account_new_email,
                R.string.new_email, android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        form.addView(password);
        form.addView(email);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.change_email_title)
                .setView(form).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.account_save, null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    try {
                        currentUser = demoWorkspace.updateEmail(currentUser,
                                email.getText().toString(), password.getText().toString());
                    } catch (IllegalArgumentException invalid) {
                        if (invalid.getMessage().contains("current password")) {
                            password.setError(invalid.getMessage());
                        } else {
                            email.setError(invalid.getMessage());
                        }
                        return;
                    }
                    dialog.dismiss();
                    bindWorkspaceForCurrentUser();
                    showMenu();
                    new AlertDialog.Builder(this).setMessage(R.string.change_email_success)
                            .setPositiveButton(R.string.close, null).show();
                }));
        dialog.show();
    }

    private void showChangePasswordDialog() {
        if (currentUser == null) return;
        LinearLayout form = accountForm();
        EditText currentPassword = accountField(R.id.account_current_password,
                R.string.current_password, android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        EditText newPassword = accountField(R.id.account_new_password,
                R.string.new_password, android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        EditText confirmation = accountField(R.id.account_confirm_password,
                R.string.confirm_new_password, android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        form.addView(currentPassword);
        form.addView(newPassword);
        form.addView(confirmation);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.change_password_title)
                .setView(form).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.account_save, null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    if (!newPassword.getText().toString().equals(confirmation.getText().toString())) {
                        confirmation.setError(getString(R.string.auth_password_mismatch));
                        return;
                    }
                    try {
                        demoWorkspace.changePassword(currentUser, currentPassword.getText().toString(),
                                newPassword.getText().toString());
                    } catch (IllegalArgumentException invalid) {
                        if (invalid.getMessage().contains("current password")) {
                            currentPassword.setError(invalid.getMessage());
                        } else {
                            newPassword.setError(invalid.getMessage());
                        }
                        return;
                    }
                    dialog.dismiss();
                    new AlertDialog.Builder(this).setMessage(R.string.change_password_success)
                            .setPositiveButton(R.string.close, null).show();
                }));
        dialog.show();
    }

    private LinearLayout accountForm() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24), dp(12), dp(24), 0);
        TextView notice = hubText(getString(R.string.change_account_demo_notice), false);
        form.addView(notice);
        return form;
    }

    private EditText accountField(int id, int hint, int inputType) {
        EditText field = new EditText(this);
        field.setId(id);
        field.setHint(hint);
        field.setInputType(inputType);
        field.setSingleLine(true);
        field.setTextColor(ThemeColors.get(this, R.attr.paletteText));
        field.setHintTextColor(ThemeColors.get(this, R.attr.paletteMuted));
        field.setBackgroundTintList(ColorStateList.valueOf(
                ThemeColors.get(this, R.attr.paletteOutline)));
        return field;
    }

    private void showHome() {
        if (currentUser == null) {
            showLogin();
            return;
        }
        if (currentUser.role != DemoWorkspace.Role.PATIENT) {
            showCareDashboard();
            return;
        }
        if (!requirePatientDataAccess()) return;
        if ("neo".equals(page)) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(), 0);
        }
        screen("home", R.layout.screen_home);
        findViewById(R.id.assessment_card).setClipToOutline(true);
        findViewById(R.id.help).setOnClickListener(v -> openHelp());
        findViewById(R.id.settings).setOnClickListener(v -> showSettings());
        findViewById(R.id.history).setOnClickListener(v -> showHistory());
        findViewById(R.id.medications).setOnClickListener(v -> showMedications());
        findViewById(R.id.calendar).setOnClickListener(v -> showCalendar(LocalDate.now()));
        findViewById(R.id.find_care).setOnClickListener(v -> confirmExternalCareSearch());
        findViewById(R.id.risk_dashboard).setOnClickListener(v -> showRiskDashboard());
        findViewById(R.id.progress_timeline).setOnClickListener(v -> showHistory());
        findViewById(R.id.manage_care_team).setOnClickListener(v -> showPeople());
        findViewById(R.id.export_report).setOnClickListener(v ->
                exportAssessments(store.scoredHistory(), "Neurolingua-assessment-history.pdf"));
        LocalDate today = LocalDate.now();
        List<Medication> activeMedications = healthStore.medications(true);
        int scheduledToday = 0;
        for (Medication medication : activeMedications) {
            if (medication.scheduledOn(today)) scheduledToday++;
        }
        int scoredToday = 0;
        for (Assessment assessment : store.scoredHistory()) {
            if (assessment.day().equals(today)) scoredToday++;
        }
        ((TextView) findViewById(R.id.dashboard_summary)).setText(getString(R.string.dashboard_summary,
                activeMedications.size(), scheduledToday, scoredToday));
        boolean resume = store.latestId(AssessmentStore.ACTIVE) != 0;
        Button start = findViewById(R.id.start_test);
        start.setText(resume ? R.string.resume : R.string.start);
        start.setOnClickListener(v -> startAssessment());
        long pending = store.latestId(AssessmentStore.PENDING);
        if (pending != 0) {
            findViewById(R.id.pending).setVisibility(View.VISIBLE);
            Button review = findViewById(R.id.review);
            review.setVisibility(View.VISIBLE);
            review.setOnClickListener(v -> openRecord(pending));
        }
        long scored = store.latestId(AssessmentStore.SCORED);
        if (scored != 0) {
            Assessment last = store.get(scored);
            findViewById(R.id.export_report).setEnabled(true);
            findViewById(R.id.last_result).setVisibility(View.GONE);
            View record = findViewById(R.id.open_record);
            record.setVisibility(View.VISIBLE);
            ((TextView) findViewById(R.id.last_date)).setText(last.displayDate());
            ((TextView) findViewById(R.id.last_score)).setText(getString(R.string.score_fraction, last.score(), last.totalPoints()));
            record.setContentDescription(getString(R.string.score_summary, last.displayDate(), last.score(), last.totalPoints()));
            record.setOnClickListener(v -> openRecord(scored));
        } else {
            findViewById(R.id.export_report).setEnabled(false);
        }
    }

    private void confirmExternalCareSearch() {
        new AlertDialog.Builder(this).setTitle(R.string.external_care_search_title)
                .setMessage(R.string.external_care_search_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.external_care_search_action, (dialog, which) -> {
                    Uri search = Uri.parse("geo:0,0?q=" + Uri.encode("cognitive health clinic near me"));
                    Intent intent = new Intent(Intent.ACTION_VIEW, search);
                    try {
                        startActivity(Intent.createChooser(intent, getString(R.string.find_care)));
                    } catch (ActivityNotFoundException error) {
                        new AlertDialog.Builder(this).setMessage(R.string.external_care_search_unavailable)
                                .setPositiveButton(R.string.close, null).show();
                    }
                }).show();
    }

    private void showSettings() {
        if (!"settings".equals(page)) settingsReturnPage = page;
        screen("settings", R.layout.screen_settings);
        findViewById(R.id.home).setOnClickListener(v -> {
            if ("menu".equals(settingsReturnPage)) showMenu();
            else showHome();
        });
        RadioGroup modes = findViewById(R.id.appearance_options);
        modes.check(AppearanceMode.selected(this).optionId);
        for (AppearanceMode mode : AppearanceMode.values()) {
            modes.findViewById(mode.optionId).setOnClickListener(v -> {
                if (AppearanceMode.selected(this) != mode) {
                    mode.save(this);
                    recreate();
                }
            });
        }

        RadioGroup choices = findViewById(R.id.theme_options);
        choices.check(ColorTheme.selected(this).optionId);
        int size = Math.round(30 * getResources().getDisplayMetrics().density);
        RadioButton custom = choices.findViewById(R.id.theme_custom);
        int seed = ColorTheme.customColor(this);
        GradientDrawable chip = new GradientDrawable();
        chip.setShape(GradientDrawable.OVAL);
        chip.setSize(size, size);
        chip.setColor(seed);
        chip.setStroke(Math.round(getResources().getDisplayMetrics().density), ThemeColors.get(this, R.attr.paletteOutline));
        custom.setCompoundDrawablesRelativeWithIntrinsicBounds(chip, null, custom.getCompoundDrawablesRelative()[2], null);
        if (ColorTheme.selected(this) == ColorTheme.CUSTOM) {
            custom.setText(getString(R.string.custom_color_value, CustomColorDialog.format(seed)));
        }
        custom.setOnClickListener(v -> {
            choices.check(ColorTheme.selected(this).optionId);
            openColorPicker(null);
        });
        for (ColorTheme theme : ColorTheme.presets()) {
            RadioButton option = choices.findViewById(theme.optionId);
            Context palette = new ContextThemeWrapper(this, theme.style);
            GradientDrawable swatch = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{
                    ThemeColors.get(palette, R.attr.spiralFirst), ThemeColors.get(palette, R.attr.spiralSecondLight),
                    ThemeColors.get(palette, R.attr.spiralThird)});
            swatch.setShape(GradientDrawable.OVAL);
            swatch.setSize(size, size);
            option.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    swatch, null, option.getCompoundDrawablesRelative()[2], null);
            option.setOnClickListener(v -> {
                if (ColorTheme.selected(this) != theme) {
                    theme.save(this);
                    recreate();
                }
            });
        }
    }

    private void openColorPicker(Bundle draft) {
        colorPicker = new CustomColorDialog(this, draft, color -> {
            if (ColorTheme.selected(this) != ColorTheme.CUSTOM || ColorTheme.customColor(this) != color) {
                ColorTheme.useCustom(this, color);
                recreate();
            }
        });
        colorPicker.dialog.setOnDismissListener(dialog -> colorPicker = null);
        colorPicker.show();
    }

    private void openRecord(long id) {
        if (!requirePatientDataAccess()) return;
        Assessment session = store.get(id);
        if (session == null || AssessmentStore.ACTIVE.equals(session.status())) return;
        if (AssessmentStore.PENDING.equals(session.status())
                && !demoWorkspace.canReviewAssessments(currentUser)) {
            new AlertDialog.Builder(this).setMessage(R.string.pending_review_permission)
                    .setPositiveButton(R.string.close, null).show();
            return;
        }
        detailId = id;
        DetailSheet record = RecordSheet.create(this, store, session, this::showHome,
                () -> demoWorkspace.canReviewAssessments(currentUser));
        if (AssessmentStore.SCORED.equals(session.status())) {
            Button export = record.button(getString(R.string.export_pdf), false);
            export.setOnClickListener(v -> exportAssessments(List.of(session),
                    "Neurolingua-assessment-" + session.id() + ".pdf"));
            record.add(export, 8);
            Button print = record.button(getString(R.string.print_report), false);
            print.setOnClickListener(v -> printAssessments(List.of(session),
                    "Neurolingua assessment " + session.displayDate()));
            record.add(print, 8);
            Button ask = record.button(getString(R.string.ask_neo), true);
            ask.setOnClickListener(v -> {
                record.dialog.dismiss();
                openHelp();
            });
            record.add(ask, 16);
        }
        showDetail(record);
    }

    private void exportAssessments(List<Assessment> assessments, String fileName) {
        if (!requirePatientDataAccess()) return;
        if (assessments.isEmpty()) {
            new AlertDialog.Builder(this).setMessage(R.string.history_empty)
                    .setPositiveButton(R.string.close, null).show();
            return;
        }
        try {
            pendingPdfExport = AssessmentPdf.create(this, assessments);
            pendingPdfAssessmentIds = new long[assessments.size()];
            for (int i = 0; i < assessments.size(); i++) {
                pendingPdfAssessmentIds[i] = assessments.get(i).id();
            }
            Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/pdf")
                    .putExtra(Intent.EXTRA_TITLE, fileName);
            startActivityForResult(create, PDF_EXPORT_REQUEST);
        } catch (IOException | ActivityNotFoundException error) {
            pendingPdfExport = null;
            pendingPdfAssessmentIds = null;
            showPdfError(error);
        }
    }

    private void exportSharedReport() {
        if (!requirePatientDataAccess()) return;
        exportAssessments(store.scoredHistory(), "Neurolingua-shared-assessment-report.pdf");
    }

    private void printAssessments(List<Assessment> assessments, String jobName) {
        if (!requirePatientDataAccess()) return;
        try {
            byte[] pdf = AssessmentPdf.create(this, assessments);
            PrintManager manager = (PrintManager) getSystemService(Context.PRINT_SERVICE);
            manager.print(jobName, new AssessmentPrintAdapter(jobName + ".pdf", pdf),
                    new PrintAttributes.Builder().build());
        } catch (IOException error) {
            showPdfError(error);
        }
    }

    private void showPdfError(Exception error) {
        String message = String.valueOf(error.getLocalizedMessage());
        new AlertDialog.Builder(this).setTitle(R.string.export_pdf)
                .setMessage(getString(R.string.pdf_export_failed, message))
                .setPositiveButton(R.string.close, null).show();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PDF_EXPORT_REQUEST) return;
        byte[] report = pendingPdfExport;
        pendingPdfExport = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            pendingPdfAssessmentIds = null;
            return;
        }
        if (report == null && pendingPdfAssessmentIds != null) {
            List<Assessment> assessments = new ArrayList<>();
            for (long id : pendingPdfAssessmentIds) {
                Assessment assessment = store.get(id);
                if (assessment != null && AssessmentStore.SCORED.equals(assessment.status())) {
                    assessments.add(assessment);
                }
            }
            try {
                if (!assessments.isEmpty()) report = AssessmentPdf.create(this, assessments);
            } catch (IOException error) {
                pendingPdfAssessmentIds = null;
                showPdfError(error);
                return;
            }
        }
        pendingPdfAssessmentIds = null;
        if (report == null) {
            showPdfError(new IOException("The assessment data is no longer available"));
            return;
        }
        Uri destination = data.getData();
        try {
            try (OutputStream output = getContentResolver().openOutputStream(destination, "w")) {
                if (output == null) throw new IOException("The selected document could not be opened");
                output.write(report);
            }
            new AlertDialog.Builder(this).setTitle(R.string.export_pdf)
                    .setMessage(R.string.pdf_export_success)
                    .setPositiveButton(R.string.close, null).show();
        } catch (IOException error) {
            showPdfError(error);
        }
    }

    private void openHelp() {
        if (!requirePatientDataAccess()) return;
        detailId = 0;
        screen("neo", R.layout.screen_neo);
        new NeoChat(this, store, conversation);
        findViewById(R.id.home).setOnClickListener(v -> showHome());
    }

    private void showDetail(DetailSheet sheet) {
        detail = sheet;
        detail.dialog.setOnDismissListener(dialog -> {
            if (detail == sheet) {
                detail = null;
                detailId = 0;
            }
        });
        detail.show();
    }

    private void showExam() {
        if (!requireManagementPermission(DemoWorkspace.Permission.COMPLETE_ASSESSMENTS)) return;
        Assessment session = store.get(sessionId);
        Assessment.Item item = session.currentItem();
        if (item == null) {
            if (AssessmentStore.ACTIVE.equals(session.status()) && store.isSelfAdministered(session.id())) {
                java.util.Map<Integer, Integer> marks = SelfAdministeredScorer.score(session);
                store.finalizeAutoScore(session.id(), marks);
            }
            screen("done", R.layout.screen_complete);
            TextView completion = findViewById(R.id.completion_text);
            completion.setText(AssessmentStore.SCORED.equals(store.get(sessionId).status())
                    ? R.string.self_completion
                    : R.string.completion);
            findViewById(R.id.home).setOnClickListener(v -> showHome());
            return;
        }
        if (root.findViewById(R.id.exam_spiral) == null) screen("exam", R.layout.screen_exam);
        findViewById(R.id.exam_actions).setVisibility(View.VISIBLE);
        clearSelfTaskViews((ViewGroup) findViewById(R.id.transcript).getParent());
        findViewById(R.id.home).setOnClickListener(v -> showHome());
        showProgress(item.position() + 1, session.items().size());
        ((TextView) findViewById(R.id.question_section)).setText(item.section());
        TextView prompt = findViewById(R.id.prompt);
        boolean selfMode = store.isSelfAdministered(session.id());
        String key = session.key(item.position());
        boolean orientation = session.phoneOrientation() && item.position() < 10;
        Button language = findViewById(R.id.question_language);
        ExamStimuli.Target target = ExamStimuli.find(key, item.reference());
        boolean canChangeLanguage = orientation || (target != null && item.answer().isEmpty());
        language.setVisibility(canChangeLanguage ? View.VISIBLE : View.GONE);
        if (canChangeLanguage) {
            language.setText(filipinoQuestions ? "English" : "Filipino");
            language.setContentDescription("Switch questions to " + language.getText());
            language.setOnClickListener(v -> {
                filipinoQuestions = !filipinoQuestions;
                getPreferences(MODE_PRIVATE).edit().putBoolean("filipino_questions", filipinoQuestions).apply();
                narratedPosition = -1;
                showExam();
            });
        }
        if (orientation) {
            var question = AssessmentProtocol.ORIENTATION.get(item.position());
            prompt.setText(filipinoQuestions ? question.filipino() : question.english());
        } else if (target != null) {
            boolean filipino = item.answer().isEmpty() ? filipinoQuestions : target.fil().equals(item.reference());
            prompt.setText(ExamStimuli.prompt(key, filipino));
            if (!item.reference().equals(target.text(filipino)))
                store.writeStimulus(session.id(), item.position(), key, target, filipino);
        } else if (selfMode) {
            String selfPrompt = SelfAdministeredPrompts.forKey(key, item.prompt());
            String emphasized = "registration".equals(key) ? "Apple, River, Chair"
                    : "repetition".equals(key) ? "No ifs, ands, or buts." : null;
            if (emphasized != null) {
                android.text.SpannableString styled = new android.text.SpannableString(selfPrompt);
                int start = selfPrompt.indexOf(emphasized);
                if (start >= 0) styled.setSpan(new android.text.style.StyleSpan(
                        android.graphics.Typeface.BOLD), start, start + emphasized.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                prompt.setText(styled);
            } else {
                prompt.setText(selfPrompt);
            }
        } else {
            prompt.setText(item.prompt());
        }
        boolean examinerTask = AssessmentProtocol.EXAMINER.equals(item.inputType());
        boolean showSpiral = !examinerTask && item.answer().isEmpty();
        boolean objectTask = target != null ? target.isObject() : selfMode && ("pencil".equals(key) || "watch".equals(key));
        View spiral = findViewById(R.id.exam_spiral);
        spiral.setVisibility(showSpiral && !objectTask ? View.VISIBLE : View.GONE);
        findViewById(R.id.exam_top_space).setVisibility(!showSpiral || objectTask ? View.GONE : View.VISIBLE);
        findViewById(R.id.exam_bottom_space).setVisibility(!showSpiral || objectTask ? View.GONE : View.VISIBLE);
        prompt.setTextSize(examinerTask || prompt.getText().length() > 110 ? 22 : 30);
        prompt.setGravity(examinerTask
                ? android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL
                : android.view.Gravity.CENTER);
        ScrollView scroll = findViewById(R.id.exam_scroll);
        scroll.scrollTo(0, 0);
        findViewById(R.id.voice_read).setOnClickListener(v -> playQuestion(session, item));
        renderAnswer(session, item);
        if (activityResumed && session.phoneOrientation()) visitLocation.begin(sessionId);
        if (hasWindowFocus()) narrateIfNew();
    }

    void locationReady(long id) {
        if (id != sessionId) return;
        if ("done".equals(page) && AssessmentStore.SCORED.equals(store.get(id).status())) {
            ((TextView) findViewById(R.id.completion_text)).setText(R.string.self_completion);
        }
        if (!"exam".equals(page)) return;
        Assessment session = store.get(id);
        Assessment.Item item = session.currentItem();
        if (item != null && item.position() >= 5 && item.position() < 10 && !item.answer().isEmpty())
            renderAnswer(session, item);
    }

    private void narrateIfNew() {
        if (!activityResumed || visitLocation == null || visitLocation.permissionPending) return;
        Assessment session = store.get(sessionId);
        if (session == null || session.currentItem() == null) return;
        Assessment.Item item = session.currentItem();
        if (narratedSession == sessionId && narratedPosition == item.position()) return;
        narratedSession = sessionId;
        narratedPosition = item.position();
        if (item.answer().isEmpty() && findViewById(R.id.prompt) != null) playQuestion(session, item);
    }

    private void playQuestion(Assessment session, Assessment.Item item) {
        String key = session.key(item.position());
        String text = ((TextView) findViewById(R.id.prompt)).getText().toString();
        String cue = null;
        ExamStimuli.Target target = ExamStimuli.find(key, item.reference());
        if (target != null) {
            boolean filipino = item.answer().isEmpty() ? filipinoQuestions : target.fil().equals(item.reference());
            cue = "recall".equals(key) ? "recall" : target.cue();
            questionVoice.play("maria/" + (filipino ? "fil_" : "en_") + cue + ".mp3", text);
            return;
        }
        if (session.phoneOrientation() && item.position() < 10) {
            cue = key;
        } else if (!store.isSelfAdministered(sessionId)) {
            // Keep examiner-only material, including object names, out of patient-facing audio.
            switch (key) {
                case "registration" -> cue = "register";
                case "recall" -> cue = "recall";
                case "pencil", "watch" -> cue = "name";
                case "repetition" -> cue = "repeat";
                case "subtraction_1" -> text = "Start at one hundred and subtract seven.";
                case "subtraction_2", "subtraction_3", "subtraction_4", "subtraction_5" -> text = "Subtract seven again.";
                case "command", "reading", "writing", "drawing" -> text = "Your examiner will guide you through this task.";
            }
        }
        boolean filipino = session.phoneOrientation() && filipinoQuestions;
        questionVoice.play(cue == null ? null : "maria/" + (filipino ? "fil_" : "en_") + cue + ".mp3", text);
    }

    private void clearSelfTaskViews(ViewGroup parent) {
        for (int i = parent.getChildCount() - 1; i >= 0; i--) {
            if ("self_task".equals(parent.getChildAt(i).getTag())) parent.removeViewAt(i);
        }
    }

    private void startAssessment() {
        if (!requireManagementPermission(DemoWorkspace.Permission.COMPLETE_ASSESSMENTS)) return;
        long active = store.latestId(AssessmentStore.ACTIVE);
        if (active != 0) {
            sessionId = store.startPhoneVisit(java.time.Instant.now(), store.isSelfAdministered(active) ? AssessmentStore.SELF_ADMINISTERED : AssessmentStore.ASSISTED);
            showExam();
            return;
        }

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        form.setPadding(pad, pad / 2, pad, 0);

        RadioGroup modes = new RadioGroup(this);
        modes.setOrientation(LinearLayout.VERTICAL);
        RadioButton assisted = new RadioButton(this);
        assisted.setText(R.string.assessment_mode_assisted);
        assisted.setTag("mode");
        assisted.setId(View.generateViewId());
        assisted.setMinHeight(Math.round(56 * getResources().getDisplayMetrics().density));
        assisted.setTextSize(17);
        RadioButton self = new RadioButton(this);
        self.setText(R.string.assessment_mode_self);
        self.setTag("mode");
        self.setId(View.generateViewId());
        self.setMinHeight(Math.round(56 * getResources().getDisplayMetrics().density));
        self.setTextSize(17);
        modes.addView(assisted);
        modes.addView(self);
        modes.check(assisted.getId());
        form.addView(modes);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.assessment_mode_title)
                .setView(form)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.assessment_mode_continue, null)
                .create();
        dialog.setOnShowListener(shown -> {
            if (customUi != null) customUi.dialog(dialog, form);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (!requireManagementPermission(DemoWorkspace.Permission.COMPLETE_ASSESSMENTS)) return;
                boolean selfMode = modes.getCheckedRadioButtonId() == self.getId();
                dialog.dismiss();
                sessionId = store.startPhoneVisit(java.time.Instant.now(),
                        selfMode ? AssessmentStore.SELF_ADMINISTERED : AssessmentStore.ASSISTED);
                showExam();
            });
        });
        dialog.show();
    }

    private void showProgress(int currentQuestion, int questionCount) {
        TextView number = findViewById(R.id.question_number);
        number.setText(getString(R.string.progress_text, currentQuestion, questionCount));
        LinearLayout track = findViewById(R.id.progress);
        track.removeAllViews();
        int gap = Math.round(5 * getResources().getDisplayMetrics().density);
        for (int i = 0; i < questionCount; i++) {
            GradientDrawable fill = new GradientDrawable();
            fill.setColor(ThemeColors.get(this, i < currentQuestion ? R.attr.paletteAccent : R.attr.paletteOutline));
            fill.setCornerRadius(track.getLayoutParams().height / 2f);
            View segment = new View(this);
            segment.setBackground(fill);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) params.setMarginStart(gap);
            track.addView(segment, params);
        }
    }

    private void renderAnswer(Assessment session, Assessment.Item item) {
        boolean selfMode = store.isSelfAdministered(session.id());
        String key = session.key(item.position());
        if (selfMode
                && AssessmentProtocol.EXAMINER.equals(item.inputType())) {
            renderSelfAdministeredTask(session, item);
            return;
        }
        boolean review = !item.answer().isEmpty();
        boolean examinerTask = AssessmentProtocol.EXAMINER.equals(item.inputType());
        TextView status = findViewById(R.id.turn_status);
        TextView hint = findViewById(R.id.turn_hint);
        TextView transcript = findViewById(R.id.transcript);
        LinearLayout voiceControls = findViewById(R.id.voice_controls);
        Spinner voiceLanguage = findViewById(R.id.voice_language);
        Button primary = findViewById(R.id.primary_action);
        Button secondary = findViewById(R.id.secondary_action);
        status.setVisibility(View.VISIBLE);
        hint.setVisibility(View.VISIBLE);
        voiceControls.setVisibility(examinerTask ? View.GONE : View.VISIBLE);
        Button speak = findViewById(R.id.voice_speak);
        speak.setEnabled(true);
        speak.setText(review ? "Record again" : "Speak answer");
        speak.setOnClickListener(v -> speakAnswer(session, item));
        findViewById(R.id.voice_hands_free).setVisibility(View.GONE);
        voiceLanguage.setVisibility(View.GONE);
        TextView speechStatus = findViewById(R.id.voice_status);
        speechStatus.setText("Filipino · English · Taglish");
        if (review && !examinerTask) {
            if (!selfMode && (isPlaceKey(key) || "season".equals(key))) {
                speechStatus.setText("Examiner review required for this reference");
            } else {
                Integer suggestion = SelfAdministeredScorer.score(session).get(item.position());
                speechStatus.setText(suggestion == null ? "Examiner review needed"
                        : "Suggested score: " + suggestion + " / " + item.maxPoints());
            }
        }
        voiceLanguage.setEnabled(false);
        status.setText(review ? R.string.captured : examinerTask ? R.string.observer_task : R.string.ready);
        hint.setText(review ? R.string.check_typed : examinerTask ? R.string.observer_hint : R.string.type_hint);
        hint.setTextSize(15);
        hint.setGravity(Gravity.CENTER);
        hint.setBackground(null);
        hint.setPadding(0, 0, 0, 0);
        secondary.setVisibility(View.VISIBLE);
        transcript.setVisibility(review ? View.VISIBLE : View.GONE);
        transcript.setText(item.answer());
        ViewGroup taskParent = (ViewGroup) transcript.getParent();
        if (selfMode && !review && isPlaceKey(key)) {
            addPlaceAnswerSpinner(taskParent, transcript, session, item, key);
        }
        ExamStimuli.Target target = ExamStimuli.find(key, item.reference());
        if (target != null && target.isObject()) {
            android.widget.ImageView photo = new android.widget.ImageView(this);
            photo.setTag("self_task");
            photo.setImageResource(target.photo());
            photo.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            photo.setContentDescription(filipinoQuestions ? "Larawan ng bagay" : "Object to identify");
            taskParent.addView(photo, taskParent.indexOfChild(status),
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(160)));
        } else if (selfMode && ("pencil".equals(key) || "watch".equals(key))) {
            ObjectIllustrationView.ObjectType type = "pencil".equals(key)
                    ? ObjectIllustrationView.ObjectType.PENCIL
                    : ObjectIllustrationView.ObjectType.WATCH;
            ObjectIllustrationView illustration = new ObjectIllustrationView(this, type);
            illustration.setTag("self_task");
            taskParent.addView(illustration, taskParent.indexOfChild(status),
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120)));
        }
        if (selfMode && !review && key.startsWith("subtraction_") && !"subtraction_1".equals(key)) {
            hint.setText("Previous answer recorded");
            hint.setTextSize(14);
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(dp(10), dp(6), dp(10), dp(6));
            hint.setBackground(ThemeColors.background(this, R.drawable.surface_lilac));
        }
        if (review) {
            secondary.setText(examinerTask ? R.string.edit_observation : R.string.edit_answer);
            secondary.setOnClickListener(v -> editAnswer(item, item.answer()));
            boolean last = item.position() + 1 == session.items().size();
            primary.setText(last ? R.string.finish_test : R.string.next_question);
            primary.setOnClickListener(v -> {
                if (!requireManagementPermission(DemoWorkspace.Permission.COMPLETE_ASSESSMENTS)) return;
                store.confirm(session.id(), item.position());
                showExam();
            });
        } else {
            bindNoResponse(secondary, session, item);
            primary.setText(examinerTask ? R.string.type_observation : R.string.type_answer);
            primary.setOnClickListener(v -> editAnswer(item, ""));
        }
    }

    private void bindNoResponse(Button button, Assessment session, Assessment.Item item) {
        button.setVisibility(View.VISIBLE);
        button.setText(R.string.no_response);
        button.setOnClickListener(v -> {
            if (!requireManagementPermission(DemoWorkspace.Permission.COMPLETE_ASSESSMENTS)) return;
            store.confirmNoResponse(session.id(), item.position());
            showExam();
        });
    }

    private boolean isPlaceKey(String key) {
        return "state".equals(key) || "county".equals(key) || "city".equals(key)
                || "building".equals(key) || "floor".equals(key);
    }

    private void addPlaceAnswerSpinner(ViewGroup parent, View before, Assessment session,
                                      Assessment.Item item, String key) {
        List<String> options = new ArrayList<>();
        options.add("Choose an answer");
        Set<String> choices = new java.util.LinkedHashSet<>();
        switch (key) {
            case "state" -> choices.addAll(PhilippineLocations.regions());
            case "county" -> {
                String regionAnswer = session.items().get(item.position() - 1).answer();
                choices.addAll(PhilippineLocations.districts(regionAnswer));
            }
            case "city" -> {
                String districtAnswer = session.items().get(item.position() - 1).answer();
                choices.addAll(PhilippineLocations.cities(districtAnswer));
            }
            case "building" -> choices.addAll(PhilippineLocations.buildingTypes());
            case "floor" -> choices.addAll(PhilippineLocations.floorLevels());
            default -> { }
        }
        String expected = item.reference();
        if (expected != null && !expected.isBlank()) {
            for (String value : expected.split("\\s*\\|\\s*")) choices.add(value);
        }
        options.addAll(choices);

        Spinner answer = new Spinner(this);
        answer.setTag("self_task");
        answer.setMinimumHeight(dp(56));
        answer.setBackground(ThemeColors.background(this, R.drawable.button_outline));
        answer.setPadding(dp(8), 0, dp(8), 0);
        SeniorSpinnerAdapter adapter = new SeniorSpinnerAdapter(this, options,
                ThemeColors.get(this, R.attr.paletteText));
        answer.setAdapter(adapter);
        answer.setContentDescription("Select your answer. No answer is preselected.");
        answer.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parentView, View view,
                                                 int position, long id) {
                if (position == 0 || !answer.isAttachedToWindow()) return;
                String selected = options.get(position);
                if ("Choose an answer".equals(selected)) return;
                if (PhilippineLocations.OTHER.equals(selected)) {
                    editAnswer(item, "");
                    answer.setSelection(0);
                    return;
                }
                if (!requireManagementPermission(DemoWorkspace.Permission.COMPLETE_ASSESSMENTS)) return;
                store.saveDraft(session.id(), item.position(), selected, "self-selected");
                showExam();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parentView) { }
        });
        parent.addView(answer, parent.indexOfChild(before),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void renderSelfAdministeredTask(Assessment session, Assessment.Item item) {
        LinearLayout voiceControls = findViewById(R.id.voice_controls);
        TextView status = findViewById(R.id.turn_status);
        TextView hint = findViewById(R.id.turn_hint);
        TextView transcript = findViewById(R.id.transcript);
        LinearLayout actions = findViewById(R.id.exam_actions);
        Button primary = findViewById(R.id.primary_action);
        Button secondary = findViewById(R.id.secondary_action);
        voiceControls.setVisibility(View.GONE);
        secondary.setVisibility(View.GONE);
        transcript.setVisibility(View.GONE);
        status.setVisibility(View.GONE);
        hint.setVisibility(View.GONE);
        hint.setTextSize(16);
        hint.setGravity(Gravity.START);
        hint.setBackground(null);
        hint.setPadding(0, 0, 0, 0);
        actions.setVisibility(View.VISIBLE);

        ViewGroup parent = (ViewGroup) transcript.getParent();
        clearSelfTaskViews(parent);

        String key = session.key(item.position());
        if ("command".equals(key)) {
            hint.setText("");
            ThreeStepCommandView command = new ThreeStepCommandView(this);
            command.setTag("self_task");
            command.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(190)));
            LinearLayout content = new LinearLayout(this);
            content.setTag("self_task");
            content.setOrientation(LinearLayout.VERTICAL);
            TextView[] checklist = new TextView[3];
            String[] labels = {
                    "Step 1: Tap the Blue Circle",
                    "Step 2: Drag the Yellow Square into the Target Box",
                    "Step 3: Tap \"Complete Step\" below"
            };
            for (int i = 0; i < checklist.length; i++) {
                checklist[i] = new TextView(this);
                checklist[i].setText("□  " + labels[i]);
                checklist[i].setTextSize(16);
                checklist[i].setTextColor(ThemeColors.get(this, R.attr.paletteText));
                checklist[i].setPadding(0, dp(5), 0, dp(5));
                content.addView(checklist[i]);
            }
            command.setStepListener((circle, square, complete) -> {
                setChecklistStep(checklist[0], circle, labels[0]);
                setChecklistStep(checklist[1], square, labels[1]);
                setChecklistStep(checklist[2], complete, labels[2]);
            });
            content.addView(command);
            secondary.setText(R.string.reset_actions);
            secondary.setVisibility(View.VISIBLE);
            secondary.setOnClickListener(v -> command.resetActions());
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = Math.round(12 * getResources().getDisplayMetrics().density);
            parent.addView(content, parent.indexOfChild(transcript), params);
            primary.setText(R.string.three_step_complete);
            primary.setOnClickListener(v -> {
                command.completeStep(null);
                store.saveDraft(session.id(), item.position(), command.observationSummary(), "self-command");
                store.confirm(session.id(), item.position());
                showExam();
            });
        } else if ("reading".equals(key)) {
            hint.setText("");
            LinearLayout reading = new LinearLayout(this);
            reading.setTag("self_task");
            reading.setOrientation(LinearLayout.VERTICAL);
            reading.setPadding(0, dp(12), 0, dp(8));
            TextView words = new TextView(this);
            words.setText("CLOSE YOUR EYES");
            words.setTextSize(28);
            words.setTypeface(words.getTypeface(), android.graphics.Typeface.BOLD);
            words.setGravity(Gravity.CENTER);
            words.setTextColor(ThemeColors.get(this, R.attr.paletteText));
            reading.addView(words);
            bindNoResponse(secondary, session, item);
            primary.setText(R.string.reading_confirmation);
            primary.setOnClickListener(v -> {
                store.saveDraft(session.id(), item.position(),
                        "Confirmed: I have followed the instruction above",
                        "self-reading");
                store.confirm(session.id(), item.position());
                showExam();
            });
            parent.addView(reading, parent.indexOfChild(transcript),
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
        } else if ("writing".equals(key)) {
            hint.setText("");
            EditText sentence = new EditText(this);
            sentence.setTag("self_task");
            ThemeColors.styleInput(sentence);
            bindNoResponse(secondary, session, item);
            sentence.setHint(R.string.sentence_hint);
            sentence.setTextSize(18);
            sentence.setMinLines(3);
            sentence.setGravity(Gravity.TOP | Gravity.START);
            parent.addView(sentence, parent.indexOfChild(transcript),
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
            primary.setText(R.string.next_step);
            primary.setOnClickListener(v -> {
                String text = sentence.getText().toString().trim();
                if (text.isEmpty()) {
                    sentence.setError(getString(R.string.enter_answer));
                    return;
                }
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                        .hideSoftInputFromWindow(sentence.getWindowToken(), 0);
                store.saveDraft(session.id(), item.position(), text, "self-writing");
                store.confirm(session.id(), item.position());
                showExam();
            });
        } else if ("drawing".equals(key)) {
            hint.setText("");
            LinearLayout drawing = new LinearLayout(this);
            drawing.setTag("self_task");
            drawing.setOrientation(LinearLayout.VERTICAL);
            PentagonDrawingView canvasView = new PentagonDrawingView(this);
            canvasView.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(350)));
            drawing.addView(canvasView);
            secondary.setText(R.string.drawing_clear);
            secondary.setVisibility(View.VISIBLE);
            secondary.setOnClickListener(v -> canvasView.clear());
            parent.addView(drawing, parent.indexOfChild(transcript),
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
            primary.setText(R.string.drawing_evaluate);
            primary.setOnClickListener(v -> {
                PentagonEvaluator.Result result = PentagonEvaluator.evaluate(canvasView, this);
                store.saveDraft(session.id(), item.position(),
                        (result.valid ? "1 point - " : "0 point - ") + result.summary,
                        "self-drawing");
                store.confirm(session.id(), item.position());
                showExam();
            });
        }
    }

    private void setChecklistStep(TextView view, boolean checked, String label) {
        view.setText((checked ? "✓  " : "□  ") + label);
        view.setTextColor(checked ? Color.rgb(38, 125, 79)
                : ThemeColors.get(this, R.attr.paletteText));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void editAnswer(Assessment.Item item, String initial) {
        if (!requireManagementPermission(DemoWorkspace.Permission.COMPLETE_ASSESSMENTS)) return;
        questionVoice.stop();
        FrameLayout fields = new FrameLayout(this);
        int margin = Math.round(24 * getResources().getDisplayMetrics().density);
        fields.setPadding(margin, margin / 2, margin, 0);
        answerInput = new EditText(this);
        ThemeColors.styleInput(answerInput);
        boolean examinerTask = AssessmentProtocol.EXAMINER.equals(item.inputType());
        answerInput.setHint(examinerTask ? R.string.observation_hint : R.string.answer_hint);
        answerInput.setSingleLine(!examinerTask);
        if (examinerTask) answerInput.setMinLines(2);
        answerInput.setText(initial);
        answerInput.setSelection(answerInput.length());
        fields.addView(answerInput);
        editor = new AlertDialog.Builder(this)
                .setTitle(examinerTask ? R.string.observation_hint : R.string.answer_hint).setView(fields)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.review_answer, null).create();
        editor.setOnShowListener(dialog -> {
            if (customUi != null) customUi.dialog(editor, fields);
            editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (!requireManagementPermission(DemoWorkspace.Permission.COMPLETE_ASSESSMENTS)) return;
                String text = answerInput.getText().toString().trim();
                if (text.isEmpty()) {
                    answerInput.setError(getString(R.string.enter_answer));
                    return;
                }
                store.saveDraft(sessionId, item.position(), text,
                        store.isSelfAdministered(sessionId) ? "self-typed" : "typed");
                editor.dismiss();
                showExam();
            });
            answerInput.requestFocus();
            InputMethodManager keyboard = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            keyboard.showSoftInput(answerInput, InputMethodManager.SHOW_IMPLICIT);
        });
        editor.setOnDismissListener(dialog -> {
            editor = null;
            answerInput = null;
        });
        editor.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        editor.show();
    }

    private void goBack() {
        if ("login".equals(page) || "home".equals(page) || "care_dashboard".equals(page)) finish();
        else if ("register".equals(page) || "forgot_password".equals(page)) showLogin();
        else if ("chat_thread".equals(page)) showChats();
        else if ("medication_form".equals(page)) showMedications();
        else if ("calendar".equals(page)) showHome();
        else showHome();
    }

    // Android 8–12 dispatch Back here. The API 33+ callback is registered in onCreate.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        goBack();
    }

    @Override public Object onRetainNonConfigurationInstance() {
        return conversation;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putLong("sessionId", sessionId);
        state.putString("page", page);
        state.putString("settingsReturnPage", settingsReturnPage);
        state.putString("threadId", activeThreadId);
        state.putLong("detailId", detailId);
        if (calendarDate != null) state.putString("calendarDate", calendarDate.toString());
        state.putBoolean("pendingReminderSave", pendingReminderSave);
        if (pendingPdfAssessmentIds != null) state.putLongArray("pendingPdfAssessmentIds", pendingPdfAssessmentIds);
        if (colorPicker != null && colorPicker.dialog.isShowing()) state.putBundle("colorPicker", colorPicker.state());
        state.putBundle("conversation", conversation.savedState());
        if (editor != null && editor.isShowing()) state.putString("editing", answerInput.getText().toString());
        if ("medication_form".equals(page)) {
            state.putLong("editingMedicationId", editingMedicationId);
            state.putString("medication_name_draft",
                    ((EditText) findViewById(R.id.medication_name)).getText().toString());
            state.putString("medication_dose_draft",
                    ((EditText) findViewById(R.id.medication_dose)).getText().toString());
            state.putString("medication_instructions_draft",
                    ((EditText) findViewById(R.id.medication_instructions)).getText().toString());
            state.putString("medication_start_draft", medicationStartDate.toString());
            state.putString("medication_end_draft",
                    medicationEndDate == null ? null : medicationEndDate.toString());
            state.putInt("medication_recurrence_draft",
                    ((RadioGroup) findViewById(R.id.medication_recurrence)).getCheckedRadioButtonId());
            state.putInt("medication_weekday_draft",
                    ((Spinner) findViewById(R.id.medication_weekday)).getSelectedItemPosition());
            TimePicker time = findViewById(R.id.medication_time);
            state.putInt("medication_hour_draft", time.getHour());
            state.putInt("medication_minute_draft", time.getMinute());
            state.putBoolean("medication_no_end_draft",
                    ((CheckBox) findViewById(R.id.medication_no_end_date)).isChecked());
            state.putBoolean("medication_active_draft",
                    ((CheckBox) findViewById(R.id.medication_active)).isChecked());
            state.putBoolean("medication_reminders_draft",
                    ((CheckBox) findViewById(R.id.medication_reminders)).isChecked());
        }
    }

    @Override protected void onDestroy() {
        if (questionVoice != null) questionVoice.close();
        if (colorPicker != null) colorPicker.dialog.dismiss();
        if (detail != null) detail.dialog.dismiss();
        if (editor != null) editor.dismiss();
        closePatientWorkspace();
        super.onDestroy();
    }
}
