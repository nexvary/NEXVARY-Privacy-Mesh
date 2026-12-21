"""Read sanitized matched WHPX sessions. Fail closed on display event mismatch."""
import csv
import math
import re
import statistics as st
import sys
from pathlib import Path
from display_metrics import compare


def stats(series):
    ordered = sorted(series)
    if not ordered:
        return [''] * 7

    def quantile(fraction):
        return ordered[math.ceil(fraction * len(ordered)) - 1]

    return [round(st.median(ordered), 3), quantile(.9), quantile(.95),
            quantile(.99) if len(ordered) >= 100 else '', round(st.mean(ordered), 3),
            ordered[0], ordered[-1]]


def read(root, name):
    with (root / (name + '.csv')).open(newline='') as source:
        return list(csv.DictReader(source))


def collect(root, build):
    series = {}

    def put(metric, values, attempts=None):
        n = len(values)
        total = n if attempts is None else attempts
        series[metric] = [total, n, total - n, *stats(values)]

    launches = read(root, 'launch')
    events = read(root, 'display')
    compare(launches, events, build)
    for trial in ('cold', 'warm'):
        for idx, phase in enumerate(('TTID', 'TTFD')):
            values = [int(events[2*i+idx]['ms']) for i, row in enumerate(launches)
                      if row['trial'] == trial and row['launch_state'] == trial.upper()]
            put(trial + '_' + phase + '_ms', values, sum(r['trial'] == trial for r in launches))
    for kind in ('return', 'rotate'):
        rows = read(root, kind)
        confirmed = [r for r in rows if r['status'] == 'OBSERVED' and r['same_pid'] == 'True']
        if kind == 'return':
            put('hot_ms', [int(r['total_ms']) for r in confirmed if r['launch_state'] == 'HOT'
                           and r['total_ms'].isdigit() and int(r['total_ms']) > 0], len(rows))
        else:
            put('rotate_shell_ms', [int(r['shell_ms']) for r in confirmed], len(rows))
        for attr in ('rss_kib', 'threads', 'fd_count'):
            put(kind+'_'+attr, [int(r[attr]) for r in confirmed if r[attr].isdigit()], len(rows))
    cycles = read(root, 'cycles')
    for kind in ('unlock', 'denied', 'home', 'settings'):
        put(kind+'_ms', [int(r['ms']) for r in cycles if r['trial'] == kind])
    samples = read(root, 'samples')
    put('capture_pss_kib', [int(r['pss']) for r in samples if int(r['pss']) > 0])
    status = (root/'status.txt').read_text()
    for kind in ('return', 'rotate', 'launch'):
        frames = [int(r['ns'])/1e6 for r in read(root, kind+'-frames')]
        put(kind+'_ring_ms', frames)
        put(kind+'_ring_over700ms', [sum(x > 700 for x in frames)] if frames else [])
        for key, substr in [('seconds', 'duration='), ('janky', 'Janky frames: '),
                             ('rendered', 'Total frames rendered: ')]:
            match = re.search(r' '+kind+' '+substr+r'([0-9.]+)', status)
            put(kind+'_'+key, [float(match[1])] if match else [])
    return series


def main(folder):
    writer = csv.writer(sys.stdout)
    writer.writerow('host api build metric attempts confirmed unconfirmed p50 p90 p95 p99 mean min max reduction_pct'.split())
    for api in (35, 36):
        base = collect(folder/f'old{api}', 36)
        current = collect(folder/f'new{api}', 37)
        for metric, old in base.items():
            new = current[metric]
            delta = ''
            if (api == 36 and old[3] and new[3] != '' and old[:3] == new[:3] and not old[2]
                    and old[1] >= 30 and not any(w in metric for w in ('ring', 'shell', 'capture'))):
                delta = round(100*(old[3]-new[3])/old[3], 2)
            writer.writerow(['WHPX', api, 36, metric, *old, ''])
            writer.writerow(['WHPX', api, 37, metric, *new, delta])


if __name__ == '__main__':
    main(Path(sys.argv[1]))
