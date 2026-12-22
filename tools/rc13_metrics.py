"""Summarize each guest separately. Do not infer TTFD from shell wait or missing events."""
import csv
import math
import re
import statistics as st
import sys
from pathlib import Path
from display_metrics import compare

HEADER = 'session,api,build,metric,attempts,confirmed,unconfirmed,min,median,mean,p90,p95,p99,max,stddev'.split(',')


def stats(values, attempts):
    ordered = sorted(values)
    n = len(ordered)
    if n > attempts or any(not math.isfinite(x) or x < 0 for x in ordered):
        raise ValueError('invalid sample')
    if not n:
        return [attempts,0,attempts] + [''] * 8
    def q(p):
        return ordered[math.ceil(n*p/100)-1]
    return [attempts,n,attempts-n,ordered[0],st.median(ordered),round(st.mean(ordered),3),
            q(90),q(95),q(99) if n >= 100 else '',ordered[-1],round(st.pstdev(ordered),3)]


def summarize(root, emit):
    def read(name):
        src = root / (name+'.csv')
        if not src.exists():
            return []
        with src.open(newline='') as stream:
            return list(csv.DictReader(stream))

    def put(key, values, n=None):
        emit([root.name,root.name[-2:],build,key,*stats(values,len(values) if n is None else n)])

    status = (root/'status.txt').read_text()
    for build in (36,37,38):
        launches = read('launch'+str(build))
        events = read('display'+str(build))
        try:
            compare(launches,events,build)
            matched = True
        except ValueError:
            matched = False
        for phase in ('cold','warm'):
            chosen = [(i,r) for i,r in enumerate(launches) if r['trial']==phase]
            ok = [i for i,r in chosen if r['status']=='OBSERVED' and r['launch_state']==phase.upper()
                  and r['total_ms'].isdigit() and int(r['total_ms'])>0]
            put(phase+'_total_ms',[int(launches[i]['total_ms']) for i in ok],len(chosen))
            for j,metric in enumerate(('TTID','TTFD')):
                put(phase+'_'+metric+'_ms',[int(events[2*i+j]['ms']) for i in ok] if matched else [],len(chosen))
        for trial in ['return'+str(build)] + (['rotate'] if build==38 else []):
            rows = read(trial)
            observed = [r for r in rows if r['status']=='OBSERVED' and r['same_pid']=='True']
            if trial.startswith('return'):
                put('hot_ms',[int(r['total_ms']) for r in observed if r['launch_state']=='HOT'
                              and r['total_ms'].isdigit() and int(r['total_ms'])>0],len(rows))
            for item in ['rss_kib','threads','fd_count','cpu_ticks','shell_ms']:
                put(trial.rstrip('0123456789')+'_'+item,[int(r[item]) for r in observed if r[item].isdigit()],len(rows))
        for trial in ['launch'+str(build),'return'+str(build)] + (['rotate'] if build==38 else []):
            group = trial.rstrip('0123456789')
            ring = [int(row['ns'])/1e6 for row in read(trial+'-frames')]
            if ring:
                put(group+'_frame_ms',ring)
                put(group+'_ring_over700ms',[sum(x>700 for x in ring)])
            for tag,field in [('Janky frames','janky'),('Total frames rendered','rendered')]:
                match = re.search(' '+trial+' '+tag+r': (\d+)',status)
                if match:
                    put(group+'_'+field,[int(match[1])])
    for kind in ('unlock','denied','home','settings'):
        put(kind+'_ms',[int(r['ms']) for r in read('cycles') if r['trial']==kind])
    for key in ('create_ms','unlock_ms','restores'):
        put('isolated_'+key,[int(r[key]) for r in read('independent')])
    for key in ('pss','rss','threads','fd','cpu_ticks'):
        samples = read('samples')
        put('capture_'+key,[int(r[key]) for r in samples if r[key].isdigit() and int(r[key])>0],len(samples))
    for key in ('KDF','INPUT','QUEUE','VERIFY','STORE','READ','DECRYPT_AND_VERIFY','PARSE','WRITE','UI','VISIBLE','FEEDBACK'):
        put('capture_'+key+'_ms',[int(r['us'])/1000 for r in read('stages') if r['stage']==key])
    put('runner_to_input_ms',list(map(int,re.findall(r'input_confirmed_ms=(\d+)', status))))


if __name__ == '__main__':
    out = csv.writer(sys.stdout)
    out.writerow(HEADER)
    for folder in sys.argv[1:]:
        summarize(Path(folder),out.writerow)
