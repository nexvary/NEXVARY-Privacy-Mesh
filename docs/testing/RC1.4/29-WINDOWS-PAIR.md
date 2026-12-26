# RC1.4 build 39 · Paired Windows Capture lab

[Earlier Android 15 checks](28-FINAL-CHECKS.md) · [Release criteria](24-RELEASE-GATE.md) · [Reproduction commands](../../../tools/rc14/README.md#disposable-windows-capture-pair)

نجحت 24 حالة اتصال من 24 على محاكيين مستقلين بنظام Android 15 على Windows. شملت التجربة نقل نص عربي وملف في الاتجاهين ورفض الاستلام والتحقق من البصمة والاكتشاف التلقائي. عند الترقية، طابق بصمة اتصال Wi-Fi الجديدة على الجهازين قبل منح الثقة. الإصدار العام ما زال معلّقًا بانتظار اختبارات الهواتف الحقيقية والترقية الموقّعة وسائر شروط القبول.

## Scope

The [initial Capture code](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/3982444b5239384f5a3de3e87e80814da573f65c) uses the app's LocalPeer and PeerChannel on disposable x86_64 AVDs. The [initial controller](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/c743a78aaa19854f3e3b5556b3e1673bdb4d0fd2) rejects contradictory Android result codes. Both guests have separate user data. Only the debug Capture package and its test APK participate.

ADB selects the two named guests on the isolated server, installs the packages, starts instrumentation, supplies endpoint metadata and collects results. It never forwards sockets or copies a payload. An offer is accepted or declined by a test callback. Files use fresh random bytes generated on the sending guest. The receiver rereads its private temporary file before returning the digest. Each successful transfer requires matching byte counts and SHA-256 receipts, completed progress and Android success codes from both ends.

## Windows results

On Android 11 (API 30), versions 36.5.11 and 37.3.10 returned the same Wi-Fi address on each guest. Both identity probes completed. The controller halted before transfer. A separate legacy Wi-Fi client/server run connected the emulator processes over loopback but the emulator logged hung threads. Both affected disposable QEMU processes were stopped. No application transfer is credited to those runs.

Android 15 (API 35) with emulator 37.3.10 started netsimd and assigned separate Wi-Fi addresses. The initial run exposed TLS handshake failures with INCOMPATIBLE_DIGEST from Android Keystore. [The application fix](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/b929839ffeb9be9bd759b6ee8de9b79321de66e1) lets Android TLS supply a precomputed handshake digest to its dedicated EC signing key (see [Android KeyGenParameterSpec](https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec.Builder#setDigests(java.lang.String...))). Peer certificate matching and platform validation still apply. A new alias retains the original key for rollback. Owners of earlier installations must compare the new local Wi-Fi fingerprint in person. The app does not automatically trust any replacement fingerprint. The vault identity is independent.

Both disposable Capture installations were updated in place with their existing lab data. Both fingerprints changed and stayed stable on the next probe. Direct text, random file, decline and discovery checks passed in both directions. A subsequent run had one sender initialization failure in six direct cases. A separate identity probe also failed before a negative test. The [updated test harness](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/cd6e4a1fefb8a14551984324a6d0ebdaa1d5f421) waits up to 15 seconds for a private IPv4 Wi-Fi connection visible inside instrumentation before opening the peer. It never resends a payload. Invalid fingerprint tests require an explicit TLS handshake failure from the sender and a corresponding connection failure from the receiver.

After the harness update, all twelve direct transfer and rejection cases and all four mismatch cases passed. One of four NSD transfers failed. The original discovery callback stopped considering candidates after the first resolve attempt. [The discovery fix](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/436a8d4175daac16702f199ae77b1b92c8d2d8b3) scopes service registration and discovery to the active Wi-Fi network on API 33+, selects a local IPv4 address from the available addresses on API 34+, serializes resolution, skips lost and unusable candidates and times out after 20 seconds. The UI allows a new search. A failed discovery does not fall back to a host-provided address in the discovery check.

### Final Windows run

At 436a8d4, four of six NSD transfers passed. Android returned a previously resolved service almost immediately on a later search. A current listener had advertised a different port. [The final change](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/63cf1a6fac85d78cc7c0dc3d32def3278fe4a55c) collects candidates for five seconds within the existing timeout. The multicast service advertisement includes an issued time in whole Unix seconds. This is an unauthenticated ordering hint for ports on the same IP only. A different host cannot take priority by advertising a newer time. Neither timestamps nor discovery confer trust. Operators still compare fingerprints. Three JVM cases cover ordering, cross-host separation and legacy or absent data.

**24 of 24 directional cases passed at 63cf1a6.** Both guests ran API 35 with separate Wi-Fi endpoints, individual installation certificates and the updated Capture package. The final sequence was direct, discovery, mismatch, direct, discovery, mismatch, discovery, discovery. Each command exited successfully. Counts below exclude all preliminary runs.

| Check | MeshTx to MeshRx | MeshRx to MeshTx |
|---|---|---|
| Arabic and Latin text, 39 UTF-8 bytes | 2/2 | 2/2 |
| Random file, 65,536 bytes | 2/2 | 2/2 |
| Receiver declines before payload | 2/2 | 2/2 |
| Wrong peer fingerprint refused | 2/2 | 2/2 |
| NSD resolution and text transfer | 4/4 | 4/4 |

The final bounded Android event buffers showed zero crash or ANR markers for Capture. Each guest also had three system markers involving System UI and the phone process. This is not endurance evidence. Both guests and the private ADB server were stopped. No raw event logs, fingerprints, payloads, keys or APKs are published.

The Capture run does not exercise UI fingerprint comparison, human consent, durable vault writes or signed upgrade compatibility. Physical radios, live overlays, Android 17 permission transitions and uninterrupted endurance require separate evidence. Do not use earlier APK digests for this build.

## Build checks

- Replaced the bundled Kotlin plugin version with an explicit 2.4.21 classpath and refreshed the runtime inventory. The earlier Configuration.setVisible warning came from the plugin. CI now fails on Gradle deprecations. The vault ambiguity test fails immediately if authentication runs before rejection.
- 70 Python tests passed, including 7 for the Capture controller. Chromium passed 36 Arabic and English layout cases. The earlier Firefox and WebKit results remain historical.
- Each app runtime matched 10 reviewed external artifacts. The JVM test runtime matched 12. The prior two scoped Lint exceptions are unchanged. One intermediate analysis failed in the Kotlin resolver while LocalPeer.kt was being edited. A full rerun with a stable checkout passed without disabling any Lint check.

- [Final application revision](https://github.com/nexvary/NEXVARY-Privacy-Mesh/commit/63cf1a6fac85d78cc7c0dc3d32def3278fe4a55c) passed the full offline tools/ci.sh workflow and all 89 JVM tests without failures, errors or skips. Debug, InternalRc and Release assembled with Gradle 9.9.4 in warning mode fail. No Kotlin compiler warning appeared on the rerun. Each of the three Android Lint XML reports was empty of issues. APK permission checks, native inventory, GeoIP and alignment checks passed. InternalRc and Release were unsigned.
- Both Linux and Windows assembled the Capture app and instrumentation APKs. The first Windows build executed 74 tasks. The final incremental build ran eight and reused 66. The lab used JDK 17, Windows hardware acceleration and Android Emulator 36.5.11 and 37.3.10. The automatic rotation command encountered an ambiguous emulator selection. Targeted settings commands on both named AVDs returned 1 on readback.

No public distribution, release signing or merge. The release hold remains in effect.
