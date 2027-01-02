# Internal signing

## Internal build 39, January 2027

The owner authorized a new internal signing identity for com.nexvary.privacymesh.internal. The previous key was unavailable. Android cannot install this APK over the earlier Internal signer. Keep existing data intact and verify a backup before considering removal. Use a separate device or clean emulator for evaluation. Debug has a different package ID.

- Application source 2bbb07e2a3546bd0a622e1b9ce152b48bf63446d
- New RSA 3072 certificate SHA-256 `a2de37c9ad722b4a4ed788376e460495f9eb08068de13e44555fc1e294b62ef8`
- Signed APK SHA-256 `e48f3c91a7e5b47ba33f8725b4ea71ac617f8b6fa986dc178090acf2736cf644`
- Unsigned APK SHA-256 `e610f7d37b4d7b7e4bf6a60794b3e5440cf29bfe759f3165a7530ac09c253dab`

Windows apksigner verified one signer with v2 and v3. The corrected SPDX vector digests and Windows CI path handling were used for APK checks before and after signing. The earlier populated upgrade test used Debug. The two-hour runner used Capture. Neither validates an in-place Internal upgrade. Preserve the new private key and recovery material outside source control. The old lab scripts below pin the earlier certificate and do not sign this new series.

## Earlier lab identity

Build :app:assembleInternalRc with the approved source. Set MESH_LAB_STORE and MESH_LAB_PASS_FILE to protected local absolute paths outside Git. Set EXPECTED_CERT_SHA256 to the approved lab fingerprint in [signing continuity](docs/release/signing-continuity.md). Use a new private output path. Never provide a production key to this script.

```sh
tools/sign-lab.sh app/build/outputs/apk/internalRc/app-internalRc-unsigned.apk /private/path/Mesh-Internal.apk
```

Run from a complete checkout with the [build prerequisites](BUILD.md). The script checks the unsigned input and signed output for ID, version, permissions, native library digests, GeoIP tables and alignment. It verifies the output signer before copying the package. Retain the original store under company control in independent protected storage. Losing it prevents normal updates to this internal installation. The company must separately verify production custody, distribution history and platform enrollment before using any production signing process. No production signing is part of this candidate.
