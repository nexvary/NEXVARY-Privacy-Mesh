"""Privacy Mesh Field Qualification Kit. Python 3.10+, standard library only."""
from __future__ import annotations

import argparse
import collections
import dataclasses
import datetime as dt
import getpass
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import time

BASE = "com.nexvary.privacymesh"
INTERNAL = BASE + ".internal"
DEBUG = BASE + ".debug"
CERT = "ca76514fe15e22648dd38c2c76861744c45be6b1cda812c1f9c16108cc28daff"
BUILD38_SHA = "94b44f805b81171a2af7dbcb6f80b9bb81983c0ed5472c937d320ab5d4a7fcc2"
ABIS = {"arm64-v8a", "armeabi-v7a", "x86_64", "x86", "riscv64"}
SCENARIOS = {
    "A": "Clean install on two empty lab profiles. Confirm the first-run screen.",
    "B": "Create distinct synthetic identities A and B. Check fingerprints are different.",
    "C": "Import B's synthetic QR image on A. Compare locally and reject a malformed image.",
    "D": "Enter A on B manually. Compare, then attempt a duplicate. Only one record should exist.",
    "E": "Preview and send synthetic text to an authorized lab receiver. Count one routed POST.",
    "F": "Send a synthetic file, compare digest at receiver, then cancel a new request. No retry.",
    "G": "Operator isolates the lab link during transfer. Verify failure and no direct fallback externally.",
    "H": "Operator switches approved Wi-Fi and mobile test links. Verify stale route invalidation and no leaks.",
    "I": "Background both apps and resume. Private content stays hidden until authentication.",
    "J": "Operator reboots both phones and reauthorizes USB. Reopen vaults and compare synthetic data.",
    "K": "Export synthetic NXB1, reject damaged file and wrong password, then restore on a spare lab vault.",
    "L": "Use a newer signed internal build. Verify the original vault, contacts and PIN after update.",
    "M": "Consent to local diagnostics export. No synthetic identifiers, URLs, PINs or filenames appear.",
    "N": "Check permission denial and manual input. Image-only QR cannot qualify a live camera test.",
    "O": "Observe continuously for 120 minutes or more. Review battery, memory, ANRs and idle behavior on both devices.",
}

class Blocked(Exception):
    """Only constant error labels may reach the report."""

def require(ok, reason):
    if not ok:
        raise Blocked(reason)

def utc():
    return dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds")

def run(*args, timeout=45):
    try:
        result = subprocess.run([str(a) for a in args], stdin=subprocess.DEVNULL,
                                stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                                encoding="utf-8", errors="replace", check=False, timeout=timeout)
    except subprocess.TimeoutExpired:
        raise Blocked("tool_timeout") from None
    except OSError:
        raise Blocked("tool_unavailable") from None
    require(result.returncode == 0, "tool_failed")
    return result.stdout.strip()

def digest(path):
    h = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()

def check_pin(given, actual, label):
    pin = (given or "").replace(":", "").lower()
    require(re.fullmatch("[a-f0-9]{64}", pin) and pin == actual, label)

def tools(sdk=None):
    exe = ".exe" if os.name == "nt" else ""
    roots = [sdk] if sdk else [
        os.getenv("ANDROID_HOME"), os.getenv("ANDROID_SDK_ROOT"),
        Path.home() / "Android/Sdk", Path.home() / "Library/Android/sdk",
        Path(os.getenv("LOCALAPPDATA", str(Path.home() / "AppData/Local"))) / "Android/Sdk",
    ]
    installed = shutil.which("adb")
    if installed and not sdk:
        roots.append(Path(installed).resolve().parent.parent)
    java = (Path(os.environ["JAVA_HOME"]) / "bin" / ("java" + exe)
            if os.getenv("JAVA_HOME") else shutil.which("java"))
    require(java and Path(java).is_file(), "missing_java")
    for root in filter(None, roots):
        adb = Path(root) / "platform-tools" / ("adb" + exe)
        folder = Path(root) / "build-tools"
        if not adb.is_file() or not folder.is_dir():
            continue
        stable = [p for p in folder.iterdir() if re.fullmatch(r"\d+\.\d+\.\d+", p.name)]
        for path in sorted(stable, key=lambda p: tuple(map(int, p.name.split("."))), reverse=True):
            aapt = path / ("aapt2" + exe)
            signer = path / "lib/apksigner.jar"
            if aapt.is_file() and signer.is_file():
                return SDK(adb.resolve(), aapt.resolve(), Path(java).resolve(), signer.resolve())
    raise Blocked("missing_sdk_platform_or_build_tools")

