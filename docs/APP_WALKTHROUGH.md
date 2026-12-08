# Neurolingua app walkthrough

This guide describes the Android app in this repository. It separates features
that are implemented now from ideas that are not integrated yet. The app is a
practice prototype for guided cognitive pre-screening, not a diagnostic tool.
Account, sharing, and messaging features described below are local UI demos,
not production services.

## What is in the app now

### 1. Home and care overview

After signing in, Home is the starting point for the patient. It includes:

- **Guided assessment**: start a new 24-step check-in, or resume one in progress.
- **Care overview**: counts of active medications, doses scheduled today, and
  scored check-ins today.
- **Last scored test**: the latest saved score and a shortcut to its record.
- **Open calendar**: review scheduled doses, logged intake, and scored
  check-ins by date.
- **Search nearby care in a map app**: after confirmation, hands a generic
  “cognitive health clinic near me” search to a map app. No assessment or
  medication information is sent by Neurolingua.
- **Medications**, **Assessment history**, and **Ask Neo** shortcuts.
- A settings button for appearance and color choices.
- Large-icon bottom navigation for **Home**, **Chats**, **People**, **Alerts**,
  and **Menu**. Home returns directly to the assessment dashboard.

Caregivers and doctors see a role-specific dashboard. Their patient health
information remains hidden until the patient grants access from **People**.
Patients can grant viewing and management separately. Both caregivers and
doctors can manage only the actions the patient enables.

### 2. Guided assessment

Before starting a new assessment, the app offers **Self-Administered (Auto-Scored)** or
**Caregiver / Examiner Assisted**. The assisted mode preserves the existing manual
review-and-scoring workflow. The self-administered mode uses deterministic Java rules,
and asks the user to confirm a locally saved Philippine location before Step 1. Place
answers remain unselected during the assessment and are compared with the confirmed
location snapshot for that session. Self-administered prompts use direct wording, offer
place-choice dropdowns, and replace the four examiner tasks with interactive or written
actions. The app validates sentences and drawings locally, then saves the result directly
as scored. Speech recognition, including E-Branchformer ASR, is not integrated; answers
can be selected or typed. No ML inference or external APIs are used.

The assessment contains 24 steps worth up to 30 points. Answers and examiner
notes are entered manually; the animated spiral is decorative and does not
listen to or transcribe speech.

The steps cover:

1. Time orientation: year, month, date, weekday, and season.
2. Place orientation: state/region, county/district, city/town, building, and
   floor. The expected place must be checked against the real assessment
   location.
3. Registration: repeat three words (apple, river, chair).
4. Attention: five serial-subtraction responses, starting at 100 and
   subtracting 7.
5. Delayed recall: recall the three registration words.
6. Naming: identify a pencil and a watch.
7. Repetition: repeat “No ifs, ands, or buts.”
8. Examiner-observed tasks: a three-step paper command, following a written
   instruction, writing a sentence, and copying intersecting pentagons.

Each answer is entered and reviewed before advancing. Examiner tasks provide
an observation field. Finishing saves the responses locally but does not
calculate a score.

Spoken steps display the APK-inspired **Speak**, **Read aloud**, and speech
language controls as a visual reference. They are disabled and labeled
unavailable; the app does not record, play, or transcribe speech.

### 3. Completion and scoring

After the final step, the app confirms that the responses were saved and marks
the test as awaiting review. From Home, choose **Review answers**. A reviewer
checks each response against its reference, awards points (including partial
credit where allowed), and saves the score once every item has been marked.

The reviewer-entered score is not produced by a trained machine-learning
model. It is not a diagnosis.

### 4. Assessment history and records

**Assessment history** lists completed, scored check-ins stored on this phone.
Opening a record shows its item-level answers and marks. From history or a
scored record, the user can export a PDF using Android’s document picker or
send it to an installed print service. Reports include scored assessments
only.

Unscored completed tests are pending review; they are not included as scored
history records or exported reports.

### 5. Ask Neo

Neo is opened from the floating help button on Home. Users can select
suggested questions or type a question about their last scored check-in, such
as:

