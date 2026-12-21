# Field harness verification

On Linux, all 20 mock cases passed. PowerShell Core and POSIX shell produced identical 15-item plans. Package Manager preflight on two emulators recognized a compatible 34 → 35 upgrade on Android 8 and a clean install on Android 16. It used the first signed RC APK. No phone was installed by this tool. The report has no device serials.

On Windows the PowerShell script policy prevented script execution. Policy was left unchanged. Python 3.12.3 ran the same planner directly with exit 0, fifteen scenarios, and all 20 mock cases passed again. These are the same tests on a second host. In the kit directory use `py -3 -I -B qualification.py` with the arguments in the guide. Physical FIELD-A through FIELD-O are NOT RUN.
