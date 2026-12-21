# Reporting

Send a minimal, synthetic reproduction to info@nexvary.com privately. Include OS, ABI, version and observed behavior. Omit keys, PINs, APKs, exports, URLs, contacts and raw logs. No stable release is supported yet.

# Controlled test protocol

Obtain consent per run. Record commit, clock, route generation, test network, OS and build. Capture egress outside the guest and correlate with controlled endpoint records. Use a dedicated synthetic hostname and DNS resolver, a controlled ICE/STUN endpoint for an explicitly enabled WebRTC harness, and an IPv6-capable dual-stack lab. Confirm each sensor sees a deliberate direct positive control and no event when blocked. Then run the routed request, change networks, terminate the proxy during loading and POST, and verify no direct retries or second POST. A route change invalidates prior measurements. Keep the current reader free of active content. Mark unsupported WebRTC, absent IPv6, missing consent or unavailable instruments untested or inconclusive. Never infer anonymity from silence.

## Verification boundaries

Run `bash tools/ci.sh` in a clean Linux checkout with JDK 17, the required Android SDK, Python 3 and GNU binutils. Keep loopback test ports free. The scan checks known sensitive patterns and forbidden paths across reachable Git history and current nonignored sources. It cannot identify every secret. An exported directory has no history. Review diffs and revoke any exposed credentials independently. Review the wrapper, manifest digests and workflow changes against trusted upstream sources before allowing execution.

The runtime and test dependency checks compare Maven coordinates and bytes with the reviewed inventory before assembly. They do not authenticate all build plugins or the host. Android Lint analyzes Kotlin and Android resources. The APK checks include native digests, GeoIP data and static alignment. Device behavior, signing continuity and publication rights remain separate gates.

## Private CI

The workflow accepts only manual dispatch in the named private repository. Keep the repository variable `MESH_FREE_CI` unset until the owner has blocked paid Actions usage. Enable it with `enabled` only for an approved run with 45 included Linux minutes reserved. Verify remaining allowance before every dispatch or rerun. The input records human confirmation and cannot query billing. Use local checks whenever allowance is unknown. No upload, production key or write token is required.

An optional instrumentation step requires a GitHub-hosted runner with writable KVM, SDK image access and a clean ADB server. It fails if selected and unavailable. An omitted step is untested. Record the exact commit, job conclusion and emulator step status before relying on CI. A skipped job supplies no test evidence.
