# Restoration and build observations

The previous private delivery manifest and historical APK were checked before modification. The isolated 1.1.0 baseline passed 19 JVM cases. The historical package has three DEX files. The 23 Kotlin indicators guide a behavior map, without proving complete recovery of historical code. The company repository contains no reference APK, decompiled DEX, lab key or personal backup.

A new Windows clone of the private default branch built Debug and the baseline unit suite in 6m29s. A separate single-branch clone at 6b806796c26d1629f1aed18f8ab7ed5bb9df9789 passed git fsck, dependency checks, all 49 JVM cases (no errors, failures or skips), release lint and Debug, Internal RC and unsigned production compilation in 4m46s. The work tree stayed clean. No local.properties was supplied. Windows used the installed Android Studio runtime, the checked-in Gradle 9.4.1 wrapper and newly populated Gradle and Android SDK directories. Windows release and internal unsigned APK sizes were 28,771,520 and 28,771,524 bytes respectively.

The first Windows unsigned Internal APK had SHA-256 2438f742e3f2ab05801076cef653ae8f769bbf8b95712c4cce68a5efd1179277. The early Linux working build recorded its previous HEAD 8d52444. Both unsigned builds had the same content digest 60f704fa19244c2145bbc2a54411d25e7556d3f0de2d0a5b645a6bec22cc58f3 when excluding only META-INF/version-control-info.textproto. This is SHA-256 over each sorted UTF-8 entry name followed by its raw SHA-256 digest. The full-file hashes differ. Do not use a filtered comparison as a substitute for checking a signed download.

See the private engineering report for the exact delivered revision, final build and checksums. The RC changes after the first Windows run add synthetic test assets and a test runner migration scenario. The production source and resources are unchanged. Gradle warns that AGP 9.2.1 was tested through API 37.0 while the Tor artifact requires compile SDK 37.2. Deprecated Gradle features and lint warnings remain review items.

## Candidate cross-check

Both a separate Windows GitHub clone at 106af62a2d3040cd5003b0144c8f538e4e5e8781 and a Linux no-local clone of that same revision built with cached dependencies in offline mode. Windows ran 147 tasks in 2m41s with no changes to tracked files. Linux used tools/ci.sh and additionally ran Lint on Debug and the Python suites. On both hosts the JVM suite returned 49 passed, 0 errors, 0 skipped. Linux reported 0 errors and 18 warnings per variant. The private evidence includes warning locations. No warning was suppressed to obtain these results.

| Unsigned APK | SHA-256 on both systems |
|---|---|
| Internal RC | c97515b25293e6e36ad6a40df411224be0ed3172dd839cf07f35a2cb9142a0cc |
| Production | ab11be2af7be2f3620f64f24c98228f67969bd499b4fb91d16c649bee34c093b |

On this exact revision the two unsigned files match across hosts without excluding any bytes. The signed candidate SHA-256 is fbd28469b21b49fd00562cd5cbad33fbb0f362228ead5ef20c2003261ebefb9c. Comparing ZIP entries to the API 26 update-test build, only version-control metadata and the three related manifest/signature entries changed. The lab certificate stayed constant. Signing material did not enter Git or the Windows build.
