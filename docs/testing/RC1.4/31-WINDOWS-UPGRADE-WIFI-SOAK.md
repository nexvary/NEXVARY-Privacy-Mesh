# Build 39 Windows verification, 27 December 2026

Application source [2bbb07e](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/2bbb07e2a3546bd0a622e1b9ce152b48bf63446d). Ordinary debug APK SHA-256 `097857bf9b2833084c0ec35867cdce7845a49711079d9bdccbe0a7ae1be46780`. The installed base APK on API 37 and the private GitHub draft asset match. No production signing or public release. The changed Kotlin code belongs to androidTest only.

## Populated debug upgrade on Android 17

The baseline was built locally from 068d3a3d559791f271ea74605b050b9a04d95a06, version 38, target SDK 35. Its debug APK SHA-256 was `feccca28e90499c620d797e913a3335830a1cee5fa6a4b4dbc44a90df0119cb4`. The same existing lab debug certificate signed both versions (SHA-256 `28098b551aa1ea32d8b129919ad690a176cb56b2c94dc491b8097c5773cca879`). Package `com.nexvary.privacymesh.debug` was updated in place to version 39, target SDK 37. This does not test the separate Internal application ID or a production signer.

The original Capture-only test refused Debug before creating records. A separate instrumented test copy was limited to the named emulator with an explicit synthetic marker. On the empty guest, 38 was reinstalled before seeding. The ten-view scenario created a synthetic vault, restored a legacy sample, then seeded 250 contacts. The runner verifies contact names, IDs, timestamps and verification flags together with identity and theme via a stored digest, and checks Arabic and 90-day retention separately. The same checks passed on 38, after installing 39 with adb install -r, after force-stop and again after each network series. First install time stayed 07:27:41 EET through the 07:36:23 update. No user vault was used.

## Virtual Wi-Fi on the upgraded APK

Windows WHPX, Android Emulator 37.3.10, Android 17 x86_64 userdebug. Mobile data was disabled for each series and re-enabled afterwards. A guest tcpdump capture on wlan0 bracketed each request. Passive owner counters in IPv4 and IPv6 OUTPUT counted app traffic without blocking or redirecting it. The temporary chains were removed and their absence checked. Boot-time launcher/System UI ANRs were observed under load. No matching app crash or ANR appeared in the checked guest events.

| Run | Request | Verified in ms | Frames saved | UID SYN | UID outbound packets |
|---|---|---:|---:|---:|---:|
| A1 | Tor exit | 19437 | 2976 | 4 | 730 |
| A2 | Onion HTTPS | 11513 | 280 | 2 | 116 |
| A3 | Tor exit | 9107 | 174 | 2 | 63 |
| A4 | Onion HTTPS | 13747 | 282 | 3 | 111 |
| B1 | Tor exit | 6271 | 141 | 2 | 57 |
| B2 | Onion HTTPS | 12098 | 275 | 2 | 109 |
| B3 | Tor exit | 5568 | 133 | 2 | 58 |
| B4 | Onion HTTPS | 14816 | 276 | 2 | 107 |

A3 saved 174 of 180 received packets despite zero reported kernel drops. The entire series was repeated in immediate mode (B), with all 825 received packets saved. The idle baseline had 14 frames in A and no UID traffic. B idle was empty and provides no independent evidence. All eight active windows had confirmed responses and positive app traffic. Across 4,537 saved active frames meshpcap found zero test markers, DNS queries to port 53, port 853 requests or recognized plaintext HTTP requests. The app counters for TCP 53/853/80 and UDP 53/853 were zero. No IPv6 app traffic was observed. These measurements cannot rule out other flows, encrypted DNS, split markers, untested protocols, physical radio behavior or network switching. Guest captures include system traffic.

## Reproduction on disposable guests

1. Use a clean x86_64 userdebug AVD named MeshVerify39 on port 5584. In isolated source copies old38 and source under a lab directory, run `python tools/rc14/prepare_disposable_test.py PATH_TO_COPY` from the current checkout for each copy. Build each copy's ordinary Debug and DebugAndroidTest APKs with the same existing lab signer. Supply the exact candidate separately.
2. Run `tools/rc14/upgrade39.ps1 -LabRoot LAB -AdbPath ADB -Candidate APK` on Windows. This wrapper includes a fresh-guest precondition added after the interactive run. It was syntax-checked separately. The test actions were exercised in the Windows session.
3. With that disposable guest only, disable virtual mobile data, push wifi39.sh to /data/local/tmp and run it via adb shell su 0 sh. Save the guest output locally as wifi2.log. Restore mobile data even if the test fails. Copy mesh39b-1.pcap through mesh39b-5.pcap from /data/local/tmp to the private log directory and run `python tools/rc14/check_wifi39.py LOG_DIRECTORY`. No PCAPs, vault data, screenshots or private keys are committed.

## Android 15 continuous run — last verified checkpoint, completion pending

On 27 December 2026 at 07:20:12 EET the isolated MeshStability AVD launched the Capture runner with scenario `endurance-2h`. It starts the 7,200,000 ms elapsed-realtime loop after synthetic provisioning and the initial UI checks. The ordinary Debug APK was used for the upgrade and Wi-Fi runs above. The endurance test uses a separate Capture build.

At 08:57:02 EET the last sampled record was `settings,564,149,179992,39,137` (zero-based index). The workload reached 565 unlocks, with the first 50 wrong PIN attempts rejected. The process was still PID 1967, with 17 Binder threads among 39 threads. No matching app crash or ANR was seen in the sampled event buffer at 08:55:43. This is a checkpoint after approximately 94 minutes of cycling. It does not certify two hours of operation.

For final verification recover the local runner output, timestamps and synthetic CSV from the same Windows run. Require the terminal `MESH_LAB_OK` marker with the pause-during-authentication check and corroborating elapsed time. Run `python tools/rc14/summarize_endurance.py cycles.csv --timed` to verify ordering and resource measurements. A valid partial sequence alone cannot establish completion.
