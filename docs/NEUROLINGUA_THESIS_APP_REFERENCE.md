# Neurolingua
## Android Cognitive Pre-Screening and Care-Tracking Prototype
THESIS APP REFERENCE  |  Updated 09 December 2026
Repository-based description of the current Android implementation

> Purpose: This reference describes the application as implemented in the repository. It is not a clinical validation report, study result, or claim of diagnostic accuracy. Confirm institutional requirements and obtain appropriate clinical and ethics review before presenting the assessment as a research instrument.

## Contents
1. Executive summary
2. Purpose, problem context, and objectives
3. Scope and intended users
4. Technology and architecture
5. Application navigation and user journey
6. Guided cognitive pre-screening: shared protocol
7. Assessment modes and self-administered setup
8. Deterministic auto-scoring rules
9. Assessment records, review, reports, and Neo
10. Medication, calendar, care-team, and supporting modules
11. Accessibility and interface design
12. Data handling, privacy, and safety boundaries
13. Verification status and known limitations
14. Thesis-ready description and claim guidance
15. Source-code reference map
16. Glossary

## 1. Executive summary
Neurolingua is a native Android application prototype for guided cognitive pre-screening and basic care tracking. Its core assessment contains 24 steps worth a maximum of 30 points. The current build supports two workflows: caregiver/examiner-assisted completion followed by human scoring, and a self-administered mode that applies deterministic Java rules and saves a scored record locally. It also provides assessment history, PDF/print export for scored records, a local rule-based results helper called Neo, medication schedules and intake logs, a care calendar, local role/access demonstrations, appearance settings, and local chat/notification screens.

The application is a practice prototype, not a medical device or diagnostic system. It does not contain a trained cognitive-scoring model, Explainable AI (XAI) inference, speech recognition, or cloud services. The self-administered mode is a software implementation of deterministic rules; its equivalence to supervised clinical assessment and its clinical validity have not been established by the application itself.

## 2. Purpose, problem context, and objectives
The project explores how a mobile interface can guide a person through a structured cognitive pre-screening workflow and retain the responses for later review or automated rule-based scoring. A secondary objective is to demonstrate basic care-management interactions, including medication schedules, intake history, calendar views, and patient-controlled access demonstrations for care-team roles.

The design addresses two assessment contexts. First, an examiner can administer prompts and enter observations, after which a reviewer assigns marks. Second, a person can complete a self-administered digital workflow without an examiner present. The latter uses selectable location answers, clear direct prompts, touch interactions, sentence heuristics, drawing geometry, and local deterministic scoring. These functions demonstrate a prototype workflow; they do not prove that the digital tasks measure cognition in the same way as an established, supervised instrument.

The system is designed to provide organized prompts, progress feedback, local record persistence, and a readable result trail. It is not intended to diagnose dementia or another condition, replace a clinician, prescribe medication, or make treatment decisions.

## 3. Scope and intended users
### 3.1 Intended user roles
- Patient: starts or resumes an assessment, views their dashboard, tracks medication and intake, reviews their own records, and manages demo access for contacts.
- Caregiver: uses a role-specific dashboard and may view or manage patient information only when the patient has enabled the corresponding local demonstration permission.
- Doctor: has a separate role-specific dashboard and, like a caregiver, is limited by the permissions granted in the local demo.
- Examiner/reviewer: completes or reviews the assisted assessment workflow and assigns item marks. This role is represented through the app’s local permission model rather than a production clinical identity service.

### 3.2 Included in the current prototype
- Two assessment modes: assisted/manual scoring and self-administered/deterministic scoring.
- Twenty-four protocol steps, maximum 30 points, saved locally.
- Philippine region, province/district, city/municipality, building, and floor setup for self-mode place scoring; a custom-entry route is available for omitted locations.
- Assessment history, scored-item detail, PDF export, and Android print integration.
- Local medication scheduling, taken/skipped intake records, optional local reminders, and calendar agenda.
- Local demo roles, access-choice screens, direct/group chat screens, local notifications, settings, and a generic confirmed handoff to an external map app.

