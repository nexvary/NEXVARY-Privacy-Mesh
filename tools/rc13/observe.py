"""Read only the lab package's frame durations and display times, without recording a logcat dump."""
from pathlib import Path
import csv,sys,time,re,subprocess as sp
serial,api,folder=sys.argv[1:4]
assert sys.argv[4:] in ([],["--capture"])
assert api in ('35','36') and serial in ('emulator-5578','emulator-5588') and sys.flags.optimize==0
folder=Path(folder)
assert (folder/'start.txt').exists()
def shell(s):
 return sp.check_output(['adb','-s',serial,'shell',s],timeout=110,encoding='utf8',errors='replace').strip()
pkg='com.nexvary.privacymesh.'+('capture' if sys.argv[4:] else 'internal')
assert shell('getprop ro.kernel.qemu;getprop ro.build.version.sdk').splitlines()==['1',api]
assert shell('cmd connectivity airplane-mode')=='enabled'
with (folder/'frames.csv').open('x') as f,(folder/'events.csv').open('x') as d:
 frames,events=csv.writer(f),csv.writer(d)
 frames.writerow(['intended_ns','duration_ns'])
 events.writerow(['timestamp','phase','ms'])
 seen=set()
 while not (folder/'end.txt').exists():
  try:
   if shell('getprop ro.build.version.sdk')!=api:break
   for line in shell('dumpsys gfxinfo '+pkg+' framestats').splitlines():
    if line.startswith('Flags,'):cols=line.split(',')
    if not line.startswith('0,'):continue
    r=dict(zip(cols,line.split(',')))
    start=int(r['IntendedVsync'])
    elapsed=int(r['FrameCompleted'])-start
    if start not in seen and 0<elapsed<60000000000:
     seen.add(start)
     frames.writerow([start,elapsed])
   f.flush()
   raw=shell("logcat -b system -b main -d -v threadtime -s ActivityTaskManager | grep -F '"+pkg+"/' || true")
   for line in raw.splitlines():
    m=re.search(r'(Displayed|Fully drawn) '+re.escape(pkg)+r'/.*?: \+(?:(\d+)s)?(\d+)ms',line)
    if m and line not in seen:
     seen.add(line)
     events.writerow([line.split()[1],m[1],int(m[2] or 0)*1000+int(m[3])])
   d.flush()
  except (sp.SubprocessError,KeyError,ValueError):
   print('Unconfirmed observation',time.time(),flush=True)
  time.sleep(80 if sys.argv[4:] else 200)
