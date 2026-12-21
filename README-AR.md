[English](README.md)

# NEXVARY Privacy Mesh 1.1.0-RC1.1

[نتائج الأداء على Android 15 و16](docs/testing/android-15-16-performance.md)

بناء مختبري خاص لاختبار التوجيه والخزنة ببيانات اصطناعية. الإصدار العام والتنزيل غير متاحين. لا تستخدم بيانات شخصية ولا تحذف تطبيق 1.0.2. هذا التطبيق مستقل عن مشاريع الشبكات ولا يوفّر VPN للجهاز.

| الشبكة | المكوّن | حدود التجربة |
|---|---|---|
| Tor | مدمج | يتطلب تشغيل الخدمة ودارة، ثم عنوان onion من الجيل الثالث |
| I2P | وكيل محلي على 4444 | عنوان b32.i2p ووكيل يدعم CONNECT |
| Hyphanet | بوابة محلية على 8888 | رصد HTTP فقط |
| ZeroNet | بوابة محلية على 43110 | رصد HTTP فقط |

القارئ يعرض نص HTTPS خامًا حتى 64 KiB. الإرسال POST واحد بعد التأكيد حتى 1 MiB. يحتاج الطرف المقابل إلى شهادة TLS موثوقة. لا يوجد إثبات ميداني لعدم التسرب أو التشفير بين الطرفين. لا تساوي مقارنة المعرّف المصادقة. لا توجد لقطات مرجعية معتمدة.

شغّل الأمر التالي بعد [إعداد البيئة والتحقق](BUILDING.md). اقرأ [الترحيل](MIGRATION-AR.md) و[حدود الخصوصية](PRIVACY.md).

```sh
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleDebug :app:assembleRelease
```

[Nexvary Inc.](https://nexvary.com/) · [Nexvary.net](https://nexvary.net/) · [Product](https://github.com/nexvary/NEXVARY-Privacy-Mesh) · [GitHub](https://github.com/nexvary) · [X](https://x.com/Nexvary) · [YouTube](https://www.youtube.com/@NexvaryInc) · [Facebook](https://www.facebook.com/share/14p9krEn5ij/) · [info@nexvary.com](mailto:info@nexvary.com)
