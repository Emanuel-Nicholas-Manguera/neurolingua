"""Drive synthetic microphone tests with the laptop speaker, using the physical QA Samsung."""
import argparse
import base64
import io
import re
import subprocess
import threading
import uuid
import wave
import winsound
from pathlib import Path

QA = "app.neurolingua.mobile.qa"
RUNNER = QA + ".test/androidx.test.runner.AndroidJUnitRunner"
ALLOWED = {"en_start","en_history","en_tuesday","en_year","en_probe","fil_start","fil_tuesday","fil_monday",
           "fil_alt","fil_negation","fil_month","fil_history","mix_start","mix_tuesday","mix_history","mix_year"}

def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("--class", dest="classes", required=True)
    args.add_argument("--pass", dest="stage", choices=("1","3"), default="1")
    args.add_argument("--out", type=Path, required=True)
    args.add_argument("--run-id", help="Share the synthetic test ID with an independent output recorder")
    args.add_argument("--synthetic-capture-dir", type=Path,
                      help="Existing empty temporary directory for the isolated fixed-phrase comparison")
    args.add_argument("--output-lead-ms", type=int, default=600,
                      help="Open the same Windows output before speech starts (0-1000 ms, default 600)")
    config = args.parse_args()
    capture_dir = config.synthetic_capture_dir
    if capture_dir is not None:
        if config.classes != "app.neurolingua.mobile.SyntheticMicrophoneComparisonTest#collectFixedPhrases":
            args.error("Synthetic export is limited to the fixed-phrase comparison test")
        if not capture_dir.is_dir() or any(capture_dir.iterdir()):
            args.error("Supply an empty temporary directory")
    if not 0 <= config.output_lead_ms <= 1000:
        args.error("--output-lead-ms must be between 0 and 1000")
    capture_run = config.run_id or uuid.uuid4().hex
    if not re.fullmatch(r"[0-9a-f]{32}", capture_run):
        args.error("Invalid synthetic run ID")
    fixtures = {}
    selected = {"en_break", "en_year"} if config.classes.endswith("FullExamVoiceTest#spokenYearAndPause") else ALLOWED
    for name in sorted(selected):
        if name == "en_break":
            raw = (Path(__file__).parent / "fixtures" / "en_break.wav").read_bytes()
            subprocess.run(["adb", "-d", "shell", "-T", "run-as", QA, "sh", "-c",
                            "'base64 -d > files/voice-fixtures/en_break.wav'"], input=base64.b64encode(raw), check=True)
        else:
            raw = subprocess.check_output(["adb","-d","exec-out","run-as",QA,"cat","files/voice-fixtures/" + name + ".wav"])
        with wave.open(io.BytesIO(raw)) as sound:
            if sound.getnframes() < 1000: raise ValueError("Incomplete synthetic fixture " + name)
            if config.output_lead_ms:
                fmt = sound.getparams()
                prefix_frames = fmt.framerate * config.output_lead_ms // 1000
                samples = sound.readframes(fmt.nframes)
                stream = io.BytesIO()
                with wave.open(stream, "wb") as padded:
                    padded.setparams(fmt)
                    padded.writeframes(bytes(prefix_frames * fmt.nchannels * fmt.sampwidth) + samples)
                raw = stream.getvalue()
        fixtures[name] = raw
    log = subprocess.Popen(["adb","-d","logcat","-T","1","-s","MariaQA:I","*:S"],
                           stdout=subprocess.PIPE, encoding="utf-8", errors="replace")
    events = []
    errors = []
    markers = []
    def speaker():
        for line in log.stdout:
            take = re.search(r"SYNTHETIC_TAKE (\w+) run=([0-9a-f]{32}) samples=(\d+)\b", line)
            if take and capture_dir is not None and take[2] == capture_run and take[1] in ALLOWED:
                name = take[1]
                remote = f"cache/qa-precision-{capture_run}-{name}.pcm"
                try:
                    pcm = subprocess.check_output(["adb","-d","exec-out","run-as",QA,"cat",remote], timeout=5)
                    if not 8000 <= len(pcm) <= 256000 or len(pcm) != 2 * int(take[3]):
                        raise ValueError("Invalid synthetic capture length")
                    with wave.open(str(capture_dir / (name + ".wav")), "wb") as target:
                        target.setparams((1, 2, 16000, 0, "NONE", "not compressed"))
                        target.writeframes(pcm)
                    subprocess.run(["adb","-d","shell","run-as",QA,"rm","-f",remote], check=True,
                                   capture_output=True, timeout=5)
                except (OSError, ValueError, subprocess.SubprocessError) as exc:
                    errors.append(f"{name}: {type(exc).__name__}")
                continue
            match = re.search(r"EXTERNAL_FIXTURE (\w+) run=([0-9a-f]{32}) seq=(\d+)\b", line)
            if not match or match[2] != capture_run or match[1] not in fixtures:
                continue
            name = match[1]
            try:
                # Use the current Windows default each time a clip starts.
                winsound.PlaySound(fixtures[name], winsound.SND_MEMORY | winsound.SND_NODEFAULT)
                marker = f"cache/maria-playback-{capture_run}-{match[3]}"
                markers.append(marker)
                subprocess.run(["adb", "-d", "shell", "run-as", QA, "touch", marker],
                               check=True, capture_output=True, timeout=5)
                events.append(name)
            except (OSError, RuntimeError, ValueError, subprocess.SubprocessError) as exc:
                errors.append(f"{name}: {type(exc).__name__}")
    thread = threading.Thread(target=speaker, daemon=True)
    thread.start()
    try:
        export = ["-e", "collectSynthetic", "true"] if capture_dir is not None else []
        run = subprocess.run(["adb","-d","shell","am","instrument","-w",*export,"-e","physical","true","-e","external","true",
                              "-e","externalRun",capture_run,"-e","pass",config.stage,"-e","class",config.classes,RUNNER],
                             capture_output=True,encoding="utf-8",errors="replace",timeout=420)
    finally:
        log.terminate()
        log.wait(timeout=8)
        thread.join(timeout=5)
        if markers:
            subprocess.run(["adb", "-d", "shell", "run-as", QA, "rm", "-f", *markers],
                           capture_output=True, timeout=8)
    config.out.parent.mkdir(parents=True,exist_ok=True)
    result = "Laptop speaker fixtures: " + ", ".join(events) + "\n"
    if errors:
        result += "Playback errors: " + ", ".join(errors) + "\n"
    result += run.stdout + run.stderr
    config.out.write_text(result,encoding="utf-8")
    print(result)
    return int(not events or bool(errors) or run.returncode != 0 or "FAILURES!!!" in result or "OK (" not in result)

if __name__ == "__main__":
    raise SystemExit(main())
