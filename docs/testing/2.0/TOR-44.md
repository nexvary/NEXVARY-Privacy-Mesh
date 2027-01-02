# Privacy Mesh 2.0.0-dev.5 • Windows lab

## التشغيل

من «الشبكات» أوقف جلسة Tor أولًا، ثم اختر «الاتصال عبر جسر». أدخل سطرًا واحدًا لجسر Tor عادي بصيغة IPv4:port وبصمة اختيارية من 40 خانة سداسية. استعمل جسرًا تملك إذن استخدامه فقط. لا تشارك عنوانه في تقارير الأعطال. للتحويل إلى Tor العادي أوقف الجلسة ثم اختر تشغيل Tor صراحة.

هذا إصدار تجريبي. لا تستخدم جسرًا سريًا. يُكتب السطر في ملف torrc داخل مساحة التطبيق الخاصة أثناء الجلسة. يستبدله التطبيق عند الإيقاف العادي بإعداد تعطيل الشبكة. يمكن أن يبقى الملف عند الانهيار أو الإغلاق القسري. لا يثبت اختيار الجسر نجاح الاتصال. لا يدعم هذا البناء obfs4 أو Snowflake أو WebTunnel أو IPv6.

## Using the network screen

Stop Tor before changing the route. Choose Connect via bridge and enter a single vanilla IPv4 endpoint with an optional 40-digit hexadecimal fingerprint. Only use an authorized non-sensitive test endpoint. To switch back, stop the session and explicitly start regular Tor. Advanced gateways opens the local HTTP checks separately.

The bridge selector does not prove connectivity. The embedded runtime reads its app-private torrc before binding. The app replaces the bridge configuration with DisableNetwork on normal stop. Abnormal termination can leave the previous file behind. There is no encrypted bridge store or pluggable transport runtime in this build.

## Scope

- Source commit `e592db1`. Debug only. Android 15 x86_64 on Windows.
- The parser rejects multiline directives, invalid ports and unsupported transport strings. This is syntax validation only.
- A reserved test address cannot prove a successful bridge circuit. The Tor Project check runs in a separate Capture profile without a bridge and must not be counted as bridge success.

## Windows results

- 97 JVM tests passed with no skips. Lint reported one API compatibility warning for predictive Back.
- Debug upgrade from 43 to 44 installed. Installed base APK and private draft SHA-256 matched `9e89f32fd0f740e939a70744834e3a28ab51d812ab7abb2b95ceedd8bac323ba`.
- UI test rejected port 99999. The private config contained UseBridges 1 with the TEST-NET address 192.0.2.1:443. No circuit was displayed during the 12-second observation. Stop replaced the line with DisableNetwork 1. This does not establish leak prevention.
- Explicit normal start after stop produced DIRECT_TOR_CIRCUIT. Navigating back from Advanced gateways returned to Networks.
- Separate Capture live-tor-check returned MESH_LIVE_OK, circuit_ms=19022 and verified_exit_ms=21070. No exit IP was recorded. No live bridge or pluggable transport was qualified.
