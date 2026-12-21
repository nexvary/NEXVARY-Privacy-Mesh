# API 35 performance comparison

See [the RC1.1 follow-up](android-15-16-performance.md) for the paired API 35 and 36 protocol.

The product target is an initial interface within two seconds where possible. Measure both the first displayed frame and the usable login screen. The results below apply only to software-emulated debug builds under host contention. Device and production latency remain unknown.

## Original 1.1.0 run

| Measurement | Observation |
|---|---|
| First cold launch | Android shell timed out at 63,077 ms. Framework time to initial display (TTID) was 63,564 ms. |
| Second available cold display event | 27,848 ms. The shell still timed out. |
| Cold resume callback | 866 and 1,126 ms in the two captured cold launch events. This excludes work before resume and subsequent drawing. |
| Initial graphics sample | Three frames, all janky, three missed vsyncs and three slow UI-thread frames. No meaningful percentile can be inferred. |
| Stock Settings | Timeout at 21,750 ms. |
| Manual return | HOT in 5,753 ms. This return is separate from the scripted cycles. |
| Scripted cold | 0/2 confirmed. WaitTime was 26,783 and 24,940 ms. The app eventually obtained focus both times. |
| Scripted warm | 1/2 confirmed at 6,280 ms. A second reported 5,584 ms but lost focus to an ANR dialog. |
| Scripted background return | 1/2 confirmed at 5,922 ms. One lost focus. |
| Scripted rotation | 1/1 showed the requested orientation with the same process and app focus. The original script did not verify the starting orientation. |
| Resource samples | 141,736–159,748 KiB RSS, 21–23 threads, 116–125 file descriptors. Two process lifetimes. PSS dump timed out. |

See [the original seven rows](evidence/android35/initial-baseline.csv) and [the event chronology](android-15-root-cause.md). Android WaitTime counts the shell wait. TotalTime reports the framework launch duration. A timeout is censored and must never be treated as a successful timing. Shell duration also includes diagnostic commands and is unsuitable for TTID.

## Paired artifacts

| Debug build | APK bytes | SHA-256 |
|---|---:|---|
| Clean 1.1.0 rebuild | 29,208,594 | `0f6b22cd778cbcbedcef3fb04eafeaf82572f41f2b9ea12299b4eb6fadd4db05` |
| 1.1.0-RC1 trial | 29,251,074 | `c15d4e1d5a35bd08eb158a7259397672d440f9e6989177dab1ea31d865c4212d` |

The measured APK increased by 42,480 bytes (0.15%). The original installed incremental debug APK has a different digest. Do not pool incremental and clean baselines. Both paired APKs target the isolated debug package. A later rebuild must be identified separately.

No valid baseline time to fully drawn (TTFD) was recorded. RC1 now signals readiness from the login or recoverable error screen. The signal can precede completed rendering. Confirm the active view in a functional test. The opening indicator alone is insufficient. Unlock, post-login transitions, process CPU share, sustained idle costs and complete installed footprint require additional measurements. RSS includes shared pages. Cumulative CPU ticks reset on restart and cannot be averaged into a utilization percentage without an elapsed interval and clock frequency.

## Same guest after reboot

The clean 1.1.0 rebuild and RC1 used the same AVD, offline debug package, test certificate and shell launch command. The baseline ran first. The saved [baseline rows](evidence/android35/reboot-baseline.csv) and [RC1 preflight](evidence/android35/rc1-preflight.csv) are separate from the endurance run.

| First cold request | 1.1.0 | RC1 |
|---|---:|---:|
| One-minute guest load before trial | 24.39 | 24.16 |
| Guest memory available (KiB) | 1,750,148 | 1,663,496 |
| Android shell result | Timeout | COLD with focus |
| Android WaitTime (ms) | 33,820 | 13,788 |
| Framework TTID (ms) | 47,504 | 13,628 |
| Framework TTFD (ms) | Unavailable | 27,676 |
| Create callback (ms) | 6 | 1,068 |
| Resume callback (ms) | 712 | 43 |
| Sampled RSS (KiB) | 137,128 | 141,348 |
| Threads | 18 | 20 |
| Open descriptors | 114 | 124 |

RC1 displayed sooner in this pair but missed the two-second goal. It shifted visible work into creation and still skipped frames. A faster resume callback does not establish a faster overall initialization. The first RC1 login or error readiness signal came 14,048 ms after TTID. These are individual samples under changing host load. The System UI dialog was cleared between builds and installation order was fixed. These measurements cannot isolate the causal effect of the code change.

The baseline warm and HOT returns reported 14,945 and 4,453 ms but both lost focus. Rotation was also unconfirmed. At the end of the baseline cycle PSS was 46,684 KiB, RSS 164,700 KiB and the graphics dump timed out. The RC1 installed base APK occupied 28,572 KiB by du. This excludes extracted code, runtime compilation and user data.

## Measured RC1 lifecycle run

The [lifecycle CSV](evidence/android35/rc1-trials.csv) contains 110 launch, return and rotation attempts over 3,446.29 seconds. Timings use only confirmed Android TotalTime readings. Rotation has no launch duration. A result with missing focus stays unconfirmed, even when a subsequent event suggests recovery.

| Trial | Observed | Attempted | Requested | Timeout | Other or unconfirmed | Median (ms) | Range (ms) |
|---|---:|---:|---:|---:|---:|---:|---:|
| Cold | 30 | 30 | 30 | 0 | 0 | 20,482.5 | 11,594–25,530 |
| Warm | 29 | 30 | 30 | 1 | 0 | 8,187 | 4,643–12,292 |
| Resume | 23 | 30 | 30 | 0 | 7 | 3,544 | 2,205–7,320 |
| Rotate | 13 | 20 | 20 | 0 | 7 | — | — |

Across all RC1 event windows including preflight, the system logged 61 fully drawn signals. The range was 12,930–44,196 ms. These mix launch states and do not form a paired cold-start statistic. There were 0 captured StrictMode violation messages associated with recorded Mesh process IDs. Detection is limited to the active policy and log window. Startup goals remain unverified on physical hardware.

### Time to readiness

After the separate preflight signal, the [event stream](evidence/android35/reboot-events.csv) repeated 30 groups in this order — a process start, the cold display and fully drawn pair, then the warm display and fully drawn pair. All 59 successful Android cold and warm TotalTime values matched their display events exactly. For those 30 cold launches, **median TTFD was 30,696.5 ms** (18,287–44,196). For the 29 confirmed warm launches it was 19,532 ms (12,930–35,407). The warm timeout on trial 2 had a later 14,389 ms display event. It remains excluded from the success medians. Readiness signifies the app's callback, not an independent check of user input or the login result.

Of the seven unconfirmed returns, four lacked a classified launch state despite eventual focus and three reported HOT without verified focus. Four unconfirmed rotations lacked focus. Three had focus without the required orientation evidence. A missing check cannot distinguish slow settling from a genuine transition failure. The suite closed with app focus, PSS 41,376 KiB and RSS 156,680 KiB. All 172 frames in the final graphics dump were janky. The last 16 retained Mesh exit reasons all showed forced stops. This history is shorter than the set of process restarts.
