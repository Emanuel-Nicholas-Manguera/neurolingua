# Neurolingua

Neurolingua is an Android thesis app for developing a guided cognitive pre-screening workflow. New visits use the examiner-guided 30-point research workflow. Existing three-point orientation visits keep their original questions, marks and denominator.

## Try the app

1. Tap **Start Test** to open the first question of the 30-point Philippine research adaptation. **Visit options** on Home saves the guidance language, attention task and who gives the instructions. An earlier unfinished visit can be resumed or parked while you try the new form.
2. The participant completes 16 spoken turns worth 24 points. After each utterance they can check the transcript. The examiner can correct a transcription error. A request for a break or help opens a separate interaction. **Resume test** reopens the current task. Registration keeps the first response and records later learning trials separately. Either calculation or spelling contributes five attention points.
3. At handoff the examiner uses the form, physical objects, written card, paper and copying figure. They enter six observations across four tasks. On Home, **Review answers** opens the visit. Use **Apply available suggestions** or mark items individually. **Save score** requires all 30 marks. A task that could not be assessed remains incomplete. An explicitly observed no-answer can receive zero.
4. Tap the last scored record to see its per-question marks. Open **Ask Maria** with the Earpiece button at the bottom right of Home. Tap a suggested question or type a message about your last score, missed questions or incorrect-answer count. Tap **Suggested questions** again for a follow-up. Maria also tells you if a newer test is waiting for review.
5. Open the gear on Home. Under **Appearance**, choose **Follow system** (the default), **Light**, or **Dark**. Under **Color theme**, choose a preset or open **Custom color**. Adjust hue, saturation and brightness, or enter a six-digit hex color. The spiral previews your edits. Tap **Use color** to apply it across the app. Both appearances use your saved color, and switching to a preset keeps it available for later.

## Philippine orientation

