# RC1.4 two-emulator rehearsal

Use a dedicated, isolated Linux desktop with KVM, a local display, Python 3.10+, JDK 17 and an SDK installed from trusted Android packages. Install stable emulator 36.5 or newer, platform-tools, recent build-tools, cmdline-tools/latest, and default x86_64 images for APIs 35 and 36 in advance. Keep other guests and phones disconnected. Provide host-level network isolation before launch. The launcher does not configure a firewall. Shared emulator Wi-Fi is local to this lab and does not authorize external requests.

Run from a private writable directory **outside Git**. Set REPO, ANDROID_HOME, APK and APPROVED_SHA256 locally. Obtain the digest from a separate trusted owner record, never the candidate itself. The same signed Internal build 39 must pass all checks. No fallback key or debug package is accepted.

```sh
python3 -B "$REPO/tools/rc14/test_pair.py"
python3 -I -B "$REPO/tools/rc14/pair.py" --sdk "$ANDROID_HOME" --apk "$APK" --sha256 "$APPROVED_SHA256"
python3 -I -B "$REPO/tools/rc14/pair.py" --sdk "$ANDROID_HOME" --apk "$APK" --sha256 "$APPROVED_SHA256" --launch-isolated-lab
```

Only the last command creates temporary AVDs and launches interactive guests. It checks distinct Wi-Fi addresses, Arabic API 35 and English API 36, verifies installed bytes, opens the apps and waits. ADB is for guest administration, installation and measurements only. No forwarding, file exchange or messaging through ADB. Distinct addresses do not prove peer connectivity. Confirm the displayed languages, create independent synthetic vaults and compare fingerprints manually. Use a private copy of [the directional checklist](../../field-kit/Directions-39.csv). Mark unavailable operations BLOCKED. Never clone app data. Use only app-supported actions and independently observe both endpoints.

Keep the guests open while testing. Enter OBSERVE only when ready to start a separate uninterrupted two-hour window. The private CSV contains aggregate samples at one-minute intervals. CPU is the platform reporting window. Missing values are unknown. Event counts are snapshots of the bounded events buffer and may repeat or omit events. Never sum them. Interruptions, changed processes, Wi-Fi loss, sampling gaps and observed ANRs or crashes stop sampling. Check timestamps and both rows per interval. No automated PASS or physical-device qualification is issued. Closing the launcher removes the temporary guests. Use synthetic data only and protect the working directory in case of an abrupt host shutdown.

### Disposable Windows Capture pair

Build with JDK 17 and the project SDK using
`gradlew.bat -PlabCapture -I tools/ci.gradle :app:ciVerifyRuntime :app:assembleDebug :app:assembleDebugAndroidTest`.
Use two empty AVDs named MeshTx (5574) and MeshRx (5576) on a shared
emulator Wi-Fi network with different 10.0.2.x addresses. Use an isolated
ADB server on 5047. From the checkout in PowerShell run

```powershell
python tools/rc14/capture_pair.py --sdk "$env:ANDROID_HOME" --install-fresh
python tools/rc14/capture_pair.py --sdk "$env:ANDROID_HOME" --discovery
python tools/rc14/capture_pair.py --sdk "$env:ANDROID_HOME" --mismatch
```

The first run compares independent identities, then exercises text,
a guest-generated 64 KiB file and rejection in both directions. The second
requires NSD resolution before each text transfer. The third verifies rejection
of a deliberately mismatched certificate fingerprint in both directions. ADB supplies control
arguments including expected endpoints and public fingerprints. Payloads
travel through LocalPeer and PeerChannel. Receipts compare hashes after a
temporary private cache round trip. This isolates transport from UI pairing,
vault persistence, physical Wi-Fi conditions and signed Internal RC qualification.
Do not use with personal devices or publish raw instrumentation output.
