# NXB1 migration from 1.0.2 to 1.1.0-RC1

[العربية](MIGRATION-AR.md) · [Lab procedure](docs/recovery/NXB1-migration-EN.md)

**Keep the original installation, encrypted file and a separately protected password.** Use synthetic records in a dedicated lab. Do not clear app data or uninstall an older version to get past an Android installation error.

| Operation | When to choose it | Expected result |
|---|---|---|
| Fresh installation | The lab device has no installation of this package | Create a local PIN and vault. Previous identities do not appear automatically. |
| Backup migration | You have an NXB1 export, its password and separate source and destination environments | Preview and replace identity and contacts. The two packages can use different signing keys. |
| In-place upgrade | Same package ID, Android accepts the signing certificate or lineage, and the build number increases | Verify retained state after update. A readable NXB1 file cannot establish upgrade compatibility. |

The 1.0.2 reference has an Android Debug certificate. Its presence does not establish key ownership or production continuity. The internal RC uses a separate package ID. Increasing its version code alone will not update the reference package.

## Safe transfer rehearsal

1. Export an NXB1 file from an isolated 1.0.2 test installation. Keep it unchanged. Record the synthetic sample fields locally for comparison.
2. On another lab device create a destination vault if needed. Back up existing destination records to a **new file** first and verify it can be opened independently. Stop if the vault is unreadable or export fails.
3. In Settings choose Import NXB1 and select the local file. Unlock again when returning from the picker. Enter the 8–128 character backup password, separate from the local app PIN.
4. Compare the displayed short fingerprints and contact counts. Cancel before confirmation on any mismatch. Short fingerprints cannot authenticate a person.
5. Confirm replacement once. Check the full identity and every alias, contact ID, creation time and local comparison flag where present. Verify fields hidden by the UI using a separate synthetic re-export in the lab.
6. Close and reopen the app. Restart the lab device and verify again. Export to a separate file and test reopening it on another device. Compare the decoded fields. Encrypted bytes change on every export.

## Scope and recovery

Import replaces the entire identity and contact list. A successful restore clears trusted device certificates and the previous export details. Blocked certificates remain blocked. Verify trusted devices again and make a fresh backup. The local PIN, preferences and audit remain local, subject to retention. NXB1 does not transport browsing content, transfer history or Android Keystore keys. The limits are 1 MiB and 250 contacts. Invalid records and duplicate identifiers cause the entire import to fail.

If a file is truncated, damaged or rejected for a wrong password, return to a verified copy. For insufficient space, free storage outside app data and reopen the vault before retrying. After interruption, first check whether the change committed. Never reset or silently retry. Preserve the installation and files if unlocking fails. Do not send backup passwords, exports, identifiers or keys to support.
