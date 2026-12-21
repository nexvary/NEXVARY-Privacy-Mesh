"""Compare two signed debug builds on the same empty, dedicated API 35/36 emulator."""
import argparse
import csv
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import time

from lab35 import PKG


def run(*argv, timeout=120):
    return subprocess.run(argv, check=True, encoding="utf-8", errors="replace", capture_output=True, timeout=timeout).stdout.strip()


def identity(file, code):
    metadata = run('aapt2', 'dump', 'badging', file)
    if not metadata.startswith(f"package: name='{PKG}.debug' versionCode='{code}' ") or 'application-debuggable' not in metadata:
        raise ValueError('Wrong variant or version')
    return hashlib.sha256(file.read_bytes()).hexdigest()


def summarize(rows):
    from statistics import median
    result = {}
    for kind in ('cold', 'warm', 'resume', 'rotate'):
        all_rows = [r for r in rows if r['trial'] == kind]
        good = [r for r in all_rows if r['status'] == 'OBSERVED']
        ms = sorted(int(r['total_ms']) for r in good if r['total_ms'])
        result[kind] = dict(attempts=len(all_rows), confirmed=len(good),
                            median_ms=median(ms) if ms else None,
                            timeout=sum(r['status'] == 'TIMEOUT' for r in all_rows))
    return result


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--emulator', required=True)
    p.add_argument('--api', type=int, required=True, choices=[35,36])
    p.add_argument('--old-code', type=int, default=35, choices=[35, 36])
    p.add_argument('--old', type=Path, required=True)
    p.add_argument('--new', type=Path, required=True)
    p.add_argument('--output', type=Path, required=True)
    p.add_argument('--dedicated-offline-lab', action='store_true', required=True)
    a = p.parse_args()
    if not re.fullmatch(r'emulator-[0-9]+', a.emulator):
        p.error('Emulator only')
    adb = ['adb', '-s', a.emulator]
    def shell(command):
        return run(*adb, 'shell', command)
    pkg = PKG + '.debug'
    images = [(v, f, identity(f, v)) for v, f in [(a.old_code, a.old), (a.old_code+1, a.new)]]
    if shell('getprop ro.kernel.qemu') != '1' or shell('getprop ro.build.version.sdk') != str(a.api):
        p.error('Wrong device')
    if shell('pm list packages ' + pkg) or shell('cmd connectivity airplane-mode') != 'enabled':
        p.error('Need fresh offline emulator')
    motion = shell('settings get global animator_duration_scale')
    if motion not in ('null', '1', '1.0'):
        p.error('Need default animation settings')
    a.output.mkdir(parents=True, exist_ok=False)
    report = {'api': a.api, 'motion': motion}
    incomplete = False
    for v, file, digest in images:
        if shell('cmd connectivity airplane-mode') != 'enabled':
            raise RuntimeError('Emulator no longer offline')
        result = run(*adb, 'install', *(['-r'] if v != a.old_code else []), file, timeout=420)
        if 'Success' not in result or f'versionCode={v} ' not in shell('dumpsys package ' + pkg):
            raise RuntimeError('Installation not confirmed')
        time.sleep(5)
        dest = a.output / f'build-{v}.csv'
        proc = subprocess.run([sys.executable, str(Path(__file__).with_name('lab35.py')),
                               '--emulator', a.emulator, '--api', str(a.api),
                               '--dedicated-offline-lab', '--output', str(dest),
                               '--counts', '30', '30', '30', '20'])
        with dest.open(newline='') as stream:
            rows = list(csv.DictReader(stream))
        incomplete |= proc.returncode != 0 or len(rows) != 110
        report[str(v)] = dict(apk=digest, results=summarize(rows))
        (a.output / 'summary.json').write_text(json.dumps(report, indent=2), encoding='utf8')
        if len(rows) != 110:
            break
    print(json.dumps(report))
    return int(incomplete)


if __name__ == '__main__':
    sys.exit(main())
