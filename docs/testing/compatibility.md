# Android compatibility

All emulator observations use x86_64 software emulation. The earlier measurements below targeted API 35. The current RC1.4 branch targets API 37, compiles against platform 37.2 and still supports API 26. Requalify the new target on devices before distribution. The SDK used for compilation is not a runtime result. Only the API 26, 35 and 36 images were provisioned for this campaign. Other OS versions require execution on the appropriate image or device.

| Android | API | Result | Review boundary |
|---|---:|---|---|
| 8.0 | 26 | PARTIAL | Two internal package replacements, PIN unlock, ten bilingual test viewports, Android Keystore, synthetic NXB1 restore, process reopen and full guest reboot observed. System UI reported an ANR separately during boot. Tor service unavailable below API 29. |
| 9 | 28 | NOT RUN | Cleartext disabled. Tor has the same upstream lower bound. |
| 10 | 29 | NOT RUN | First supported upstream FileObserver constructor. Verify real service startup and document-provider access. |
| 11 | 30 | NOT RUN | Verify scoped access, content grants and insets with soft keyboard. |
| 12 | 31 | NOT RUN | Explicit exported flags, no background service start expected. Validate lifecycle and extraction rules. |
| 13 | 33 | NOT RUN | Test platform Back callback and current permission behavior. |
| 14 | 34 | NOT RUN | Recheck service and PendingIntent restrictions with the pinned dependency. |
| 15 | 35 | PARTIAL | [Comparison](performance-comparison.md), [incident](android-15-root-cause.md) and [stability](stability-report.md). 4096-byte pages. |
| 16 | 36 | PARTIAL | Signed internal install, slow launch, separate instrumented startup ANR. See below. |
| 17 platform | 37 | NOT RUN | SDK present. No additional runtime verified. |

The internal and unsigned production APKs are non-debuggable. Only INTERNET and ACCESS_NETWORK_STATE are declared. There is no camera, notification, foreground-service or broad storage permission. QR input uses an image chosen through the system picker. Runtime denial for a permission the app does not request cannot count as a passing camera test. The app uses system document intents without a FileProvider or embedded WebView. Untrusted providers can retain an export. Tor uses a bound, non-exported service with explicit teardown. No long-running foreground service type is declared. Validate service behavior under Android background limits before expanding its scope.

All APKs passed static ZIP alignment checks. The pinned libtor.so payloads cover arm64-v8a, armeabi-v7a and x86_64. The two 64-bit ELF images met 16 KiB LOAD alignment and congruence checks. No 16 KiB kernel or physical ARM64 device was exercised. Legacy x86-only phones cannot install the current build. Limited memory, variable host load and software-rendered 480 × 854 screens are specific to the lab. A 4 KiB result does not qualify 16 KiB operation.

## API 36 incident

On the first AVD, the system process restarted several times. Logs showed ConnectivityModuleConnector reporting loss of the network stack after earlier Android service ANRs. Both streamed and push-based installations lost the package service. The separate multi-threaded TCG run also had a 68-second system watchdog stall before installation. After recovery and user unlock, the signed clean candidate installed with airplane mode enabled. The shell timed out at 27,685 ms, but Android recorded the initial display at 35,610 ms and a later window check found the Internal activity focused.

A separate instrumented .capture process had an Android startup ANR at 13:50:16 guest time. Its Activity onCreate completed at 13:50:28, after the ANR. In two attempts, Home was not confirmed after pressing Create and the test ended at en-0. No committed vault file was observed on the second inspection. One CPU sample showed only 2% guest idle time. This cannot isolate Keystore, PIN verification, scheduling or rendering as a sole cause. Retain the failures. Repeat on an accelerated API 36 host and ARM64. No production setting was weakened.

An additional accessibility trial on the same disposable API 36 image set Android animator_duration_scale to 0 with the same APK and the same test deadlines. All ten view checks completed. Different system load, cache state and animation settings prevent attribution to animation alone. This diagnostic observation is not a fix. Reproduce with a warm and cold system, comparing static loading text against the indeterminate loading indicator on matched accelerated hosts.

The same reduced-motion trial also passed the synthetic NXB1 restore and a separate process reopen using the Android 16 Keystore. This exercises storage code after the successful view run. It does not establish successful migration via a real document provider or the behavior on a default device.
