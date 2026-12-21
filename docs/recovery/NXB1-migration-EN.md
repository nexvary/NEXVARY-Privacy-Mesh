# NXB1 lab validation

[Owner guide](../../MIGRATION.md) · [العربية](NXB1-migration-AR.md)

Use an isolated 1.0.2 source, an independent RC1 destination and a synthetic contact with an Arabic name and a local comparison flag. Rehearse fresh installation and certificate-compatible upgrade separately from file migration. Never use an owner's phone or real records.

## Repeatable checks

Run from the repository root using the JDK and Android SDK specified in the build guide.

```sh
./gradlew :app:testDebugUnitTest --tests '*BackupTest' --tests '*MigrationTest' --tests '*VaultFileTest'
```

JUnit results appear under `app/build/test-results/testDebugUnitTest/`. The checked-in `synthetic.nxb1` was generated with the original exporter using fabricated records. Never add private inputs to test resources.

| Scenario | Expected evidence |
|---|---|
| Decode 1.0.2 sample, re-export and import twice | Identity, name, contact ID, timestamp and flag match. Contact count and local-only state stay unchanged. |
| Wrong password, damaged file, truncation or duplicate contact | Reject the whole transfer before replacement. |
| Dismiss preview | No write committed. The local file digest stays unchanged. |
| Insufficient free space or interruption while staging | Reopen the previous complete envelope. |
| Changed or truncated vault after unlock | Reject a save using the old revision. |
| Interrupted first write or sole legacy artifact | Validate before promoting to the live vault path. |

Filesystem tests use real temporary files and injected errors. This cannot establish power-loss durability across filesystems. JVM tests do not exercise Android Keystore, the file picker or the confirmation dialog.

## Device-only checks

- Run the [migration procedure](../../MIGRATION.md). Record only outcomes and counts. Compare the fields locally. Never attach exports, credentials or raw device logs.
- Cancel in both the picker and the preview dialog. Unlock again and verify unchanged destination state.
- Repeat on a disposable emulator with constrained storage. Terminate the process while saving, then reboot before reading. Accept only the complete prior or complete replacement state depending on when interruption occurred.
- Upgrade to a higher lab build with the same package ID and certificate. Unlock with the existing PIN without a file import to check update continuity.
- Mark blocked observations explicitly. Never create a blank identity as an error recovery shortcut.

## Commit boundary

The client flushes and checks staged ciphertext, checks that the previously read revision still matches, then atomically renames within one directory. There is no copy-and-delete fallback. Conflicting legacy backup files or a key without a readable vault block automatic creation. These guarantees concern the private vault. The Android document provider controls writes to external export destinations.

On Android 8 the dedicated UI test created an independent vault. Separate restore and reopen instrumentation processes passed a read-only preview check, committed the synthetic 1.0.2 fixture, compared the PIN verifier and retention, re-exported and compared identity, contacts and verification state, and reopened via Android Keystore. The system file picker and production signing path were outside this experiment.
