# Android 15 stability and recovery

**The one-hour stability gate requires an uninterrupted measured window.** Boot, installation, test setup and separate AVD sessions cannot be added together to claim a pass. Repeated process restarts are useful lifecycle stress but do not establish steady-state resource stability.

## Protocol

Use the isolated debug application on a disposable offline API 35 emulator. Set SERIAL to its ADB serial. Verify the image, the installed build digest, airplane mode and disconnected interfaces first. Use a new output directory for each run. The monitor and the lifecycle runner operate concurrently.

```sh
set -eu
umask 077
: "${SERIAL:?Set the serial of the disposable emulator}"
run=$(mktemp -d)
python3 tools/lab35_test.py
python3 tools/lab35_monitor.py --emulator "$SERIAL" --dedicated-offline-lab \
  --output "$run/monitor.csv" --minutes 60 --every 90 &
monitor_pid=$!
result=0
python3 tools/lab35.py --emulator "$SERIAL" --dedicated-offline-lab \
  --output "$run/trials.csv" --counts 30 30 30 20 || result=$?
wait "$monitor_pid"
exit "$result"
```

The runner force-stops only the chosen lab app for cold starts. Warm launches recreate the task in the existing process. Background trials require another top resumed activity and a timed HOT return in the original process. Rotation trials check source and destination orientation, PID continuity and app focus. Original rotation lock is restored on normal exit or a handled failure. Four consecutive unconfirmed trials or timeouts stop the runner so an unhealthy guest can be investigated. Eight local classifier and command tests cover late focus, wrong state, reused PIDs, obscuring dialogs and missing observations. These are harness checks.

The monitor samples process presence, RSS, threads, accessible descriptors, CPU ticks, PSS, graphics counts, guest available memory, one-minute load, service records and application and cache size. A blank is unavailable. Counts reset at process restart. Check activity exit history and correlate crash, ANR, StrictMode and native diagnostics with the target process. Host sleep and disconnected intervals invalidate uninterrupted duration. A passing soak also needs a separate single-process run to test leaks.

## Coverage boundaries

The initial [baseline](performance-comparison.md) did not establish a one-hour window. System UI obscured two operations. The physical devices and live relays were outside these trials. Recheck each page, repeated synthetic lock and unlock, denial, connection loss during an operation, cancellation, service restart, synthetic restore, cache eviction, storage pressure, death during save, process restoration and abrupt reboot in dedicated fixtures. A launch-only run cannot establish any of these outcomes. No production accounts, peers or private vault content belong in this lab.

## Measured RC1 lifecycle run

The [monitor](evidence/android35/rc1-monitor.csv) collected 41 samples over 3,606.09 seconds from its monotonic start. The sample timestamps span at least one hour from monitor start. A Mesh PID was observed at 38 of 41 sampling points. Cold launches deliberately stop and recreate the process. Gaps during restarts and inaccessible counters prevent an uninterrupted single-process claim.

| Counter | Available samples | Observed range |
|---|---:|---:|
| RSS (KiB) | 38 | 116,336–165,204 |
| PSS (KiB) | 13 | 32,334–46,140 |
| Threads | 38 | 16–24 |
| File descriptors | 36 | 83–154 |
| Cumulative CPU ticks per process | 38 | 310–5,165 |
| Service records | 38 | 0–0 |
| App directory (KiB) | 38 | 40–40 |
| Cache (KiB) | 38 | 8–8 |

24 usable frame samples had 99.4%–100.0% janky frames. Graphics counters may overlap or restart between samples. No pooled frame rate or leak trend is inferred.

The RC1 [event capture](evidence/android35/reboot-events.csv), including preflight, recorded 0 Mesh ANR events and 0 Mesh crash events. It also recorded 80 ANR events in com.android.phone. The [launch counts](performance-comparison.md) include every timeout and unconfirmed trial. The monitored lifecycle sequence does not qualify authenticated workflows, prove a native crash-free session or establish the absence of leaks.

The active trial sequence lasted 3,446.29 seconds. The monitor continued after its last return. The 110 attempts comprised 95 confirmed observations, one warm timeout and 14 unconfirmed outcomes. A completed observation window does not meet the separate responsiveness and reliability criteria. The guest clock in event CSVs was two hours ahead of the host UTC clock for this reboot. Duration measurements use host monotonic time or Android event durations.

## Perfetto and process state after the run

We used Android Perfetto with linux.ftrace sched_switch and linux.process_stats after both scripts finished. Both snapshots matched the foreground lab package and PID, with 23 app threads identified in each process tree. No ftrace bundle flagged lost events. Timings below sum only complete switch-in and switch-out intervals on the same CPU. Raw traces and identifiers are excluded from the deliverables.

| Profile | Scheduler event span | Completed app intervals | Scheduled app time | Main-thread time |
|---|---:|---:|---:|---:|
| Idle foreground, requested 15 s | 14.203 s | 0 | No complete interval | No complete interval |
| Graphics and memory diagnostics, requested 12 s | 11.862 s | 38 across 7 threads | 217.39 ms | 12.80 ms across 7 intervals |

The separate process-state check returned sleeping entries. The second trace deliberately included dumpsys gfxinfo and meminfo requests to identify measurement overhead. The diagnostic workload is different from normal user input. These traces exclude startup and cannot establish where launch time was spent. The idle result does not establish zero resource usage beyond this brief observation.
