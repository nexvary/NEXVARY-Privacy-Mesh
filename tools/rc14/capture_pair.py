"""Test the Capture transport on two named disposable AVDs. No ADB payload relay."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import ipaddress
import os
from pathlib import Path
import queue
import re
import subprocess
import sys

PACKAGE = "com.nexvary.privacymesh.capture"
RUNNER = PACKAGE + ".test/com.nexvary.privacymesh.LabRunner"
GUESTS = {"MeshTx": "emulator-5574", "MeshRx": "emulator-5576"}


def require(ok, label):
    if not ok:
        raise ValueError(label)


def completed(output):
    lines = output.splitlines()
    codes = [line for line in lines if line.startswith("INSTRUMENTATION_CODE:")]
    failure = re.search(r"MESH_LAB_FAIL pair-(info|send|receive) +([A-Za-z]+(?:Exception|Error))$", output, re.M)
    if failure:
        raise ValueError("instrumentation_failed_" + "_".join(failure.groups()))
    require(codes == ["INSTRUMENTATION_CODE: -1"] and
            all(word not in output for word in ("MESH_LAB_FAIL", "INSTRUMENTATION_FAILED",
                                                 "INSTRUMENTATION_ABORTED")), "instrumentation_failed")
    rows = [line.removeprefix("INSTRUMENTATION_RESULT: mesh=")
            for line in lines if line.startswith("INSTRUMENTATION_RESULT: mesh=")]
    require(len(rows) == 1 and rows[0], "unexpected_result")
    return rows[0]


def endpoint(result):
    match = re.fullmatch(r"PAIR_INFO (10\.0\.2\.\d{1,3}) ([0-9A-F]{64})", result)
    require(match and 16 <= int(ipaddress.IPv4Address(match[1])) % 256 <= 254, "unexpected_wifi")
    return match[1], match[2]


def compare(mode, left, right):
    require(left == right, "receipt_mismatch")
    if mode == "reject":
        require(left == "PAIR_DECLINED", "unexpected_acceptance")
        return "declined"
    size = 65536 if mode == "file" else len("NEXVARY • اختبار الاتصال".encode())
    require(re.fullmatch(rf"PAIR_OK {size} [a-f0-9]{{64}}", left), "bad_receipt")
    return f"{size} bytes, matching digests"


def invoke(cmd, timeout=120):
    result = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8",
                            errors="replace", timeout=timeout)
    require(result.returncode == 0, "command_failed")
    return result.stdout.strip()


class Guest:
    def __init__(self, sdk, name):
        exe = ".exe" if os.name == "nt" else ""
        self.name = name
        self.adb = [sdk / "platform-tools" / ("adb" + exe), "-P", "5047", "-s", GUESTS[name]]
        self.verify()

    def verify(self):
        require(invoke(self.adb + ["emu", "avd", "name"]).splitlines()[:1] == [self.name],
                "wrong_avd")
        for key in ("ro.kernel.qemu", "sys.boot_completed"):
            require(invoke(self.adb + ["shell", "getprop", key]) == "1", "guest_not_ready")

    def install(self, apks):
        self.verify()
        for path in apks:
            require("Success" in invoke(self.adb + ["install", path], 300).splitlines(), "install_failed")

    def command(self, action, **options):
        cmd = self.adb + ["shell", "am", "instrument", "-r", "-w", "-e", "scenario", "pair-" + action]
        for key, value in options.items():
            cmd.extend(["-e", key, str(value)])
        return cmd + [RUNNER]

    def info(self):
        self.verify()
        self.ip, self.pin = endpoint(completed(invoke(self.command("info"), 240)))

    def listen(self, other, mode, ready, mismatch=False):
        proc = subprocess.Popen(self.command("receive", ip=other.ip, pin=other.pin, mode=mode),
                                stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True,
                                encoding="utf-8", errors="replace")
        def collect():
            lines = []
            for line in proc.stdout:
                lines.append(line)
                match = re.fullmatch(r"INSTRUMENTATION_STATUS: mesh=PAIR_READY (\d+)", line.strip())
                if match:
                    ready.put(int(match[1]))
            ready.put(None)
            return "".join(lines)
        with ThreadPoolExecutor(1) as pool:
            output = pool.submit(collect)
            try:
                require(proc.wait(timeout=220) == 0, "listener_failed")
                raw = output.result(timeout=10)
                return rejected_handshake(raw, "receive") if mismatch else completed(raw)
            finally:
                if proc.poll() is None:
                    proc.kill()
                    proc.wait()
                proc.stdout.close()


def rejected_handshake(output, role):
    # A connection timeout or unrelated instrumentation failure cannot pass.
    allowed = ["SSLHandshakeException"] if role == "send" else [
        "SSLHandshakeException", "SSLProtocolException", "SSLException", "SocketException"]
    lines = output.splitlines()
    codes = [line for line in lines if line.startswith("INSTRUMENTATION_CODE:")]
    failures = re.findall(r"MESH_LAB_FAIL pair-(send|receive) +([A-Za-z]+Exception)$", output, re.M)
    require(codes == ["INSTRUMENTATION_CODE: 0"] and len(failures) == 1 and
            failures[0][0] == role and failures[0][1] in allowed and
            "INSTRUMENTATION_RESULT: mesh=" not in output and "INSTRUMENTATION_FAILED" not in output,
            "expected_tls_refusal_" + role)
    return "refused"


def exchange(sender, receiver, mode, discover, mismatch=False):
    ready = queue.Queue()
    with ThreadPoolExecutor(1) as pool:
        pin = "0" * 64 if mismatch else receiver.pin
        if mismatch:
            require(pin not in (sender.pin, receiver.pin), "invalid_fixture")
        received = pool.submit(receiver.listen, sender, mode, ready, mismatch)
        port = ready.get(timeout=100)
        if port is None:
            received.result(timeout=15)
        require(port and 1024 <= port <= 65535, "listener_not_ready")
        output = invoke(sender.command("send", ip=receiver.ip, port=port, pin=pin,
                                       mode=mode, discover="yes" if discover else "no"), 170)
        if mismatch:
            require(rejected_handshake(output, "send") == received.result(timeout=230), "unexpected_receipt")
            return "mismatched fingerprint refused"
        if discover:
            require("INSTRUMENTATION_STATUS: mesh=PAIR_DISCOVERED" in output.splitlines(), "nsd_failed")
        return compare(mode, completed(output), received.result(timeout=230))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk", type=Path, required=True)
    parser.add_argument("--install-fresh", action="store_true")
    checks = parser.add_mutually_exclusive_group()
    checks.add_argument("--discovery", action="store_true")
    checks.add_argument("--mismatch", action="store_true")
    args = parser.parse_args()
    a, b = [Guest(args.sdk, name) for name in GUESTS]
    if args.install_fresh:
        root = Path(__file__).resolve().parents[2] / "app/build/outputs/apk"
        apks = [root / "debug/app-debug.apk", root / "androidTest/debug/app-debug-androidTest.apk"]
        aapt = args.sdk / "build-tools/37.0.0" / ("aapt2.exe" if os.name == "nt" else "aapt2")
        for file, name in zip(apks, (PACKAGE, PACKAGE + ".test")):
            badging = invoke([aapt, "dump", "badging", file])
            require(badging.startswith(f"package: name='{name}' ") and
                    "application-debuggable" in badging.splitlines(), "capture_only")
        for guest in (a, b):
            installed = invoke(guest.adb + ["shell", "pm", "list", "packages"]).splitlines()
            require("package:android" in installed and not any(
                line.startswith("package:" + PACKAGE) for line in installed), "fresh_avds_required")
        for guest in (a, b):
            guest.install(apks)
            print(guest.name, "installed", flush=True)
    for guest in (a, b):
        guest.info()
        print(guest.name, "Wi-Fi identity ready", flush=True)
    require(a.ip != b.ip and a.pin != b.pin, "duplicate_address_or_identity")
    failed = False
    for sender, receiver in ((a, b), (b, a)):
        for mode in (("text",) if args.discovery or args.mismatch else ("text", "file", "reject")):
            label = f"{sender.name} to {receiver.name} {mode}"
            try:
                print(label, exchange(sender, receiver, mode, args.discovery, args.mismatch), flush=True)
            except (ValueError, subprocess.TimeoutExpired, queue.Empty) as error:
                failed = True
                print(label, "FAILED", str(error) if isinstance(error, ValueError) else "timeout", flush=True)
    return int(failed)


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (ValueError, OSError, subprocess.TimeoutExpired) as exc:
        sys.exit(str(exc) if isinstance(exc, ValueError) else type(exc).__name__)