### 3.3 Outside the current scope
The current app does not provide production authentication, server synchronization, secure cross-device sharing, verified clinical directories, automatic speech transcription, a trained scoring model, model-generated explanations, or validated clinical interpretation. Demo accounts and role permissions are local workflow demonstrations, not a secure access-control system.

## 4. Technology and architecture
### 4.1 Platform
The repository identifies the application as `app.neurolingua.mobile`. It is a native Android app written in Java, configured for Java 17, with minimum Android API 26, compile SDK 36, target SDK 36, version name 0.1.3, and version code 4. The Android entry point is `MainActivity`.

### 4.2 Main architectural components
- User interface and navigation: `MainActivity` renders sign-in, home, assessment, history, medication, calendar, access, chat, settings, and report flows using Android views and layouts.
- Assessment protocol: `AssessmentProtocol` defines the ordered prompts, item keys, section labels, references, input types, and maximum marks.
- Assessment persistence: `AssessmentStore` uses SQLite to store assessment sessions and item responses, confirmation state, source, maximum marks, references, and awarded marks. The session mode distinguishes assisted from self-administered records.
- Self-mode prompts and scoring: `SelfAdministeredPrompts` provides direct wording; `SelfAdministeredScorer` applies local deterministic rules; `SentenceValidator` applies a lightweight sentence heuristic.
- Location setup and choices: `SelfAdministeredLocationDialog`, `PhilippineLocations`, and `SeniorSpinnerAdapter` provide saved-value prefill, cascading selectors, custom entry, and larger spinner rows.
- Interactive tasks: `ThreeStepCommandView`, `ObjectIllustrationView`, `PentagonDrawingView`, and `PentagonEvaluator` render or evaluate local interaction and drawing data.
- Care data: `HealthStore` persists medications and intake records in a separate SQLite database; reminder receivers and scheduling components support optional Android notifications.
- Results helper and exports: `RecordAssistant` produces local rule-based text from saved marks; `AssessmentPdf` builds a PDF for scored records, while Android print services handle printing.
- Preferences: appearance, theme, local demo-account state, access settings, and the self-assessment location profile are stored on-device.

### 4.3 High-level data flow
Assessment flow: select mode → optionally confirm expected place values → create or resume a SQLite session → answer and confirm each item → compute marks only for self-administered mode, or await human review in assisted mode → save the scored record → display in history and make it available to Neo and scored-record export. Confirmed place references are copied into the session’s item rows so a later profile edit does not silently change the expected answers for that session.

Care flow: create or edit a medication → save its schedule locally → show scheduled doses in medication and calendar screens → record a dose as taken or skipped → optionally schedule a local reminder. The calendar aggregates medication and assessment events by date.

## 5. Application navigation and user journey
### 5.1 Entry and local demo accounts
The app opens to a local sign-in flow. The repository includes seeded patient, caregiver, and doctor demonstration roles and allows local demo registration. Account changes are stored locally. Password reset is a presentation flow and does not send email; no production identity provider or server-side account service is connected.

### 5.2 Home and role dashboards
The patient home dashboard is the main launching point. It links to guided assessment, care overview, recent scored result, assessment history, medication tracking, calendar, settings, and Neo. Caregivers and doctors receive role-specific dashboard variants. Health information is intended to remain hidden until the patient enables the relevant local view or management choices.

### 5.3 Main navigation areas
The app includes navigation for Home, Chats, People, Alerts, and Menu. Menu links to care and account functions including medications, calendar, history/reports, account settings, and appearance. Chats and notifications are local demonstrations; they are not sent to other devices.

### 5.4 Assessment completion journey
An unfinished session can be resumed. In assisted mode, all responses or observations are confirmed and the session becomes pending for human review. A reviewer assigns marks before the score is saved. In self-administered mode, the app calculates item marks after the final response and saves the completed session as scored. The completion screen returns users to Home; history then provides access to scored results and export/print actions.

