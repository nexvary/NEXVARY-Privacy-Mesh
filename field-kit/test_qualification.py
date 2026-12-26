"""No SDK, network, tokens, phones or files from a user profile are needed."""
import contextlib
import dataclasses
import hashlib
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import qualification as q

A, B = "fake-device-a", "fake-device-b"
PAYLOAD = b"unreal fixture"
APK = q.APK(q.INTERNAL, 39, "1.1.0-RC1.4", 26, ("arm64-v8a", "armeabi-v7a", "x86_64"),
            hashlib.sha256(PAYLOAD).hexdigest(), q.CERT, len(PAYLOAD), False, 37, True)
OLD = dataclasses.replace(APK, code=36, version="1.1.0-RC1.1", sha256="c" * 64)

class MockSDK:
    aapt = Path("37.0.0/aapt2")

    def __init__(self):
        self.devices = {A: ("1", "device"), B: ("2", "device")}
        self.installed = {"1": None, "2": None}
        self.install_calls = []
        self.commands = []
        self.metadata = {
            "ro.build.version.sdk": "35", "ro.build.version.release": "15",
            "ro.product.cpu.abilist": "arm64-v8a,armeabi-v7a", "ro.kernel.qemu": "",
            "sys.usb.state": "mtp,adb", "ro.boot.qemu": "",
        }
        self.free = 1024000
        self.usb = "usb:1-2"
        self.page = "4096"
        self.skip_write = False

    def inspect(self, path):
        return APK if path.name == "candidate.apk" else self.installed[path.read_text()]

    def adb(self, *args, timeout=45):
        self.commands.append(args)
        if args[:1] == ("devices",):
            return "List of devices attached\n" + "\n".join(
                f"{n} {status} product:private_model transport_id:{ident}"
                for n, (ident, status) in self.devices.items())
        assert args[0] == "-t"
        ident, action = args[1], args[2:]
        if action == ("get-state",):
            return "device"
        if action == ("get-devpath",):
            return self.usb
        if action[0] == "pull":
            Path(action[2]).write_text(ident)
            return ""
        if action[0] == "install":
            assert "-d" not in args and "-g" not in args
            self.install_calls.append((ident, action[1:-1]))
            if not self.skip_write:
                self.installed[ident] = APK
            return "Performing Streamed Install\nSuccess"
        if action[:2] == ("shell", "getprop"):
            if action[2] == "ro.serialno":
                return A if ident == "1" else B
            return self.metadata[action[2]]
        if action[1] == "df":
            return f"Filesystem ...\n/dev/root 203400 1024 {self.free} 42% /data"
        if action[1] == "getconf":
            if not self.page:
                raise q.Blocked("tool_failed")
            return self.page
        if action[1:5] == ("pm", "list", "packages", "-f"):
            if self.installed[ident]:
                return f"package:/data/app/~~fake==/com.test-AA==/base.apk={q.INTERNAL}"
            return ""
        if action[1:3] == ("dumpsys", "battery"):
            return "serial: hidden\n  level: 75"
        if action[1:3] == ("dumpsys", "meminfo"):
            return "secret user data\n TOTAL PSS: 23,456 TOTAL RSS: 1789"
        if action[1:3] == ("dumpsys", "gfxinfo") and action[3] == q.INTERNAL:
            return "secret user data\nTotal frames rendered: 100\nJanky frames: 5 (5%)"
        raise AssertionError(action)

