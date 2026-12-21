# Android 15 and 16 performance · RC1.1

The reference is release/1.1.0-rc1 at cd2c398. The updated application, instrumentation and build definitions are at 8ec06433f8e5dd355f64251ba1a3582ab5390975. Later revisions add host tooling and documentation. All workloads use synthetic data. The test variant is debuggable. Signing, device speed and build optimization can affect results.

## What changed

The previous UI created a full scroll container and an animated progress indicator before loading preferences. The animation continued to request frames during expensive vault work. A slow software-rendered emulator showed large RenderThread activity while waiting. The previous API 36 default-motion attempt stalled and a separate run succeeded with the animator scale set to zero. Those observations motivated removing the indeterminate animation. They do not isolate the cause of every stall. Android service failures before package installation have a separate origin.

The updated first view is opaque and static. One background task reads the appearance and vault presence. Compatible pages reuse their container after dropping all child views. Posted scroll work and network results are checked for staleness. A static accessible status remains during vault work. Password derivation, Android Keystore, secure windows and the lock policy remain in force. The lab runner checks progress, ten English/Arabic views, empty PIN on relock, authenticated return to Settings and synthetic NXB1 restoration in separate processes.

## Reproduction

Use two separate empty x86_64 AVDs, one per API, portrait, default animation speed, 480 × 854 at 240 dpi, 4 KiB pages. Disable external access and enable airplane mode. Use normal Debug APKs built on the same host with the same debug certificate. Ensure adb and aapt2 are on PATH. Use a fresh output directory. Substitute the selected API and serial.

```sh
python3 tools/lab_pair.py --emulator emulator-5584 --api 35 --dedicated-offline-lab \
  --old /lab/rc1-debug.apk --new /lab/rc11-debug.apk --output /lab/api35-pair
```

The order is fixed. Code 35 is installed first. Code 36 replaces it in place. Guest load, background optimizations and caches can favor the second build. Repeat the following separately with each installed version to isolate launcher settling and rotation. Use different file names for every run.

```sh
python3 tools/lab35.py --api 35 --emulator emulator-5584 --dedicated-offline-lab --settle-home --counts 1 1 30 0 --output /lab/home.csv
python3 tools/lab35.py --api 35 --emulator emulator-5584 --dedicated-offline-lab --counts 1 0 0 20 --output /lab/rotate.csv
```

Cold requires a new process. Warm requires a new activity in the same process. Return requires evidence of backgrounding and a timed HOT launch with unchanged PID. Rotation checks both orientations and process continuity. App focus is required throughout. Four consecutive misses normally halt a run. The isolated runs used a stop threshold of eight. A nonzero exit and unconfirmed rows remain in the results even if a separate test passes.

Times below are medians in milliseconds for confirmed trials. TTID uses Android TotalTime. TTFD uses the app's reportFullyDrawn marker for the login form. Each build had exactly 60 successive Displayed and Fully drawn pairs. The ordered Displayed values matched every cold and warm TotalTime, allowing repeated durations to be resolved without discarding rows. A launch marker does not include PIN verification. Instrumentation timing is approximate because UI polling runs at 300 ms intervals. Jank comes from dumpsys gfxinfo at the end of an isolated workload. Counts across workloads can differ.

## Paired results

WHPX, SwiftShader, 2 vCPUs, 2 GiB memory, AOSP x86_64 revision 2. Emulator 37.1.11 on API 35 and 37.3.10 on API 36. All 240 cold and warm starts met state and focus checks. The table includes every one of them. Values are median / nearest-rank p95 in milliseconds. The last column counts cold login reports within 2 seconds.

| OS | Code | Cold TTID | Cold TTFD | Warm TTID | Warm TTFD | Cold login ≤ 2 s |
|---|---|---:|---:|---:|---:|---:|
| 15 | 35 | 1966 / 2687 | 2438 / 3465 | 677.5 / 1005 | 1107 / 1701 | 1/30 |
| 15 | 36 | 1448 / 1702 | 1758.5 / 2179 | 541 / 727 | 826.5 / 1209 | 26/30 |
| 16 | 35 | 1619 / 2024 | 1999.5 / 2515 | 294.5 / 572 | 763.5 / 1080 | 15/30 |
| 16 | 36 | 1761.5 / 2443 | 1924 / 2573 | 338.5 / 657 | 627 / 943 | 19/30 |

The API 35 cold login median dropped 27.9%. API 36 had a smaller 3.8% reduction with a higher p95 and slower first frame. Two seconds is a target, not a guaranteed ceiling. No launch measurement quantifies end-to-end login with an existing encrypted vault.