## 6. Guided cognitive pre-screening: shared protocol
The protocol contains 24 ordered items with a total possible score of 30. The items are organized as follows:

| Assessment section | Steps | Maximum points | Description |
| --- | --- | ---: | --- |
| Time orientation | 1–5 | 5 | Year, month, day of month, weekday, and season. |
| Place orientation | 6–10 | 5 | Region/state, district/county, city/town, building/place, and floor. |
| Registration | 11 | 3 | Immediate repetition/entry of Apple, River, and Chair. |
| Attention | 12–16 | 5 | Five sequential responses subtracting seven from 100 and then from each preceding response. |
| Delayed recall | 17 | 3 | Recall of the three registration words. |
| Object naming | 18–19 | 2 | Name the pencil and watch shown by the app. |
| Repetition | 20 | 1 | Repeat or type “No ifs, ands, or buts.” |
| Three-step command | 21 | 3 | Assisted paper instruction or self-mode ordered touch actions. |
| Reading | 22 | 1 | Read and follow “CLOSE YOUR EYES.” |
| Writing | 23 | 1 | Produce an original sentence. |
| Drawing | 24 | 1 | Copy two intersecting five-sided figures. |
| Total | 24 steps | 30 | Maximum score across all items. |

### 6.1 Assisted-mode administration
The assisted mode retains the examiner-oriented protocol text. The user or examiner enters a spoken response or an observation, reviews it, and confirms the item before continuing. Once all items are confirmed, the record waits for human review. The reviewer scores each item up to its configured maximum, including partial marks on multi-point items, and saves the final score. This mode does not automatically evaluate answers.

### 6.2 Shared progress and answer capture
The assessment screen shows the current step number and a 24-segment progress indicator. Responses can be entered as text, while observer tasks accept notes in assisted mode. The progress sequence is ordered; an active assessment can be resumed. Speech-control graphics are not active speech capture and do not transcribe or play audio.

## 7. Assessment modes and self-administered setup
### 7.1 Mode selection
Starting a new assessment presents two choices: **Self-Administered (Auto-Scored)** and **Caregiver / Examiner Assisted**. Assisted mode remains the fallback for supervised administration and reviewer-entered scoring. Existing active sessions can be resumed.

### 7.2 Confirming location before Step 1
Self-administered mode opens a “Confirm Your Current Location” setup before the first assessment item. Previously saved values can be prefilled. The form provides selectors for country/region, province/district, city/municipality, building/place type and floor, with manual custom-entry options for omitted administrative locations. The built-in lists are curated examples, not a complete authoritative Philippines gazetteer. The app stores the profile locally and snapshots the expected values into the assessment session.

During Steps 6–10, the actual answer controls start without a preselected answer. This prevents the profile value from appearing as if it were the participant’s response. The user selects an answer from available choices or uses the custom-entry path. Region, district, and city choices are cascaded where curated mappings exist; custom entry covers unsupported areas.

### 7.3 Direct prompts and task-specific layout
Self-mode wording addresses the user directly, removing examiner scripts. The five serial-subtraction screens use distinct “Subtraction 1 of 5” through “Subtraction 5 of 5” cues; steps 2–5 show a subtle “Previous answer recorded” cue. Pencil and watch prompts include simple object illustrations. The four physical/observer items use dedicated digital task layouts, and the large decorative spiral is hidden or reduced on compact task screens to reserve room for the controls.

### 7.4 Digital equivalents and interpretation caution
The self-mode interaction is a software-defined alternative to observed/paper actions. In particular, tapping and dragging shapes is not identical to the traditional paper command, and a self-confirmation button cannot independently verify that the user closed their eyes. These alternatives should be described as prototype digital equivalents, not as validated or interchangeable administration methods.

