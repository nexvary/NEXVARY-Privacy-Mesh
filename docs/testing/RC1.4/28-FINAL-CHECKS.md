# RC1.4 build 39 · Engineering verification

> [Later Windows pair and build results](29-WINDOWS-PAIR.md) supersede the build counts and Gradle warning below.

**قرار الإصدار معلّق.** نجح اختبار عشر شاشات بالعربية والإنجليزية واستعادة النسخة الاحتياطية وإعادة فتحها على محاكي أندرويد 15 بحزمة الاختبار المنفصلة. نجح أيضًا التحقق من 250 جهة اتصال وتغيير رمز الدخول في خزنة اختبار منفصلة. لا تصلح بصمات الحزم السابقة للتحقق من هذه النسخة. يلزم اختبار الترقية الموقّعة والهاتفين والمراجعة المستقلة قبل اعتماد الإصدار.

[PR 3](https://github.com/nexvary/NEXVARY-Privacy-Mesh/pull/3) · [Tested source](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/ff9f3e78294034b0aab3b264f369f231ec13d2fb) · [Release gates](24-RELEASE-GATE.md)

Local source tree `4a8c53ceeb26b118722402832fd7975195ca09a4` matched the fetched GitHub tree. Older APK digests, test counts and tool versions in reports 01–27 describe previous revisions. Do not reuse those digests. No APK published or signed for distribution.

## Local results

| Check | Result |
|---|---|
| JVM | 86 passed, 0 failures, 0 errors, 0 skipped. Includes 120 synthetic NXB1 cycles and the legacy backup fixture. |
| Python | 63 passed across permission policy (5), Lint policy (3), lab runner (7), lab metrics (18), qualification (25) and pair validation (5). |
| Runtime inventory | 10 external artifacts per app variant and 12 for unit tests matched the reviewed digests. |
| Source | 191 bilingual strings, Markdown paths, wrapper, SPDX and license inventory checked. |
| Website | 108 layouts passed across Chromium 143, Firefox 153 and WebKit 26.5. Each engine covered Arabic and English, nine widths and two themes. |
| Android builds | Debug, InternalRc and Release assembled. InternalRc and Release were unsigned. Verified package permissions, native digests, GeoIP, ZIP alignment and 16 KiB alignment of 64-bit ELF load segments. |
| Android Lint | Debug, InternalRc and Release each reported zero errors and zero warnings with the two scoped exceptions below. CI rejects missing, invalid or nonempty XML reports. |

The full offline `tools/ci.sh` run passed at [ff65955](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/ff659551d4b0a4c29e064c4d7bc5b78efb6ca465). The subsequent field-kit and CI change left Android and website sources untouched. We reran the Python suites, source checks, Chromium matrix and Lint report validation, and checked the updated permission parser against the real Debug, InternalRc, Release and Capture manifests.

The field kit now checks the target and exact permission set for internal build 39 before physical installation. Regression cases cover missing, repeated and unexpected declarations. The original pinned build 38 remains on the legacy path. No signed internal upgrade was attempted.

## Warnings and scope

Two local Lint exceptions remain visible in source. GestureBackNavigation covers the legacy back override on API 26–32. API 33+ registers OnBackInvokedCallback. CustomX509TrustManager covers only PinnedPeerTrust. It requires one currently valid certificate matching the expected fingerprint, then delegates to the platform with that certificate as its sole trust anchor. Android provider behavior and gesture navigation still need device validation.

This earlier build reported deprecated Configuration.setVisible(boolean) usage during Android plugin configuration. The Gradle problems report attributes it to com.android.internal.application. A separate help run with --warning-mode=all --stacktrace traced the calls to the bundled Kotlin Gradle plugin. Keep warnings enabled and recheck when updating AGP before Gradle 11.

## Reproduction and remaining work

Use [build setup](../../../BUILD.md) with JDK 17, Gradle 9.9.4, AGP 9.5.3, platform 37.2 and Build Tools 37.0.0. Run `bash tools/ci.sh`, then `python3 tools/site_qa.py chromium firefox webkit` with the Playwright engines installed. Local Gradle checks used cached artifacts, two workers and in-process Kotlin. GitHub Actions was not run.

## Android runtime checks

[Windows test revision](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/d7ea8ab260a8331d55d9dc6cd16183eeb486b434) used unchanged Android sources. The Windows build ran all 74 requested tasks including runtime digest checks and assembly of the isolated Capture and instrumentation packages. The lab used Temurin 17, an API 35 x86_64 AVD, Android Emulator 35.2.10 with WHPX, airplane mode and Wi-Fi disabled. Both APKs installed successfully.

| Scenario | Observation |
|---|---|
| First launch | Android System UI displayed an ANR dialog. The operator selected Wait. The app regained focus. This run cannot establish unattended startup or performance. |
| Views | MESH_LAB_OK 10. Five tabs per language, English and Arabic. The runner checked layout direction, secure window flags, button ellipsis, lock and re-entry. Ten synthetic images were counted inside the sandbox. |
| Restore | MESH_MIGRATION_OK restore. The legacy synthetic NXB1 fixture round-tripped. Preview left the saved record unchanged. The restored record preserved the local verifier and retention period. |
| Reopen | MESH_MIGRATION_OK reopen. A separate instrumentation invocation verified the restored identity and contact. |

### Second boot and extended checks

We relaunched the same synthetic AVD in read-only mode after a full shutdown. Six separate raw instrumentation calls returned their expected markers and Android result code -1. The launcher displayed an ANR dialog during this run. The operator chose Wait. The two system dialogs prevent a clean unattended stability claim.

| Invocation | Observed result |
|---|---|
| reopen | Verified the legacy identity and contact again after reboot. |
| seed | Saved and reread 10, 100 and 250 mixed Arabic and Latin contacts. Confirmed Arabic UI selection and 90-day retention. |
| check-records | Recomputed the digest over the contact fields, identity and theme and matched the saved marker. |
| recreate | Recreated the locked activity three times. The PIN field stayed empty with view state saving disabled. FLAG_SECURE remained set. |
| slim | Created a separate vault, round-tripped 250 synthetic contacts, rejected an incorrect current PIN, rotated the PIN and salt, rejected the old PIN, then unlocked with the new PIN. Peer trust and idle timeout persisted. |
| check-records | Rechecked the original 250-contact dataset after the independent vault test. The digest still matched. |

The Windows build and initial runner used d7ea8ab. The additional cases ran through direct instrumentation on that build. The updated shell wrapper automates these scenarios and has separate simulated-command tests. It has not been rerun end-to-end on a second fresh AVD. Raw logs, screenshots and APKs are excluded from this report.

The earlier unaccelerated Linux API 35 guest did not complete boot. An API 26 retry with emulator Wi-Fi disabled and cellular data unregistered installed both APKs. Its views invocation reached the 900-second limit without a success marker. No API 26 UI pass or confirmed application crash was recorded.

### Reproduce

Use a new disposable AVD on port 5580, offline and unlocked. Run these commands from a clean checkout with adb, aapt2, Bash and GNU timeout on PATH.

```sh
./gradlew -PlabCapture :app:assembleDebug :app:assembleDebugAndroidTest
MESH_EXTENDED_LAB=1 bash tools/run-lab.sh emulator-5580
```

The default run stops after reopen. The optional extended run writes synthetic contacts into the restored test vault. Run it only on a disposable emulator. The runner now requests raw instrumentation output, checks the expected marker and Android success code, and distinguishes timeouts from failed assertions. Host tests for this wrapper use simulated commands and are counted separately from device evidence.

Keep [the release hold](24-RELEASE-GATE.md). Verify grant, denial and revocation on API 37, signed populated upgrades, two-way transfers on two physical phones, route loss and leakage, accessibility and stability. Independent security, privacy and license reviews and owner approval remain open.
