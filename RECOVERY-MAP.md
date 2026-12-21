# خريطة الاستعادة · بناء 33

قورنت المؤشرات الـ23 مع معلومات المصدر في classes3.dex. المسارات تحت app/src/main/java/com/nexvary/privacymesh والاختبارات تحت app/src/test. الاستعادة الوظيفية جزئية. لا تعني حالة إعادة التنفيذ تكافؤ كل الفروع. يتضمن classes2.dex صنف الموارد R، ويضم classes3.dex أيضًا BuildConfig المولّد. الأول classes.dex يحتوي مكتبات منها Kotlin وAndroidX وTor. لم تُنسخ ملفاتها المفككة. أبلغ JADX عن 17 خطأ إجمالًا وتحذيرات في MainActivity. لا يوجد إثبات تغطية لكل تعليمات DEX.

| المرجع | المسار | الحالة | المعيار | الدليل أو الفجوة |
|---|---|---|---|---|
| AddressClassifier.kt · AddressClassifier, AddressRoute | Policy.kt | معاد التنفيذ | RELEASE-08 | PolicyTest |
| AppLockCrypto.kt · AppLockCrypto, AppLockVerifier | Vault.kt | معاد التنفيذ | RELEASE-15 | PIN PBKDF2 |
| AppLockStore.kt · AppLockStore | Vault.kt | معاد التنفيذ | RELEASE-15 | Encrypted state |
| AppLockThrottle.kt · AppLockThrottle, AppLockThrottleState, AppLockTimeoutPolicy | Policy.kt | معاد التنفيذ | RELEASE-15 | PolicyTest.throttle |
| AuditRetentionPolicy.kt · AuditRetentionPolicy | Policy.kt | معاد التنفيذ | RELEASE-18 | PolicyTest.purge |
| BrowserProxyController.kt · BrowserProxyController | Transport.kt | معاد التنفيذ | RELEASE-10 | Text reader only |
| ContactBook.kt · ContactBookCodec, ContactRecord | Vault.kt | معاد التنفيذ | RELEASE-13 | Manual ID and QR |
| ContactBookStore.kt · ContactBookStore | Vault.kt | معاد التنفيذ | RELEASE-14 | Encrypted state |
| DiagnosticReport.kt · DiagnosticReport | Policy.kt | معاد التنفيذ | RELEASE-18 | PolicyTest.report |
| I2pEngineController.kt · I2pEngineController, I2pSnapshot | Transport.kt | معاد التنفيذ | RELEASE-06 | ProbeTest |
| IdentityCodec.kt · IdentityCodec | Backup.kt | معاد التنفيذ | RELEASE-13 | BackupTest.identity |
| LocalGatewayController.kt · LocalGatewayController | Transport.kt | معاد التنفيذ | RELEASE-07 | ProbeTest |
| MainActivity.kt · MainActivity, NavItem | MainActivity.kt | معاد التنفيذ | RELEASE-20 | Five tabs |
| NetworkConnector.kt · ConnectorState, ConnectorStatus, FreenetConnector, I2pConnector, NetworkConnector, SmartRouter, TorConnector, ZeroNetConnector | Session.kt | معاد التنفيذ | RELEASE-05 | Binding |
| NetworkGlyphView.kt · NetworkGlyphView | — | غير محسوم | RELEASE-20 | No legacy art |
| NetworkTransport.kt · NetworkTransport | Transport.kt | معاد التنفيذ | RELEASE-11 | TransportTest |
| SecureBackupCodec.kt · SecureBackupCodec, SecureBackupData | Backup.kt | معاد التنفيذ | RELEASE-16 | BackupTest.actual102Export |
| SecureLocalVault.kt · SecureLocalVault | Vault.kt | معاد التنفيذ | RELEASE-14 | Keystore |
| SecurityAuditCodec.kt · SecurityAuditCodec, SecurityAuditEvent | Vault.kt | معاد التنفيذ | RELEASE-18 | JSON records |
| SecurityAuditStore.kt · SecurityAuditStore | Vault.kt | معاد التنفيذ | RELEASE-18 | AtomicFile |
| TorEngineController.kt · TorEngineController, TorSnapshot | Session.kt | معاد التنفيذ | RELEASE-05 | Guardian Project |
| TransferCancellationToken.kt · TransferCancellationToken | Transport.kt | معاد التنفيذ | RELEASE-12 | Call.cancel |
| TransferPolicy.kt · TransferPolicy | Policy.kt | معاد التنفيذ | RELEASE-08 | PolicyTest |

محرك Tor مستبدل بتبعية رسمية. أصل الأيقونة res/drawable/ic_launcher_foreground.xml من الحزمة الموثقة. نُقل إلى drawable/mesh.xml وmono.xml للاختبار الخاص وفق تفويض المالك، وتلزم مراجعة حقوقه قبل النشر. لم تُنسخ شيفرة مفككة إلى المنتج.

## الفروق المهمة

- الهوية العشوائية وQR والنسخ الاحتياطي والبصمة القصيرة معاد تنفيذها. قد يرفض الاستيراد سجلات غير معيارية أو مكررة بدل حذفها بصمت.
- تطبيق قفل تصاعدي بعد خمس محاولات، وسبعة أيام افتراضية للسجل بدل 30 مع خيارات 7 و30 و90 و365 وحد 100 حدث.
- المرجع يصنّف عناوين إنترنت عادية وصيغ I2P وFreenet وZeroNet أوسع. القارئ التجريبي محدود بنص HTTPS واسم onion أو b32.i2p فقط. لا استثناءات HTTP عامة أو محلية في البيان. لا محرك WebView أو وصول كاميرا أو حافظة.
- استبدال مكتبة Tor وعدم دعم x86 ذي 32 بت قيد المراجعة. لا إثبات تكافؤ الخدمات والتشخيص وحالات الفشل أو التصفح الكامل.
