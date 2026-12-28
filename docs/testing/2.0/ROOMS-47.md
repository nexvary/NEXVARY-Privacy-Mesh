# NEXVARY Privacy Mesh 2.0.0-dev.8 • Build 47

## إجراء مكالمة أو مراسلة محلية

1. استخدم جهازين على شبكة واي فاي واحدة تسمح بالاتصال بين الأجهزة. افتح «المكالمات» في الجهازين للدردشة مع الصوت والفيديو أو «المحادثات» للدردشة فقط. لا تستخدم جلسة المحادثات النصية لاستقبال مكالمة.
2. اختر «إقران عبر واي فاي». امنح الأذونات المطلوبة إن رغبت، ثم كرر اختيار الإقران بعد العودة من نافذة الأذونات إذا لزم الأمر.
3. قارن البصمتين حضوريًا أو عبر قناة مستقلة موثوقة. أدخل على كل جهاز بصمة الجهاز الآخر كاملة. هذه بصمة شهادة الجهاز المحلية وليست معرّف الهوية الموجود في الملف الشخصي.
4. اختر «استماع» على الجهاز الأول. أدخل عنوان الجهاز الأول والمنفذ الظاهر لديه على الجهاز الثاني ثم اختر «اتصال». تنتهي مهلة الاستماع بعد 90 ثانية.
5. اكتب رسالة واضغط «إرسال». تعني علامة الاستلام أن التطبيق الآخر عرض الرسالة في الجلسة وأقرها، ولا تؤكد أن الشخص قرأها أو حفظها.
6. اختر الصوت أو الفيديو وانتظر موافقة الطرف الآخر. استخدم الكتم أو تبديل الكاميرا أثناء المكالمة. إنهاء المكالمة يبقي المحادثة مفتوحة. الخروج أو مغادرة التطبيق ينهي الجلسة ويمسح العرض.

## Local pairing

Use the same private IPv4 Wi-Fi subnet with client isolation disabled. On both devices use Calls for media or Chats for text only. Select Pair over Wi-Fi. Grant permissions and reopen pairing if the system permission sheet interrupted it. Compare the two installation certificate fingerprints independently and enter the other fingerprint on each device. Choose Listen on the first device. On the second, enter the first device's local IP and advertised port, then Connect within 90 seconds.

Voice and Video request consent. Hang up ends media only. Exit closes both sides. A delivery mark means a receipt from the remote app in memory, not durable storage or human read confirmation.

## Scope and safety

This is a private experimental Debug build. Both peers learn each other's local addresses. No Tor, I2P, TURN, WAN routing, cloud signaling or offline delivery is involved. The existing mutually pinned TLS socket carries UTF-framed text, receipts and signaling. WebRTC handles direct UDP media with DTLS-SRTP. Each endpoint filters ICE candidates to its paired address. This does not constitute an independent protocol review or packet leak audit. Use synthetic data only.

The room keeps up to 100 message views in memory. There is no history, reconnection, durable outbox, push notification, background calling, call log, speaker selector or Bluetooth selector. The previously available single-file transfer is separate. The current UI uses Android Views. The Calls flow asks for camera and microphone access at pairing time even if only voice is intended. Neither local capture track starts until the other side accepts. Unattended ringing has no explicit timeout while the link stays open.

## Evidence

Windows, two Android 15 x86_64 AVDs, separate guest storage, 720×1280 emulated front and rear cameras, host audio disabled. The test granted camera and microphone in the lab. No human voice, listening quality or physical camera was tested.

- Build 46 delivered messages, then failed to receive voice after acceptance. Build 47 sends local Wi-Fi ICE candidates as discovered instead of relying on candidates embedded in the initial description.
- The first corrected call received 192 and 203 audio RTP packets. The reverse video call received 119 and 263 audio packets and decoded 7 and 9 video frames at the first qualifying samples. The test clicked mute, unmute and hang up. It did not measure acoustic silence.
- The receiver declined a new invitation. A further video call succeeded. After requesting a camera switch the remote decoded count rose from 57 to 171. This demonstrates continued decoding, not the optical identity of the lens. A follow-up text was acknowledged after hangup. Exit returned both peers to the tab UI.
- [Regression script](../../../tools/qa/direct_room_47.py). Application source `d5a87b2`. APK SHA-256 `153da96c540247b1f386a1a582eef0cc8c02ce35280e827cee568458f32e5c07`.
- Repeat after installation: the reverse video test decoded 20 and 30 frames. 98 JVM tests passed without skips. These are not 98 media tests. Android System UI needed Wait on both emulators during boot before the app was exercised.
