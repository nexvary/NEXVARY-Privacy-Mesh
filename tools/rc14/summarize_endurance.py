"""Summarize synthetic LabRunner endurance CSV. No credential data is read."""
import csv
from collections import Counter
from math import ceil
from statistics import median
from sys import argv

with open(argv[1], encoding='utf-8-sig', newline='') as stream:
    rows = list(csv.DictReader(stream))
expected = []
for index in range(200):
    if index < 50:
        expected.append(('denied', index))
    expected.append(('unlock', index))
    expected.extend([('home', index), ('settings', index)] * (2 if index < 50 else 1))
if [(r['trial'], int(r['index'])) for r in rows] != expected:
    raise SystemExit('Incomplete or reordered lab data')
print(dict(Counter(r['trial'] for r in rows)))
for name in ('denied', 'unlock', 'home', 'settings'):
    times = sorted(int(r['ms']) for r in rows if r['trial'] == name)
    print(name, 'p50, p95, max ms:', median(times), times[ceil(.95*len(times))-1], max(times))
for key in ('rss_kib', 'threads', 'fd'):
    samples = [int(r[key]) for r in rows if r['trial'] == 'unlock']
    if min(samples) <= 0:
        raise SystemExit('Missing resource metric')
    print(key, 'median first/last 20, peak:', median(samples[:20]), median(samples[-20:]), max(samples))
