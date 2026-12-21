# Release evidence and exclusions

The private 1.0.2 reference, version code 33, has SHA-256 `68919afb78e7cc786b92f97a6d6b553c41ee8e62130d76afb05a58d3fa32f65e`. The recovered baseline is `8d5244489e69aa4937f70febc1072a9fa20fdae4`. Record the final candidate commit and APK digests independently after building. The baseline cannot certify a later revision.

Use [source provenance](../../SOURCE_PROVENANCE.md) to distinguish implementation, artwork, fixture and external dependencies. Keep reference APKs, unpacked application files, signing material and device evidence outside Git. Verify the synthetic NXB1 fixture by digest. Do not substitute a personal backup.

The [Guardian artifact](https://repo.maven.apache.org/maven2/info/guardianproject/tor-android/0.4.9.18.1/) is pinned by digest. The corresponding [upstream tree](https://github.com/guardianproject/tor-android/tree/ddbcc4d3c4bb7b969df21f8d485a2212ffb3ffc6) identifies native inputs. Tor and OpenSSL version strings support the inventory. Submodule pins alone cannot establish the exact bytes of linked source. The [SPDX document](../../SBOM.spdx.json) therefore records checksums for composite libraries and tables, with separate source references for native inputs.

Before distribution reconcile the control classes, native build and notices with the actual supplier, check IPFire data terms and obtain artwork clearance. Replace or exclude any uncleared material and retest dependent functions. Keep publication blocked until this review and signing continuity are complete.
