[العربية](README-AR.md)

# NEXVARY Privacy Mesh 1.1.0-RC1.1

[Android 15 and 16 performance measurements](docs/testing/android-15-16-performance.md)

Private lab build for testing routed requests and local storage with synthetic data. No public download or stable release is available. Keep 1.0.2 installed. Mesh is independent of each network project and provides no device VPN.

| Network | Component | Lab scope |
|---|---|---|
| Tor | Bundled | Start service, require a circuit and use a v3 onion address |
| I2P | Local HTTP proxy on 4444 | b32.i2p through a CONNECT-capable proxy |
| Hyphanet | Local gateway on 8888 | HTTP detection only |
| ZeroNet | Local gateway on 43110 | HTTP detection only |

Read up to 64 KiB of raw HTTPS text or confirm a single POST up to 1 MiB. A trusted TLS certificate is required. Leakage and end-to-end security have no field validation. Identifier matching gives no authentication. Reference screenshots are unavailable.

See [build and verification](BUILDING.md), [migration](MIGRATION.md) and [privacy](PRIVACY.md).

```sh
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleDebug :app:assembleRelease
```

[Nexvary Inc.](https://nexvary.com/) · [Nexvary.net](https://nexvary.net/) · [Product](https://github.com/nexvary/NEXVARY-Privacy-Mesh) · [GitHub](https://github.com/nexvary) · [X](https://x.com/Nexvary) · [YouTube](https://www.youtube.com/@NexvaryInc) · [Facebook](https://www.facebook.com/share/14p9krEn5ij/) · [info@nexvary.com](mailto:info@nexvary.com)
