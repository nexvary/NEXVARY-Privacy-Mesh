# Reporting

Send a minimal, synthetic reproduction to info@nexvary.com privately. Include OS, ABI, version and observed behavior. Omit keys, PINs, APKs, exports, URLs, contacts and raw logs. No stable release is supported yet.

# Controlled test protocol

Obtain consent per run. Record commit, clock, route generation, test network, OS and build. Capture egress outside the guest and correlate with controlled endpoint records. Use a dedicated synthetic hostname and DNS resolver, a controlled ICE/STUN endpoint for an explicitly enabled WebRTC harness, and an IPv6-capable dual-stack lab. Confirm each sensor sees a deliberate direct positive control and no event when blocked. Then run the routed request, change networks, terminate the proxy during loading and POST, and verify no direct retries or second POST. A route change invalidates prior measurements. Keep the current reader free of active content. Mark unsupported WebRTC, absent IPv6, missing consent or unavailable instruments untested or inconclusive. Never infer anonymity from silence.
