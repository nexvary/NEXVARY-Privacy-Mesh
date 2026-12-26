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