@dataclasses.dataclass(frozen=True)
class APK:
    package: str
    code: int
    version: str
    minimum: int
    abis: tuple[str, ...]
    sha256: str
    certificate: str
    size: int
    debuggable: bool
    target: int | None
    permissions_match: bool

def verify_candidate(apk, legacy=False):
    """Enforce field release identity even if the CLI is used directly."""
    expected = (38, "1.1.0-RC1.3") if legacy else (39, "1.1.0-RC1.4")
    require(apk.package == INTERNAL and not apk.debuggable, "internal_only")
    require((apk.code, apk.version) == expected, "wrong_candidate")
    require(apk.minimum == 26 and set(apk.abis) == {"arm64-v8a", "armeabi-v7a", "x86_64"},
            "unexpected_sdk_or_abis")
    check_pin(CERT, apk.certificate, "unexpected_lab_signer")
    if legacy:
        check_pin(BUILD38_SHA, apk.sha256, "legacy_digest_mismatch")
    else:
        require(apk.target == 37, "unexpected_target_sdk")
        require(apk.permissions_match, "unexpected_permissions")

def parse_apk(badging, signature, sha, size):
    pkg = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
    sdk = re.search(r"^(?:minSdkVersion|sdkVersion):'(\d+)'", badging, re.M)
    abi = re.search(r"^native-code: (.+)$", badging, re.M)
    require(pkg and sdk and abi, "missing_package_metadata")
    require(pkg[1] in (INTERNAL, DEBUG), "unsupported_package")
    require(re.fullmatch(r"[A-Za-z0-9.\-+_]{1,64}", pkg[3]), "invalid_version")
    abis = tuple(re.findall(r"'([^']+)'", abi[1]))
    require(abis and set(abis) <= ABIS, "invalid_abis")
    certs = set(re.findall(r"certificate SHA-256 digest: ([a-fA-F0-9]{64})\s*$", signature, re.M))
    require(len(certs) == 1 and re.search(r"^Number of signers: 1$", signature, re.M),
            "unrecognized_signer")
    require(re.search(r"^Verified using v2 scheme .*: true$", signature, re.M), "missing_v2")
    targets = [line for line in badging.splitlines() if line.startswith("targetSdkVersion:")]
    match = re.fullmatch(r"targetSdkVersion:'(\d{1,3})'", targets[0]) if len(targets) == 1 else None
    target = int(match[1]) if match else None
    # Store only the policy result. Never copy arbitrary permission names into field reports.
    permissions = [line for line in badging.splitlines() if line.startswith("uses-permission")]
    expected = {"uses-permission: name='android.permission." + name + "'"
                for name in ("INTERNET", "ACCESS_NETWORK_STATE", "ACCESS_LOCAL_NETWORK")}
    matches = len(permissions) == len(expected) and set(permissions) == expected
    return APK(pkg[1], int(pkg[2]), pkg[3], int(sdk[1]), abis, sha, certs.pop().lower(),
               size, "application-debuggable" in badging.splitlines(), target, matches)

@dataclasses.dataclass
class SDK:
    adb_path: Path
    aapt: Path
    java: Path
    signer: Path

    def inspect(self, file):
        signature = run(self.java, "-jar", self.signer, "verify", "--min-sdk-version", "26",
                        "--verbose", "--print-certs", file)
        badging = run(self.aapt, "dump", "badging", file)
        return parse_apk(badging, signature, digest(file), file.stat().st_size)

    def adb(self, *args, timeout=45):
        return run(self.adb_path, *args, timeout=timeout)

