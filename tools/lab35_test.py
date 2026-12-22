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

    def test_settled_home_still_requires_background_and_timed_hot_return(self):
        normal = lab35.command(APP, "resume", 1)
        settled = lab35.command(APP, "resume", 1, True)
        self.assertEqual(normal, settled.replace("sleep 2 && ", ""))
        self.assertLess(settled.index("sleep 2"), settled.index("echo BACKGROUND"))
        self.assertEqual("UNCONFIRMED", sample("resume", "Status: ok\nLaunchState: HOT\nTotalTime: 10\n" + FOCUS))

    def test_rotation_requires_previous_and_new_orientation(self):
        for n in (1, 2):
            trial = lab35.command(APP, "rotate", n)
            self.assertEqual(2, trial.count("mRotation=ROTATION_"))
            self.assertLess(trial.index("ROTATION_0" if n == 1 else "ROTATION_90"),
                            trial.index("wm user-rotation lock"))

    def test_missing_pid_and_missing_focus(self):
        for result in (FOCUS, "PID: 12", ""):
            self.assertEqual("UNCONFIRMED", lab35.classify("Status: ok\nLaunchState: COLD\nTotalTime: 350\n" + result, "cold", APP)[0])

    def test_pair_counts_timeout_but_excludes_from_median(self):
        from lab_pair import summarize
        rows = [dict(trial="cold", status=k, total_ms=v) for k,v in
                [("OBSERVED","90"),("TIMEOUT","6"),("OBSERVED","120"),("UNCONFIRMED","1")]]
        report = summarize(rows)
        self.assertEqual(dict(attempts=4,confirmed=2,timeout=1,median_ms=105), report["cold"])
        self.assertIsNone(report["warm"]["median_ms"])

    def test_ordered_display_pairs_can_repeat_a_duration(self):
        from display_metrics import compare
        rows = [dict(trial="cold", status="OBSERVED", total_ms="820")] * 2
        events = [dict(phase=p, ms=t, build="36") for p,t in
                  [("Displayed","820"),("Fully drawn","930"),("Displayed","820"),("Fully drawn","2100")]]
        stats = compare(rows, events, 36)["cold"]["ttfd"]
        self.assertEqual(dict(n=2, median_ms=1515, p95_ms=2100, within_2s=1), stats)
        for bad in [events[:-1], events*2, events[::-1], [dict(events[0], ms="822")] + events[1:]]:
            with self.assertRaises(ValueError):
                compare(rows, bad, 36)
        with self.assertRaises(ValueError):
            compare(rows, events, 35)

    def test_summary_order_and_small_sample_limit(self):
        from rc12_metrics import stats
        self.assertEqual([2.5, 4, 4, "", 2.5, 1, 4], stats([4, 1, 2, 3]))
        self.assertEqual([""]*7, stats([]))
        self.assertEqual([50.5, 90, 95, 99], stats(range(1,101))[:4])

    def test_candidate_requires_real_display_and_correct_version(self):
        from display_metrics import compare
        rows = [dict(trial="warm", status="OBSERVED", total_ms="397")]
        events = [dict(phase=p, ms=t, build="37") for p,t in
                  [("Displayed","397"),("Fully drawn","460")]]
        self.assertEqual(460, compare(rows, events, 37)["warm"]["ttfd"]["median_ms"])
        for changed in [dict(rows[0], status="TIMEOUT"), dict(rows[0], total_ms="0")]:
            with self.assertRaises(ValueError):
                compare([changed], events, 37)

    def test_archived_pairs_skip_unrelated_events_and_trials(self):
        from rc12_metrics import collect
        from tempfile import TemporaryDirectory
        from pathlib import Path
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root/'display.csv').write_text('build,phase,ms\n35,Displayed,1\n36,Displayed,20\n36,Fully drawn,31\n')
            (root/'build-36.csv').write_text('trial,launch_state,total_ms,status\nresume,UNKNOWN,,UNCONFIRMED\ncold,COLD,20,OBSERVED\n')
            (root/'status.txt').write_text(' submitted_ms=2 home_ms=9 unlock_ms=12 unlocked_ms=18')
            data = collect(root,36)
            self.assertEqual(31,data['cold_TTFD_ms'][3])
            self.assertEqual([1,0,1],data['hot_ms'][:3])
            self.assertEqual(7,data['create_to_home_ms'][3])

    def test_pair_requires_exact_debug_id_and_build(self):
        from lab_pair import identity
        from unittest.mock import patch
        with patch("lab_pair.run", return_value="package: name='com.nexvary.privacymesh.internal' versionCode='35' application-debuggable"):
            with self.assertRaises(ValueError):
                identity(None,35)


class QualificationMetrics(unittest.TestCase):
    def test_percentiles_and_unknown(self):
        from rc13_metrics import stats
        self.assertEqual([4,0,4]+['']*8,stats([],4))
        self.assertEqual('',stats(range(99),99)[8])
        self.assertEqual(99,stats(range(1,101),102)[8])
        self.assertEqual(2,stats(range(1,101),102)[2])
        self.assertEqual(95,stats(range(1,101),102)[7])
        with self.assertRaises(ValueError):
            stats([1,2],1)

    def test_mismatch_never_confirms_display(self):
        from rc13_metrics import summarize
        import tempfile
        from pathlib import Path
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp)
            (path/'status.txt').write_text('')
            (path/'launch38.csv').write_text('trial,status,launch_state,total_ms\ncold,OBSERVED,COLD,400\n')
            (path/'display38.csv').write_text('build,phase,ms\n38,Displayed,399\n38,Fully drawn,430\n')
            rows = []
            summarize(path,rows.append)
            record = next(r for r in rows if r[2:4]==[38,'cold_TTFD_ms'])
            self.assertEqual([1,0,1,''],record[4:8])


class TcgEventTest(unittest.TestCase):
    def test_display_matching_drops_previous_session_and_duplicates(self):
        from rc13_tcg import displays
        row = dict(trial="cold",total_ms="15000",elapsed_s="30",shell_ms="25000")
        shown = dict(timestamp="08:00:20.000",phase="Displayed",ms="15000")
        ready = dict(timestamp="08:00:21.500",phase="Fully drawn",ms="16500")
        self.assertEqual({0:(15000,16500)},displays(28800,[row],[shown,ready]))
        self.assertEqual({},displays(28800,[row,row],[shown,ready]))
        self.assertEqual({},displays(28800,[row],[shown,ready,shown,ready]))
        self.assertEqual({},displays(28800,[row],[dict(shown,timestamp="07:59:57.000"),ready]))
        self.assertEqual({},displays(28800,[row],[shown,dict(ready,ms="1")]))


if __name__ == "__main__":
    unittest.main()
