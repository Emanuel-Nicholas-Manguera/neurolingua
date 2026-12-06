"""Create a private LAN identity, run the service, or provision an authorized debug phone."""
import argparse
import base64
import ipaddress
import json
import os
from pathlib import Path
import secrets
import shutil
import ssl
import subprocess
import sys

DEFAULT = Path(r"D:\Neurolingua\maria-server")
APPS = ("app.neurolingua.mobile", "app.neurolingua.mobile.qa")


def setup(state, address, port):
    ip = ipaddress.IPv4Address(address)
    if not ip.is_private or ip.is_loopback or ip.is_unspecified:
        raise SystemExit("Choose the laptop address on the shared LAN.")
    state.mkdir(parents=True, exist_ok=True)
    if os.name == "nt":
        account = subprocess.check_output(["whoami"], text=True).strip()
        subprocess.run(["icacls", str(state), "/inheritance:r", "/grant:r", account + ":(OI)(CI)F",
                        "SYSTEM:(OI)(CI)F"], check=True, stdout=subprocess.DEVNULL)
    pairing = state / "pairing.json"
    url = f"https://{ip}:{port}"
    if pairing.exists():
        if json.loads(pairing.read_text())["url"] == url:
            print("Existing pairing is ready.")
            return
        raise SystemExit("Use a new --state folder for a changed LAN address, then pair the phone again.")
    openssl = shutil.which("openssl") or r"C:\Program Files\Git\usr\bin\openssl.exe"
    subprocess.run([openssl, "req", "-x509", "-newkey", "rsa:2048", "-sha256", "-nodes", "-days", "365",
                    "-subj", "/CN=Neurolingua local pilot", "-addext", f"subjectAltName=IP:{ip}",
                    "-keyout", str(state / "key.pem"), "-out", str(state / "cert.pem")], check=True,
                   stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
    der = ssl.PEM_cert_to_DER_cert((state / "cert.pem").read_text())
    pairing.write_text(json.dumps({"url": url, "token": secrets.token_urlsafe(32),
                                   "certificate": base64.b64encode(der).decode()}), encoding="utf-8")
    print(f"Created private pairing for {url}.")


def pair(state, package):
    # The authenticated USB debug transport writes directly into the app sandbox.
    adb = shutil.which("adb") or str(Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk/platform-tools/adb.exe")
    subprocess.run([adb, "-d", "shell", "run-as", package, "mkdir", "-p", "files"], check=True)
    subprocess.run([adb, "-d", "shell", "-T", "run-as", package, "sh", "-c",
                    "'umask 077; cat > files/maria-pairing.tmp && mv files/maria-pairing.tmp files/maria-pairing.json'"],
                   input=(state / "pairing.json").read_bytes(), check=True)
    print("Paired", package)


def start_background(state):
    state = state.resolve()
    script = Path(__file__).resolve()
    with (state / "service.log").open("wb") as output, (state / "service-error.log").open("wb") as errors:
        child = subprocess.Popen(
            [sys.executable, "-u", str(script), "serve", "--state", str(state)],
            cwd=script.parent.parent, stdin=subprocess.DEVNULL, stdout=output, stderr=errors,
            close_fds=True, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            start_new_session=os.name != "nt",
        )
    print(child.pid)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["setup", "pair", "serve"])
    parser.add_argument("--state", type=Path, default=DEFAULT)
    parser.add_argument("--ip")
    parser.add_argument("--port", type=int, default=19443)
    parser.add_argument("--package", choices=APPS, default=APPS[0])
    parser.add_argument("--background", action="store_true", help="Start the service with private logs and print its PID")
    args = parser.parse_args()
    if args.background and args.action != "serve":
        parser.error("--background applies to serve")
    if args.action == "setup":
        if not args.ip:
            parser.error("setup requires --ip")
        setup(args.state, args.ip, args.port)
    elif args.action == "pair":
        pair(args.state, args.package)
    elif args.background:
        start_background(args.state)
    else:
        from maria import main
        sys.argv = ["maria", "--state", str(args.state)]
        main()
