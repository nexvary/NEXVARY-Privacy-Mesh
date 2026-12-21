#!/usr/bin/env python3
"""Measure one synthetic Mesh package on one explicitly named API 35 or 36 AVD.

Only numeric observations are saved. Run alongside lab35.py. A missing process
or inaccessible counter produces an empty cell rather than a zero or a pass.
"""
import argparse
import csv
import os
from pathlib import Path
import re
import subprocess
import time

from lab35 import PKG


def first(value, pattern):
    match = re.search(pattern, value, re.M)
    return match.group(1) if match else ""


def metrics(raw):
    return [first(raw, pat) for pat in [
        r"^Alive: (1)\b", r"^VmRSS:\s+(\d+)", r"^Threads:\s+(\d+)",
        r"^FD: (\d+)", r"^CPU: (\d+)", r"TOTAL PSS:\s+(\d+)",
        r"Total frames rendered:\s+(\d+)", r"Janky frames:\s+(\d+)",
        r"^MemAvailable:\s+(\d+)", r"^Load: ([0-9.]+)",
        r"^Services: (\d+)", r"^DataKiB: (\d+)", r"^CacheKiB: (\d+)"]]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--emulator", required=True)
    parser.add_argument("--api", type=int, choices=(35,36), default=35)
    parser.add_argument("--package", default=PKG + ".debug")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--minutes", type=int, default=60)
    parser.add_argument("--every", type=int, default=90)
    parser.add_argument("--dedicated-offline-lab", action="store_true", required=True)
    args = parser.parse_args()
    package = args.package
    if not re.fullmatch(r"emulator-\d+", args.emulator) or not re.fullmatch(
            re.escape(PKG) + r"\.(debug|internal|rc|internalrc)", package):
        parser.error("Select a synthetic emulator lab only")
    if args.every < 30 or args.minutes < 1:
        parser.error("Use at least 30 seconds between samples and at least one minute")

    def shell(command):
        try:
            result = subprocess.run(["adb", "-s", args.emulator, "shell", command],
                                    capture_output=True, text=True, timeout=60)
            return result.stdout
        except subprocess.TimeoutExpired:
            return ""

    if not re.search(rf"^1\s+{args.api}\s+enabled\s+package:", shell(
            f"getprop ro.kernel.qemu; getprop ro.build.version.sdk; cmd connectivity airplane-mode; pm path {package}")):
        parser.error(f"Require API {args.api} emulator in airplane mode with the lab package installed")
    os.umask(0o077)
    # run-as only works with debuggable test builds. Never attempt privilege escalation.
    command = (
        "grep MemAvailable /proc/meminfo; echo Load: $(cat /proc/loadavg); "
        f"p=$(pidof {package}); if [ -n \"$p\" ]; then echo Alive: 1; "
        "grep -E '^(VmRSS|Threads):' /proc/$p/status; "
        "awk '{print \"CPU: \" ($14+$15)}' /proc/$p/stat; "
        f"run-as {package} ls /proc/$p/fd 2>/dev/null | awk 'END {{if(NR)print \"FD: \" NR}}'; "
        f"run-as {package} du -sk . 2>/dev/null | awk '{{print \"DataKiB: \" $1}}'; "
        f"run-as {package} du -sk cache 2>/dev/null | awk '{{print \"CacheKiB: \" $1}}'; "
        f"dumpsys meminfo -s {package} | grep 'TOTAL PSS'; "
        f"dumpsys gfxinfo {package} | grep -E 'Total frames rendered:|Janky frames:'; "
        f"dumpsys activity services {package} | awk '/ServiceRecord.*{package}/ {{n++}} END {{if(NR)print \"Services: \" n+0}}'; fi")
    started = time.monotonic()
    with args.output.open("x", encoding="utf8", newline="") as dest:
        out = csv.writer(dest)
        out.writerow(["elapsed_s", "sampling_s", "alive", "rss_kib", "threads", "fd_count",
                      "cpu_ticks", "pss_kib", "frames", "janky", "guest_free_kib", "load_1m",
                      "services", "app_data_kib", "cache_kib"])
        while True:
            begin = time.monotonic()
            row = metrics(shell(command))
            end = time.monotonic()
            out.writerow([round(end-started, 2), round(end-begin, 2)] + row)
            dest.flush()
            if end-started >= 60*args.minutes:
                break
            time.sleep(max(0, min(begin + args.every, started + args.minutes*60) - end))


if __name__ == "__main__":
    main()
