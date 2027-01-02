"""Aggregate-only check of disposable Android emulator Ethernet captures.

This checks individual frames for the live-tor and live-tor-check markers.
It does not decrypt traffic, reassemble streams or attribute traffic to UIDs.
Use an isolated guest, a fresh session and a confirmed successful request.
A quiet or wrong interface is not evidence of privacy. Keep raw PCAPs local."""
import struct
import sys
from pathlib import Path
from collections import Counter
import ipaddress

def inspect(file):
    counts = Counter()
    data = Path(file).read_bytes()
    order = {b'\xd4\xc3\xb2\xa1': '<', b'\xa1\xb2\xc3\xd4': '>'}[data[:4]]
    if struct.unpack_from(order+'I', data, 20)[0] != 1:
        raise ValueError("expected Ethernet")
    i = 24
    while i < len(data):
        n, orig = struct.unpack_from(order+'II', data, i+8)
        i += 16
        pkt = data[i:i+n]
        if orig != n or len(pkt) != n:
            raise ValueError('truncated capture')
        i += n
        counts['frames'] += 1
        raw = pkt.lower()
        if any(s in raw for s in (b'duckduckgogg42xj',b'/robots.txt',b'check.torproject.org',b'\x05check\x0atorproject\x03org',b'.onion',b'\x05onion\x00')):
            counts['exposed_marker'] += 1
        if raw[12:14] == b'\x08\x00':
            ip = pkt[14:]
            dst = ipaddress.ip_address(ip[16:20])
            proto, msg = ip[9],ip[(ip[0]&15)*4:]
        elif raw[12:14] == b'\x86\xdd':
            ip = pkt[14:]
            dst = ipaddress.ip_address(ip[24:40])
            proto, msg = ip[6],ip[40:]
        else:
            continue
        if proto not in (6,17) or len(msg)<8:
            continue
        sport, dport = struct.unpack_from('!HH',msg)
        if dport == 53:
            counts['dns'] += 1
        if dport == 853:
            counts['dot'] += 1
        if proto==6 and len(msg)>=20 and msg[13]&18==2 and dst.is_global and not dst.is_multicast:
            counts['internet_syn'] += 1
        if proto==6 and msg[(msg[12]>>4)*4:].startswith((b'GET ',b'POST ',b'CONNECT ')):
            counts['plain_http'] += 1
    return counts

if __name__ == '__main__':
    if not sys.argv[1:]:
        raise SystemExit("Supply a classic Ethernet PCAP from a fresh live request")
    for f in sys.argv[1:]:
        c = inspect(f)
        print(dict(c))
        if c["exposed_marker"]:
            raise SystemExit("Destination marker exposed")
        if not c["internet_syn"]:
            raise SystemExit("Inconclusive: no new external TCP connection observed")
        if c["dns"] or c["plain_http"] or c["dot"]:
            raise SystemExit("Review DNS or HTTP activity on the guest")
