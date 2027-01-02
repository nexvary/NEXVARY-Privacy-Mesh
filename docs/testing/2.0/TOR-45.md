# NEXVARY Privacy Mesh 2.0.0-dev.6 • Build 45

## استخدام الجسور

من الشبكات أوقف Tor أولاً ثم اختر الاتصال عبر جسر. ألصق سطرًا واحدًا كاملًا من مصدر موثوق يشمل نوع النقل والعنوان والبصمة والخيارات. لا تحذف خيارات الشهادة أو الوسيط. ابدأ الاتصال وانتظر تكوين الدائرة. لا تعني الدائرة وحدها وصول الطلب إلى الوجهة. لإعادة الاتصال دون جسر أوقف الجلسة ثم اختر تشغيل Tor. تتوفر الاستعادة ومعلومات التطبيق في صفحتين منفصلتين من الإعدادات.

هذه نسخة تجريبية. استخدم عناوين اختبار غير سرية فقط. يبقى ملف torrc في المساحة الخاصة للتطبيق أثناء التشغيل وقد يستمر بعد توقف غير طبيعي. لا ترفع محتوياته أو عناوين الجسور إلى تقارير الأعطال.

## Network settings

Stop Tor before switching. In Networks choose Connect via bridge, paste one complete trusted line and start. The parser accepts a subset of vanilla, obfs4, Snowflake and WebTunnel lines, including the public test formats below. Multiple lines are rejected. Exit verification is separate from the circuit indicator. Use only non-confidential lab endpoints. App-private torrc is not an encrypted bridge store.

## Reproduction

- Source `5e5b96e`. Windows, Android 15 x86_64, separate Debug and Capture installations. The public APK was not released. Debug SHA-256 `9c8b166586309301cbe4feb241a14135de548f2aeb682a69743ed1c49974ca04`.
- [IPtProxy](https://github.com/tladesignz/IPtProxy) 5.11.0 from Maven Central. AAR SHA-256 `983760a91867b61c40724cb3cb61052856e96308b529cb6dd0aa2f57879b718a`. The MIT notice ships in assets. Each session starts the selected transport on loopback and configures Tor to use its SOCKS listener. The native Tor process stays separate. The transport library runs in the application process.
- Sources were [Orbot defaults](https://github.com/guardianproject/orbot-android/blob/master/app/src/main/assets/builtin-bridges.json) and [Tor Project WebTunnel distribution](https://bridges.torproject.org/bridges?transport=webtunnel). No bridge addresses are included. The initial WebTunnel wiring had a literal newline escape between directives. The corrected configuration requires a distinct Bridge line.
- For each Capture run the harness supplies one temporary test line in the private files directory under public-test-bridge and uses scenario live-tor-check with bridge=required. The runner deletes the input, validates the line, starts the transport, waits for Tor and checks https://check.torproject.org/api/ip via the tunnel. No exit IP recorded. These tests are not a packet capture, leak audit or endurance test.

## Results

Elapsed milliseconds from test start to circuit and verified Tor exit.

| Transport | First circuit | First exit | Repeat circuit | Repeat exit |
|---|---:|---:|---:|---:|
| obfs4 | 35952 | 57896 | 25056 | 44754 |
| Snowflake | 86542 | 91087 | 54032 | 57864 |
| WebTunnel | 13717 | 17756 | 7888 | 11213 |

The first WebTunnel endpoint failed at 122 seconds. Both successes used the second endpoint. The initial shell wrapper also reported a nonzero result while piping dd diagnostics. The repeat ran with per-case MESH_LIVE_OK assertions and captured dd output separately.

Debug upgrade 44 to 45 succeeded. Both languages passed navigation and fixed dock checks. Bridge, backup and about screens opened. The About test required scrolling to expose Cancel before checking Back. An Android System UI hang during emulator startup was dismissed with Wait before rerunning. No matching application crash was found in the crash buffer.

98 unit tests passed. Two lint warnings remain for the API 33 Back attribute and Gradle dependency catalog convention. No qualification on physical devices or claim of production readiness.
