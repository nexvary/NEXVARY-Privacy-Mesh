"""Dedicated Linux Android lab. Default mode only validates prerequisites."""
import argparse
import concurrent.futures
import ipaddress
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import time

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "field-kit"))
from qualification import Blocked, check_pin, digest, require, run, tools, verify_candidate, INTERNAL

# Labels, ports and AVD names are fixed. No user-selectable ADB targets.
GUESTS = (("A", 35, "ar-EG", 5574), ("B", 36, "en-US", 5576))


def version(properties):
    rev = re.findall(r"^Pkg.Revision=(\d+)\.(\d+)(?:\.(\d+))?\s*$", properties, re.M)
    require(len(rev) == 1 and tuple(map(int, rev[0][:2])) >= (36, 5),
            "requires_stable_emulator_36_5_or_newer")


def network(raw):
    addresses = re.findall(r"\binet ([0-9./]+)\s", raw)
    require(len(addresses) == 1, "missing_or_ambiguous_wifi")
    address = ipaddress.IPv4Interface(addresses[0])
    require(address.ip in ipaddress.IPv4Network("10.0.2.0/24"), "unexpected_lab_network")
    return address


def validate_pair(addresses):
    a, b = addresses
    require(a.network == b.network and a.ip != b.ip, "shared_wifi_not_established")


def avd_name(guest):
    return "mesh39" + guest[0]


def launch_args(emulator, guest):
    return [emulator, "-avd", avd_name(guest), "-port", str(guest[3]),
            "-change-locale", guest[2], "-no-snapshot", "-no-audio",
            "-no-boot-anim", "-accel", "on", "-gpu", "swiftshader"]


def parallel(fn):
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        return list(pool.map(fn, GUESTS))


def preflight(root, candidate, pin):
    check_pin(pin, digest(candidate), "untrusted_apk")
    sdk = tools(root)
    verify_candidate(sdk.inspect(candidate))
    badging = run(sdk.aapt, "dump", "badging", candidate)
    require("targetSdkVersion:'35'" in badging.splitlines(), "unexpected_target_sdk")
    run(sdk.aapt.parent / "zipalign", "-c", "-P", "16", "4", candidate)
    emulator = root / "emulator/emulator"
    version((emulator.parent / "source.properties").read_text())
    manager = root / "cmdline-tools/latest/bin/avdmanager"
    require(all(os.access(path, os.X_OK) for path in (manager, emulator)), "missing_sdk_tools")
    for _, api, _, _ in GUESTS:
        image = root / f"system-images/android-{api}/default/x86_64/system.img"
        require(image.is_file(), "missing_aosp_image")
    require(sys.platform == "linux" and os.access("/dev/kvm", os.R_OK | os.W_OK), "kvm_required")
    require(not sdk.adb("devices").splitlines()[1:], "dedicated_host_required")
    return sdk, manager, emulator


def create(manager, guest):
    package = f"system-images;android-{guest[1]};default;x86_64"
    result = subprocess.run([manager, "create", "avd", "--name", avd_name(guest),
                             "--package", package, "--device", "pixel_6"],
                            input=b"no\n", stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                            timeout=90)
    require(result.returncode == 0, "avd_creation_failed")


