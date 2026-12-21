# 1.1.0-RC1.1 · private performance candidate (36)

Use a static loading message during vault work. Defer worker creation and combine initial disk reads. Reuse compatible page containers and discard stale callbacks. Expand emulator coverage to API 36 and test manual locking and authenticated return. See [measurements](docs/testing/android-15-16-performance.md).

# 1.1.0-RC1 · internal only

Added an isolated internal ID, responsive bilingual tabs, startup progress and deferred disk access, state expiry, consent-based diagnostics export, guarded vault writes, controlled transport fixtures, a two-device kit, SPDX inventory, native checks and an opt-in CI template. The Android 15 performance investigation is tracked separately. The lab signature applies only to the internal ID.

# 1.1.0 · private development

Added an independent Kotlin implementation, local contacts, QR image support, encrypted storage, a text-only HTTPS reader and limited transfers. Fixed root traversal accepted by URI normalization. Added loopback wrong-service and timeout tests. Restored NXB1 import and export with a synthetic regression fixture. Reference parity, end-to-end migration, live networking and production signing remain unverified.
