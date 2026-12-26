"""Aggregate-only sampling for disposable emulator processes."""
import csv
import re
import time
import uuid

from qualification import Blocked, INTERNAL, require


def number(pattern, raw):
    match = re.search(pattern, raw, re.M)
    return match[1].replace(",", "") if match else ""


def sample(shell, g):
    pid = shell(g, "pidof", INTERNAL)
    require(pid.isdecimal(), "process_missing_or_ambiguous")
    mem = shell(g, "dumpsys", "meminfo", "-s", INTERNAL)
    cpu = shell(g, "dumpsys", "cpuinfo")
    try:
        status = shell(g, "cat", "/proc/" + pid + "/status")
    except Blocked:
        # Some system images restrict process details. Do not elevate privileges.
        status = ""

    events = shell(g, "logcat", "-b", "events", "-d", "-s", "am_anr", "am_crash", "-v", "tag")
    app_events = [line for line in events.splitlines() if INTERNAL + "," in line]
    require(shell(g, "pidof", INTERNAL) == pid, "process_changed")
    return pid, [
        number(r"^\s*TOTAL(?: PSS:)?\s+([0-9,]+)\s", mem),
        number(r"^VmRSS:\s+(\d+)", status),
        number(r"^Threads:\s+(\d+)", status),
        number(r"^\s*([0-9.]+)%\s+" + pid + "/" + re.escape(INTERNAL) + ":", cpu),
        sum("am_anr" in line for line in app_events),
        sum("am_crash" in line for line in app_events),
    ]


def record(shell, network_check, folder, guests):
    path = folder / ("observations-" + uuid.uuid4().hex + ".csv")
    started = time.monotonic()
    previous = {}
    with path.open("x", newline="") as output:
        writer = csv.writer(output)
        writer.writerow(["lab", "elapsed_s", "wifi_pair", "pss_kib", "rss_kib", "threads",
                         "cpu_percent", "buffered_anr", "buffered_crash"])
        for minute in range(121):
            due = started + minute * 60
            time.sleep(max(0, due - time.monotonic()))
            network_check()
            for guest in guests:
                pid, data = sample(shell, guest)
                require(previous.setdefault(guest, pid) == pid, "process_restarted")
                now = time.monotonic()
                require(now - due < 60, "sampling_gap")
                writer.writerow([guest[0], round(now - started, 2), "distinct", *data])
                output.flush()
                require(not any(data[-2:]), "review_buffered_anr_or_crash")
            if minute == 0:
                started = time.monotonic()
        print("Sample series ended. Review missing readings and independent evidence before qualification.")
