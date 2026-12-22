#!/usr/bin/env python3
"""Run redacted API 35/36 launch and lifecycle trials on a dedicated, offline emulator."""
import argparse
from collections import Counter
import csv
import os
from pathlib import Path
import re
import subprocess
import sys
import time

PKG = "com.nexvary.privacymesh"
HEAD = ("elapsed_s", "trial", "iteration", "status", "launch_state", "wait_ms", "total_ms",
        "shell_ms", "rss_kib", "threads", "fd_count", "cpu_ticks", "same_pid", "focus")


def field(output, name, pattern):
    match = re.search(r"^" + name + r":\s*(" + pattern + ")", output, re.M)
    return match.group(1) if match else ""


def classify(output, trial, package):
    status = field(output, "Status", r"ok|timeout|error")
    state = field(output, "LaunchState", r"[A-Z]+")
    total = field(output, "TotalTime", r"\d+")
    wait = field(output, "WaitTime", r"\d+")
    pid = field(output, "PID", r"\d+")
    before = field(output, "Prior", r"\d+")
    same = str(before == pid) if pid and before else ""
    focus = "APP" if any(package + "/" in line and "mCurrentFocus=Window{" in line for line in output.splitlines()) else "UNKNOWN"
    if "Application Not Responding" in output:
        focus = "ANR_DIALOG"
    if status == "timeout" or "HOST_TIMEOUT" in output:
        outcome = "TIMEOUT"
    elif status == "error" or "Error:" in output or not pid or focus != "APP":
        outcome = "UNCONFIRMED"
    elif trial == "rotate":
        outcome = "OBSERVED" if "ROTATED" in output and same == "True" else "UNCONFIRMED"
    elif status != "ok":
        outcome = "UNCONFIRMED"
    elif trial == "resume":
        outcome = "OBSERVED" if "BACKGROUND" in output and same == "True" and state == "HOT" and total else "UNCONFIRMED"
    elif state == trial.upper() and total and (same == "True" if trial == "warm" else same != "True"):
        outcome = "OBSERVED"
    else:
        outcome = "OTHER_STATE"
    return [outcome, state, wait, total, field(output, "Shell", r"\d+"),
            field(output, "VmRSS", r"\d+"), field(output, "Threads", r"\d+"),
            field(output, "FD", r"\d+"), field(output, "CPU", r"\d+"), same, focus]


