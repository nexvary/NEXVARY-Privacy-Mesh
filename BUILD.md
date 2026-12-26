# Private build and verification

Use a clean checkout on Linux, Temurin JDK 17, Android SDK platform 37.2, Build Tools 37.0.0 and platform-tools. Set JAVA_HOME and ANDROID_HOME, then add the Build Tools directory to PATH. Use the SDK Manager under your applicable SDK agreement. Dependency resolution uses Google Maven, Maven Central and Gradle Plugin Portal. Keep loopback ports 4444, 8888 and 43110 free for JVM fixtures in an isolated host. No live relay is needed for tests.

```sh
./gradlew --version
./gradlew :app:tasks --all
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleDebug :app:assembleRelease
tools/check-apk.sh app/build/outputs/apk/release/app-release-unsigned.apk unsigned
```

AGP 9.2.1 with built-in Kotlin 2.2.10 and Gradle 9.4.1 replaces the old AGP 8.7.3 marker because the Guardian Project 0.4.9.18.1 AAR requires compile API 37.2. AGP warns about testing through 37.0. Resolve that warning before qualification. Target 35 retains the reference behavior baseline. Build 39 is 1.1.0-RC1.4. Also run :app:assembleInternalRc and check the unsigned result using tools/check-apk.sh with internal-unsigned. Only arm64-v8a, armeabi-v7a and x86_64 are packaged. No signing configuration is present in Release. Debug uses the SDK lab key only.

## Owner workstation only

First check distribution history, certificate continuity, version availability and policy approval. Keep any production key in durable company custody with tested recovery. Do not send passwords, key material or identifying artifacts to chat. Stop if the published certificate is unknown. The following offline commands assume an approved existing keystore, interactive password prompts, an independently trusted certificate digest and a qualified build. Run from a private directory outside Git, with SRC and KEYSTORE set to absolute paths.

```sh
set -eu
umask 077
apk=NEXVARY-Privacy-Mesh-1.1.0-RC1.2-Internal.apk
test ! -e "$apk"
zipalign -P 16 4 "$SRC/app/build/outputs/apk/release/app-release-unsigned.apk" aligned.apk
apksigner sign --min-sdk-version 26 --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" --out "$apk" aligned.apk
export EXPECTED_CERT_SHA256
"$SRC/tools/check-apk.sh" "$apk" signed
sha256sum "$apk" > SHA256SUMS.txt
```

Install those exact bytes in a clean authorized lab. Repeat migration, route loss, network observations, 16 KiB and physical ARM64 checks before release. No public upload until all required gates pass. Verify the downloaded APK with cmp and the signed check above. See [Android signing](https://developer.android.com/studio/publish/app-signing), [zipalign](https://developer.android.com/tools/zipalign), [page sizes](https://developer.android.com/guide/practices/page-sizes) and [Guardian Project](https://github.com/guardianproject/tor-android).

## Synthetic regression fixture

The unit test resource synthetic.nxb1 contains fabricated records only. It was created by invoking the 1.0.2 exporter on an offline Android 15 emulator with a fixed synthetic example, local test string and randomized salt and IV. The fixture is encrypted data, with no legacy executable code. BackupTest checks the ID, Arabic alias, timestamp, peer ID and local comparison flag. The test string is public synthetic input and must never protect real data.
