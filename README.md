![NEXVARY Privacy Mesh](website/assets/banner.svg)

<img src="website/assets/mesh.svg" alt="NEXVARY" width="50">

**English** · [العربية](README-AR.md)

# NEXVARY Privacy Mesh

**Your Identity. Your Privacy. Your Control.**

> **Internal Release Candidate · 1.1.0-RC1.4**
> Public Download Coming Soon
>
> Android 8+ · API 26 minimum · Target 37. Build 39 is pending qualification. No public APK, date, size or checksum has been approved.
>
> [Verification](SIGNING.md) · [Release notes](docs/release/1.1.0-RC1.4-EN.md)

An Android lab for managing local identities, checking privacy settings and testing routed HTTPS requests with synthetic data. Mesh is independent of these networks and provides no device VPN or anonymity guarantee.

[Latest verification](docs/testing/RC1.4/29-WINDOWS-PAIR.md) · [Engineering checks](docs/testing/RC1.4/) · [Historical Android 15 and 16 performance](docs/release/1.1.0-RC1.2-EN.md)

## Key features

| 🛡️ Privacy center | 🔐 Local vault | 🪪 Identity and contacts |
|---|---|---|
| Review local checks, adjust event retention and inspect a redacted report before sharing. Counts may reveal usage. | Android Keystore protects the AES-GCM key. Your PIN controls access to the app. Leaving it locks the screen. | Enter an identifier or read a QR image. Compare the fingerprint over an independent trusted channel before marking it checked. |

**App gallery** · No approved RC1.4 screenshots yet. Only synthetic captures from the isolated lab build qualify for display.

## Android support and limitations

| Feature | Android API | Implementation | Field validation | Limits |
|---|---|---|---|---|
| Local vault | 26+ | Available in source | Pending validation | 250 contacts maximum |
| Privacy center | 26+ | Partial | Pending validation | Local checks only |
| NXB1 | 26+ | Available in source | Pending validation | Identity and contacts only |
| Tor | 29+ | Experimental | Pending validation | Bundled service. Wait for a circuit before requesting a v3 onion address. |
| I2P | 26+ | Experimental | Pending validation | A b32.i2p address needs a local HTTP proxy supporting CONNECT on port 4444. |
| Hyphanet | 26+ | Partial | Pending validation | Local HTTP detection only on port 8888. |
| ZeroNet | 26+ | Partial | Pending validation | Local HTTP detection only on port 43110. |
| Wi-Fi | 26+ | Under development | Pending validation | Lab only, separate from Tor |

**Text reader** · Read up to 64 KiB of HTTPS text. No scripts, cookies, redirects or automatic downloads. A trusted TLS certificate is required.

**Device connections** · Confirm a single POST of up to 1 MiB to an authorized service. Opt-in local Wi-Fi text and file exchange with mutual TLS is available for lab use in internal and debug builds only, outside Tor. Two Android 15 emulators passed transport checks. Physical validation remains open. This update changes the Wi-Fi fingerprint on earlier installations. Compare the new fingerprint in person before trusting it. Discovery advertisements include the service port and issuance time.

**Backup and recovery** · Export identity and contacts as NXB1 with a separate password. Keep the original and verify the preview before replacing data.

## [Privacy architecture](docs/architecture/README.md)

![Approved actions use the local vault with Keystore or pass the URL policy before reaching a local proxy.](website/assets/flow.svg)

INTERNET enables requests. ACCESS_NETWORK_STATE detects network changes. The system picker grants access to the file you select. Its provider may see the data.

A local HTTP response cannot verify the network or destination. The proxy can see hostnames. Independent field tests of DNS, IPv4, IPv6 and WebRTC leakage are pending.

## Installation, upgrade and verification

1. Prepare the SDK with the build guide. For synthetic tests on a clean emulator, build and install only the debug variant with `./gradlew :app:installDebug` via Gradle.
2. Keep the original installation and backup. The internal package is separate. Rehearse migration with synthetic records first.
3. Before an internal upgrade, compare the APK SHA-256 with the approved private record. Use `apksigner verify --print-certs` on the file and match the [lab certificate](docs/release/signing-continuity.md) and the package `com.nexvary.privacymesh.internal`. Stop on any mismatch.

[Build](BUILDING.md) · [Migration](MIGRATION.md) · [Privacy](PRIVACY.md)

```sh
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleDebug :app:assembleRelease
```

## FAQ

**Does a matching QR authenticate a person?** No. Matching identifies a saved value only. End-to-end security has no independent validation.

**Can I replace 1.0.2?** Keep the original installation and backup. The internal package is separate. Rehearse migration with synthetic records first.

## Roadmap and project records

Next steps include signed upgrade tests, independent network measurements and two-phone qualification before owner review.

[Changelog](CHANGELOG.md) · [Open-source dependencies](DEPENDENCY_LICENSES.md) · [License](LICENSE)

This draft grants no public license. Third-party terms still apply.

## [Responsible disclosure](SECURITY.md)

Send a synthetic reproduction privately to info@nexvary.com. Omit keys, PINs, identifiers, backups and raw logs.

---

**Developed by NEXVARY Inc.**

[NEXVARY Inc.](https://nexvary.com/) · [Nexvary.net](https://nexvary.net/) · [GitHub](https://github.com/nexvary) · [X](https://x.com/Nexvary) · [YouTube](https://www.youtube.com/@NexvaryInc) · [Facebook](https://www.facebook.com/nexvary/) · [info@nexvary.com](mailto:info@nexvary.com) · [Product](https://github.com/nexvary/NEXVARY-Privacy-Mesh)
