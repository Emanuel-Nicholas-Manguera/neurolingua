# Neurolingua

Neurolingua is an Android thesis app for developing a guided cognitive pre-screening workflow. The guided assessment now has 24 spoken and examiner-observed steps worth up to 30 points. It is a practice prototype, not a diagnosis.

## App guide and storyboard

- [App walkthrough](docs/APP_WALKTHROUGH.md): current features, assessment flow, data handling, and work that is not integrated yet.
- The walkthrough's research reference section summarizes the implemented app scope separately from future thesis development.
- [Visual app storyboard](docs/APP_STORYBOARD.html): illustrative screen mockups for the main app journeys. It is not a set of live-device screenshots; future concepts are labeled separately.

## Try the app

Neurolingua now asks which assessment mode to use when starting a new test:
**Self-Administered (Auto-Scored)** for a patient completing the 24-step workflow alone,
or **Caregiver / Examiner Assisted** to preserve the existing reviewer-marking workflow.
Self-administered sessions first confirm a Philippine location, then deterministically score
answers in Java and record the result directly in SQLite. Spoken items support offline Filipino, English, and Taglish transcription with the epoch-100 E-Branchformer (CTC prefix beam 24, token shortlist 8, equal-weight attention rescoring). Tap **Speak answer**, then **Done speaking**. Review the transcript and suggested score, edit or record again, then confirm. The scoring rules run locally.

1. Open **Start Test** on Home. Enter an answer or examiner note, review it, and move through the 24 assessment steps. Returning Home offers **Resume test** for an unfinished session.
2. After **Finish test**, return Home and open **Review answers**. Award points using each item's scoring reference; multi-point tasks allow partial credit. **Save score** becomes available when every item has been marked.
3. Tap the last scored record to see its per-question marks. Open **Ask Neo** with the Earpiece button at the bottom right of Home. Tap a suggested question or type a message about your last score, missed questions or incorrect-answer count. Tap **Suggested questions** again for a follow-up. Neo also tells you if a newer test is waiting for review.
4. Home now includes a **Care overview** with active medication, scheduled-dose, and scored-check-in counts. **Open calendar** opens a month grid marked for medication taken and completed assessments; selecting a day shows its agenda. **Medications** lets you add and track daily, weekly, or as-needed medicines. Scheduled reminders are opt-in; Android can delay them because of battery settings. Android 13 and later asks for notification permission when you enable them.
5. From **Assessment history** or a scored record, choose **Export PDF** to save a report through Android's document picker, or **Print** to use an installed print service. Reports include only scored assessments.
6. **Search nearby care in a map app** asks before handing a generic search to an app you choose. Neurolingua does not send assessment or medication data. The app does not yet provide an in-app verified clinic directory.
7. Open the gear on Home. Under **Appearance**, choose **Follow system** (the default), **Light**, or **Dark**. Under **Color theme**, choose a preset or open **Custom color**. Adjust hue, saturation and brightness, or enter a six-digit hex color. The spiral previews your edits. Tap **Use color** to apply it across the app. Both appearances use your saved color, and switching to a preset keeps it available for later.

## Local role demo

Sign in with one of these on-device demo accounts:

| Role | Email | Password |
|---|---|---|
| Patient | `patient@gmail.com` | `patient` |
| Caregiver | `caregiver@gmail.com` | `caregiver` |
| Doctor | `doctor@gmail.com` | `doctor` |

These are initial demo credentials; each account can change its email or
password in **Menu → Account settings**.

You can also register a local demo account as a patient, caregiver, or doctor.
Password reset is presentation-only and sends no email. From **People**, the
patient can configure each contact separately or apply the same permissions to
all currently listed contacts. New contacts start with no access. Viewing
health data and managing it are separate grants: medication schedules/logs,
assessment completion, and assessment scoring each have their own permission.
Both caregivers and doctors can perform granted management actions.

The **Menu** includes Home, medication management, the monthly care calendar,
progress history, reports, account email/password changes, and appearance/color
settings. Calendar markers identify days with a dose logged as taken and days
with a completed assessment; selecting a day opens its agenda. **Chats**
supports local direct and group conversations, but messages are not delivered
over a network. Email and password changes update only the local demo account.

Accounts, access choices, messages, medication schedules, intake logs, and
assessment history are stored on this device. These features are for UI
demonstration only: there is no Firebase/server authentication, email delivery,
or real-time messaging, and this is not a production medical-data service.
Microphone recordings remain in memory during transcription. The assessment stores the transcript locally.

## Future speech, AI, and explainability

The app accepts spoken and typed answers. Assessment answers and examiner notes are stored in the app's local SQLite database. New installs open to the local demo sign-in; notification permission is requested only if you opt into medication reminders.

- [AssessmentStore](app/src/main/java/app/neurolingua/mobile/AssessmentStore.java) saves assessment steps, scoring references, input source, entered answers, and reviewer marks. The current review is examiner-entered; it does not use a trained scoring model.
- [RecordAssistant](app/src/main/java/app/neurolingua/mobile/RecordAssistant.java) implements the local question-and-answer baseline used by Neo. The saved item marks supply the facts for the assistant. Training and model inference are separate work.
- The [assessment protocol](app/src/main/java/app/neurolingua/mobile/AssessmentProtocol.java) defines 24 steps and 30 possible marks. Place-orientation references ask the examiner to verify the actual assessment location; the app does not use a fixed sample city or automatically check location. Examiner tasks and partial-credit criteria are reviewed manually.
- The [exam spiral](app/src/main/java/app/neurolingua/mobile/ExamSpiralView.java) remains a visual animation; it is not a voice transcriber. A local Whisper model is not yet integrated into this build.
- Explainable AI (XAI), model-generated explanations, and model-based scoring are not implemented in the Android app; they are future development only.

## Run on Android

Open the repository root in Android Studio, sync the Gradle project, select a device, and run the `app` configuration. The app supports Android 8.0 and later. Building requires JDK 17 or 21, Android SDK Platform 36 and Build Tools 35.0.0.

From PowerShell, with the Android SDK configured and a USB-debugging device authorized:

```powershell
.\gradlew.bat :app:installDebug
adb shell am start -n app.neurolingua.mobile/.MainActivity
```

The instrumentation suite also covers assessment history, local medication and intake persistence, reminder date calculation, and PDF generation. The tests compile as part of the build; run them on a connected test phone with the following commands:

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
adb -d install -r app/build/outputs/apk/debug/app-debug.apk
adb -d install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -d shell am instrument -w app.neurolingua.mobile.test/androidx.test.runner.AndroidJUnitRunner
```

## Local phone preview

The browser preview is a separate UI simulation; it does not run the Android app or share its database. It uses browser local storage for its sample assessment and settings.

Requires Node.js. From the repository root, start the local-only server:

```powershell
node preview\server.js
```

Then open `http://localhost:4173`. Use **Reset preview data** to clear the browser simulation and start over.
