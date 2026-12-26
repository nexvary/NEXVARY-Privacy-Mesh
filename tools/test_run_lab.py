"""Exercise the disposable AVD runner with fake commands and no connected devices."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest


class LabRunnerTest(unittest.TestCase):
    def attempt(self, case, serial="emulator-5580"):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            commands = {
                "aapt2": """
id=com.nexvary.privacymesh.capture
if [[ $3 == *androidTest* && $CASE != wrong_test ]]; then id=$id.test; fi
if [[ $CASE == swapped && $3 != *androidTest* ]]; then id=$id.test; fi
echo "package: name='$id'"
if [[ $CASE != release ]]; then echo application-debuggable; fi
""",
                "adb": """
[[ $1 == -s && $2 == emulator-5580 ]] || exit 9
shift 2
case "$*" in
  "shell getprop ro.kernel.qemu") echo 1 ;;
  "shell getprop sys.boot_completed") if [[ $CASE == starting ]]; then echo 0; else echo 1; fi ;;
  "shell pm list packages")
    if [[ $CASE == failure ]]; then exit 1; fi
    if [[ $CASE == empty ]]; then exit 0; fi
    printf 'package:android\\r\\n'
    if [[ $CASE == occupied ]]; then echo package:com.nexvary.privacymesh.capture.test; fi ;;
  install*) echo "$2" >> "$RECORD" ;;
  *"scenario restore "*) echo MESH_MIGRATION_OK restore ;;
  *"scenario reopen "*) echo MESH_MIGRATION_OK reopen ;;
  "shell am instrument "*) echo MESH_LAB_OK 10 ;;
  *) exit 8 ;;
esac
""",
            }
            for name, body in commands.items():
                tool = root / name
                tool.write_text("#!/usr/bin/env bash\nset -eu\n" + body)
                tool.chmod(0o700)
            record = root / "installs"
            result = subprocess.run(["bash", str(Path(__file__).with_name("run-lab.sh")), serial],
                                    env=dict(os.environ, PATH=tmp + os.pathsep + os.environ["PATH"],
                                             CASE=case, RECORD=str(record)),
                                    capture_output=True, text=True, timeout=15)
            return result, record.read_text().splitlines() if record.exists() else []

    def test_invalid_artifacts_do_not_install(self):
        for case in ("wrong_test", "swapped", "release"):
            with self.subTest(case=case):
                result, installs = self.attempt(case)
                self.assertNotEqual(result.returncode, 0)
                self.assertEqual(installs, [])

    def test_unready_or_occupied_avd_does_not_install(self):
        for case in ("starting", "failure", "empty", "occupied"):
            with self.subTest(case=case):
                result, installs = self.attempt(case)
                self.assertNotEqual(result.returncode, 0)
                self.assertEqual(installs, [])

    def test_non_emulator_rejected(self):
        result, installs = self.attempt("fresh", "physical")
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(installs, [])

    def test_fresh_avd_runs_all_scenarios(self):
        result, installs = self.attempt("fresh")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual([Path(name).name for name in installs], ["app-debug.apk", "app-debug-androidTest.apk"])
        self.assertIn("MESH_MIGRATION_OK reopen", result.stdout)


if __name__ == "__main__":
    unittest.main()