| OS | Code | Cold | Warm | Immediate return | Rotation in mixed sequence | Confirmed |
|---|---|---:|---:|---:|---:|---:|
| 15 | 35 | 30 | 30 | 16 | 17 | 93/110 |
| 15 | 36 | 30 | 30 | 14 | 15 | 89/110 |
| 16 | 35 | 30 | 30 | 0 | 20 | 80/110 |
| 16 | 36 | 30 | 30 | 0 | 19 | 79/110 |

Both paired commands exited nonzero. A launcher transition can still be in progress when a rapid return starts. Android often supplied UNKNOWN with no TotalTime. This remains unconfirmed even with a matching PID and app focus. The API 35 isolated two-second Home test confirmed 30/30 for each build (140 → 130.5 ms), with 148/335 → 184/560 janky frames (44.18% → 32.86%). The separate rotation test confirmed 20/20 for each build, with jank of 21.56% → 17.96%. These are distinct workloads. The lower rate on return coincided with more total frames and more janky frames. Graphics work still warrants profiling.

## UI and migration

The updated capture variant passed 10 real views, relock, return with the correct PIN, restore and reopen on both accelerated guests. Synthetic first creation took approximately 10.728 s on API 35 and 10.398 s on API 36. The single measured unlock per version took 7.935 s and 7.891 s respectively. No animation-scale override was used. No app crash or ANR was found in the retained accelerated guest event buffers at the end of these runs. This cannot rule out earlier discarded events. The exported screens are app-private synthetic renders from API 36.

## Slow-host incident

A separate Android 15 TCG guest initially lost focus to a System UI ANR. Two incomplete sequences stopped after four consecutive misses. The later full sequence confirmed 99/110 (30 cold, 29 warm, 24 returns, 16 rotations), with ten unconfirmed and one timeout. The confirmed TTID medians were 13063 ms cold, 4439 ms warm and 2263 ms HOT. The historical RC1 sample was 95/110 with 20482.5 ms cold and 8187 ms warm. Host contention and guest state differed between runs. These TCG numbers cannot predict handset latency. The last process sample had 18/18 janky frames.

One app ANR occurred at the transition between cold and warm in round 17. Android waited 5017 ms for a FocusEvent. The framework reported 106 ms for performPause. The sampled main stack was in BinderProxy.transactNative from IActivityClientController.activityPaused via PauseActivityItem.postExecute. The guest reported load 11.72. This stack is consistent with an IPC wait after the activity callback. A single sample cannot attribute the entire delay. Shell observations can overlap an ANR. The incident remains a failure regardless of launch counts. Collect a system trace with binder, scheduling and frame timelines on a less contended guest and physical hardware before closing this issue.

The API 36 software guest repeatedly lost system_server while starting services or installing packages. No successful app start is credited there. The first Windows emulator also failed to boot API 36 reliably. The successful accelerated API 36 pair used the separate 37.3.10 emulator. An isolated follow-up was obstructed by an ANR dialog with three system events and no Mesh event in its buffer. Both builds stopped after eight consecutive unconfirmed attempts in each workload. Do not infer settled-return or rotation success from these blocked trials.

The separate API 35 internal ID upgraded 35 → 36 using the lab certificate. Package, UID and firstInstallTime persisted and both versions launched. No encrypted record was created during this package-level check. The synthetic capture migration is a different test. Historical 1.0.2 signing, physical devices, 16 KiB runtime and production qualification remain open.

For ordered launch evidence run `python3 tools/display_metrics.py build-36.csv display.csv 36`. The event file schema is build,timestamp,phase,ms,cold. The last field is an unused log hint. Trial identity always comes from the validated launch CSV.

A reverse-order sensitivity check used a new guest for each build. The code 36 guest was blocked by an ANR dialog on all eight attempts, with four system events and zero app events observed. The subsequent code 35 guest confirmed 20 cold and 20 warm launches under a different host load. This comparison cannot establish an effect. The successful paired run above remains the basis of the timing table.

The Linux API 35 capture run also completed all ten screens, manual relock and successful unlock, synthetic restore and separate process reopen at default animation scale. The corresponding creation and unlock intervals were about 118.9 and 98.9 seconds with software emulation. No production PIN, identity or network traffic was used.

## One-hour observation

The first short monitor terminated with its parent session. A separate API 35 TCG monitor completed 3604.89 seconds with 41 samples. The debug process was available in 38. RSS ranged from 114268 to 167320 KiB, threads from 15 to 23, and open descriptors from 81 to 131. The 31 PSS readings ranged from 32737 to 45184 KiB. All 38 readable data/cache samples were 40/8 KiB with zero running app services observed. The workload included 110 trials, restarts and later background time while internal and capture checks ran. This is not a continuous foreground soak or proof of leak freedom. One package ANR and no package crash events were recorded. The mixed workload remains below the stability target.
