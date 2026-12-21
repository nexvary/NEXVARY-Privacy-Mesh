# RC1 privacy validation

## What the app can do

| Function | Scope | Remaining qualification |
|---|---|---|
| Tor | PARTIALLY IMPLEMENTED. A foreground-only binding starts on user action, observes an established circuit and checks the HTTP tunnel listener address. | FIELD TEST REQUIRED. Circuit status cannot prove routing to a particular host. The current Android Tor package uses the API 29 FileObserver constructor. Tor startup on Android 8 and 9 is UNAVAILABLE pending a compatible upstream update. The app remains usable offline. |
| I2P | PARTIALLY IMPLEMENTED. HTTPS via a local CONNECT proxy on 127.0.0.1 port 4444. | FIELD TEST REQUIRED. No bundled I2P router. A process on this port could impersonate a proxy. |
| Freenet / Hyphanet | GATEWAY DETECTION ONLY. HEAD on 127.0.0.1 port 8888 when requested. | Browsing and transfer UNAVAILABLE. |
| ZeroNet | GATEWAY DETECTION ONLY. HEAD on 127.0.0.1 port 43110 when requested. | Browsing and transfer UNAVAILABLE. |
| Smart Routing | IMPLEMENTED for supported destination syntax only. HTTPS, lowercase v3 onion or canonical 52-character b32.i2p. Rejects embedded credentials, explicit ports, redirects, ambiguous paths and normalization mismatches. | The onion version bits are screened. Tor performs the checksum check. A syntactically accepted target can be unreachable. |
| Browser | PARTIALLY IMPLEMENTED. UTF-8 text renderer, maximum 64 KiB. Scripts, WebView, interactive HTML, pop-ups and web storage UNAVAILABLE. | No live browser interoperability claim. |
| File sharing | PARTIALLY IMPLEMENTED. A confirmed, one-shot POST up to 1 MiB through one explicit loopback proxy. | FIELD TEST REQUIRED. No end-to-end messaging protocol. A failure after upload can leave delivery uncertain. Reconcile the receiver before submitting again. |

No OS-wide VPN is installed. The local proxy sees the requested hostname. TLS requires an accepted chain and a matching hostname, which limits usable onion and I2P destinations. About links leave the app after confirmation and may connect directly. Do not use personal files, credentials or public test sites for qualification.

## Repeat the local checks

Use an isolated JVM with JDK 17 and free loopback ports 4444, 8888 and 43110. Temporary certificate generation uses the JDK keytool executable. The test creates a random temporary PKCS12 store, deletes it after constructing in-memory TLS contexts and does not change system trust. No key or certificate is checked into Git. Run from the source root.

```sh
./gradlew :app:testDebugUnitTest --tests '*ControlledTransportTest' --tests '*TransportTest' --tests '*ProbeTest' --tests '*PolicyTest' --tests '*CircuitTest'
```

The controlled peer implements CONNECT and the TLS endpoint in the test process. It never forwards traffic. A socket factory observes requested TCP addresses and rejects non-loopback addresses independently of application route policy. The test peer separately inspects tunnel headers, HTTPS headers and delivered bytes. Both observe the same JVM. They cannot measure device-level egress.

| Observation | Procedure and expected evidence |
|---|---|
| IPv4 | A synthetic Arabic text payload and binary body reach the TLS peer byte-for-byte. Address observer sees one loopback connection each. |
| Proxy loss, concurrency and cancellation | Withhold the peer reply. A second call is refused. Cancel the initial call and require an I/O failure. Remove the I2P listener and require failure with no direct retry. Invalidate the route before upload and require that the peer receives no complete request. |
| TLS | The lab client accepts the matching test certificate. Default trust rejects it. Wrong-host verification fails even with the test trust anchor. |
| Replay and redirection | Return 307 and 503 with Retry-After zero. Check that each attempted POST opens only one socket. Oversize payload is rejected before socket creation. |
| Cookies and HTTP cache | Two responses set a synthetic cookie and cache lifetime. Check two independent requests, no Cookie header, no-store, and fresh bodies. |
| Local probes | Observe connection refusal, non-HTTP reply, timeout and HTTP error. The HTTP result only recognizes a status prefix. No protocol authentication is implied. |
| Service lifecycle | Test circuit state with invalid ports, missing readiness, replacement, stop, stale observations and startup deadline. **SIMULATED ONLY**. No native relay network was started by these tests. |

## Device measurements still required

App transport disallows destination DNS lookups and uses an explicit CONNECT proxy, no redirect following, no cookies or cache, and no automatic retry. These are implementation controls. DNS, external IPv4, IPv6, WebRTC, WebView behavior, provider storage, background traffic and native-engine egress remain **NOT TESTED** on a monitored network. No privacy score is inferred.

With per-run approval, use two dedicated devices, a lab-only proxy and receiver, a resolver with synthetic unique labels and an independent capture point. Keep the lab isolated from unrelated networks. Verify that each sensor detects its deliberate positive control and stays silent for a blocked control. Use a dual-stack route and, separately, a controlled ICE harness only where supported. Record build, time, permission state, active network, service lifecycle, request count and sanitized outcomes. Change networks during a large transfer, interrupt the proxy, lock the screen, background and stop the app, and inspect the resolver, direct IPv4/IPv6 paths and receiver for bypass, repeats and requests after cancellation. Invalidate old evidence after any route change. If the control path is unavailable or unobservable record UNKNOWN or NOT TESTED. Keep raw packet traces and device identifiers private.

The circuit observer has a two-second query deadline, a three-second freshness limit and a two-minute startup budget. A blocked control channel can exhaust the sole dedicated control worker and make Tor unavailable until process restart. No alternate route is selected. Probe and HTTP operations are bounded. A locally reported circuit or a successful TLS exchange cannot establish anonymity.

## Independent observation on Linux

A separate JUnitCore run under strace -f -qq -e trace=connect passed all nine ControlledTransportTest and three TransportTest cases. These are a repeat of twelve cases in the JVM suite. All fourteen AF_INET or AF_INET6 connection attempts recorded by the host targeted ::ffff:127.0.0.1 (IPv4 loopback). This positive observation confirms the monitor saw the expected test route. It does not cover unconnected UDP, a resolver outside the process, native Tor, real IPv6 or traffic from Android. No packet contents were collected.
