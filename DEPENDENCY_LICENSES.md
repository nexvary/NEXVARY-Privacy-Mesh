# Development additions • 2.0.0-dev.8

The older inventories below predate these dependencies. Redistribution review and updated SBOMs remain outstanding. The following declarations refer to the wrappers, not a license audit of their transitive native components.

| Runtime | Source | Purpose | Declaration | AAR SHA-256 |
|---|---|---|---|---|
| io.github.webrtc-sdk:android:150.7871.10 | [Maven POM](https://repo.maven.apache.org/maven2/io/github/webrtc-sdk/android/150.7871.10/android-150.7871.10.pom) | Direct Wi-Fi audio/video | BSD-3-Clause | `a7fce0bd117e52e7dcf5f89a8a706ff4b7c03fb54f496fb404a03f87b215e343` |
| com.netzarchitekten:IPtProxy:5.11.0 | [License](app/src/main/assets/IPtProxy-LICENSE.txt) | Tor transports | MIT | `983760a91867b61c40724cb3cb61052856e96308b529cb6dd0aa2f57879b718a` |

# Dependency register • 1.1.0-RC1

The [SPDX inventory](SBOM.spdx.json) records artifact URLs, native source pins, dependency relationships and available SHA-256 checksums. The [CycloneDX inventory](runtime.cdx.json) covers resolved runtime Maven artifacts. A declared license records upstream terms. Redistribution approval remains pending. Preserve the [notice bundle](THIRD_PARTY_NOTICES.md).

## Runtime Maven artifacts

Each row carries **PERMISSIVE LICENSE** and **ATTRIBUTION REQUIRED** for the indicated upstream declaration. The native and data entries within the AAR have separate terms below.

| Coordinate | Version | Declaration | Purpose |
|---|---|---|---|
| info.guardianproject:tor-android | 0.4.9.18.1 | BSD-3-Clause | Service, native code and tables. LEGAL REVIEW REQUIRED |
| com.squareup.okhttp3:okhttp-android | 5.5.1 | Apache-2.0 | Android HTTP client |
| androidx.localbroadcastmanager:localbroadcastmanager | 1.1.0 | Apache-2.0 | Guardian dependency |
| androidx.startup:startup-runtime | 1.2.0 | Apache-2.0 | OkHttp platform initialization |
| androidx.tracing:tracing | 1.0.0 | Apache-2.0 | AndroidX startup tracing |
| androidx.annotation:annotation-jvm | 1.10.0 | Apache-2.0 | Android annotations |
| com.squareup.okio:okio-jvm | 3.18.1 | Apache-2.0 | Buffered I/O |
| org.jetbrains.kotlin:kotlin-stdlib | 2.4.21 | Apache-2.0 | Kotlin runtime |
| com.google.zxing:core | 3.6.0 | Apache-2.0 | QR processing |
| org.jetbrains:annotations | 13.0 | Apache-2.0 | Type annotations |

## Embedded components and assets

| Component | Terms and classification | Action |
|---|---|---|
| libtor.so for arm64-v8a, armeabi-v7a and x86_64 | LEGAL REVIEW REQUIRED | Compare each composite binary with a verified build and retain all linked license notices |
| Tor 0.4.9.18 and libevent 2.1.13 | BSD-3-Clause primary, PERMISSIVE LICENSE, ATTRIBUTION REQUIRED | Preserve additional embedded notices too |
| OpenSSL 3.5.10 | Apache-2.0, PERMISSIVE LICENSE, ATTRIBUTION REQUIRED | Retain copyright and license |
| zlib 1.4 | Zlib, PERMISSIVE LICENSE | Preserve origin and mark changes to source |
| zstd 1.6.0 | BSD-3-Clause OR GPL-2.0-only | Use BSD option subject to confirming build inputs. ATTRIBUTION REQUIRED |
| net.freehaven.tor.control | BSD-3-Clause candidate, UNRESOLVED | Identify the exact jtorctl revision and local changes |
| IPFire Location IPv4 and IPv6 data | CC-BY-SA-4.0, ATTRIBUTION REQUIRED, LEGAL REVIEW REQUIRED | Retain credit and share-alike for adapted data. Review database rights and downstream restrictions |
| Launcher mesh.xml and mono.xml | LEGAL REVIEW REQUIRED | Verify brand artwork chain of title. REPLACEMENT REQUIRED before distribution if permission cannot be documented |

The Android platform supplies fonts, system controls and platform network services under the device's terms. No bundled font, external image pack, WebView engine or camera SDK was identified. The reader and its UI use application code.

## Tests and selected tools

JUnit 4.13.2 is EPL-1.0, **SOURCE OBLIGATIONS** if distributed. Preserve its license and provide access to corresponding source for any covered redistribution. Hamcrest Core 1.3 uses BSD-3-Clause. Neither belongs in the app. Gradle 9.9.4 including the wrapper, Android Gradle Plugin 9.5.3 and Kotlin compiler 2.4.21 are Apache-2.0, **PERMISSIVE LICENSE** with **ATTRIBUTION REQUIRED**. The wrapper is included in source. The distribution, compiler, JDK, Android SDK, runner images, emulator, build-tool transitives and development host are not shipped with the app. The SBOM inventories selected tools only. Review their separate terms before bundling any toolchain.

See [source provenance](SOURCE_PROVENANCE.md) for the scope of **OWNED BY NEXVARY**. Unverified third-party material cannot be cleared by the availability of an older APK.
