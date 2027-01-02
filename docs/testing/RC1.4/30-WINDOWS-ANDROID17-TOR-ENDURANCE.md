# Windows emulator verification for build 39

All Android runs below use application source [2bbb07e](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/2bbb07e2a3546bd0a622e1b9ce152b48bf63446d) on Windows with WHPX and Android Emulator 37.3.10. The ordinary debug APK is the existing private draft artifact. The Capture package and LabRunner are separate test builds. The new audit scripts do not alter the Android app.

## Android 17 local network permission

On an isolated API 37 x86_64 AVD, installed the ordinary debug APK and created a synthetic vault. From Share, opened Local Wi-Fi exchange and confirmed the action. Denying the Android prompt left ACCESS_LOCAL_NETWORK ungranted. On the next explicit attempt, allowing the permission granted it. Neither decision resumed a transfer. After unlocking and explicitly requesting the feature again the peer form became available. Revoking permission with the package manager and relaunching returned to the locked flow. After unlock no peer form had been resumed. Final package inspection confirmed the permission was revoked.

The launcher and System UI displayed ANR dialogs during startup under host memory pressure. One UI automation process exited with code 137. The completed run followed guest stabilization. No matching Privacy Mesh crash was present in the guest crash buffer.

## Tor and packet observations

The Capture instrumentation used two opt-in scenarios. The Tor Project exit check requires IsTor=true and never prints an IP. The onion scenario checks the app's normal URL policy, fixed proxy, TLS and response body against DuckDuckGo's public onion robots.txt. Times include service startup.

| API 37 run | Circuit | Verified response | Frames | External TCP SYNs |
| --- | ---: | ---: | ---: | ---: |
| Tor exit check, virtual cellular | 6.058 s | 8.392 s | 172 | 2 |
| Onion HTTPS, virtual cellular | 5.848 s | 12.920 s | 277 | 2 |

The two captures above and an earlier cellular pair (159 and 258 frames) contained no matching plaintext test markers, DNS to port 53, traffic to port 853 or recognized plaintext HTTP requests. Ethernet counters cover the guest, without per-UID attribution. A header-only idle file was inconclusive. The initial Wi-Fi tests succeeded at the application layer but only four frames were captured for the onion request. The other Wi-Fi trace included five DNS queries matching system-domain patterns and one generate_204 connectivity probe. The Wi-Fi capture is insufficient for clearance. The cellular runs disabled Wi-Fi on the disposable guest only and restored it afterwards.

Use `python tools/rc14/meshpcap.py <pcap>` on a fresh classic Ethernet capture started before the request. Android Emulator 37.3.10 stores console captures under the AVD's console_out directory. Confirm a successful request independently. No raw traces or vault contents are committed. The scan does not reassemble TCP, decrypt TLS, prove absence of DNS over HTTPS or exclude all IPv6, interface switching or background leaks.

## Android 15 endurance

The first attempt stalled at identity creation after a System UI ANR. It was force-stopped before recording cycles. The restarted Capture instrumentation completed in one process, PID 2636, from 06:13:18 to 07:03:53 UTC+02 on 2026-12-27. The runner returned MESH_LAB_OK including the final pause-during-authentication check at 3,031,067 ms. There were no matching crash-buffer entries. Android reported force-stop exits at the interrupted attempt and after instrumentation finished. This is a 50-minute run, not two hours.

The exact 750-row sequence passed `python tools/rc14/summarize_endurance.py cycles39.csv`. Local synthetic CSV SHA-256 was `caba3546302e6f4d29e0438eff8c3c19377b284cb3d8f2082d3b4f7ad0612df1`.

| Action | Count | Median ms | P95 ms | Max ms |
| --- | ---: | ---: | ---: | ---: |
| Wrong PIN rejected | 50 | 14692.5 | 22470 | 26743 |
| Unlock | 200 | 9478.5 | 18602 | 24097 |
| Home | 250 | 123 | 263 | 507 |
| Settings | 250 | 124 | 317 | 493 |

| Unlock samples | First 20 median | Last 20 median | Peak |
| --- | ---: | ---: | ---: |
| RSS KiB | 179126 | 179332 | 182196 |
| Threads | 30 | 35 | 35 |
| File descriptors | 136 | 136 | 139 |

Authentication was slow under emulation. The workload partly overlapped a second emulator. Thread count increased by five and merits longer observation. RSS and descriptor medians were close across the two windows. These measurements do not establish a leak-free runtime. The credential protection settings were unchanged.

## Delivery

Ordinary debug APK SHA-256 `097857bf9b2833084c0ec35867cdce7845a49711079d9bdccbe0a7ae1be46780`. The Android 17 install source, previously verified Android 16 installation and private GitHub draft asset matched. Test instrumentation is separate. No app source modifications were needed for these follow-up checks. The production signing, populated upgrade, extended two-hour and physical-device gates remain open.
