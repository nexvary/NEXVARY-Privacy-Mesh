# Android 15 launch investigation

**P0 stays open.** In the captured 1.1.0 debug run the foreground ANR dialog belonged to System UI. Mesh displayed a frame after the launch command timed out. This distinguishes an Android launch timeout, loss of focus and an application ANR. Slow rendering inside the app is a separate concern.

## Evidence from the original test state

The [original guest events](evidence/android35/old-events.csv) and [fresh provisioning events](evidence/android35/new-events.csv) omit identifiers, paths and message bodies. Times are local to each guest.

The lab ran API 35 x86_64 with 4 KiB pages under software CPU emulation and SwiftShader, with two guest CPUs, 480 × 854 pixels and 2,560 MiB configured by the emulator. Airplane mode was enabled, Ethernet and Wi-Fi down. The installed 1.1.0 debug APK had SHA-256 `b5c29ee5bca18532bbf5cd2eb9108bc0f4aaf1a2faa63be51b683319912a727f`. These observations do not characterize the production 1.0.2 APK.

| Guest clock | Observation from events, system or main buffer |
|---|---|
| 08:34:33.838 | Android recorded an ANR in System UI. ActivityManager later attributed it to incomplete process startup. |
| 08:36:33.647 | System UI KeyguardService execution timed out. |
| 08:36:33.819 | ActivityTaskManager logged START for MainActivity. |
| 08:37:12.144 | Android recorded the Mesh process start, **38.325 seconds after START**. |
| 08:37:21.900 | The activity create callback completed. |
| 08:37:23.647 | Resume completed in 866 ms. |
| 08:37:35.015 | Android logged the first display after 63,564 ms. The shell had returned timeout with WaitTime 63,077 ms. |

The system clock timestamps bracket separate events. Android measures the display interval from its own earlier launch origin. The ten-second difference between process creation and activity creation cannot be attributed to one specific method from these logs.

* The stock Settings control timed out at 21,750 ms. Guest load averages over one minute were 25.72 and 24.24 around the first launch, with 1,848,236 and 1,778,888 KiB available. Scheduling contention is plausible. Those samples do not establish guest memory exhaustion.
* The captured events included one System UI, four phone and three media-provider ANRs. The later focused window was the System UI ANR dialog. Both recorded Mesh exits were user-requested force-stops. No Mesh ANR was identified in this window. A small sample cannot exclude other app freezes.
* A separately provisioned one-vCPU API 35 image also hit System UI and phone ANRs. At 08:39:07.104 Watchdog killed system_server after 63 seconds of main-thread blockage. Its stack showed BatteryService broadcasting while waiting for the ActivityManagerService lock. Package installation failed with the package service unavailable. This occurred before Mesh ran there. This is an independent failure of the guest, not a successful fresh-install test.
* The observed timeout came from Android's activity manager without waiting on a UI selector. No WebView, coroutine dispatcher or automatic Tor startup participates in this launch path. There was no native crash signature associated with this launch. Unexercised network, camera and native features require separate validation.

## What changed in RC1

In the original activity, attachBaseContext read preferences synchronously. Resume registered a connectivity callback before rendering login. These could block on storage or Binder. Their individual wall times were not captured. The original vault existence check already used a worker.

RC1 renders a protected opening screen in onCreate, then reads UI preferences on the disk executor. It keeps connectivity registration off the login path and on a separate executor. Vault work remains asynchronous. Activity generation checks suppress stale callbacks after pause. Rotation records only the selected tab and scroll position, with reauthentication required. Debug StrictMode logs disk and network access on the main thread. The activity calls reportFullyDrawn after constructing the login or error view. First display alone therefore does not establish a usable login screen.

These changes reduce exposure to blocking operations. They cannot fix a system_server stall before the app process exists. A matched rerun on a healthy accelerated host and physical Android 15 hardware remains necessary. Verify first display, login readiness, unlock, navigation, rotation, denial and recovery separately. Preserve Android timeouts and the identity of any failing process.

## Reproduction and evidence handling

Use disposable synthetic AVDs only. Reboot without a snapshot, wait for boot completion and check package and activity services before installation. Enable airplane mode, verify disconnected interfaces, install the isolated debug variant and repeat the procedure with a clean AVD. Collect system control measurements separately. Keep raw logs and traces local. The [timing report](performance-comparison.md) and [stability report](stability-report.md) include numeric evidence and limitations.

## Reboot and paired trials

Both guests reproduced Android watchdog failures **before** any new application launch. The 1-vCPU [provisioning retry](evidence/android35/clean-events.csv) blocked for 67 seconds during VoiceInteractionManagerService user initialization. The original guest blocked for 74 seconds in the BatteryService broadcast path waiting for ActivityManagerService. Both encountered System UI startup ANRs. The second guest was paused, then released. The original guest automatically restarted its system server and completed boot after 641,036 ms. The host had no KVM device and a shared four-core CPU quota. Fewer concurrent guests and removal of build load changed the resource conditions.

A clean 1.1.0 debug rebuild was installed on the original guest, with its installed digest verified. The Settings control timed out at 23,282 ms. The first Mesh request timed out but Android recorded a subsequent frame. The System UI ANR dialog regained focus over all three subsequent trials. We recorded those failures and then selected **Wait** in that verified Android dialog before the RC1 launches. This manual intervention and time since boot confound the comparison. No timeout was raised in the app, no watchdog was disabled, and no system process was force-stopped to clear the dialog.

The [rebooted guest events](evidence/android35/reboot-events.csv) show process, callback, launch and selected system events. Event logs were captured in separate baseline and RC1 windows. Android permitted directory listing of ANR traces but denied shell read access to their contents. System Watchdog stacks came from the system log. No privileged access was used. The absence of an application ANR in these event windows cannot exclude an app hang. There are no local Android Vitals aggregates.