def start(sdk, manager, emulator, candidate, pin, lab):
    for key, folder in [("ANDROID_AVD_HOME", "avds"), ("ANDROID_USER_HOME", "user"),
                        ("ANDROID_EMULATOR_HOME", "emulator")]:
        path = lab / folder
        path.mkdir()
        os.environ[key] = str(path)
    for guest in GUESTS:
        create(manager, guest)
    owned = {}

    def adb(g, *args, timeout=20):
        require(owned[g].poll() is None, "guest_stopped")
        return sdk.adb("-s", f"emulator-{g[3]}", *args, timeout=timeout)

    def shell(g, *args):
        return adb(g, "shell", *args)

    def identity(g):
        require(adb(g, "emu", "avd", "name").splitlines()[0] == avd_name(g), "wrong_avd")
        require(any(shell(g, "getprop", key) == "1" for key in ("ro.kernel.qemu", "ro.boot.qemu")),
                "emulator_only")
        for prop, expected in (("ro.build.version.sdk", str(g[1])),
                               ("ro.product.cpu.abi", "x86_64"), ("persist.sys.locale", g[2])):
            require(shell(g, "getprop", prop) == expected, "guest_metadata_mismatch")
        return network(shell(g, "ip", "-4", "addr", "show", "wlan0"))

    def ready(g):
        deadline = time.monotonic() + 300
        while time.monotonic() < deadline:
            require(owned[g].poll() is None, "startup_failed")
            try:
                if shell(g, "getprop", "sys.boot_completed") == "1":
                    address = identity(g)
                    break
            except Blocked:
                pass
            time.sleep(3)
        else:
            raise Blocked("boot_locale_or_wifi_timeout")
        require(not shell(g, "pm", "list", "packages", "com.nexvary.privacymesh"),
                "expected_empty_lab")
        return address

    def install(g):
        check_pin(pin, digest(candidate), "artifact_changed")
        identity(g)
        require("Success" in adb(g, "install", "--streaming", candidate, timeout=180).splitlines(),
                "install_failed")
        path = shell(g, "pm", "path", INTERNAL)
        require(re.fullmatch(r"package:/data/app/[a-zA-Z0-9_./=+~-]+/base.apk", path)
                and ".." not in path, "unexpected_install_path")
        check_pin(pin, shell(g, "sha256sum", path[8:]).split()[0], "installed_digest_mismatch")
        result = shell(g, "am", "start", "-W", "-n",
                       INTERNAL + "/com.nexvary.privacymesh.MainActivity")
        require("Status: ok" in result.splitlines(), "launch_unconfirmed")

    try:
        for g in GUESTS:
            owned[g] = subprocess.Popen(launch_args(emulator, g), stdin=subprocess.DEVNULL,
                                        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        validate_pair(parallel(ready))
        parallel(install)
        validate_pair(parallel(identity))
        print("A Arabic API 35 and B English API 36 started. Peer functionality remains unverified.")
        print("Create independent synthetic identities. Exercise both directions in the app only.")
        if input("Type OBSERVE for a two-hour sample series or Enter to close both lab guests > ") == "OBSERVE":
            sys.path.insert(0, str(Path(__file__).resolve().parent))
            from observe import record
            record(shell, lambda: validate_pair(parallel(identity)), lab.parent, GUESTS)
            input("Enter to close both disposable guests > ")
    finally:
        for process in owned.values():
            if process.poll() is None:
                process.terminate()
        for process in owned.values():
            try:
                process.wait(timeout=15)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk", type=Path, required=True)
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--sha256", required=True, help="Independent owner-approved signed APK digest")
    parser.add_argument("--launch-isolated-lab", action="store_true")
    args = parser.parse_args()
    os.umask(0o077)
    root = args.sdk.resolve()
    os.environ["ANDROID_HOME"] = os.environ["ANDROID_SDK_ROOT"] = str(root)
    with tempfile.TemporaryDirectory(prefix="pair-", dir=Path.cwd()) as tmp:
        lab = Path(tmp)
        candidate = lab / "internal.apk"
        shutil.copyfile(args.apk, candidate)
        sdk, manager, emulator = preflight(root, candidate, args.sha256)
        print("Artifact, SDK and host preflight completed. No device tests recorded.")
        if args.launch_isolated_lab:
            require(sys.stdin.isatty() and os.environ.get("DISPLAY"), "interactive_linux_display_required")
            start(sdk, manager, emulator, candidate, args.sha256, lab)


if __name__ == "__main__":
    try:
        main()
    except (Blocked, OSError, ValueError, IndexError, EOFError, subprocess.TimeoutExpired, KeyboardInterrupt) as e:
        sys.exit("BLOCKED " + (str(e) if isinstance(e, Blocked) else "local_or_interrupted"))