def command(package, trial, iteration, settle_home=False):
    comp = package + "/" + PKG + ".MainActivity"
    common = "cmd activity start-activity -W -n " + comp
    settle = "sleep 2 && " if settle_home else ""
    actions = {
        "cold": common + " -S",
        "warm": common + " -f 0x10008000",
        "resume": ("cmd activity start-activity -W -a android.intent.action.MAIN "
                   "-c android.intent.category.HOME >/dev/null && " + settle +
                   "dumpsys activity activities | grep -F 'topResumedActivity=ActivityRecord{' | grep -vF "
                   + package + " >/dev/null && echo BACKGROUND; " + common),
        "rotate": ("dumpsys window displays | grep -E "
                   f"'mRotation=ROTATION_{0 if iteration % 2 else 90}([^0-9]|$)' >/dev/null && "
                   f"wm user-rotation lock {iteration % 2} && sleep 2 && "
                   "dumpsys window displays | grep -E "
                   f"'mRotation=ROTATION_{90 if iteration % 2 else 0}([^0-9]|$)' >/dev/null && echo ROTATED")
    }
    return (f'echo Prior: $(pidof {package}); ' + actions[trial] + '; '
            f'p=$(pidof {package}); echo PID: "$p"; '
            "dumpsys window | grep mCurrentFocus; "
            'if [ -n "$p" ]; then grep -E "^(VmRSS|Threads):" /proc/$p/status; '
            "awk '{print \"CPU: \" ($14+$15)}' /proc/$p/stat; "
            f"run-as {package} ls /proc/$p/fd 2>/dev/null | awk 'END {{if(NR)print \"FD: \" NR}}'; fi")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--emulator", required=True)
    parser.add_argument("--api", type=int, choices=(35,36), default=35)
    parser.add_argument("--package", default=PKG + ".debug")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--counts", type=int, nargs=4, default=[30,30,30,20], metavar=("COLD","WARM","RESUME","ROTATE"))
    parser.add_argument("--minutes", type=float, default=0, help="Repeat scheduled rounds for at least this duration")
    parser.add_argument("--settle-home", action="store_true",
                        help="Wait two seconds for the launcher transition before verifying background state")
    parser.add_argument("--sample-gap", type=float, default=1.0,
                        help="Pause between trials in seconds")
    parser.add_argument("--stop-after", type=int, default=4,
                        help="Abort after consecutive unconfirmed trials")
    parser.add_argument("--dedicated-offline-lab", action="store_true", required=True)
    args = parser.parse_args()
    if not re.fullmatch(r"emulator-\d+", args.emulator) or not re.fullmatch(
            re.escape(PKG) + r"\.(debug|capture|internal|rc|internalrc)", args.package):
        parser.error("Use a dedicated emulator with an isolated laboratory package")
    if min(args.counts) < 0 or max(args.counts) < 1 or args.minutes < 0 or args.sample_gap < 0 or args.stop_after < 1:
        parser.error("Invalid trial counts or duration")

    def shell(cmd):
        start = time.monotonic()
        try:
            result = subprocess.run(["adb", "-s", args.emulator, "shell", cmd],
                                    timeout=70, capture_output=True, encoding="utf-8", errors="replace")
            out = result.stdout
        except subprocess.TimeoutExpired:
            out = "HOST_TIMEOUT"
        return out + f"\nShell: {int((time.monotonic()-start)*1000)}\n"

    pre = shell(f"getprop ro.kernel.qemu; getprop ro.build.version.sdk; cmd connectivity airplane-mode; pm path {args.package}; wm user-rotation")
    if not re.search(rf"^1\s+{args.api}\s+enabled\s+package:", pre):
        parser.error(f"Require API {args.api} emulator, airplane mode enabled and laboratory package installed")
    rotation = re.search(r"^(free|lock [0-3])$", pre, re.M)
    if args.counts[3] and not rotation:
        parser.error("Cannot determine original rotation lock")
    outcomes = Counter()
    os.umask(0o077)
    started = time.monotonic()
    with args.output.open("x", encoding="utf8", newline="") as dest:
        csv_out = csv.writer(dest)
        csv_out.writerow(HEAD)
        failures = 0
        totals = [0] * 4
        try:
            while True:
                for index in range(max(args.counts)):
                    for slot, trial in enumerate(("cold", "warm", "resume", "rotate")):
                        if index >= args.counts[slot]:
                            continue
                        if shell("cmd connectivity airplane-mode").splitlines()[0].strip() != "enabled":
                            raise SystemExit("Airplane mode state changed or unavailable")
                        totals[slot] += 1
                        result = shell(command(args.package, trial, totals[slot], args.settle_home))
                        fields = classify(result, trial, args.package)
                        csv_out.writerow([round(time.monotonic() - started, 2), trial, totals[slot]] + fields)
                        dest.flush()
                        outcomes[fields[0]] += 1
                        failures = failures + 1 if fields[0] in ("TIMEOUT", "UNCONFIRMED") else 0
                        if failures >= args.stop_after:
                            raise SystemExit("Stopped after consecutive unconfirmed trials. Check guest health.")
                        time.sleep(args.sample_gap)
                if time.monotonic() - started >= args.minutes * 60:
                    break
        finally:
            print(dict(outcomes), file=sys.stderr)
            if rotation and totals[3]:
                shell("wm user-rotation " + rotation.group(1))


    if any(key != "OBSERVED" for key in outcomes):
        raise SystemExit(1)


if __name__ == "__main__":
    main()
