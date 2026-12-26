# Restore and verify 1.1.0-RC1.4

Use an account with read access to the project repository. Obtain the expected Git revision from the private engineering report. Keep the build folder separate from any historical install or signing workspace.

```sh
git clone --branch development/rc1.4-completion https://github.com/nexvary/NEXVARY-Privacy-Mesh.git mesh-rc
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

The manual CI workflow has no push or schedule trigger. GitHub only lists dispatch workflows present on the default branch. The current repository is public and the old private-only workflow is intentionally inert. Local checks remain available without Actions. Android Lint provides Kotlin static checks. Runtime digests do not cover every build plugin or transitive tool. Treat the compiler compatibility warning, remaining lint findings and any changed dependency as review items.

[Signing](SIGNING.md) · [Testing](docs/testing/rc1-acceptance.csv) · [Architecture](docs/architecture/README.md)

After the UI pass the instrumentation starts distinct restore and reopen processes. Only the dedicated package containing all ten test images is eligible. The test APK carries the synthetic NXB1 fixture as an asset. The app APK has no fixture or instrumentation. A separate reboot check repeats the reopen scenario after Android boot completes.

## RC1.2 rerun

The application and instrumentation were built at f6f48432843be90ee6b428ae5dd68d1ca4fed7f2. Later reporting changes can affect embedded Git metadata. To reproduce the tested APK inputs, check out this revision in a separate clean clone. To verify the whole delivery use the final branch head from the evidence archive.

Use the historical lab_pair command with --old-code 36, the RC1.1 standalone debug APK as --old and RC1.2 standalone debug APK as --new. The earlier 35 → 36 command still uses the original default. Rebuild the capture and test APKs separately. Use an isolated guest for each run. On the .capture variant only, select the scenario with -e scenario endurance instead of views. Confirm the MESH_LAB_OK marker before using the app-private cycles.csv. Never use the lab runner with real records. Rebuild normal debug after capture.

Run python3 tools/rc12_metrics.py PATH_TO_EXTRACTED_EVIDENCE to reproduce the two primary WHPX session summaries. The CLI rejects incomplete ordered event pairs. P50 is the sample median, P90 and P95 use nearest ranks, and P99 requires 100 values. Keep unconfirmed samples in the original CSV. A hot sample requires a positive time, HOT and an unchanged process. Shell duration is not rendering time. The repeated stress sets are separate. Use the paired comparison in the release report when primary runs have different host load.

The RC1.4 manual template under tools/workflows/rc14-checks.yml requires explicit included-minute confirmation and MESH_FREE_CI. It has read-only contents permission, no publish job, no signing secrets and no automated triggers. The optional emulator job is independent of dual-device qualification. Registration on a non-default branch alone does not make workflow_dispatch available.