The ten orientation questions use the phone clock in Philippine time and a foreground location fix taken at the start of the visit. The day-part key is midnight/after midnight from 00:00, morning from 05:00, afternoon from 12:00 and evening from 18:00. The place items ask for country, region, city, congressional district and current place. The bundled boundaries cover Philippine cities and municipalities and the congressional districts of Manila and Parañaque. The app recognizes the mapped footprints of Intramuros and SM City Manila, and can use a nearby named public venue from the Android geocoder if the fix is precise. A missing reference leaves the answer for examiner review. The visit stores names and the date without storing coordinates. The [reference form](https://www.maaetc.org/files/attachment/attachment/8726/Mini_Mental_Status_Exam-boxes.pdf) supplies the remaining tasks. The localized questions are research adaptations.

## Maria on the shared Wi-Fi

In **Ask Maria** or a practice assessment, choose English, Filipino, Taglish or Automatic, then tap **Speak** and allow the microphone. Review and correct the transcript before sending it or advancing. The full assessment plays locally rendered English and Filipino VoxCPM2/QnVoice cues from the APK. The phone’s offline Android voice handles free-form app help and fallback playback. **Listen after Maria finishes speaking** enables hands-free turns while the app is open. Typed input and the text on screen remain available.

When a new recording differs from an existing draft, compare the two and choose **Keep draft** or **Use new recording**.

After tapping **Speak**, you can pause to think or correct yourself. Tap **Finish recording** when ready. Each recording is limited to 25 seconds. A turn that Maria opens in hands-free mode ends after six quiet seconds following speech or eight seconds without a first word.

During assessment review, **Replay my answer** plays your original microphone recording. You can listen, edit the draft, and then confirm. Keeping the existing draft after a second take also keeps its recording. The phone erases these samples when you move to the next item, leave the assessment, or put the app in the background. A resumed draft retains its text.

Multilingual whisper.cpp transcribes temporary microphone audio on the phone. The paired app sends the question or confirmed item text to the laptop over HTTPS. Local Ollama runs `qwen3.5:2b`. For help it classifies the request, then the app supplies approved instructions or reads the latest finalized result from private SQLite. For weekday, month and year the laptop can interpret a confirmed response that needs normalization. The phone compares it with the saved visit reference. For other spoken items, conservative on-device comparisons propose supported marks. Extra words in recall, ambiguous corrections and uncertain references need examiner judgment. The examiner makes the final decision. Original voice samples are temporary. The visit stores the confirmed transcript, references, suggestion, examiner marks, form, learning trials and chosen attention method.

### Assessment voice and forms

The APK includes the short cue recordings. To regenerate them locally, run `python scripts/render-exam-voice.py --runtime <voxcpm2-cli.exe> --models <QnVoice-directory>`. The directory must contain the two GGUF files and the synthetic reference WAV. FFmpeg encodes the clips. The approved audition and the generated prompts use the same reference. [Pinned voice and weights](https://huggingface.co/CholoAsis/qnvoice-filipino-voxcpm2-gguf/tree/87f3d9dffcea97c195755a171da6802bc841ecfc) · [O. P. Asis (2026), *Offline Filipino Speech on iOS with Quantized VoxCPM2*](https://doi.org/10.5281/zenodo.24022272)

The two supplied English forms guide point allocation and the facility/home variants. The app uses original bilingual navigation and research prompts. For a standardized administration, select examiner-read delivery and use the authorized version’s own materials. Public electronic use and language adaptation require publisher permission. The prototype has been exercised with synthetic data. Clinical validation and review of the Filipino administration remain open. [PAR permissions](https://www.parinc.com/docs/default-source/forms/par_permission_req_form_distributed.pdf)

## Run on Android

Use JDK 17 or 21, Android SDK Platform 36, Build Tools 35.0.0, NDK 28.2.13676358 and CMake 3.22.1. The following PowerShell commands target the arm64 Samsung. Run them from the repository root.

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\scripts\prepare-voice.ps1
.\gradlew.bat :app:assembleDebug -PmariaAbis=arm64-v8a
adb -d install -r app/build/outputs/apk/debug/app-debug.apk
```

### Test the thesis-trained Part 1 recognizer

The **Neurolingua Part 1** build has its own application ID, `app.neurolingua.mobile.part1`. It runs the 1,024-unit epoch-89 recognizer directly on the phone. Open an assessment and record an answer to review the draft. The examiner can replay or edit it before confirming. The Part 1 model handles speech transcription. Maria's existing help and scoring flows retain their own roles.

Export the frozen weights, word graph and vocabulary with `export_part1_asr.py` in the speech-training workspace. The default bundle directory is `D:/Neurolingua/models/part1-tdnn-1024-e089`. To build with another copy, set `-PmariaPart1Model` to the bundle directory.

```powershell
.\gradlew.bat :app:assembleDebug -PmariaPart1=true -PmariaAbis=arm64-v8a
adb -d install -r app/build/outputs/apk/debug/app-debug.apk
```

Run `ollama list` and check for `qwen3.5:2b`. Keep Ollama on loopback. Use the laptop and phone addresses assigned on your shared LAN. These example addresses were used during pilot setup. The firewall command needs an administrator PowerShell and restricts inbound access to this phone, port, local address and Python executable.

```powershell
python server/pilot.py setup --ip 192.168.0.224
.\scripts\allow-pilot-phone.ps1 -LaptopIP 192.168.0.224 -PhoneIP 192.168.0.114 -PythonExe (Get-Command python.exe).Source
python server/pilot.py pair
python server/pilot.py serve
```

Keep the server window open while using Maria. Press **Ctrl+C** there to stop. To reconnect on the same addresses, start Ollama and run the last command again. Android verifies the laptop certificate and sends a private pairing token. USB is used once to install or pair the debug build. Keep `D:\Neurolingua\maria-server` private. If the phone address changes, update the firewall rule. If the laptop address changes, run setup with the new address and a new private `--state` folder, then use the same folder for `pair` and `serve` and update the rule.

You can also manage the background pilot with `.\scripts\maria-service.ps1 -Action Status`, `-Action Start` or `-Action Stop`. It verifies the process owning the configured address before stopping it.

Use `-PmariaQa` to build a separate QA app and test APK. Install them with `adb -d install -r`. The test runner is `app.neurolingua.mobile.qa.test/androidx.test.runner.AndroidJUnitRunner`. Pair the QA package with `python server/pilot.py pair --package app.neurolingua.mobile.qa` before running `.\scripts\run-pilot-qa.ps1 -Phase Baseline`. The script temporarily sets the QA pairing aside for the offline checks and restores it for the Wi-Fi tests. The standard physical suites use `-e physical true` and synthetic records and audio in the QA app's private storage.

The functional and regression QA summaries include `unedited-speech`. This checks the original microphone drafts against the spoken fixtures before anyone corrects or types an answer. To inspect a saved run without playing audio, run `.\scripts\measure-pilot-speech.ps1 -Phase Regression -DeviceLog D:\Neurolingua\voice\qa\Regression-device.log`.

For the side-by-side test, place the Samsung near the connected speaker and laptop microphone. `-UseWindowsSpeaker` sends the synthetic patient speech to the current Windows output at its existing level. The test opens that output 600 ms before the speech starts and waits for playback to finish. `-WindowsMicrophone` selects the input that checks the Samsung’s spoken replies. `-PhoneVolume` uses Samsung media steps and the runner restores the previous level after each pass.

```powershell
$qaAudio = @{
    UseWindowsSpeaker = $true
    WindowsMicrophone = 'Microphone Array (Realtek(R) Audio)'
    PhoneVolume = 15
    Evidence = 'D:\Neurolingua\voice\qa\side-by-side'
}
.\scripts\run-pilot-qa.ps1 -Phase Baseline @qaAudio
.\scripts\run-pilot-qa.ps1 -Phase Functional @qaAudio
.\scripts\run-pilot-qa.ps1 -Phase Recovery @qaAudio
.\scripts\run-pilot-qa.ps1 -Phase Regression @qaAudio
```

Both full visits speak the weekday, month and year. The device log records the first draft of each item and any correction separately. Spoken Ask Maria tests send the original microphone draft in each language and check the approved reply. The regression also checks the two-day alternative and the negative answer through the microphone. Each final mark requires an examiner action.
