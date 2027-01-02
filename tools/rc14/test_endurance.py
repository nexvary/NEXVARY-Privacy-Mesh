"""Run from tools/rc14 using Python 3."""
import csv
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path


class EnduranceTest(unittest.TestCase):
    def invoke(self, count, timed, truncate=False):
        with tempfile.TemporaryDirectory() as tmp:
            data = Path(tmp) / "sample.csv"
            with data.open("w", newline="") as stream:
                out = csv.writer(stream)
                out.writerow("trial index ms rss_kib threads fd".split())
                for i in range(count):
                    actions = (["denied"] if i < 50 else []) + ["unlock"]
                    actions += ["home", "settings"] * (2 if i < 50 else 1)
                    if truncate and i == count-1:
                        actions.pop()
                    for action in actions:
                        out.writerow([action, i, 11, 101, 3, 4])
            cmd = [sys.executable, str(Path(__file__).with_name("summarize_endurance.py")), str(data)]
            return subprocess.run(cmd + (["--timed"] if timed else []), capture_output=True).returncode

    def test_fixed(self):
        self.assertEqual(self.invoke(200, False), 0)
        self.assertNotEqual(self.invoke(199, False), 0)

    def test_timed(self):
        self.assertEqual(self.invoke(419, True), 0)
        self.assertNotEqual(self.invoke(419, True, truncate=True), 0)
        self.assertNotEqual(self.invoke(49, True), 0)


if __name__ == "__main__":
    unittest.main()
