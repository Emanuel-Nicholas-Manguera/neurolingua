"""Check synthetic phone speaker output with the physical Windows microphone. Keep PCM in RAM."""
import argparse
import concurrent.futures
import json
import re
import subprocess
import sys
import threading
import uuid
from contextlib import contextmanager
from pathlib import Path
import numpy as np

QA = "app.neurolingua.mobile.qa"
SHORT_NAMES = ("en_probe", "fil_tuesday", "mix_tuesday")
APPROVED_NAMES = ("approved_en", "approved_fil", "approved_mix")


def spectrum(signal):
    frames = np.lib.stride_tricks.sliding_window_view(signal, 400)[::160]
    power = np.abs(np.fft.rfft(frames * np.hanning(400), axis=1)) ** 2
    edges = np.geomspace(6, 140, 23).astype(int)
    return np.stack([np.log(np.maximum(power[:,a:max(a+1,b)].mean(axis=1), 1e-9))
                     for a,b in zip(edges,edges[1:])],axis=1)


def reference(name):
    raw = subprocess.check_output(["adb","-d","exec-out","run-as",QA,"cat","files/voice-fixtures/"+name+".wav"])
    converted = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-i", "pipe:0", "-ac", "1",
                                "-ar", "16000", "-f", "s16le", "pipe:1"],
                               input=raw, capture_output=True, check=True, timeout=15)
    sample = np.frombuffer(converted.stdout, dtype="<i2").astype(float) / 32768
    strong=np.flatnonzero(np.abs(sample)>np.max(np.abs(sample))*.04)
    if not len(strong):
        raise ValueError("Silent reference for " + name)
    return spectrum(sample[max(0,strong[0]-320):min(len(sample),strong[-1]+321)]), len(sample) / 16000


def locate(template, capture):
    template=template-template.mean(axis=0)
    length=len(template)
    energy=np.linalg.norm(template)
    best, position = 0., 0
    for start in range(0,len(capture)-length+1):
        piece=capture[start:start+length]
        piece=piece-piece.mean(axis=0)
        score = float(np.sum(template*piece)/(energy*np.linalg.norm(piece)+1e-9))
        if score > best:
            best, position = score, start
    return round(best,3), position


def similarity(template, capture):
    return locate(template, capture)[0]


def verify_answer(config):
    # The laptop has finished emitting all fixtures before Android signals this replay.
    names = ("fil_tuesday", "fil_negation", "fil_alt", "en_probe")
    refs = {name: reference(name)[0] for name in names}
    run = uuid.uuid4().hex
    log = subprocess.Popen(["adb","-d","logcat","-T","1","-s","MariaQA:I","*:S"],
                           stdout=subprocess.PIPE, encoding="utf-8", errors="replace")
    capture = []
    with concurrent.futures.ThreadPoolExecutor(max_workers=1) as work:
        def listen():
            for line in log.stdout:
                if "ANSWER_REPLAY run=" + run in line:
                    capture.append(work.submit(record, config.microphone, 15))
                    break
        listener = threading.Thread(target=listen, daemon=True)
        listener.start()
        try:
            journey = config.out.with_suffix(".txt")
            device = subprocess.run([sys.executable, str(Path(__file__).with_name("acoustic-qa.py")),
                "--class", "app.neurolingua.mobile.PilotJourneyTest#pausedWeekdayCorrectionReachesTheExaminer",
                "--pass", "3", "--run-id", run, "--out", str(journey)], capture_output=True, text=True, timeout=150)
        finally:
            log.terminate()
            log.wait(timeout=8)
            listener.join(timeout=5)
        report = {"method":"physical laptop microphone during Samsung replay of the original answer",
                  "journeyPassed":device.returncode == 0, "samples":{}}
        if capture:
            spectrum_data, report["peak"] = capture[0].result()
            placements = []
            for name in names[:2]:
                score, start = locate(refs[name], spectrum_data)
                window = spectrum_data[max(0,start-18):start+len(refs[name])+18]
                competitor = max(similarity(refs[other], window) for other in names if other != name)
                report["samples"][name] = {"score":score,"startSeconds":round(start/100,2),
                    "bestOther":competitor,"passed":score>=.35 and score-competitor>=.08}
                placements.append((start,start+len(refs[name])))
            report["gapSeconds"] = round((placements[1][0]-placements[0][1])/100,2)
        report["passed"] = (report["journeyPassed"] and len(report["samples"])==2
                and all(row["passed"] for row in report["samples"].values()) and report.get("gapSeconds",0)>=2)
        config.out.write_text(json.dumps(report,indent=2),encoding="utf-8")
        print(json.dumps(report,indent=2))
        return int(not report["passed"])


