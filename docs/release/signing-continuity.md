# Signing continuity

| Variant | Package suffix | Code | Public certificate SHA-256 |
|---|---|---:|---|
| Historical 1.0.2 | none | 33 | 68dfa5c4b73ea01b5fae3dd13af6cd58184d2017ad58eec749944d2091779398 |
| Debug | .debug | 36 | Local SDK test certificate, host dependent |
| Internal RC | .internal | 36 | ca76514fe15e22648dd38c2c76861744c45be6b1cda812c1f9c16108cc28daff |
| Production candidate | none | 36 provisional | unsigned |

Base ID com.nexvary.privacymesh. The historical APK is debuggable with a v2 Android Debug signer. No verified rotation history or company-approved production key was established from the authorized project materials. A certificate digest cannot sign updates. The lab uses a separate RSA 3072-bit certificate with v2 and v3 and no claimed lineage. Never substitute it for an approved production identity. Keep 1.0.2 installed and use [verified file migration](../../MIGRATION.md). A higher code alone cannot authorize an in-place replacement.

For internal continuity, install a version-only lab build at code 33, create a synthetic vault and unlock after each adb install -r of lab 34, RC 35 and RC 36. Require unchanged package, UID, first install time and successful unlock without recreating the vault. These test builds use the RC implementation. They do not exercise historical APK signing or prove compatibility with any store release.
