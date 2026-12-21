# Restore and verify 1.1.0-RC1.1

Use an account with read access to the private company repository. Obtain the expected Git revision from the private engineering report. Keep the build folder separate from any historical install or signing workspace.

```sh
git clone --branch release/1.1.0-rc1.1 https://github.com/nexvary/NEXVARY-Privacy-Mesh.git mesh-rc
cd mesh-rc
git fsck --full
test "$(git rev-parse HEAD)" = "$EXPECTED_COMMIT"
git status --porcelain
```

Use [these tool versions](BUILD.md) and install the SDK platform and Build Tools before offline work. Linux verification also uses Bash, Python 3.10+, binutils, Git and coreutils. Keep standard LF endings. No private repository credentials are needed by Gradle. Fetch official dependencies once on a trusted build host. After the cache is populated, use MESH_OFFLINE=1.

```sh
bash tools/ci.sh
./gradlew -PlabCapture :app:assembleDebug :app:assembleDebugAndroidTest
tools/run-lab.sh emulator-5580 ./captures
```

The optional last two commands require a fresh, isolated, offline-capable emulator configured in English or Arabic. Replace 5580 with its port. The test uses its own .capture ID, generates a local synthetic identity with a temporary PIN, clicks through real views, checks direction, tab selection, button ellipses and the secure window flag. The test draws the view tree into app-private images. Only export those synthetic screens. Never reuse the AVD for real data. Rebuild without the property for normal Debug.

The manual CI workflow has no push or schedule trigger. GitHub only lists dispatch workflows present on the default branch. Before enabling, copy tools/workflows/private-checks.yml to .github/workflows/private-checks.yml using an authorized workflow maintainer account and merge into the private default branch, block paid overages, confirm available included minutes and set MESH_FREE_CI to enabled. Local checks remain available without Actions. Android Lint provides Kotlin static checks. Runtime digests do not cover every build plugin or transitive tool. Treat the compiler compatibility warning, remaining lint findings and any changed dependency as review items.

[Signing](SIGNING.md) · [Testing](docs/testing/rc1-acceptance.csv) · [Architecture](docs/architecture/README.md)

After the UI pass the instrumentation starts distinct restore and reopen processes. Only the dedicated package containing all ten test images is eligible. The test APK carries the synthetic NXB1 fixture as an asset. The app APK has no fixture or instrumentation. A separate reboot check repeats the reopen scenario after Android boot completes.
