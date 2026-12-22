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

    historical = (root/'build-36.csv').is_file()
    launches = read(root, 'build-36' if historical else 'launch')
    events = [e for e in read(root, 'display') if e['build']==str(build)]
    compare(launches, events, build)
    original_rows = launches
    launches = [r for r in launches if r['trial'] in ('cold','warm')]
    for trial in ('cold', 'warm'):
        for idx, phase in enumerate(('TTID', 'TTFD')):
            values = [int(events[2*i+idx]['ms']) for i, row in enumerate(launches)
                      if row['trial'] == trial and row['launch_state'] == trial.upper()]
            put(trial + '_' + phase + '_ms', values, sum(r['trial'] == trial for r in launches))
    if historical:
        rows = [r for r in original_rows if r['trial']=='resume']
        put('hot_ms', [int(r['total_ms']) for r in rows if r['status']=='OBSERVED'
                       and r['launch_state']=='HOT' and int(r['total_ms'])>0], len(rows))
        status = (root/'status.txt').read_text()
        stamp = lambda role: int(re.search(r' '+role+r'_ms=(\d+)',status)[1])
        put('create_to_home_ms', [stamp('home')-stamp('submitted')])
        put('preliminary_unlock_ms', [stamp('unlocked')-stamp('unlock')])
        return series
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
    ok = re.search(r'MESH_LAB_OK 10 +submitted_ms=(\d+) home_ms=(\d+)', status)
    if ok:
        put('create_to_home_ms', [int(ok[2])-int(ok[1])])
    for phase in ('INPUT', 'QUEUE', 'STORE', 'KDF', 'VERIFY', 'READ', 'DECRYPT_AND_VERIFY',
                  'PARSE', 'WRITE', 'UI', 'VISIBLE', 'READY', 'FEEDBACK'):
        put('capture_'+phase+'_ms', [int(x['us'])/1000 for x in read(root,'timing') if x['phase']==phase])
    for field in ('threads','fd','rss'):
        put('capture_'+field,[int(x[field]) for x in samples if int(x[field])>0])
    if (root/'stress.csv').exists():
        rows = read(root,'stress')
        for trial in ('cold','warm','resume','rotate'):
            batch = [r for r in rows if r['trial']==trial]
            key = 'shell_ms' if trial=='rotate' else 'total_ms'
            put('stress_'+trial+'_'+key, [int(r[key]) for r in batch if r['status']=='OBSERVED'
                                        and r[key].isdigit() and int(r[key]) > 0],len(batch))
    return series


def paired(root):
    """Use a fresh 36 install then its 37 update, with 30 of each launch state."""
    first = read(root, 'display')
    later = read(root, 'next')
    table = {}
    for code, name in [(36,'launch'), (37,'second')]:
        rows = read(root,name)
        events = first if code==36 else later[-2*len(rows):]
        if code==37:
            before = {e['timestamp'] for e in first}
            if any(e['timestamp'] in before for e in events):
                raise ValueError('Old event in new launch sequence')
        compare(rows, events, code)
        for kind in ('cold','warm'):
            for j, metric in enumerate(('TTID','TTFD')):
                values = [int(events[2*i+j]['ms']) for i,r in enumerate(rows)
                          if r['trial']==kind and r['launch_state']==kind.upper()]
                if len(values)!=30:
                    raise ValueError('Incomplete same-guest series')
                table[code,kind+'_'+metric+'_ms'] = [30,30,0,*stats(values)]
    return table


def main(folder):
    writer = csv.writer(sys.stdout)
    writer.writerow('host api build metric attempts confirmed unconfirmed p50 p90 p95 p99 mean min max reduction_pct'.split())
    for api in (35, 36):
        base = collect(folder/f'old{api}', 36)
        current = collect(folder/f'new{api}', 37)
        missing = [0,0,0] + stats([])
        for metric in dict.fromkeys([*base,*current]):
            old = base.get(metric,missing)
            new = current.get(metric,missing)
            # Separate guests had different host loads and background activity.
            delta = ''
            if old[0]:
                writer.writerow(['WHPX_archive' if (folder/f'old{api}'/'build-36.csv').exists() else 'WHPX', api, 36, metric, *old, ''])
            if new[0]:
                writer.writerow(['WHPX', api, 37, metric, *new, delta])

        root = folder/f'pair{api}'
        if (root/'next.csv').is_file():
            paired_values = paired(root)
            for (build,key),values in paired_values.items():
                ref = paired_values[36,key][3]
                pct = round(100*(ref-values[3])/ref,2) if build==37 and ref else ''
                writer.writerow(['WHPX_same_guest',api,build,key,*values,pct])


if __name__ == '__main__':
    main(Path(sys.argv[1]))
