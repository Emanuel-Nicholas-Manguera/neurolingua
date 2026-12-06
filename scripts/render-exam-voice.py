"""Render the assessment's fixed bilingual cues on the laptop from ExamProtocol.java."""
import argparse
import pathlib
import re
import subprocess
import tempfile
import wave

root = pathlib.Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument("--runtime", required=True, type=pathlib.Path)
parser.add_argument("--models", required=True, type=pathlib.Path)
parser.add_argument("--language", choices=["en", "fil", "both"], default="both")
parser.add_argument("--gpu-layers", type=int, help="Number of language-model layers to offload")
parser.add_argument("--reverse", action="store_true", help="Render later tasks first")
parser.add_argument("--output", type=pathlib.Path, default=root / "app/src/main/assets/maria")
parser.add_argument("--seed", type=int, help="Override the reviewed cue seed")
parser.add_argument("--cue", action="append", help="Render only these cue names")
args = parser.parse_args()
protocol = (root / "app/src/main/java/app/neurolingua/mobile/ExamProtocol.java").read_text(encoding="utf-8")
cues = re.findall(r'^\s+([A-Z]+)\("([^"]+)", "([^"]+)"\)[,;]', protocol, re.MULTILINE)
assert len(cues) >= 20
dest = args.output
dest.mkdir(parents=True, exist_ok=True)
priority = ["WELCOME", "CHECK", "PAUSE", "HANDOFF", "FINISH", "HELP"]
cues.sort(key=lambda cue: priority.index(cue[0]) if cue[0] in priority else len(priority))
if args.reverse:
    cues.reverse()
extra = [] if args.gpu_layers is None else ["--n-gpu-layers", str(args.gpu_layers)]
with tempfile.TemporaryDirectory(dir=args.models) as tmp:
    for key, english, filipino in cues:
        for lang, phrase in (("en", english), ("fil", filipino)):
            if args.language not in ("both", lang) or (args.cue and key not in args.cue):
                continue
            path = dest / f"{lang}_{key.lower()}.mp3"
            if path.is_file():
                continue
            seed = args.seed if args.seed is not None else (64 if (lang, key) == ("fil", "RECALL") else 42)
            print(f"Rendering {path.name}", flush=True)
            wav = pathlib.Path(tmp) / "speech.wav"
            log = args.models / ("last-render-vulkan.log" if args.gpu_layers is not None else "last-render.log")
            with log.open("w", encoding="utf-8") as stream:
                subprocess.run([str(args.runtime.resolve()), *extra, "-t", phrase, "-r", str(args.models/"voice-reference.wav"),
                                "--cfg", "2.0", "--seed", str(seed), "--steps", "145", "-o", str(wav),
                                str(args.models/"voice-language.gguf"), str(args.models/"voice-acoustic.gguf")],
                               check=True, stdout=stream, stderr=subprocess.STDOUT)
            with wave.open(str(wav), "rb") as sound:
                duration = sound.getnframes() / sound.getframerate()
                if duration < 0.65 or duration > 18:
                    raise ValueError(f"Unexpected duration for {key}: {duration}")
            encoded = pathlib.Path(tmp) / "speech.mp3"
            subprocess.run(["ffmpeg", "-nostdin", "-loglevel", "error", "-y", "-i", str(wav),
                            "-af", "loudnorm=I=-20:TP=-2:LRA=7", "-ar", "24000", "-ac", "1", "-b:a", "64k",
                            str(encoded)], check=True)
            path.write_bytes(encoded.read_bytes())
