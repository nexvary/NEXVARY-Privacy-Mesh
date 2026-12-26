<div align="center">

<img src="https://raw.githubusercontent.com/nexvary/NEXVARY-Privacy-Mesh/1ac291c196e9aaee6c0ae90a41dc540c9439c50c/website/assets/banner.svg" alt="NEXVARY Privacy Mesh — Your Identity. Your Privacy. Your Control." width="100%">

# NEXVARY Privacy Mesh

**Your Identity. Your Privacy. Your Control.**

An Android privacy engineering project for local identities, protected storage, privacy controls and carefully scoped network experiments.

[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#platform-and-availability)
[![Development](https://img.shields.io/badge/Development-1.1.0--RC1.4-1F6FEB?style=for-the-badge)](https://github.com/nexvary/NEXVARY-Privacy-Mesh/blob/1ac291c196e9aaee6c0ae90a41dc540c9439c50c/docs/release/1.1.0-RC1.4-EN.md)
[![Distribution](https://img.shields.io/badge/Distribution-Internal%20Lab-B89B5E?style=for-the-badge)](#platform-and-availability)
[![NEXVARY](https://img.shields.io/badge/NEXVARY-Inc.-152847?style=for-the-badge)](https://nexvary.com/)

[Overview](#overview) · [Features](#core-features) · [Architecture](#privacy-architecture) · [Qualification](#engineering-qualification) · [Documentation](#documentation) · [Arabic documentation](README-AR.md)

</div>

---

## Overview

**NEXVARY Privacy Mesh** brings local identity management, privacy controls, encrypted storage and network-aware research into a single Android application. It is designed around explicit user actions, limited data retention and isolated, synthetic-data testing.

The project is independent of the network technologies it interfaces with. It is **not** a device-wide VPN, a general-purpose browser, or a guarantee of anonymity, authentication or end-to-end security.

> **Engineering preview — public release on hold.** The default branch contains an earlier 1.1.0 laboratory foundation; the newer RC1.4 implementation is developed separately. No public APK, stable release or production signing has been approved. Keep the existing 1.0.2 installation and independent backups. Do not use real personal data during experimental qualification.

## Core features

| Capability | Product scope |
| --- | --- |
| **Local identity and contacts** | Maintain local identifiers and contact records, review fingerprints and import identifier information from QR images. |
| **Protected local vault** | Store identity and contact data using Android Keystore-backed AES-GCM encryption. A PIN controls access to the application; it is not the encryption key. |
| **Privacy center** | Review local privacy checks, manage event retention and inspect limited diagnostic reports before choosing to share them. |
| **Backup and recovery** | Export or import identity and contact records through the password-protected NXB1 format, with review of the destination and replacement data. |
| **Network-aware text reader** | Experiment with restricted HTTPS text retrieval through selected network components. No WebView or active web content. |
| **User-approved transfers** | Review a bounded request before confirming a single transfer to an authorized endpoint. |
| **Security controls** | App lock, throttled PIN attempts, screen-capture protection, and limited audit records. |
| **English and Arabic** | The project includes localized interfaces and Arabic documentation. |
| **Experimental local exchange** | Newer RC1.4 lab builds add opt-in local Wi-Fi text and file exchange, separate from the routed network components. Physical validation remains pending. |

## Network integration

| Technology | Integration | Qualification boundary |
| --- | --- | --- |
| **Tor** | Bundled Tor service | Experimental routed requests; service and circuit availability required. |
| **I2P** | External local proxy | Experimental requests through a compatible proxy. |
| **Hyphanet** | External local gateway | Local detection only; not full network browsing. |
| **ZeroNet** | External local gateway | Local detection only; not full network browsing. |
| **Local Wi-Fi** | Opt-in peer exchange in newer RC1.4 debug/internal builds | Controlled two-emulator transport evidence; physical devices and signed updates are not qualified. |

Supported components and permissions vary by build. Network projects retain their own documentation and security models. A local service response does not establish network authenticity or anonymity.

## Privacy architecture

<div align="center">

<img src="https://raw.githubusercontent.com/nexvary/NEXVARY-Privacy-Mesh/1ac291c196e9aaee6c0ae90a41dc540c9439c50c/website/assets/flow.svg" alt="Conceptual flow from user approval to local vault and Android Keystore, or URL policy and local proxy" width="96%">

<sub>Project architecture illustration from the RC1.4 development materials; not a screenshot or evidence of field security.</sub>

</div>

- **Local storage:** the vault uses a non-exportable Android Keystore key with AES-GCM.
- **User control:** the app PIN, lock behavior and retention settings limit access and local exposure.
- **Data minimization:** diagnostic exports are limited, but counts may still reveal usage. Review them before sharing.
- **Explicit network access:** requested content can be observed by the destination service; local proxies can observe hostnames.
- **Backup control:** NXB1 backup passwords are separate from the app PIN. Keep original backups and verify recovery on synthetic data.
- **Limited trust:** a matching identifier or QR code alone does not authenticate a person. No universal leak-prevention or end-to-end security claim is made.

See the [privacy boundaries](PRIVACY.md) and [security reporting guidance](SECURITY.md) before testing.

## Engineering qualification

The newer development branch includes documented laboratory testing on two independent Android 15 emulators running on Windows.

| Test area | Documented laboratory result |
| --- | --- |
| Bidirectional text and file exchange | Successful in the final paired-emulator Capture test. |
| Receiver decline | Confirmed in controlled transport tests. |
| Incorrect peer fingerprint | Rejected in the final negative transport tests. |
| Local discovery | Verified within the final bounded test sequence. |
| Final directional test matrix | **24/24 passed**, limited to the isolated Android 15 Capture harness. |

These are historical engineering results for the newer development revision, not results for the public default branch or a production APK. The Capture harness does not establish real user consent flows, durable vault behavior, physical radio compatibility, Android 17 permission-transition behavior, long-running endurance or signed upgrade continuity.

[Read the paired Windows emulator report](https://github.com/nexvary/NEXVARY-Privacy-Mesh/blob/1ac291c196e9aaee6c0ae90a41dc540c9439c50c/docs/testing/RC1.4/29-WINDOWS-PAIR.md) · [Release qualification](https://github.com/nexvary/NEXVARY-Privacy-Mesh/blob/1ac291c196e9aaee6c0ae90a41dc540c9439c50c/docs/testing/RC1.4/24-RELEASE-GATE.md) · [Known limitations](https://github.com/nexvary/NEXVARY-Privacy-Mesh/blob/1ac291c196e9aaee6c0ae90a41dc540c9439c50c/docs/testing/RC1.4/23-KNOWN-ISSUES.md)

### Application interface

The application includes identity, contact, privacy, network and settings functionality. No approved real application screenshots are available in the reviewed repository branches. Only authorized synthetic-data captures from a running application should be added to this gallery; the branding and architecture illustrations above are not application captures.

## Platform and availability

| Property | Details |
| --- | --- |
| Product | NEXVARY Privacy Mesh |
| Platform | Android |
| Minimum Android | Android 8.0 (API 26) |
| Default branch | Earlier 1.1.0 laboratory foundation |
| Newer development candidate | 1.1.0-RC1.4 |
| Distribution | Internal engineering qualification only |
| Public APK | Not available |
| Production release | Not approved |

<div align="center">

[![Development records](https://img.shields.io/badge/View-Development%20Records-1F6FEB?style=for-the-badge&logo=github&logoColor=white)](https://github.com/nexvary/NEXVARY-Privacy-Mesh/tree/development/rc14-backup-polish)
[![Public releases](https://img.shields.io/badge/View-Public%20Releases-30363D?style=for-the-badge&logo=github&logoColor=white)](https://github.com/nexvary/NEXVARY-Privacy-Mesh/releases)

</div>

Do not install unsigned packages or replace an existing installation without confirming certificate continuity, package identity and backup compatibility. The public release page is a status reference, not an available download.

## Documentation

| Resource | Purpose |
| --- | --- |
| [Build and verification](BUILD.md) | Default-branch build configuration and controlled verification. |
| [Privacy policy and lab boundaries](PRIVACY.md) | Local storage, permissions, retention and data exposure. |
| [Migration and recovery](MIGRATION.md) | Experimental NXB1 migration from 1.0.2. |
| [Arabic documentation](README-AR.md) | Arabic overview and localized migration guidance. |
| [Changelog](CHANGELOG.md) | Development changes in the foundation branch. |
| [Security reporting](SECURITY.md) | Responsible, synthetic-only issue reporting. |
| [Third-party notices](THIRD_PARTY_NOTICES.md) | Dependency attribution and applicable notices. |
| [RC1.4 release notes](https://github.com/nexvary/NEXVARY-Privacy-Mesh/blob/1ac291c196e9aaee6c0ae90a41dc540c9439c50c/docs/release/1.1.0-RC1.4-EN.md) | Newer candidate scope and release restrictions. |

<details>
<summary><strong>Developer build and verification — default branch</strong></summary>

Follow [BUILD.md](BUILD.md) to prepare the required Android SDK and JDK. Use an isolated environment with synthetic data.

```sh
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleDebug :app:assembleRelease
```

The Release build is not configured for production signing. Passing build checks alone does not qualify public distribution.

</details>

## NEXVARY Inc.

<div align="center">

<img src="https://raw.githubusercontent.com/nexvary/NEXVARY-Privacy-Mesh/1ac291c196e9aaee6c0ae90a41dc540c9439c50c/website/assets/mesh.svg" alt="NEXVARY Privacy Mesh project emblem" width="120">

**Developed by NEXVARY Inc.**

[![Website](https://img.shields.io/badge/Website-NEXVARY-B89B5E?style=for-the-badge)](https://nexvary.com/)
[![Facebook](https://img.shields.io/badge/Facebook-1877F2?style=for-the-badge&logo=facebook&logoColor=white)](https://www.facebook.com/share/14p9krEn5ij/)
[![YouTube](https://img.shields.io/badge/YouTube-FF0000?style=for-the-badge&logo=youtube&logoColor=white)](https://www.youtube.com/channel/UC8GVl1e8Fls_nAL2n-1lEiw)
[![X](https://img.shields.io/badge/X-000000?style=for-the-badge&logo=x&logoColor=white)](https://x.com/Nexvary)
[![GitHub](https://img.shields.io/badge/GitHub-NEXVARY-181717?style=for-the-badge&logo=github&logoColor=white)](https://github.com/nexvary)
[![Email](https://img.shields.io/badge/Email-Contact-152847?style=for-the-badge)](mailto:info@nexvary.com)

[Company website](https://nexvary.com/) · [NEXVARY.net](https://nexvary.net/) · [info@nexvary.com](mailto:info@nexvary.com)

</div>
