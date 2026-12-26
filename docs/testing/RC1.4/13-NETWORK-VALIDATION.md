# Network scope
- Tor uses a foreground bound service. Its FileObserver(File) dependency requires API 29. Keep API 26 and 28 disabled. Circuit freshness is checked against monotonic time. No live Tor trial.
- I2P expects an external loopback CONNECT proxy on 4444 for HTTPS b32.i2p hosts. Presence and compatibility remain unverified. No trusted local router was provided.
- Hyphanet 8888 and ZeroNet 43110 remain bounded HTTP status probes. No validated official client, license assessment or controlled service fixture was available for functional integration. An HTTP result proves neither protocol nor routing.
- Wi-Fi requires private IPv4 on the same subnet. Each side supplies the other installation certificate SHA-256. No Wi-Fi Direct or internet rendezvous. See 07 for transport-only tests. Certificate comparison cannot establish the identity of a person.
- No DNS, IPv4/IPv6, WebRTC, network-switch or background leak clearance. No unrelated network targets tested.
