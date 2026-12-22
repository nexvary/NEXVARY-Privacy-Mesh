"""Redacted, per-guest TCG results. Keep unmatched Android events out of the launch quantiles."""
import csv
import datetime
import re
import sys
from pathlib import Path
from rc13_metrics import HEADER, stats


def read(path):
    if not path.exists():
        return []
    with path.open(encoding='utf-8-sig',newline='') as src:
        return list(csv.DictReader(src))


def elapsed(stamp):
    dt = datetime.time.fromisoformat(stamp)
    return dt.hour*3600+dt.minute*60+dt.second+dt.microsecond/1e6


def displays(start, trials, events):
    """Require a unique nearby ordered pair including a matching shell TotalTime."""
    pairs = {}
    for i,(display,ready) in enumerate(zip(events,events[1:])):
        if display['phase'] != 'Displayed' or ready['phase'] != 'Fully drawn':
            continue
        t = (elapsed(display['timestamp'])-start)%86400
        delay = (elapsed(ready['timestamp'])-elapsed(display['timestamp']))%86400
        if t>43200 or delay>120 or not 0<int(display['ms'])<=int(ready['ms']):
            continue
        matches = [j for j,r in enumerate(trials) if r['trial'] in ('cold','warm')
                   and r['total_ms']==display['ms']
                   and float(r['elapsed_s'])-float(r['shell_ms'])/1000-30 <= t <= float(r['elapsed_s'])+30]
        if len(matches)==1:
            pairs.setdefault(matches[0],[]).append((int(display['ms']),int(ready['ms'])))
    return {k:v[0] for k,v in pairs.items() if len(v)==1}


def collect(root,api,emit,code=38):
    def put(key, values, total=None):
        emit([root.name,api,code,key,*stats(values,len(values) if total is None else total)])
    rows=read(root/'trials.csv')
    raw=(root/'samples.txt').read_text()
    start=elapsed((root/'start.txt').read_text().strip().split('T')[1].rstrip('Z'))
    events=displays(start,rows,read(root/'events.csv'))
    for trial in ['cold','warm','resume','rotate']:
        all_rows=[(j,r) for j,r in enumerate(rows) if r['trial']==trial]
        n=len(all_rows)
        expected=dict(cold='COLD',warm='WARM',resume='HOT',rotate='')[trial]
        observed=[(j,r) for j,r in all_rows if r['status']=='OBSERVED' and r['focus']=='APP'
                  and (trial=='cold' or r['same_pid']=='True')
                  and (trial=='rotate' or (r['launch_state']==expected and r['total_ms'].isdigit()
                       and int(r['total_ms'])>0))]
        for attr in ['shell_ms','threads','fd_count','rss_kib','cpu_ticks']:
            put(trial+'_'+attr,[int(r[attr]) for _,r in observed if r[attr].isdigit()],n)
        if trial!='rotate':
            put('hot_ms' if trial=='resume' else trial+'_total_ms',[int(r['total_ms']) for _,r in observed],n)
        if trial in ('cold','warm'):
            for index,metric in enumerate(('TTID','TTFD')):
                put(trial+'_'+metric+'_ms',[events[i][index] for i,_ in observed if i in events],n)
    frames=[int(x['duration_ns'])/1e6 for x in read(root/'frames.csv')]
    if frames:
        put('frame_sample_ms',frames)
        put('sample_over700_count',[sum(d>700 for d in frames)])
    pss=[int(v) for v in re.findall(r'TOTAL PSS:\s+(\d+)',raw) if int(v)>0]
    count=len(re.findall(r'^\d{4}-\d\d-\d\dT',raw,re.M))
    put('pss_kib',pss,count)
    # Per-process counters overlap. Never sum them to estimate janky frames.
    ratios=[round(100*int(j)/int(n),3) for n,j in re.findall(
        r'Total frames rendered: (\d+)\s+Janky frames: (\d+)',raw) if 0<int(n) and int(j)<=int(n)]
    put('jank_snapshot_pct',ratios,count)


def history(root,api,emit):
    # Independently validate that each series has 30 pairs and no reused timestamps.
    from rc12_metrics import paired
    from display_metrics import compare
    paired(root)
    for code,name,source in [(36,'launch','display'),(37,'second','next')]:
        trials=read(root/(name+'.csv'))
        events=read(root/(source+'.csv'))[-2*len(trials):]
        compare(trials,events,code)
        for trial in ['cold','warm']:
            for pos,label in enumerate(['TTID','TTFD']):
                values=[int(events[2*i+pos]['ms']) for i,r in enumerate(trials) if r['trial']==trial]
                emit(['WHPX_pair_debug',api,code,trial+'_'+label+'_ms',*stats(values,30)])


def cycles(root,emit):
    data=read(root/'cycles.csv')
    for kind,count in [('denied',50),('unlock',200),('home',250),('settings',250)]:
        rows=[r for r in data if r['trial']==kind]
        for field in ['ms','rss_kib','threads','fd']:
            values=[int(r[field]) for r in rows if r[field].isdigit()]
            emit([root.name,26,38,kind+'_'+field,*stats(values,count)])


def main(folder):
    out=csv.writer(sys.stdout,lineterminator='\n')
    out.writerow(HEADER)
    for api in (35,36):
        for code in (36,37,38):
            new=folder/f'capture{api}-{code}'
            if (new/'trials.csv').exists():
                collect(new,api,out.writerow,code)
        old=folder/f'pair{api}'
        if old.exists():
            history(old,api,out.writerow)
    if (folder/'long26').exists():
        cycles(folder/'long26',out.writerow)
    for name,api in [('tcg35fixed',35),('tcg36',36),('tcg36b',36),('tcg35b',35),('soak35',35),('soak36',36)]:
        root=folder/name
        if (root/'trials.csv').exists():
            collect(root,api,out.writerow)
    rows=read(folder/'final-independent26.csv')
    for attr in ('create_ms','unlock_ms','restores'):
        out.writerow(['isolated',26,38,attr,*stats([int(r[attr]) for r in rows],10)])
    for mode in ('ui38retry','uiFinal'):
        path=folder/(mode+'.txt')
        if not path.exists():
            continue
        times=re.search(r'MESH_LAB_OK 10\s+input_confirmed_ms=(\d+) submitted_ms=(\d+) home_ms=(\d+).*?unlock_ms=(\d+) unlocked_ms=(\d+)',path.read_text())
        if times:
            ready,submit,home,unlock,opened=map(int,times.groups())
            for key,v in [('runner_to_input_ms',ready),('create_to_home_ms',home-submit),('unlock_to_settings_ms',opened-unlock)]:
                out.writerow([mode,26,38,key,*stats([v],1)])


if __name__=='__main__':
    main(Path(sys.argv[1]))