def record(mic, seconds):
    cmd=["ffmpeg","-nostdin","-hide_banner","-loglevel","error","-f","dshow","-i","audio="+mic,
         "-t",str(seconds),"-ac","1","-ar","16000","-f","s16le","pipe:1"]
    proc=subprocess.run(cmd,capture_output=True,timeout=seconds+8,check=True)
    samples=np.frombuffer(proc.stdout,dtype="<i2").astype(float)/32768
    return spectrum(samples), round(float(np.max(np.abs(samples))),3)

@contextmanager
def phone_media(level):
    if level is None:
        yield
        return
    command = ["adb", "-d", "shell", "cmd", "media_session", "volume", "--stream", "3"]
    def get():
        result = subprocess.check_output(command + ["--get"], text=True, timeout=10)
        match = re.search(r"volume is (\d+) in range \[0\.\.(\d+)\]", result)
        if not match:
            raise RuntimeError("Samsung media volume unavailable")
        return int(match[1]), int(match[2])
    original, maximum = get()
    if not 0 <= level <= maximum:
        raise ValueError("Media volume outside the device range")
    try:
        subprocess.run(command + ["--set", str(level)], check=True, capture_output=True, timeout=10)
        if get()[0] != level:
            raise RuntimeError("Requested media volume did not take effect")
        yield
    finally:
        subprocess.run(command + ["--set", str(original)], check=True, capture_output=True, timeout=10)
        if get()[0] != original:
            raise RuntimeError("Could not restore Samsung media volume")


def main():
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--microphone",required=True)
    cli.add_argument("--out",required=True,type=Path)
    mode=cli.add_mutually_exclusive_group()
    mode.add_argument("--approved-replies", action="store_true", help="Check the full approved app replies")
    mode.add_argument("--answer-replay", action="store_true", help="Identify both clauses in a replayed synthetic answer")
    cli.add_argument("--phone-volume", type=int, help="Temporarily set the Samsung media volume in hardware steps")
    config=cli.parse_args()
    if config.answer_replay:
        with phone_media(config.phone_volume):
            return verify_answer(config)
    names = APPROVED_NAMES if config.approved_replies else SHORT_NAMES
    expected={name:reference(name) for name in names}
    results={}
    capture_run = uuid.uuid4().hex
    with phone_media(config.phone_volume), concurrent.futures.ThreadPoolExecutor(max_workers=1) as work:
        log=subprocess.Popen(["adb","-d","logcat","-T","1","-s","MariaQA:I","*:S"],
                             stdout=subprocess.PIPE,encoding="utf-8",errors="replace")
        def events():
            for line in log.stdout:
                match=re.search(r"EXTERNAL_CAPTURE (\w+) run=(\w+)",line)
                if match and match[2] == capture_run and match[1] in expected and match[1] not in results:
                    seconds = max(4.5, expected[match[1]][1] + 2.5)
                    results[match[1]]=work.submit(record,config.microphone,seconds)
        thread=threading.Thread(target=events,daemon=True)
        thread.start()
        try:
            device=subprocess.run(["adb","-d","shell","am","instrument","-w","-e","physical","true",
                "-e","externalOutput","true","-e","approvedOutput",str(config.approved_replies).lower(),
                "-e","captureRun",capture_run,"-e","class","app.neurolingua.mobile.PhysicalVoiceTest#playForIndependentLaptopMicrophone",
                QA+".test/androidx.test.runner.AndroidJUnitRunner"],capture_output=True,text=True,timeout=95)
        finally:
            log.terminate();log.wait(timeout=8);thread.join(timeout=4)
        report={"method":"bounded external laptop mic, time-aligned speech spectra; no raw recording saved",
                "device":device.stdout,"samples":{}}
        for name in names:
            if name not in results:
                report["samples"][name]={"passed":False,"error":"No phone playback cue"}
                continue
            try:
                spec,peak=results[name].result()
                scores={label:similarity(ref,spec) for label,(ref,_) in expected.items()}
                correct=scores[name]
                others=max(value for label,value in scores.items() if label!=name)
                report["samples"][name]={"scores":scores,"peak":peak,"passed":correct>=.35 and correct-others>=.08}
            except (OSError,ValueError,subprocess.SubprocessError) as exc:
                report["samples"][name]={"passed":False,"error":type(exc).__name__}
    config.out.write_text(json.dumps(report,indent=2),encoding="utf-8")
    print(json.dumps(report["samples"],indent=2))
    return int("OK (" not in device.stdout or not all(x["passed"] for x in report["samples"].values()))

if __name__=="__main__":
    raise SystemExit(main())