- “What was my last score?”
- “Which questions did I miss?”
- “How many answers were wrong?”

The current assistant is a local rule-based response baseline that reads saved
marks. It can report the last score and missed items; it is not a connected
generative AI model or a medical advisor. If a newer test awaits scoring, Neo
can say so.

### 6. Medication schedule

The **Medications** area can add, edit, deactivate, and display medication
entries. A medication can have a name, dose, optional instructions, start/end
dates, and a daily, weekly, or as-needed schedule.

Users can log a scheduled dose as taken or skipped and view its intake history.
Reminders are optional. Android may delay them because of battery settings;
Android 13 and later asks for notification permission if reminders are enabled.
For a caregiver or doctor, adding/editing medication schedules and logging
doses are available only when the patient grants medication-management access.

### 7. Calendar and agenda

The calendar shows a month grid with distinct markers for doses logged as
taken and completed assessments. Users can move between months or choose a
date. Selecting a day shows scheduled medication doses, taken/skipped intake
logs, and completed assessments (including completed tests awaiting review).
Assessment events open their record when the viewer has review permission.

### 8. Appearance and color

Settings offers **Follow system**, **Light**, or **Dark** appearance and
Violet, Ocean, Rose, Forest, Amber, Slate, or custom color themes. The custom
color dialog supports hue, saturation, brightness, and a six-digit hex value.
The spiral previews theme changes.

### 9. Local demo accounts and access

The sign-in screen provides three seeded demo accounts:

| Role | Email | Password |
|---|---|---|
| Patient | `patient@gmail.com` | `patient` |
| Caregiver | `caregiver@gmail.com` | `caregiver` |
| Doctor | `doctor@gmail.com` | `doctor` |

These are initial demo credentials; email and password can be changed from
**Menu → Account settings**.

Users can also register a local account with one of those roles. Password
reset is a UI concept only and does not send an email. The patient can give
each contact separate permissions or apply the same choices to all contacts
currently listed. Newly registered contacts receive no access by default.
Permissions are:

- **View data**: medication information, assessment progress/history, calendar,
  and reports.
- **Manage medications**: add/edit/deactivate schedules and log doses.
- **Complete assessments**: start assessments and enter responses.
- **Review assessments**: mark and save scores for completed assessments.

Management rights require view access, can be revoked, and are checked when the
corresponding action is opened and saved. Granting access does not make these
local accounts or records secure or available on another device.

### 10. Chats and notifications

Users can open local direct and group conversations from **Chats**. Messages
and notifications are stored on this device and are not delivered over a
network. Messaging does not grant health-data access.

### 11. Menu and account settings

The **Menu** provides shortcuts to Home, medications, the care calendar,
progress history, and assessment reports. It also links to patient access
controls, local email/password changes, and the existing appearance and color
settings. Email/password changes apply only to the local demo account; no
verification or reset email is sent.

## Planned / not integrated

These are gaps identified by the project documentation, not features that are
available in the current app:

- **Speech transcription**: voice capture and a local Whisper model are not
  integrated. Assessment responses are currently typed by the user or
  recorded as examiner notes.
- **APK voice UI**: the assessment shows disabled voice controls on spoken
  steps only. They are presentation-only and do not activate audio features.
- **Trained ML inference**: no trained assessment-scoring model is used in the
  app. A reviewer awards marks manually. Model training and inference remain
  separate work.
- **Model-backed Neo**: Neo currently uses the local rule-based baseline;
  a trained assistant/model is not connected.
- **Production accounts and sharing**: the current account, access, and
  messaging flows are an on-device UI demo. There is no server-side identity,
  secure cross-device sharing, email delivery, or real-time messaging.
- **Verified care directory**: there is no in-app clinic directory. The current
  care search hands a generic query to an external map app after confirmation.

Any future implementation should be reviewed for privacy, clinical scope, and
human oversight before it is represented as an active capability.

## Data and safety notes

- Demo accounts, access choices, messages, assessment history, medication
  schedules, and intake logs are stored locally on this device.
