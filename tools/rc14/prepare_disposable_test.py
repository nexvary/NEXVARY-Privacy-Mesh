"""Prepare a disposable androidTest copy for MeshVerify39. Never edits app sources."""
from pathlib import Path
import sys

path = Path(sys.argv[1]) / "app/src/androidTest/java/com/nexvary/privacymesh/LabRunner.kt"
s = path.read_text(encoding="utf-8")
guard = 'check(ctx.packageName == "com.nexvary.privacymesh.capture" && BuildConfig.DEBUG)'
if s.count(guard) != 1:
    raise SystemExit("Expected unmodified Capture test guard")
replacement = '''check(ctx.packageName == "com.nexvary.privacymesh.debug" && BuildConfig.DEBUG)
            check(Build.HARDWARE == "ranchu")
            val avd = ProcessBuilder("/system/bin/getprop", "ro.boot.qemu.avd_name").start()
            check(avd.inputStream.bufferedReader().use { it.readText().trim() } == "MeshVerify39")
            check(avd.waitFor() == 0)
            check(File(ctx.filesDir, "qa-disposable-39").readText() == "synthetic")
            check(scenario in setOf("views", "restore", "seed", "check-records", "live-tor", "live-tor-check"))'''
path.write_text(s.replace(guard, replacement), encoding="utf-8")
