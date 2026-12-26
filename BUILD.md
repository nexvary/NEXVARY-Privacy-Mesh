# Private build and verification

Use a clean checkout on Linux with Python 3, binutils (readelf), Temurin JDK 17, Android SDK platform 37.2, Build Tools 37.0.0 and platform-tools. Set JAVA_HOME and ANDROID_HOME, then add the Build Tools directory to PATH. Use the SDK Manager under your applicable SDK agreement. Dependency resolution uses Google Maven, Maven Central and Gradle Plugin Portal. Keep loopback port 4444 free for the I2P route fixture. Probe tests use ephemeral loopback ports while verifying the production destination and HTTP Host header. No live relay is needed for tests.

```sh
./gradlew --version
./gradlew :app:tasks --all
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleDebug :app:assembleRelease
tools/check-apk.sh app/build/outputs/apk/release/app-release-unsigned.apk unsigned
```

AGP 9.5.3 with built-in Kotlin 2.2.10 and Gradle 9.9.4 replaces the old AGP 8.7.3 marker because the Guardian Project 0.4.9.18.1 AAR requires compile API 37.2. Target SDK 37 requires runtime consent for local network access. Only Debug and InternalRc declare this permission. Test grant, denial and revocation on Android 17. Build 39 is 1.1.0-RC1.4. Also run :app:assembleInternalRc and check the unsigned result using tools/check-apk.sh with internal-unsigned. Only arm64-v8a, armeabi-v7a and x86_64 are packaged. No signing configuration is present in Release. Debug uses the SDK lab key only.

Run `bash tools/ci.sh` for the full local verification. CI checks the XML reports for Debug, InternalRc and Release and fails if any report is missing, malformed or has findings. Inspect the reports before updating dependencies.

## Internal candidate on the owner workstation

Use the InternalRc output for build 39. Its application ID ends in `.internal`. The Release output has a different application ID and cannot update an internal installation. Do not sign or rename a Release APK as Internal.

```sh
./gradlew :app:assembleInternalRc
tools/check-apk.sh app/build/outputs/apk/internalRc/app-internalRc-unsigned.apk internal-unsigned
```

An unsigned APK cannot be installed. After source approval, follow [internal signing](SIGNING.md) with the original lab key on the owner workstation. Verify the signed artifact independently before testing. Stop on any package, signer or version mismatch. Do not uninstall an earlier build to work around a mismatch.

Run [migration checks](MIGRATION.md), route loss, network observations, 16 KiB and physical ARM64 checks in an authorized lab. Keep production signing and publication separate until the [release gates](docs/testing/RC1.4/24-RELEASE-GATE.md) are satisfied.

## Synthetic regression fixture

The unit test resource synthetic.nxb1 contains fabricated records only. It was created by invoking the 1.0.2 exporter on an offline Android 15 emulator with a fixed synthetic example, local test string and randomized salt and IV. The fixture is encrypted data, with no legacy executable code. BackupTest checks the ID, Arabic alias, timestamp, peer ID and local comparison flag. The test string is public synthetic input and must never protect real data.
