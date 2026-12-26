# RC1.4 build 39 · Engineering verification

**قرار الإصدار معلّق.** تخص النتائج أدناه الكود المرفوع في طلب المراجعة الثالث. لا تصلح بصمات الحزم السابقة للتحقق من هذه النسخة. يلزم اختبار الترقية الموقّعة والهاتفين والمراجعة المستقلة قبل اعتماد الإصدار.

[PR 3](https://github.com/nexvary/NEXVARY-Privacy-Mesh/pull/3) · [Tested source](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/ff9f3e78294034b0aab3b264f369f231ec13d2fb) · [Release gates](24-RELEASE-GATE.md)

Local source tree `4a8c53ceeb26b118722402832fd7975195ca09a4` matched the fetched GitHub tree. Older APK digests, test counts and tool versions in reports 01–27 describe previous revisions. Do not reuse those digests. No APK published or signed for distribution.

## Local results

| Check | Result |
|---|---|
| JVM | 86 passed, 0 failures, 0 errors, 0 skipped. Includes 120 synthetic NXB1 cycles and the legacy backup fixture. |
| Python | 56 passed across permission policy (5), Lint policy (3), lab (18), qualification (25) and pair validation (5). |
| Runtime inventory | 10 external artifacts per app variant and 12 for unit tests matched the reviewed digests. |
| Source | 191 bilingual strings, Markdown paths, wrapper, SPDX and license inventory checked. |
| Website | 108 layouts passed across Chromium 143, Firefox 153 and WebKit 26.5. Each engine covered Arabic and English, nine widths and two themes. |
| Android builds | Debug, InternalRc and Release assembled. InternalRc and Release were unsigned. Verified package permissions, native digests, GeoIP, ZIP alignment and 16 KiB alignment of 64-bit ELF load segments. |
| Android Lint | Debug, InternalRc and Release each reported zero errors and zero warnings with the two scoped exceptions below. CI rejects missing, invalid or nonempty XML reports. |

The full offline `tools/ci.sh` run passed at [ff65955](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/ff659551d4b0a4c29e064c4d7bc5b78efb6ca465). The subsequent field-kit and CI change left Android and website sources untouched. We reran the Python suites, source checks, Chromium matrix and Lint report validation, and checked the updated permission parser against the real Debug, InternalRc, Release and Capture manifests.

The field kit now checks the target and exact permission set for internal build 39 before physical installation. Regression cases cover missing, repeated and unexpected declarations. The original pinned build 38 remains on the legacy path. No signed internal upgrade was attempted.

## Warnings and scope

Two local Lint exceptions remain visible in source. GestureBackNavigation covers the legacy back override on API 26–32. API 33+ registers OnBackInvokedCallback. CustomX509TrustManager covers only PinnedPeerTrust. It requires one currently valid certificate matching the expected fingerprint, then delegates to the platform with that certificate as its sole trust anchor. Android provider behavior and gesture navigation still need device validation.

Gradle reports deprecated Configuration.setVisible(boolean) usage during Android plugin configuration. The Gradle problems report attributes it to com.android.internal.application. A separate help run with --warning-mode=all --stacktrace traced the calls to the bundled Kotlin Gradle plugin. Keep warnings enabled and recheck when updating AGP before Gradle 11.

## Reproduction and remaining work

Use [build setup](../../../BUILD.md) with JDK 17, Gradle 9.9.4, AGP 9.5.3, platform 37.2 and Build Tools 37.0.0. Run `bash tools/ci.sh`, then `python3 tools/site_qa.py chromium firefox webkit` with the Playwright engines installed. Local Gradle checks used cached artifacts, two workers and in-process Kotlin. GitHub Actions was not run.

The capture APK and instrumentation APK built successfully. The isolated software emulators had no KVM acceleration. API 35 reached ADB without a confirmed complete boot. API 26 reported boot completion, then the Android runtime restarted. Three attempts to disable guest Wi-Fi failed before installation. No app installation, UI capture, on-device restore or reopen result is claimed. These are lab failures. They do not establish app crash rates.

On a hardware-accelerated disposable AVD, build with `./gradlew -PlabCapture :app:assembleDebug :app:assembleDebugAndroidTest`, then run `bash tools/run-lab.sh emulator-5580` from the checkout with the fresh emulator on port 5580. Require all ten synthetic views and both restore and reopen success markers. Use a separate lab for signed upgrades.

Keep [the release hold](24-RELEASE-GATE.md). Verify grant, denial and revocation on API 37, signed populated upgrades, two-way transfers on two physical phones, route loss and leakage, accessibility and stability. Independent security, privacy and license reviews and owner approval remain open.
