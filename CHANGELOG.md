# 1.1.0-RC1.2 · Performance, Responsiveness & Vault Stability (37)

- Reuse only an empty locked login form across interruptions. Clear input, dismiss sensitive views and invalidate pending UI work on pause.
- Begin login preparation earlier. Report readiness after an attached, visible and enabled input has drawn.
- Use one short-lived Android Keystore handle per serialized unlock. Keep the 600,000-round verifier, authenticated encryption, gate, storage format and NXB1 compatibility.
- Wipe pending credentials on cancellation and consume each submission once. Guard detached buttons and stale background completions.
- Add capture-only timing phases, repeated denial and re-entry exercises, pause testing, regression tests and separate API 35 and 36 evidence.
- Keep historical 1.0.2 installed separately. This private candidate uses the existing lab identity.

# 1.1.0-RC1.1 · private performance candidate (36)

Use a static loading message during vault work. Defer worker creation and combine initial disk reads. Reuse compatible page containers and discard stale callbacks. Expand emulator coverage to API 36 and test manual locking and authenticated return. See [measurements](docs/testing/android-15-16-performance.md).

# 1.1.0-RC1 · internal only

Added an isolated internal ID, responsive bilingual tabs, startup progress and deferred disk access, state expiry, consent-based diagnostics export, guarded vault writes, controlled transport fixtures, a two-device kit, SPDX inventory, native checks and an opt-in CI template. The Android 15 performance investigation is tracked separately. The lab signature applies only to the internal ID.

# 1.1.0 · private development

Added an independent Kotlin implementation, local contacts, QR image support, encrypted storage, a text-only HTTPS reader and limited transfers. Fixed root traversal accepted by URI normalization. Added loopback wrong-service and timeout tests. Restored NXB1 import and export with a synthetic regression fixture. Reference parity, end-to-end migration, live networking and production signing remain unverified.