class KitTest(unittest.TestCase):
    def setUp(self):
        self.sdk = MockSDK()
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.work = Path(tmp.name)
        self.artifact = self.work / "candidate.apk"
        self.artifact.write_bytes(PAYLOAD)

    def preflight(self, apk=APK):
        rows = []
        self.transports = q.execute(self.sdk, [A, B], False, apk, self.work, rows)
        return rows

    def install(self, rows):
        q.perform_install(self.sdk, [A, B], APK, self.artifact, self.work, rows, self.transports)

    def test_no_devices_by_default(self):
        with contextlib.redirect_stdout(io.StringIO()) as out, patch("qualification.tools") as tool:
            self.assertEqual(q.main([]), 0)
        tool.assert_not_called()
        self.assertEqual(out.getvalue().count("FIELD-"), 15)

    def test_usb_denied_or_offline(self):
        for state in ("unauthorized", "offline"):
            self.sdk.devices[B] = "2", state
            with self.assertRaises(q.Blocked):
                self.preflight()
        self.assertEqual(self.sdk.install_calls, [])

    def test_distinct_authorized_devices_only(self):
        for selected in ([A], [A, A], [A, "other"], [A, "emulator-4"], [A, "127.0.0.1:5555"]):
            with self.assertRaises(q.Blocked):
                q.authorized(self.sdk, selected, False)

    def test_usb_without_device_path(self):
        self.sdk.usb = "unknown"
        self.assertEqual(len(self.preflight()), 2)
        self.sdk.metadata["sys.usb.state"] = "mtp"
        with self.assertRaisesRegex(q.Blocked, "usb_transport_unverified"):
            self.preflight()

    def test_qemu_and_transport_guards(self):
        self.sdk.metadata["ro.kernel.qemu"] = "1"
        with self.assertRaisesRegex(q.Blocked, "physical"):
            self.preflight()
        self.sdk.devices = {"emulator-5554": ("1", "device")}
        rows = []
        q.execute(self.sdk, ["emulator-5554"], True, APK, self.work, rows)
        self.assertEqual(rows[0]["api"], 35)
        self.assertFalse(self.sdk.install_calls)

    def test_boot_property_alone_excludes_usb_lab_install(self):
        self.sdk.metadata["ro.boot.qemu"] = "1"
        with self.assertRaisesRegex(q.Blocked, "physical_devices_only"):
            self.preflight()
        self.assertFalse(self.sdk.install_calls)

    def test_empty_and_installed(self):
        self.sdk.installed["2"] = APK
        rows = self.preflight()
        self.assertEqual([r["action"] for r in rows], ["clean", "identical"])
        self.assertFalse((self.work / "installed.apk").exists())
        self.assertEqual(self.sdk.install_calls, [])
        self.install(rows)
        self.assertEqual(self.sdk.install_calls, [("1", ())])

    def test_compatible_upgrade(self):
        self.sdk.installed.update({"1": OLD, "2": OLD})
        rows = self.preflight()
        self.install(rows)
        self.assertEqual(self.sdk.install_calls, [("1", ("-r",)), ("2", ("-r",))])
        self.assertTrue(all(row["install"] == "verified" for row in rows))

    def test_both_checked_before_mutation(self):
        for bad, msg in [(dict(code=40), "downgrade"), (dict(code=39), "same_code"),
                         (dict(certificate="b"*64), "signer")]:
            self.sdk.installed["2"] = dataclasses.replace(OLD, **bad)
            with self.assertRaisesRegex(q.Blocked, msg):
                self.preflight()
        self.assertFalse(self.sdk.install_calls)

    def test_race_and_mismatch(self):
        rows = self.preflight()
        self.sdk.installed["1"] = OLD
        with self.assertRaisesRegex(q.Blocked, "device_state_changed"):
            self.install(rows)
        self.assertFalse(self.sdk.install_calls)
        self.sdk.skip_write = True
        with self.assertRaisesRegex(q.Blocked, "post_install_mismatch"):
            self.install(self.preflight())
        self.assertEqual(len(self.sdk.install_calls), 1)

    def test_reconnected_device_requires_new_preflight(self):
        rows = self.preflight()
        self.sdk.devices[B] = ("7", "device")
        with self.assertRaisesRegex(q.Blocked, "transport_changed"):
            self.install(rows)
        self.assertFalse(self.sdk.install_calls)

    def test_identical_rechecked_before_skip(self):
        self.sdk.installed["1"] = APK
        rows = self.preflight()
        self.sdk.installed["1"] = OLD
        with self.assertRaisesRegex(q.Blocked, "device_state_changed"):
            self.install(rows)
        self.assertFalse(self.sdk.install_calls)

    def test_emulator_name_alone_does_not_prove_type(self):
        self.sdk.devices = {"emulator-5554": ("1", "device")}
        self.sdk.metadata["ro.boot.qemu"] = "0"
        with self.assertRaisesRegex(q.Blocked, "emulator_transport_unverified"):
            q.authorized(self.sdk, ["emulator-5554"], True)
        self.assertFalse(self.sdk.install_calls)

    def test_operator_can_cancel_before_install(self):
        with (patch("qualification.tools", return_value=self.sdk),
              patch("sys.stdin.isatty", return_value=True),
              patch("getpass.getpass", side_effect=[A, B]), patch("builtins.input", return_value=""),
              contextlib.redirect_stdout(io.StringIO())):
            status = q.main(["--mode", "install", "--lab", "--apk", str(self.artifact),
                             "--sha256", APK.sha256, "--certificate", APK.certificate,
                             "--out", str(self.work)])
        self.assertEqual(status, 2)
        self.assertFalse(self.sdk.install_calls)
        report = json.loads(next(self.work.glob("*.json")).read_text())
        self.assertEqual(report["reason"], "install_cancelled")
        self.assertEqual(report["counts"], {"NOT RUN": 15})

    def test_tampered_artifact(self):
        self.artifact.write_bytes(b"other bytes")
        with self.assertRaisesRegex(q.Blocked, "artifact_changed"):
            self.install(self.preflight())
        self.assertFalse(self.sdk.install_calls)

    def test_old_os_wrong_abi_and_low_space(self):
        for prop, value in [("ro.build.version.sdk", "25"), ("ro.product.cpu.abilist", "x86")]:
            with patch.dict(self.sdk.metadata, {prop: value}), self.assertRaises(q.Blocked):
                self.preflight()
        self.sdk.free = 0
        with self.assertRaisesRegex(q.Blocked, "low_space"):
            self.preflight()

    def test_page_size_unknown_is_not_16k(self):
        self.sdk.page = None
        self.assertIsNone(self.preflight()[0]["page_bytes"])
        self.sdk.page = "16384"
        self.assertEqual(self.preflight()[0]["page_bytes"], 16384)

    def test_report_has_no_device_details_or_raw_logs(self):
        with contextlib.redirect_stdout(io.StringIO()):
            report = {"devices": self.preflight(), "operator_checks": {},
                      "metrics": q.observe(self.sdk, [A, B])}
            text = q.save_report(self.work, report).read_text()
        for sensitive in (A, B, "private_model", "/data/app/", "hidden", "secret user data", "transport_id"):
            self.assertNotIn(sensitive, text)
        self.assertEqual(json.loads(text)["metrics"]["devices"][0]["pss_kib"], 23456)

    def test_only_frame_counts_leave_diagnostics(self):
        data = q.observe(self.sdk, [A, B])["devices"]
        self.assertEqual([(100,5),(100,5)],[(row["frames"],row["janky"]) for row in data])
        self.assertNotIn("secret",json.dumps(data))

    def test_pin_and_attestation_required(self):
        for sha, cert, reason in [("d"*64, APK.certificate, "apk_pin"), (APK.sha256, "b"*64, "certificate_pin"),
                                  (APK.sha256, APK.certificate, "lab_attestation")]:
            with patch("qualification.tools", return_value=self.sdk), contextlib.redirect_stdout(io.StringIO()) as out:
                result = q.main(["--mode", "check", "--apk", str(self.artifact), "--sha256", sha,
                                 "--certificate", cert, "--out", str(self.work)])
            self.assertEqual(result, 2)
            self.assertIn(reason, out.getvalue())
        self.assertFalse(self.sdk.commands)

    def test_candidate_gate(self):
        q.verify_candidate(APK)
        for change in [dict(package=q.DEBUG), dict(debuggable=True), dict(code=38),
                       dict(certificate="b" * 64), dict(abis=("x86",)), dict(minimum=25),
                       dict(version="1.1.0-RC1.3")]:
            with self.subTest(change=change), self.assertRaises(q.Blocked):
                q.verify_candidate(dataclasses.replace(APK, **change))
        legacy = dataclasses.replace(APK, version="1.1.0-RC1.3", code=38, target=35, permissions_match=False)
        with self.assertRaisesRegex(q.Blocked, "legacy_digest"):
            q.verify_candidate(legacy, True)
        q.verify_candidate(dataclasses.replace(legacy, sha256=q.BUILD38_SHA), True)
        with self.assertRaises(q.Blocked):
            q.verify_candidate(legacy)

    def test_apk_mode_needs_independent_pins(self):
        for args, status in [([], 2), (["--sha256", APK.sha256], 2),
                             (["--certificate", q.CERT], 2),
                             (["--sha256", APK.sha256, "--certificate", q.CERT], 0)]:
            with patch("qualification.tools", return_value=self.sdk), contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(q.main(["--mode", "apk", "--apk", str(self.artifact),
                                         "--out", str(self.work)] + args), status)
        self.assertFalse(self.sdk.commands)

    def test_monitor_rejects_reconnect(self):
        with self.assertRaisesRegex(q.Blocked, "transport_changed"):
            q.observe(self.sdk, [A, B], ["1", "7"])

    def test_current_manifest_required_before_field_use(self):
        signer = ("Verified using v2 scheme (APK Signature Scheme v2): true\nNumber of signers: 1\n"
                  f"Signer #1 certificate SHA-256 digest: {APK.certificate}")
        valid = self.current_badging()
        q.verify_candidate(q.parse_apk(valid, signer, APK.sha256, APK.size))
        for raw in (valid.replace("targetSdkVersion:'37'", "targetSdkVersion:'35'"),
                    valid.replace("targetSdkVersion:'37'", ""),
                    valid + "\ntargetSdkVersion:'37'",
                    valid.replace("uses-permission: name='android.permission.ACCESS_LOCAL_NETWORK'\n", ""),
                    valid + "\nuses-permission-sdk-23: name='android.permission.CAMERA'",
                    valid + "\nuses-permission: name='android.permission.INTERNET'"):
            with self.subTest(raw=raw), self.assertRaises(q.Blocked):
                q.verify_candidate(q.parse_apk(raw, signer, APK.sha256, APK.size))

    def current_badging(self):
        return (f"package: name='{q.INTERNAL}' versionCode='39' versionName='1.1.0-RC1.4'\n"
                   "targetSdkVersion:'37'\n"
                   "uses-permission: name='android.permission.ACCESS_LOCAL_NETWORK'\n"
                   "uses-permission: name='android.permission.INTERNET'\n"
                   "uses-permission: name='android.permission.ACCESS_NETWORK_STATE'\n"
                   "minSdkVersion:'26'\nnative-code: 'arm64-v8a' 'armeabi-v7a' 'x86_64'")

    def test_modern_and_classic_signer_format(self):
        badging = self.current_badging()
        for name in ("V2 Signer:", "Signer #1"):
            signer = ("Verified using v2 scheme (APK Signature Scheme v2): true\nNumber of signers: 1\n"
                      f"{name} certificate SHA-256 digest: {APK.certificate}")
            self.assertEqual(q.parse_apk(badging, signer, APK.sha256, APK.size), APK)
            with self.assertRaises(q.Blocked):
                q.parse_apk(badging.replace(q.INTERNAL, q.BASE), signer, APK.sha256, APK.size)
            with self.assertRaises(q.Blocked):
                q.parse_apk(badging, signer.replace("true", "false"), APK.sha256, APK.size)

if __name__ == "__main__":
    unittest.main()