def authorized(sdk, names, emulated):
    require(len(names) == len(set(names)) and len(names) in ((1, 2) if emulated else (2,)),
            "select_distinct_lab_devices")
    require(all(re.fullmatch(r"[A-Za-z0-9_.-]{1,128}", s) and
                bool(re.fullmatch(r"emulator-\d+", s)) == emulated for s in names), "wrong_device_type")
    rows = [r.split() for r in sdk.adb("devices", "-l").splitlines()[1:] if r.strip()]
    selected = []
    for name in names:
        matches = [row for row in rows if row[0] == name]
        require(len(matches) == 1 and len(matches[0]) >= 2, "absent_or_ambiguous_device")
        row = matches[0]
        require(row[1] != "unauthorized", "usb_debugging_not_authorized")
        require(row[1] == "device", "device_offline")
        ids = [item.removeprefix("transport_id:") for item in row if item.startswith("transport_id:")]
        require(len(ids) == 1 and re.fullmatch("[0-9]+", ids[0]), "missing_transport_id")
        selected.append(ids[0])
    require(len(set(selected)) == len(selected), "duplicate_transport")
    for name, device in zip(names, selected):
        require(sdk.adb("-t", device, "get-state") == "device", "device_offline")
        qemu = any(sdk.adb("-t", device, "shell", "getprop", key) == "1"
                   for key in ("ro.kernel.qemu", "ro.boot.qemu"))
        if emulated:
            require(qemu, "emulator_transport_unverified")
        else:
            # An explicitly selected ADB transport can satisfy wait-for-usb-device
            # even on a local emulator. Check the endpoint instead.
            require(not qemu, "physical_devices_only")
            path = sdk.adb("-t", device, "get-devpath")
            if not path.startswith("usb:"):
                # Windows drivers can report "unknown". Fail closed unless the
                # local USB serial and active configuration match this transport.
                usb = sdk.adb("-t", device, "shell", "getprop", "sys.usb.state").split(",")
                require("adb" in usb and sdk.adb("-t", device, "shell", "getprop", "ro.serialno") == name,
                        "usb_transport_unverified")
    return selected

def installed_package(sdk, device, package, work):
    result = sdk.adb("-t", device, "shell", "pm", "list", "packages", "-f", package)
    entry = None
    for line in result.splitlines():
        require(line.startswith("package:") and "=" in line, "unreadable_installed_packages")
        path, name = line.removeprefix("package:").rsplit("=", 1)
        if name == package:
            require(not entry and path.startswith("/data/app/") and path.endswith("/base.apk")
                    and ".." not in path and re.fullmatch(r"[A-Za-z0-9_./+=~-]+", path),
                    "unsupported_installed_apk")
            entry = path
    if not entry:
        return None
    installed = work / "installed.apk"
    try:
        sdk.adb("-t", device, "pull", entry, installed, timeout=120)
        meta = sdk.inspect(installed)
        require(meta.package == package, "installed_package_mismatch")
        return meta
    finally:
        installed.unlink(missing_ok=True)

def compare(candidate, old):
    if not old:
        return "clean"
    if old.package != candidate.package or old.certificate != candidate.certificate:
        return "signer_or_package_mismatch"
    if old.code > candidate.code:
        return "downgrade"
    if old.sha256 == candidate.sha256:
        return "identical"
    return "same_code_different_apk" if old.code == candidate.code else "upgrade"

