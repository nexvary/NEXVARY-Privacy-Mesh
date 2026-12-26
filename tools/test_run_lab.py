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
if [[ $* == "shell am instrument "* && $* != "shell am instrument -r -w "* ]]; then exit 10; fi
case "$*" in
  "shell getprop ro.kernel.qemu") echo 1 ;;
  "shell getprop sys.boot_completed") if [[ $CASE == starting ]]; then echo 0; else echo 1; fi ;;
  "shell pm list packages")
    if [[ $CASE == failure ]]; then exit 1; fi
    if [[ $CASE == empty ]]; then exit 0; fi
    printf 'package:android\\r\\n'
    if [[ $CASE == occupied ]]; then echo package:com.nexvary.privacymesh.capture.test; fi ;;
  install*) echo "$2" >> "$RECORD" ;;
  *"scenario restore "*) echo MESH_MIGRATION_OK restore; echo 'INSTRUMENTATION_CODE: -1' ;;
  *"scenario reopen "*) echo MESH_MIGRATION_OK reopen; echo 'INSTRUMENTATION_CODE: -1' ;;
  *"scenario seed "*) echo INSTRUMENTATION_RESULT: stream=MESH_RECORDS_OK seed 250; echo 'INSTRUMENTATION_CODE: -1' ;;
  *"scenario check-records "*) echo INSTRUMENTATION_RESULT: stream=MESH_RECORDS_OK check-records 250; echo 'INSTRUMENTATION_CODE: -1' ;;
  *"scenario recreate "*) echo INSTRUMENTATION_RESULT: stream=MESH_LAB_OK recreated 3; echo 'INSTRUMENTATION_CODE: -1' ;;
  *"scenario slim "*) echo INSTRUMENTATION_RESULT: stream=MESH_LAB_OK slim; echo 'INSTRUMENTATION_CODE: -1' ;;
  "shell am instrument "*)
    if [[ $CASE == timeout ]]; then exit 124; fi
    echo "INSTRUMENTATION_RESULT: stream=MESH_LAB_OK 10 home_ms=20"
    if [[ $CASE == conflicting ]]; then echo MESH_LAB_FAIL; fi
    if [[ $CASE == cancelled ]]; then echo 'INSTRUMENTATION_CODE: 0'
    else echo 'INSTRUMENTATION_CODE: -1'; fi ;;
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
                                             MESH_EXTENDED_LAB="1" if case == "extended" else "0",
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

    def test_timeout_is_distinct_from_failure(self):
        result, _ = self.attempt("timeout")
        self.assertEqual(result.returncode, 124)
        self.assertIn("views timed out", result.stderr)

    def test_conflicting_success_markers_stop_before_restore(self):
        for case in ("conflicting", "cancelled"):
            with self.subTest(case=case):
                result, _ = self.attempt(case)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("views did not confirm success", result.stderr)
                self.assertNotIn("MESH_MIGRATION_OK", result.stdout)

    def test_extended_run_checks_records_before_and_after_pin_change(self):
        result, _ = self.attempt("extended")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(result.stdout.splitlines()[-5:], [
            "MESH_RECORDS_OK seed 250", "MESH_RECORDS_OK check-records 250",
            "MESH_LAB_OK recreated 3", "MESH_LAB_OK slim", "MESH_RECORDS_OK check-records 250",
        ])

    def test_fresh_avd_runs_all_scenarios(self):
        result, installs = self.attempt("fresh")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual([Path(name).name for name in installs], ["app-debug.apk", "app-debug-androidTest.apk"])
        self.assertIn("MESH_MIGRATION_OK reopen", result.stdout)


if __name__ == "__main__":
    unittest.main()
