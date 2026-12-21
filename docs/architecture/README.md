# Execution and trust boundaries

MainActivity renders a progress view and schedules preference and vault work. A generation counter rejects callbacks after the user changes context. Pausing hides content and cancels pending operations. A configuration change can restore the tab after authentication. Input files use Android document intents, including any provider chosen by the user. No camera grant or broad storage access is required.

Vault serializes storage operations. Android Keystore protects an AES-GCM key. A separate PIN verifier gates UI access. An encrypted staging file is synchronized and checked before an atomic move. Missing ciphertext with an existing key and ambiguous legacy files require recovery. Do not overwrite them. NXB1 replaces only validated identifiers and contacts after confirmation. Directory-level durability after loss of power still needs verification.

Policy parses a narrow address set. Session tracks an explicitly requested Tor connection. Transport confines routed requests to a local proxy and checks state at request boundaries. A completed write cannot be recalled. The proxy and document provider are independent trust boundaries. Diagnostics distinguishes observations from unverified claims. See [privacy tests](../privacy/privacy-validation.md).

Gradle builds a single app module with platform Views and no WebView or Compose. The Tor payload dominates APK size. R8 and resource shrinking remain disabled pending JNI, reflection, resource lookup and ABI regression coverage. Signing and APK verification run outside the app. See [build](../../BUILDING.md) and [dependency register](../../DEPENDENCY_LICENSES.md).