- The access controls are for demonstrating the workflow, not a secure
  authorization service.
- External map searches are user-confirmed and contain only a generic search
  phrase.
- Neurolingua is a pre-screening practice prototype, not a diagnosis or
  substitute for professional care.

## Research reference: what the current Android app implements

This section describes the app build in this repository, rather than the
broader research plan. It can be used as a factual checklist when revising the
thesis.

### Implemented assessment and scoring

The guided assessment has 24 prompts with 30 possible points:

| Section | Prompts | Maximum points |
|---|---:|---:|
| Time orientation | 5 | 5 |
| Place orientation | 5 | 5 |
| Registration | 1 | 3 |
| Attention (serial subtraction) | 5 | 5 |
| Delayed recall | 1 | 3 |
| Object naming | 2 | 2 |
| Repetition | 1 | 1 |
| Three-step command | 1 | 3 |
| Reading | 1 | 1 |
| Writing | 1 | 1 |
| Drawing | 1 | 1 |
| **Total** | **24** | **30** |

The app presents prompts and scoring references, stores typed answers or
examiner observations, and lets a human reviewer assign each item's mark up
to its maximum. The displayed total is the sum of those saved marks. The app
does not automatically judge answers, generate a clinical interpretation,
classify risk, or diagnose a condition. Place-orientation and season criteria
are guidance for the examiner to verify; they are not automatically resolved
from the user's location.

The implemented prompts and interface are English-only. The spoken-step
controls and language selector are disabled presentation elements, not voice
capture, playback, speech recognition, or translation.

### Other implemented modules

- **Patient and care-team flows:** patient, caregiver, and doctor demo roles;
  patient-controlled view and action permissions; role-specific dashboards.
  The progress/risk screen lists past scored results and does not calculate a
  risk category or prediction.
- **Medication tracking:** locally saved medication name, dose, instructions,
  dates, daily/weekly/as-needed recurrence, active state, and taken/skipped
  intake history. Optional reminders use Android notifications and local
  alarms.
- **Calendar:** month view with markers for doses recorded as taken and
  completed assessments. A selected date shows scheduled doses, intake
  records, and completed assessments, including ones awaiting human review.
- **Reports:** PDF export and Android print integration for scored assessment
  records. Pending and active assessments are not scored reports.
- **Communication:** local direct and group chat screens, plus local
  notifications. These are stored on the device and are not delivered to
  other devices.
- **Neo:** a local rule-based helper that looks up the latest saved score and
  missed items. It does not call a generative model and is not a medical
  advisor.
- **Appearance:** system/light/dark modes and preset or custom color themes.
- **Care search:** after confirmation, opens an external map app with a
  generic clinic-search phrase; Neurolingua does not supply an in-app verified
  directory.

### Implementation and data boundary

The Android client is implemented in Java. Assessment sessions and medication
records use local SQLite databases; demo accounts, local access settings,
messages, and notifications use on-device preferences. Caregiver/doctor
accounts do not receive data through a server: the role and consent workflows
are demonstrations on the same installation. Email changes, password reset,
and password changes are not connected to email delivery or a production
identity service.

The app uses Java 17, has application ID `app.neurolingua.mobile`, and is
currently versioned as 0.1.3 (version code 4). It compiles and targets Android
API 36 and declares Android API 26 as its minimum. Medication reminders
require notification permission on Android 13 and later. The app has no
integrated speech-recognition, trained scoring, or Explainable-AI (XAI)
inference component.

### Thesis scope and future development

For the current implementation, describe Neurolingua as a local Android
prototype for manually entered guided cognitive pre-screening and basic
post-care tracking. Do not describe the current app as bilingual, voice
enabled, automatically scored, explainable-AI powered, cloud synchronized, or
clinically diagnostic.

Explainable AI (XAI) is future development, not a feature of this build.
Likewise, speech capture/transcription, model-based response scoring,
production authentication and cross-device sharing, and a verified clinic
directory are not integrated. Any future model explanation or prediction
should be reported separately from the features implemented and tested in the
current app.
