# Privacy Mesh Field Qualification Kit

Run the same Python 3.10+ checks on Windows and Linux. Install Android SDK Platform-Tools, a stable Build Tools version with aapt2 and apksigner, and JDK 17. The kit does not download dependencies. The wrappers look in ANDROID_HOME, ANDROID_SDK_ROOT, normal SDK locations and the SDK containing adb on PATH. Use --sdk to choose a specific directory and JAVA_HOME to choose Java.

## RC1.4 build 39

The internal candidate must target API 37 and declare exactly INTERNET, ACCESS_NETWORK_STATE and ACCESS_LOCAL_NETWORK. The field report records the target SDK and whether the permission inventory matches. The pinned legacy build 38 follows its original digest check.

Start with `./Start-Nexvary-Testing.ps1 -Action Plan`. When an independent owner record exists, pass `-Apk $apk -Sha256 $apkHash` for the bilingual menu. The PowerShell wrappers also accept MESH_RC14_SHA256 and default to NEXVARY-Privacy-Mesh-1.1.0-RC1.4-Build39-Internal.apk beside the scripts. Do not derive trust from the file being tested. Without approved pins, stop at the plan. Use `-Build38` or Python `--legacy-38` explicitly for the earlier pinned artifact. The CLI requires both digests, including APK-only mode.
Copy Directions-39.csv outside Git for each session. Mark unsupported operations BLOCKED in both directions. A routed POST does not qualify as native peer transfer. Keep reports private. Manual CSV summaries are separated by build under MeshFieldReports.

## Start without a device

```powershell
.\Run-Field-Qualification.ps1
.\Start-Nexvary-Testing.ps1 -Action Plan
```

```sh
sh Run-Field-Qualification.sh

```

The default plan prints all 15 scenarios without contacting ADB. APK mode verifies a single signing certificate and Android 8-compatible v2 signature, then shows candidate SHA-256 digests. **Obtain both expected digests independently from the approved engineering report.** Accepting values from an unknown APK defeats the check. APK mode stops before contacting devices.

## Dedicated USB lab phones

Use two authorized, unlocked, synthetic-data-only phones. Keep both USB connections in place from preflight through installation. If either reconnects while the operator is confirming the plan, restart the checks. Disconnect unrelated devices. Enable USB debugging and accept this workstation on the two lab phones yourself. Run `adb devices -l` locally to identify them and keep its output private. The tool prompts privately for both IDs. It refuses an unauthorized, offline, duplicate, ambiguous or unverified connection. The fallback for drivers without USB path metadata requires an exact hardware serial match plus active USB debugging. Wireless devices are unsupported. If the driver does not report enough information, resolve USB connectivity before retrying.

Set the three variables locally from your reviewed build record. For instance, in PowerShell assign `$apk`, `$apkHash` and `$signerHash` to the path and the two 64-digit hex digests. In a POSIX shell set APK, APK_HASH and SIGNER_HASH.

```powershell
.\Run-Field-Qualification.ps1 --mode check --lab --apk $apk --sha256 $apkHash --certificate $signerHash
.\Run-Field-Qualification.ps1 --mode install --lab --apk $apk --sha256 $apkHash --certificate $signerHash --guide
```

```sh
sh Run-Field-Qualification.sh --mode check --lab --apk "$APK" --sha256 "$APK_HASH" --certificate "$SIGNER_HASH"
sh Run-Field-Qualification.sh --mode install --lab --apk "$APK" --sha256 "$APK_HASH" --certificate "$SIGNER_HASH" --guide
```

Check mode only inspects. Both devices must pass before install mode asks for `INSTALL`. Installation accepts only the non-debuggable com.nexvary.privacymesh.internal package. The original app and production package are never installation targets. The kit inspects free data space, Android API, ABI and page size if available. The lab reserves three times the APK size as a safety margin. Android may need more space. The installed Internal base APK is read in a temporary host directory and verified separately. This kit is for single universal APKs. An unavailable or inconsistent existing package, signature change, downgrade, or same version code with changed bytes stops the plan. Identical bytes are skipped. Only a same-signer higher version uses install -r. It does not approve signing key rotation. Verify both devices after an interruption. Android installs are independent and no destructive rollback is attempted.

## Collect observations

With the exact candidate installed on both phones, use `--mode check --lab --guide` and the same three artifact arguments. Add `--minutes 120` to sample battery level and app memory once per minute before recording observations. Open the app on both devices before sampling and carry out the connected scenarios during the interval. Perform FIELD-J in a separate guided run. Reboots or USB disconnects interrupt sampling. Null readings mean unavailable. USB charging affects battery levels. Sampling cannot prove absence of leaks, crashes or ANRs. No automatic reboot, network changes, clearing, logcat collection, permissions grants, app launch, uploads or reinstall on failure.

Record a pass only when you observed the expected result for both devices. Failed, blocked and unrun items remain distinct. A and L are prompted only following verified clean installation or upgrade respectively. O requires sampling for at least 120 continuous minutes. Tests E through H need approved endpoints and independent observers. Do not use production traffic. For N, a manual QR image import does not count as camera access.

A sanitized JSON report is written to the local MeshFieldReports folder under your profile, or a private folder chosen by --out. It contains UTC times, artifact metadata and hashes, Android versions, supported CPU families, free space, available metrics, operator results and generic failure codes. IDs are represented by A and B. Do not commit reports. Exit 0 means the requested workflow finished without a recorded failure, 1 indicates a failed observation and 2 indicates a block. A zero exit code alone never means the release qualified.

## Rehearsal

```sh
python3 -B -m unittest -v test_qualification.py
sh Run-Field-Qualification.sh --mode emulator --lab --emulators emulator-5554 emulator-5556 --apk "$APK" --sha256 "$APK_HASH" --certificate "$SIGNER_HASH"
```

Pass the actual dedicated emulator IDs. Rehearsal accepts one or two emulators, Debug or Internal, and has no install path. It checks both the emulator name and Android’s QEMU property. Reports carry EMULATOR ONLY. The unit tests simulate devices locally. See field-qualification-AR.md for the Arabic protocol.

On Windows where a policy blocks PowerShell scripts, keep that policy intact. From the kit directory, run `py -3 -I -B qualification.py` followed by the same arguments. Python 3.10 or later is required. With no arguments this only prints the plan.

## Owner workflow
Use two isolated profiles only, with explicit consent for both installs. Preserve a known-good, separately tested local NXB1 and keep its password separate. Compare the kit hash against the owner report. Run Check-Environment, Verify-APK, Check-Connected-Devices and Verify-Existing-Installation in order. Enter the two authorized USB IDs locally. Stop on any certificate conflict or unexpected clean install. Install-Verified-Upgrade requires the exact confirmation INSTALL for both devices. A fresh lab profile may receive a first install. Recheck both if interrupted. Do not uninstall or clear storage.
Use PhoneOne, PhoneTwo and Connection CSVs offline. With no ADB, independently verify both certificates first, approve only the expected OS upgrade on the correct device and leave missing metrics blank. Test failed imports before restoring a disposable copy. Verify four fields per synthetic record after reopening. The CSV is a reference, not an import format. Check TalkBack with headphones, synthetic credentials and both languages. Run-Phone-One-Tests and Run-Phone-Two-Tests prompt for manual results. Generate-Field-Report counts observations, not engineering acceptance. Collect-Redacted-Diagnostics performs preflight only. Run-Device-Performance samples battery level, memory and frame counters for two hours before the guided observations. Use authorized lab endpoints only. Direct peer discovery and pairing are unsupported.
