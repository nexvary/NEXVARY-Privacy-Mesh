"""Synthetic Ethernet fixtures for the emulator capture audit."""
import struct
import tempfile
import unittest
from pathlib import Path

from meshpcap import inspect


def capture(payload, endian="<", tcp=False):
    header = struct.pack(endian + "IHHIIII", 0xa1b2c3d4, 2, 4, 0, 0, 65535, 1)
    transport = (struct.pack("!HHIIHHHH", 30000, 443, 1, 0, 0x5002, 1, 0, 0)
                 if tcp else struct.pack("!HHHH", 30000, 53, 8 + len(payload), 0))
    ip = struct.pack("!BBHHHBBH4s4s", 69, 0, 20 + len(transport) + len(payload),
                     1, 0, 64, 6 if tcp else 17, 0, b"\x0a\0\2\x10", b"\x01\x01\x01\x01")
    packet = b"\0" * 12 + b"\x08\0" + ip + transport + payload
    return header + struct.pack(endian + "IIII", 0, 0, len(packet), len(packet)) + packet


class CaptureTests(unittest.TestCase):
    def check_data(self, data):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "synthetic.pcap"
            path.write_bytes(data)
            return inspect(path)

    def test_detect_case_insensitive_markers(self):
        for order in ("<", ">"):
            for data in (b"\x05ONION\0", b"/robots.txt", b"check.torproject.org",
                         b"\x05check\x0atorproject\x03org"):
                c = self.check_data(capture(data, order))
                self.assertEqual((1, 1), (c["dns"], c["exposed_marker"]))

    def test_unrelated_dns(self):
        c = self.check_data(capture(b"\x07example\x07invalid\0"))
        self.assertEqual((1, 0), (c["dns"], c["exposed_marker"]))

    def test_http(self):
        c = self.check_data(capture(b"GET /robots.txt HTTP/1.1\r\n", tcp=True))
        self.assertEqual((1, 1, 1), (c["internet_syn"], c["plain_http"], c["exposed_marker"]))

    def test_truncation(self):
        with self.assertRaises(ValueError):
            self.check_data(capture(b"short")[:-1])


if __name__ == "__main__":
    unittest.main()
