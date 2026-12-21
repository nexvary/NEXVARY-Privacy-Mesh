# Android 8 internal update experiment

A disposable API 26 x86_64 emulator received a fresh non-debuggable lab 33, then two sequential package replacements with adb install -r. The lab variants use the RC sources with only the version fields changed. All three used the same separate package and laboratory certificate. No app data was cleared. UI Automator identified the entry button each time. The operator script supplied the same temporary random PIN and required the Home navigation buttons to be present after authentication. No PIN, UI dumps or personal data are retained here.

| Code | First installed (guest time) | Last update | Activity TotalTime ms | Entry | Result |
|---|---|---|---:|---|---|
| 33 | 13:00:44 | 13:00:44 | 7388 | Create | Home |
| 34 | 13:00:44 | 13:03:00 | 3482 | Unlock | Home |
| 35 | 13:00:44 | 13:04:27 | 2597 | Unlock | Home |

The Android UID was constant. System UI had an ANR during boot before installation. Its dialog was dismissed using Wait. The launch times measure the entry screen under variable contention and are unsuitable for estimating improvement over a historical release. Unlock demonstrates retained protected state. The UI test did not compare all contact fields or demonstrate a production upgrade.

```
50bbab312f8072460b84521e2f681eb7acd363ee6f9edee48813b650e11c6e09  lab-33
13735a317581e9976626c3a3a10c51d99c578a44ea244d13f1fe9e0b6c71cf4f  lab-34
71d6c993b0264ab2b3636a1a6440c21a82c0ad11c83559a098e33a496023ea8e  internal-35
```