## 8. Deterministic auto-scoring rules
Scoring is implemented in Java and does not call an external API or trained machine-learning model. The score is a sum of per-item marks capped at each item’s maximum. The implemented rules are:

| Item group | Implemented deterministic rule | Maximum |
| --- | --- | ---: |
| Year, month, weekday | Normalize text and compare with the session assessment date. | 1 each |
| Date | Find a numeric day-of-month response and accept an absolute difference of at most one day. | 1 |
| Season | Compare the response to the app’s current month-based dry/wet mapping. Current mapping: dry for January–May and December; wet for June–November. | 1 |
| Place items | Normalize the response and compare it with the session’s saved expected value; selected aliases in parentheses or pipe-separated alternatives are supported. | 1 each |
| Registration and delayed recall | Normalize words and award one point for each distinct target keyword: apple, river, chair, regardless of order. | Up to 3 each |
| Serial subtraction | First answer earns a point only for 93. Each later answer earns a point when it is seven below the immediately preceding numeric answer, even if an earlier answer was wrong. | 1 each |
| Pencil and watch | Award the item point when the normalized answer contains the expected object as a word. | 1 each |
| Repetition | Normalize punctuation/case and check for the target phrase “no ifs ands or buts.” | 1 |
| Three-step interaction | Record ordered circle, square-in-target, and completion actions; the saved observation summary is parsed into points. | Up to 3 |
| Reading | Award a point when the self-confirmation action is saved. | 1 |
| Writing | Require at least three words plus a subject-like term and verb-like term using built-in lists and suffix heuristics; the exact prompt is rejected. | 1 |
| Drawing | Require at least two closed strokes, simplified polygon vertex counts in the accepted range, intersecting bounds, and crossing polygon edges. | 1 |

### 8.1 Scoring caveats
The season mapping is a simple fixed software rule and is not derived from the participant’s actual climate, location, or a validated local clinical standard. The writing validator is a lightweight heuristic, not natural-language understanding. Place scoring is exact after normalization except for explicit aliases. The reading score depends on the user’s confirmation rather than a sensor. Drawing geometry checks shape closure, approximate vertex count, and edge intersection; it does not assess drawing quality, cognition, or clinical significance. These implementation rules require appropriate clinical and research validation before being used as evidence of clinical performance.

## 9. Assessment records, review, reports, and Neo
### 9.1 Status and persistence
Assessment sessions use local SQLite storage with active, pending, and scored statuses. The record distinguishes assisted and self-administered modes. Item rows store their section, prompt, reference, response, input source, confirmation state, maximum points, and optional mark. Self-administered records are marked directly after the final response; assisted sessions remain pending until reviewer marks are saved.

### 9.2 History and item-level detail
Assessment history lists completed scored records. Opening a record shows responses and marks by item. The progress/risk screen is a history-oriented display; it does not calculate a risk class or diagnosis.

### 9.3 PDF and print
The application can create a PDF from scored assessment records and pass it to Android’s document picker for saving. The app also supports Android print integration when a print service is available. The PDF includes assessment date, total score, item prompts, responses, item marks, and self-administered mode/source details where applicable. Active and awaiting-review records are not treated as scored reports.

### 9.4 Ask Neo
Neo is a local rule-based helper backed by saved assessment data. It can report the latest score, missed items, and the count of missed points, and can indicate when a newer assessment awaits review. For self-administered records, output can identify the result as self-administered/auto-scored. Neo is not a generative AI model, a medical advisor, or a source of clinical interpretation.

## 10. Medication, calendar, care-team, and supporting modules
### 10.1 Medication tracking
Medication entries can include name, dose, instructions, start/end dates, recurrence, time, weekday when relevant, and active state. Recurrence supports daily, weekly, and as-needed schedules. A user can log a scheduled intake as taken or skipped and review intake history. Medication and intake persistence uses a separate local SQLite store.

