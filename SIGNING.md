# Internal signing

Build :app:assembleInternalRc with the approved source. Set MESH_LAB_STORE and MESH_LAB_PASS_FILE to protected local absolute paths outside Git. Set EXPECTED_CERT_SHA256 to the approved lab fingerprint in [signing continuity](docs/release/signing-continuity.md). Use a new private output path. Never provide a production key to this script.

```sh
tools/sign-lab.sh app/build/outputs/apk/internalRc/app-internalRc-unsigned.apk /private/path/Mesh-Internal.apk
```

The script verifies the ID, version, alignment and signer. Retain the original store under company control in independent protected storage. Losing it prevents normal updates to this internal installation. The company must separately verify production custody, distribution history and platform enrollment before using any production signing process. No production signing is part of this candidate.
