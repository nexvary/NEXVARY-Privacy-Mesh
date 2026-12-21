# خريطة الاستعادة
مصدر الأسماء قائمة التكليف وحدها. لم يُفحص أي من ملفات DEX الثلاثة. كل مطابقة سلوكية غير محسومة. «معاد التنفيذ» تصف الوظيفة الجزئية المتاحة ولا تثبت التوافق. جميع المسارات تحت app/src/main/java/com/nexvary/privacymesh. أسماء الاختبارات تحت app/src/test. الإشارات إلى الشيفرة أدلة تنفيذ فقط.

| المرجع | المسار | الحالة | المعيار | الدليل أو الفجوة |
|---|---|---|---|---|
| AddressClassifier.kt | Policy.kt | معاد التنفيذ | RELEASE-08 | PolicyTest |
| AppLockCrypto.kt | Vault.kt | معاد التنفيذ | RELEASE-15 | PIN PBKDF2 |
| AppLockStore.kt | Vault.kt | معاد التنفيذ | RELEASE-15 | Encrypted state |
| AppLockThrottle.kt | Policy.kt | معاد التنفيذ | RELEASE-15 | PolicyTest.throttle |
| AuditRetentionPolicy.kt | Policy.kt | معاد التنفيذ | RELEASE-18 | PolicyTest.purge |
| BrowserProxyController.kt | Transport.kt | معاد التنفيذ | RELEASE-10 | Text reader only |
| ContactBook.kt | Vault.kt | معاد التنفيذ | RELEASE-13 | Manual UUID |
| ContactBookStore.kt | Vault.kt | معاد التنفيذ | RELEASE-14 | Encrypted state |
| DiagnosticReport.kt | Policy.kt | معاد التنفيذ | RELEASE-18 | PolicyTest.report |
| I2pEngineController.kt | Transport.kt | معاد التنفيذ | RELEASE-06 | ProbeTest |
| IdentityCodec.kt | MainActivity.kt | معاد التنفيذ | RELEASE-13 | UUID only |
| LocalGatewayController.kt | Transport.kt | معاد التنفيذ | RELEASE-07 | ProbeTest |
| MainActivity.kt | MainActivity.kt | معاد التنفيذ | RELEASE-20 | Five tabs |
| NetworkConnector.kt | Session.kt | معاد التنفيذ | RELEASE-05 | Binding |
| NetworkGlyphView.kt | — | غير محسوم | RELEASE-20 | No legacy art |
| NetworkTransport.kt | Transport.kt | معاد التنفيذ | RELEASE-11 | TransportTest |
| SecureBackupCodec.kt | — | غير محسوم | RELEASE-16 | NXB1 missing |
| SecureLocalVault.kt | Vault.kt | معاد التنفيذ | RELEASE-14 | Keystore |
| SecurityAuditCodec.kt | Vault.kt | معاد التنفيذ | RELEASE-18 | JSON records |
| SecurityAuditStore.kt | Vault.kt | معاد التنفيذ | RELEASE-18 | AtomicFile |
| TorEngineController.kt | Session.kt | معاد التنفيذ | RELEASE-05 | Guardian Project |
| TransferCancellationToken.kt | Transport.kt | معاد التنفيذ | RELEASE-12 | Call.cancel |
| TransferPolicy.kt | Policy.kt | معاد التنفيذ | RELEASE-08 | PolicyTest |

محرك Tor مستبدل بتبعية رسمية. لم تُنقل أصول أو شيفرة من المرجع.
