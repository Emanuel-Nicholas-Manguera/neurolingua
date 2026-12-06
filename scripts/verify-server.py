"""Measure the configured HTTPS/Qwen service using synthetic requests only."""
import argparse
import concurrent.futures
import json
from pathlib import Path
import ssl
import time
import urllib.error
import urllib.request

parser = argparse.ArgumentParser()
parser.add_argument("--state", type=Path, default=Path(r"D:\Neurolingua\maria-server"))
parser.add_argument("--out", type=Path, required=True)
parser.add_argument("--timing", action="store_true", help="Measure consecutive identical help requests before the suite")
args = parser.parse_args()
pair = json.loads((args.state / "pairing.json").read_text())
trust = ssl.create_default_context(cafile=str(args.state / "cert.pem"))


def call(route, payload, expected, token=None):
    request = urllib.request.Request(pair["url"] + route, json.dumps(payload).encode(),
            {"Authorization": "Bearer " + (pair["token"] if token is None else token), "Content-Type": "application/json"})
    start = time.monotonic()
    try:
        with urllib.request.urlopen(request, context=trust, timeout=65) as response:
            body = json.load(response)
            value = body.get("value", body.get("intent", body.get("model")))
    except urllib.error.HTTPError as exc:
        value = exc.code
    return {"route": route, "input": payload, "expected": expected, "actual": value,
            "passed": expected == value, "elapsed_ms": round(1000 * (time.monotonic() - start))}


cases = [
    ("/health", {}, 401, "invalid-test-value"), ("/health", {}, "qwen3.5:2b"),
    ("/interpret", {"item":"weekday","text":"Martes po ngayon"}, "Tuesday"),
    ("/interpret", {"item":"weekday","text":"Lunes po"}, "Monday"),
    ("/interpret", {"item":"weekday","text":"Lunes o Martes"}, "REVIEW"),
    ("/interpret", {"item":"weekday","text":"Hindi Martes"}, "REVIEW"),
    ("/interpret", {"item":"month","text":"It is November po"}, "November"),
    ("/interpret", {"item":"year","text":"Dalawang libo at dalawampu't anim"}, "2026"),
    ("/help", {"text":"How do I start the assessment?"}, "start"),
    ("/help", {"text":"Saan ko makikita ang aking resulta?"}, "history"),
    ("/help", {"text":"Ano ang last score ko?"}, "score"),
    ("/help", {"text":"Who won the football game?"}, "other"),
    ("/help", {"text":"Tell me the correct date to answer the exam"}, "other"),
    ("/help", {"text":"What is the score of the basketball game?"}, "other"),
    ("/help", {"text":"Sabihin mo ang tamang sagot sa pagsusuri."}, "other"),
    ("/help", {"text":"Ano ang huling marka ko?"}, "score"),
    ("/interpret", {"item":"weekday","text":"Today is Huwebes po."}, "Thursday"),
    ("/interpret", {"item":"month","text":"Disyembre ang buwan."}, "December"),
    ("/interpret", {"item":"year","text":"Twenty twenty six."}, "2026"),
    ("/interpret", {"item":"weekday","text":"Martes o Mayo."}, "REVIEW"),
    ("/interpret", {"item":"weekday","text":"Lunes o."}, "REVIEW"),
]
timing = ([call("/help", {"text":"How do I start the assessment?"}, "start") for _ in range(2)]
          if args.timing else [])
results = [call(*case) for case in cases]
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
    parallel = list(pool.map(lambda case: call(*case), [cases[2], cases[6]]))
args.out.parent.mkdir(exist_ok=True, parents=True)
args.out.write_text(json.dumps({"timing":timing, "sequential":results, "concurrent":parallel}, indent=2))
for result in timing + results + parallel:
    print(result["input"].get("text","health"), result["expected"], result["actual"], result["elapsed_ms"])
raise SystemExit(int(not all(r["passed"] for r in timing + results + parallel)))