def preflight(sdk, target, device, work, row):
    def prop(key):
        return sdk.adb("-t", device, "shell", "getprop", key)
    api = prop("ro.build.version.sdk")
    version = prop("ro.build.version.release")
    require(re.fullmatch(r"\d{1,3}", api) and re.fullmatch(r"\d{1,3}(\.\d{1,3}){0,2}", version),
            "unrecognized_android")
    supported = prop("ro.product.cpu.abilist").split(",")
    disk = sdk.adb("-t", device, "shell", "df", "-k", "/data").splitlines()
    free = disk[-1].split() if disk else []
    require(len(free) >= 6 and free[3].isdigit(), "free_space_unknown")
    try:
        page = sdk.adb("-t", device, "shell", "getconf", "PAGE_SIZE")
    except Blocked:
        page = ""  # Older Android shells lack getconf. Never infer the page size.
    row.update(api=int(api), android=version, abis=[abi for abi in supported if abi in ABIS],
               free_mib=int(free[3]) // 1024, page_bytes=int(page) if page in ("4096", "16384", "65536") else None)
    require(int(api) >= target.minimum, "unsupported_android")
    require(set(supported).intersection(target.abis), "incompatible_abi")
    require(int(free[3]) * 1024 >= 3 * target.size, "low_space_3x_apk_lab_margin")
    previous = installed_package(sdk, device, target.package, work)
    action = compare(target, previous)
    row.update(action=action, installed=dataclasses.asdict(previous) if previous else None)
    require(action in ("clean", "identical", "upgrade"), action)
    return action

def execute(sdk, devices, emulated, apk, work, rows):
    transports = authorized(sdk, devices, emulated)
    for i, dev in enumerate(transports):
        row = {"lab": "AB"[i]}
        rows.append(row)
        preflight(sdk, apk, dev, work, row)
    # Keep transient ADB transport IDs in memory only. Serial reuse must not
    # redirect an install to a different connection during confirmation.
    return transports

def perform_install(sdk, devices, apk, file, work, rows, expected_transports):
    require(apk.package == INTERNAL and not apk.debuggable, "internal_only")
    transports = authorized(sdk, devices, False)
    require(transports == expected_transports, "transport_changed")
    require(len(rows) == len(transports) == 2, "invalid_plan")
    for dev, row in zip(transports, rows):
        action = row["action"]
        old = installed_package(sdk, dev, apk.package, work)
        require((dataclasses.asdict(old) if old else None) == row["installed"], "device_state_changed")
        require(action in ("clean", "identical", "upgrade") and action == compare(apk, old),
                "invalid_plan")
        if action == "identical":
            row["install"] = "already_identical"
            continue
        require(digest(file) == apk.sha256, "artifact_changed")
        args = ["-t", dev, "install"]
        if action == "upgrade":
            args.append("-r")
        row["install"] = "attempted"
        result = sdk.adb(*args, file, timeout=240)
        require("Success" in result.splitlines(), "install_failed")
        after = installed_package(sdk, dev, apk.package, work)
        require(after == apk, "post_install_mismatch")
        row["install"] = "verified"

def render_plan(legacy=False):
    print("Privacy Mesh Field Qualification Kit |", "RC1.3" if legacy else "RC1.4")
    for key, summary in SCENARIOS.items():
        print(f"FIELD-{key}  {summary}")

def observe(sdk, names, expected=None):
    """Bounded host sampling. No raw Android reports are saved."""
    ids = authorized(sdk, names, False)
    require(expected is None or ids == expected, "transport_changed")
    summary = []
    for index, device in enumerate(ids):
        pss = sdk.adb("-t", device, "shell", "dumpsys", "meminfo", INTERNAL)
        reading = re.search(r"^\s*TOTAL(?: PSS:)?\s+([0-9,]+)\s", pss, re.M)
        battery = sdk.adb("-t", device, "shell", "dumpsys", "battery")
        level = re.search(r"^\s*level:\s*(\d{1,3})\s*$", battery, re.M)
        # Never persist dumpsys, system PIDs, app content or device identifiers.
        try:
            raw = sdk.adb("-t", device, "shell", "dumpsys", "gfxinfo", INTERNAL)
        except Blocked:
            raw = ""
        def number(pattern):
            found = re.search(pattern, raw, re.M)
            return int(found[1]) if found else None
        frames = number(r"^\s*Total frames rendered:\s*(\d+)")
        jank = number(r"^\s*Janky frames:\s*(\d+)")
        summary.append({"lab": "AB"[index], "frames": frames, "janky": jank, "pss_kib": int(reading[1].replace(",", "")) if reading else None,
                        "battery_level": int(level[1]) if level else None})
    return {"devices": summary}

def survey(report, sdk, names, duration, transports):
    if duration:
        started = time.monotonic()
        samples = report["samples"] = []
        print("Keep USB connected and defer reboots. Sampling memory, frames and battery every minute.")
        for minute in range(duration + 1):
            time.sleep(max(0, started + minute * 60 - time.monotonic()))
            sample = observe(sdk, names, transports)
            sample["elapsed_s"] = round(time.monotonic() - started)
            require(sample["elapsed_s"] - minute * 60 < 60, "sampling_gap")
            samples.append(sample)
            print(f"Collected sample {minute + 1} of {duration + 1}", flush=True)
    for key, summary in SCENARIOS.items():
        if key in ("A", "L"):
            needed = "clean" if key == "A" else "upgrade"
            if not all(r.get("install") == "verified" and r["action"] == needed for r in report["devices"]):
                continue
        if key == "O" and (duration < 120 or samples[-1]["elapsed_s"] - samples[0]["elapsed_s"] < 7200):
            continue
        if key == "O":
            require(authorized(sdk, names, False) == transports, "transport_changed")
        print(f"FIELD-{key}  {summary}")
        answer = input("Both devices: [p] observed pass, [f] failed, [b] blocked, [Enter] not run > ")
        report["operator_checks"]["FIELD-" + key] = {
            "p": "OPERATOR PASS", "f": "FAILED", "b": "BLOCKED"
        }.get(answer.strip().lower(), "NOT RUN")

def save_report(dest, report):
    dest.mkdir(mode=0o700, parents=True, exist_ok=True)
    path = dest / dt.datetime.now(dt.timezone.utc).strftime("mesh-field-%Y%m%d-%H%M%S-%f.json")
    report["finished_utc"] = utc()
    report["counts"] = dict(collections.Counter(report["operator_checks"].values()))
    data = json.dumps(report, indent=2) + "\n"
    with os.fdopen(os.open(path, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600), "w", encoding="utf-8") as out:
        out.write(data)
    print("Report:", path.name)
    return path

def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--mode", choices=["plan", "apk", "emulator", "check", "install"], default="plan")
    parser.add_argument("--sdk", type=Path)
    parser.add_argument("--apk", type=Path)
    parser.add_argument("--sha256", help="Trusted SHA-256 of candidate APK")
    parser.add_argument("--certificate", help="Trusted SHA-256 of signing certificate")
    parser.add_argument("--out", type=Path, default=Path.home() / "MeshFieldReports")
    parser.add_argument("--emulators", nargs="+", help="One or two dedicated emulator IDs")
    parser.add_argument("--lab", action="store_true", help="I authorize the selected dedicated lab devices")
    parser.add_argument("--guide", action="store_true", help="Collect observations interactively after checks")
    parser.add_argument("--minutes", type=int, default=0, help="Sample PSS and battery each minute during guide")
    parser.add_argument("--legacy-38", action="store_true", help="Use the pinned RC1.3 artifact only")
    args = parser.parse_args(argv)
    render_plan(args.legacy_38)
    if args.mode == "plan":
        return 0
    report = {"started_utc": utc(), "mode": args.mode, "preflight": "NOT RUN", "devices": [],
              "operator_checks": {"FIELD-" + key: "NOT RUN" for key in SCENARIOS}}
    exitcode = 0
    try:
        require(args.apk and args.apk.is_file(), "apk_required")
        require(0 <= args.minutes <= 1440 and (not args.minutes or args.guide), "invalid_sampling_options")
        require(not args.guide or args.mode in ("check", "install"), "field_guide_only")
        sdk = tools(args.sdk)
        report["build_tools"] = sdk.aapt.parent.name
        with tempfile.TemporaryDirectory(prefix="mesh-lab-") as tmp:
            work = Path(tmp)
            candidate = work / "candidate.apk"
            shutil.copyfile(args.apk, candidate)
            check_pin(args.sha256, digest(candidate), "apk_pin_missing_or_mismatch")
            apk = sdk.inspect(candidate)
            report["candidate"] = dataclasses.asdict(apk)
            check_pin(args.certificate, apk.certificate, "certificate_pin_missing_or_mismatch")
            if args.mode != "emulator":
                verify_candidate(apk, args.legacy_38)
            if args.mode == "apk":
                print("APK SHA-256:", apk.sha256)
                print("Certificate SHA-256:", apk.certificate)
                report["preflight"] = "APK VERIFIED ONLY"
            else:
                require(args.lab, "lab_attestation_required")
                emulated = args.mode == "emulator"
                if emulated:
                    names = args.emulators or []
                else:
                    require(apk.package == INTERNAL and not apk.debuggable, "internal_only")
                    require(not args.emulators, "physical_devices_only")
                    require(sys.stdin.isatty(), "interactive_lab_selection_required")
                    print("Use the two authorized USB IDs from adb devices. They will not be saved.")
                    names = [getpass.getpass("Lab " + name + " ID > ").strip() for name in ("A", "B")]
                rows = report["devices"]
                transports = execute(sdk, names, emulated, apk, work, rows)
                report["preflight"] = "EMULATOR ONLY" if emulated else "CHECKED"
                for row in rows:
                    print(f"Lab {row['lab']}: API {row['api']}, {row['free_mib']} MiB free, {row['action']}")
                if args.mode == "install":
                    print("Only clean installations and same-certificate upgrades of the Internal app are allowed.")
                    require(input("Type INSTALL to apply this plan on the two lab phones > ") == "INSTALL",
                            "install_cancelled")
                    # Repeat both preflight checks before any install. A changed plan must be confirmed afresh.
                    refreshed = []
                    require(execute(sdk, names, False, apk, work, refreshed) == transports,
                            "transport_changed")
                    require(all((a["action"], a["installed"]) == (b["action"], b["installed"])
                                for a, b in zip(rows, refreshed)), "plan_changed")
                    perform_install(sdk, names, apk, candidate, work, rows, transports)
                if args.guide:
                    require(all(row["action"] == "identical" or row.get("install") == "verified"
                                for row in rows), "install_candidate_before_guide")
                    survey(report, sdk, names, args.minutes, transports)
                    if "FAILED" in report["operator_checks"].values():
                        exitcode = 1
        report["run"] = "FINISHED"
    except (Blocked, OSError, EOFError, KeyboardInterrupt) as error:
        report["reason"] = str(error) if isinstance(error, Blocked) else "cancelled_or_local_io_failed"
        report["run"] = "BLOCKED"
        print("Blocked:", report["reason"])
        exitcode = 2
    try:
        save_report(args.out, report)
    except OSError:
        print("Could not create local report.")
        return 2
    return exitcode

if __name__ == "__main__":
    sys.exit(main())