### 10.2 Reminders
Reminders are optional and use Android local scheduling/notifications. Android may defer notifications due to battery or system policies. Android 13 and later requires notification permission when the user enables reminders. The app includes receivers for device boot, time, timezone, and package-update events to restore/recalculate reminders.

### 10.3 Calendar and care overview
The month calendar marks recorded medication intake and completed assessments. A selected date displays an agenda of scheduled doses, intake records, and assessment events, including completed sessions awaiting review. The home care overview summarizes active medication, scheduled-dose, and scored-assessment counts.

### 10.4 Care-team access demonstration
The patient can manage view and action permissions for local caregiver/doctor demo contacts. Viewing health information is distinct from managing medications, completing assessments, or reviewing/scoring assessments. New contacts default to no access. This workflow illustrates consent controls but is not secure authorization: accounts and permissions exist only on the current installation and do not provide encrypted server-side sharing.

### 10.5 Chats and notifications
Direct and group conversations and in-app notification screens are stored locally. No network messaging or cross-device delivery is implemented. Chat participation does not grant health-data access.

### 10.6 Appearance and care search
The app offers system, light, and dark appearance, preset colors, and a custom color interface. The spiral animation provides a visual preview and is decorative, not a speech or assessment sensor. The nearby-care action asks before opening another map app with a generic clinic-search query; Neurolingua does not contain a verified clinic directory and does not send assessment or medication details in that generic query.

## 11. Accessibility and interface design
The interface includes large assessment prompts, high-contrast palette-aware controls, progress indicators, vertically organized task instructions, large touch areas, and dropdowns that avoid spelling errors for supported place choices. Task screens reduce decorative content to make room for the interaction. The app supports light/dark appearance and saved color themes.

These are accessibility-oriented design choices, not a claim of conformance to a formal accessibility standard or proof of usability with older adults. Some secondary labels and controls use smaller text than the primary prompts. Device-based usability evaluation, screen-reader testing, contrast measurement, and older-adult user testing should be documented separately if performed.

## 12. Data handling, privacy, and safety boundaries
- Assessment sessions, responses, marks, and assessment references are stored in local SQLite. The expected place profile is stored in local preferences and copied into the self-assessment session for scoring consistency.
- Medications and intake logs use a separate local SQLite database. Demo identity/access state, messages, settings, and some preferences are on-device.
- This project build does not provide server synchronization, production account security, or cross-device access. Local demonstration permissions should not be represented as a security guarantee.
- The generic map handoff is user-confirmed and does not include assessment or medication data according to the current project documentation.
- The app is for prototype and research-development use. It does not diagnose, classify disease, recommend treatment, or replace a qualified professional.
- Research use involving people, health information, or clinical claims requires institutional ethics review, privacy safeguards, informed consent, and validation appropriate to the study.

## 13. Verification status and known limitations
### 13.1 Build verification recorded for this repository state
The Android app Java sources and instrumentation-test Java sources compiled successfully with the project’s Gradle tasks. The instrumentation suite compiled, but the end-to-end instrumentation tests were not run because no connected device was available in the prior verification environment. Therefore, compilation must not be presented as proof of successful device-level operation or clinical validation.

Lint reported one existing `WrongViewCast` issue in the chat screen (`MainActivity.java`, around line 1432): the `thread_send` layout view is an `ImageButton` but is assigned to a `Button` variable. Lint also reported 40 warnings. The assessment changes compiled, but the overall lint task did not pass. This issue is unrelated to the assessment workflow and should be corrected and rechecked before claiming a clean lint result.

### 13.2 Product limitations to state in a thesis
- No voice recording, speech-to-text, E-Branchformer ASR, Whisper model, playback, or translation is integrated.
- No trained ML model or XAI system performs assessment scoring or explains a prediction.
- The self-administered deterministic scorer is a prototype implementation and has not been clinically validated in this app.
- The curated Philippine location lists are incomplete; custom entry is provided.
- Local demo accounts, consent controls, messages, and notifications are not a production backend.
- The season algorithm, sentence heuristic, reading confirmation, and geometry checks have limited deterministic rules and do not independently establish a clinical construct.
- The storyboard in the repository is an illustrative mockup, not a set of screenshots captured from the running Android application.

