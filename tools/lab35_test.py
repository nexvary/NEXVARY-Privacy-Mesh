"""Classification regression tests. They do not require or exercise any device."""
import unittest

import lab35

APP = lab35.PKG + ".debug"
FOCUS = f"mCurrentFocus=Window{{token u0 {APP}/com.nexvary.privacymesh.MainActivity}}"


def sample(trial, output):
    return lab35.classify("Prior: 15\nPID: 15\n" + output, trial, APP)[0]


class ClassifierTest(unittest.TestCase):
    def test_reproduces_timeout_and_late_focus(self):
        for wait in (20760, 23896):
            result = f"Status: timeout\nLaunchState: UNKNOWN (-1)\nWaitTime: {wait}\n{FOCUS}"
            self.assertEqual("TIMEOUT", sample("cold", result))

    def test_anr_dialog_blocks_confirmation(self):
        result = "Status: ok\nLaunchState: COLD\nTotalTime: 831\n" + FOCUS
        self.assertEqual("OBSERVED", lab35.classify("Prior: 14\nPID: 15\n" + result, "cold", APP)[0])
        self.assertEqual("UNCONFIRMED", sample("cold", result + " Application Not Responding"))

    def test_no_warm_credit_for_hot_launch(self):
        result = "Status: ok\nLaunchState: HOT\nTotalTime: 122\n" + FOCUS
        self.assertEqual("OTHER_STATE", sample("warm", result))
        self.assertEqual("OBSERVED", sample("warm", result.replace("HOT", "WARM")))

    def test_missing_background_or_rotation_observation(self):
        self.assertEqual("UNCONFIRMED", sample("resume", "Status: ok\n" + FOCUS))
        self.assertEqual("UNCONFIRMED", sample("rotate", FOCUS))
        self.assertEqual("OBSERVED", sample("rotate", FOCUS + "\nROTATED"))

    def test_cold_must_not_reuse_running_process(self):
        result = "Status: ok\nLaunchState: COLD\nTotalTime: 82\n" + FOCUS
        self.assertEqual("OTHER_STATE", sample("cold", result))

    def test_background_requires_hot_return_with_time(self):
        result = "BACKGROUND\nStatus: ok\nLaunchState: HOT\nTotalTime: 124\n" + FOCUS
        self.assertEqual("OBSERVED", sample("resume", result))
        self.assertEqual("UNCONFIRMED", sample("resume", result.replace("HOT", "UNKNOWN")))
        self.assertEqual("UNCONFIRMED", sample("resume", result.replace("TotalTime", "WaitTime")))

    def test_rotation_requires_previous_and_new_orientation(self):
        for n in (1, 2):
            trial = lab35.command(APP, "rotate", n)
            self.assertEqual(2, trial.count("mRotation=ROTATION_"))
            self.assertLess(trial.index("ROTATION_0" if n == 1 else "ROTATION_90"),
                            trial.index("wm user-rotation lock"))

    def test_missing_pid_and_missing_focus(self):
        for result in (FOCUS, "PID: 12", ""):
            self.assertEqual("UNCONFIRMED", lab35.classify("Status: ok\nLaunchState: COLD\nTotalTime: 350\n" + result, "cold", APP)[0])

if __name__ == "__main__":
    unittest.main()
