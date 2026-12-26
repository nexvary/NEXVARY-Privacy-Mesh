# Dependencies and tooling

> Historical results. See [current PR 3 checks](28-FINAL-CHECKS.md) for updated tooling and verification.

JDK 17, Gradle 9.4.1, AGP 9.2.1, platform 37.2, Build Tools 37.0.0. ciVerifyRuntime verified 10 artifacts each in debug, internal and release, and 12 including unit tests against the existing digest inventory. Static checks covered notices, SPDX, GeoIP, Tor native bytes and ZIP/64-bit ELF alignment. No new runtime dependency.
Each debug, internal and release lint report returned zero errors and 13 warnings. Review custom certificate verification, target 35, bundle locales, API-specific attribute, usable space, plurals, NXB1 typo heuristics and monochrome launcher icon. AGP was tested through 37.0. Gradle reports future incompatibilities. No CVE currency, full build tool supply chain or legal clearance is implied.