## 14. Thesis-ready description and claim guidance
### 14.1 Suggested system description
“Neurolingua is a native Android prototype developed in Java for guided cognitive pre-screening and basic care tracking. Its 24-step assessment has a maximum of 30 points and supports an examiner-assisted workflow with human review as well as a self-administered workflow that applies deterministic, locally executed scoring rules. Assessment sessions, responses, and marks are persisted on the device. Supporting modules include assessment history and scored-record export, a rule-based results helper, medication schedules and intake logs, a care calendar, and local role/access demonstrations. The system is a research-development prototype and is not a diagnostic tool; speech recognition, trained machine-learning scoring, XAI, production authentication, and cloud synchronization are not implemented.”

### 14.2 Claims that match the current implementation
- “The self-administered mode uses deterministic Java rules to calculate a prototype score locally.”
- “The app supports two assessment pathways: assisted human review and self-administered auto-scoring.”
- “The app stores records locally and can export scored assessment records to PDF.”
- “The interface provides medication and intake tracking, a calendar, and local demonstration access controls.”

### 14.3 Claims to avoid unless separately demonstrated
Do not describe the app as clinically validated, diagnostic, AI-powered, explainable-AI enabled, speech-enabled, E-Branchformer/Whisper integrated, cloud synchronized, production-secure, bilingual, or capable of predicting disease. Do not equate implementation of a rule with validation of its clinical meaning. Report test-device and participant evaluation results only if those tests were actually performed and documented.

## 15. Source-code reference map
| Concern | Primary source files |
| --- | --- |
| Assessment UI, navigation, mode choice | `app/src/main/java/app/neurolingua/mobile/MainActivity.java` |
| Protocol and item maxima | `AssessmentProtocol.java`, `Assessment.java` |
| SQLite assessment persistence and status | `AssessmentStore.java` |
| Self-mode prompt text and direct wording | `SelfAdministeredPrompts.java` |
| Deterministic item scoring | `SelfAdministeredScorer.java`, `SentenceValidator.java` |
| Location lists, setup, and selection | `PhilippineLocations.java`, `SelfAdministeredLocationDialog.java`, `SeniorSpinnerAdapter.java` |
| Interactive command and drawing | `ThreeStepCommandView.java`, `PentagonDrawingView.java`, `PentagonEvaluator.java`, `ObjectIllustrationView.java` |
| Neo response baseline | `RecordAssistant.java`, `NeoChat.java` |
| Medication and intake persistence | `HealthStore.java`, `Medication.java`, `IntakeRecord.java` |
| Assessment PDF | `AssessmentPdf.java`, `AssessmentPrintAdapter.java` |
| Android build configuration | `app/build.gradle`, `app/src/main/AndroidManifest.xml` |
| Project walkthrough and illustrative storyboard | `docs/APP_WALKTHROUGH.md`, `docs/APP_STORYBOARD.html` |

## 16. Glossary
- Auto-scoring: Applying the app’s hard-coded deterministic scoring rules to stored responses; it does not imply machine learning or clinical validity.
- Assisted mode: Assessment responses and observations are recorded, then a human reviewer assigns marks.
- Assessment reference: Expected answer or scoring guidance associated with an item; for self-mode place items, values are confirmed before the session.
- Local demo account: An on-device account used to demonstrate role-specific screens, not a production identity.
- Pre-screening: A structured check-in that may support further professional review; it is not itself a diagnosis.
- Self-administered mode: A direct-prompt workflow in which the user enters answers and the app applies deterministic local scoring rules.
- XAI: Explainable Artificial Intelligence. No XAI inference component is implemented in the current Android app.

---
End of reference. Prepared from the current repository implementation and project documentation; verify the build and study configuration again before thesis submission.
