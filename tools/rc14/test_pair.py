import unittest
from unittest.mock import patch
import pair
import observe


class PairTest(unittest.TestCase):
    def test_revision(self):
        for rev in ("36.5.0", "37.3.10"):
            pair.version("Pkg.Revision=" + rev)
        for rev in ("36.4.9", "36.5.0 rc1", "35.10", ""):
            with self.assertRaises(pair.Blocked):
                pair.version("Pkg.Revision=" + rev)

    def test_distinct_wifi(self):
        a = pair.network("inet 10.0.2.16/24 brd")
        pair.validate_pair((a, pair.network("inet 10.0.2.17/24 brd")))
        with self.assertRaises(pair.Blocked):
            pair.validate_pair((a, a))
        with self.assertRaises(pair.Blocked):
            pair.network("inet 192.168.1.1/24")

    def test_fresh_and_localized(self):
        args = [pair.launch_args("emu", g) for g in pair.GUESTS]
        self.assertIn("ar-EG", args[0])
        self.assertIn("en-US", args[1])
        self.assertNotEqual(args[0][2], args[1][2])
        self.assertNotEqual(args[0][4], args[1][4])
        self.assertTrue(all("-no-snapshot" in cmd for cmd in args))

    def test_untrusted_bytes_before_sdk(self):
        with patch("pair.digest", return_value="f"*64), patch("pair.tools") as sdk:
            with self.assertRaises(pair.Blocked):
                pair.preflight(None, None, "0"*64)
            sdk.assert_not_called()

    def test_metrics(self):
        def shell(g, cmd, *args):
            if cmd == "dumpsys":
                return " TOTAL PSS: 22,321 TOTAL RSS: 123\n  2.2% 123/foo: text"
            return {"pidof": "123", "cat": "VmRSS: 321 kB\nThreads: 17",
                    "logcat": "am_anr: [1,123," + pair.INTERNAL + ",private]"}[cmd]
        _, data = observe.sample(shell, None)
        self.assertEqual(data, ["22321", "321", "17", "", 1, 0])


if __name__ == "__main__":
    unittest.main()
