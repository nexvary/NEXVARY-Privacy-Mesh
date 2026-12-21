# View inspection

On API 26 x86_64, a dedicated debug-only .capture application created a random synthetic identity via the UI. LabRunner reached all five tabs in English and Arabic. The test asserted selected buttons, no button ellipsis, layout direction and the FLAG_SECURE flag while drawing the running Activity content. Each PNG is the current viewport, with scrollable content below the fold. No OS chrome or compositor overlays appear. The application did not disable screen protection. The internal APK does not contain this test runner.

The private evidence archive holds screens26/en-0.png through en-4.png and screens26/ar-0.png through ar-4.png in Home, Networks, Share, Checks and Settings order. These images document the dark theme. They do not prove visual parity to original artwork, TalkBack behavior, large text, all scroll positions, keyboard handling, contrast at all settings or light mode.

When the harness gained migration steps, the old installed runner refused the first extra request on an existing vault as expected. The installed test APK was then updated without replacing the application. The synthetic restore and new-process reopen passed. A full emulator reboot changed the kernel boot ID, completed boot and passed another reopen check. The migration comparison used Android Keystore on the same emulator. File-picker behavior was outside this scenario.

On API 36 the two default animation runs did not reach a confirmed Home screen. A third diagnostic run with Android animator duration scale 0 passed all ten view assertions. The evidence folder screens36 follows the same naming scheme as screens26. Do not generalize this result to default motion settings.

The final Android 16 test also confirmed restore and reopen in distinct instrumentation processes. Android animator_duration_scale was absent originally and its temporary override was removed before stopping the guest.
