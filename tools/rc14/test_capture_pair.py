"""Packet-free tests for the synthetic Android peer lab controller."""
import unittest
from unittest.mock import patch
import capture_pair as lab


class CapturePairTest(unittest.TestCase):
    def test_endpoint_scope(self):
        pin = "B" * 64
        self.assertEqual(lab.endpoint("PAIR_INFO 10.0.2.16 " + pin), ("10.0.2.16", pin))
        for host in ("10.0.2.2", "10.0.2.255", "10.0.2.999", "10.0.3.16", "127.0.0.1"):
            with self.subTest(host=host), self.assertRaises(ValueError):
                lab.endpoint(f"PAIR_INFO {host} {pin}")

    def test_result_must_be_unambiguous(self):
        marker = "INSTRUMENTATION_RESULT: mesh=PAIR_DECLINED\n"
        code = "INSTRUMENTATION_CODE: -1"
        self.assertEqual(lab.completed(marker + code), "PAIR_DECLINED")
        for value in (marker, code, marker + marker + code, marker + "INSTRUMENTATION_CODE: 0",
                      "MESH_LAB_FAIL\n" + marker + code):
            with self.assertRaises(ValueError):
                lab.completed(value)

    def test_conflicting_android_code_and_empty_duplicate(self):
        ok = "INSTRUMENTATION_RESULT: mesh=PAIR_DECLINED\nINSTRUMENTATION_CODE: -1"
        for extra in ("INSTRUMENTATION_CODE: 0", "INSTRUMENTATION_RESULT: mesh="):
            for output in (extra + "\n" + ok, ok + "\n" + extra):
                with self.assertRaises(ValueError):
                    lab.completed(output)

    def test_only_report_failure_class_and_role(self):
        output = "INSTRUMENTATION_RESULT: stream=MESH_LAB_FAIL pair-send  SocketTimeoutException\n"
        with self.assertRaises(ValueError) as failure:
            lab.completed(output + "INSTRUMENTATION_CODE: 0")
        self.assertEqual(str(failure.exception), "instrumentation_failed_send_SocketTimeoutException")

    def test_both_endpoints_must_agree(self):
        ok = "PAIR_OK 65536 " + "a" * 64
        lab.compare("file", ok, ok)
        lab.compare("reject", "PAIR_DECLINED", "PAIR_DECLINED")
        for mode, other in (("file", ok[:-1]+"b"), ("file", "PAIR_DECLINED"),
                            ("reject", ok), ("text", ok)):
            with self.assertRaises(ValueError):
                lab.compare(mode, ok, other)

    def test_wrong_pin_requires_specific_handshake_refusal(self):
        response = "INSTRUMENTATION_RESULT: stream=MESH_LAB_FAIL pair-send  SSLHandshakeException\nINSTRUMENTATION_CODE: 0"
        self.assertEqual(lab.rejected_handshake(response, "send"), "refused")
        for result in (response.replace("send", "receive"), response.replace("0", "-1"),
                       response.replace("SSLHandshake", "SocketTimeout"),
                       "INSTRUMENTATION_RESULT: mesh=PAIR_OK\n" + response):
            with self.assertRaises(ValueError):
                lab.rejected_handshake(result, "send")

    def test_wrong_avd_blocks_before_install(self):
        with patch.object(lab, "invoke", return_value="OtherGuest\nOK") as run:
            with self.assertRaisesRegex(ValueError, "wrong_avd"):
                lab.Guest(lab.Path("fake-sdk"), "MeshTx")
            self.assertEqual(run.call_count, 1)


if __name__ == "__main__":
    unittest.main()
