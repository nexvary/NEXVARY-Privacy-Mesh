import base64
cap='com.nexvary.privacymesh.capture'
def extract(screen):
 raw=sp.run([adb,'-s',serial,'exec-out','run-as',cap,'cat','files/'+screen],capture_output=True,timeout=60).stdout
 if screen.endswith('.png'):
  assert raw.startswith(b'\x89PNG') and b'IEND' in raw[-12:]
  (out/(screen+'.txt')).write_bytes(base64.encodebytes(raw))
 elif raw.startswith(b'trial,index,ms,rss_kib,threads,fd') and re.fullmatch(rb'[a-z0-9,\r\n_-]+',raw):
  (out/screen).write_bytes(raw)
def readmetrics():
 signals=sh("logcat -b main -d -v raw -s MeshTiming:I")
 metrics=[x for x in signals.splitlines() if re.fullmatch('[A-Z_]+ [0-9]+',x)]
 (out/'timing.csv').write_text('phase,us\n'+''.join(x.replace(' ',',')+'\n' for x in metrics))
def instrument(mode):
 raw=device('shell','am','instrument','-w','-e','scenario',mode,cap+'.test/com.nexvary.privacymesh.LabRunner',timeout=9600)
 result=next((x for x in raw.splitlines() if 'MESH_' in x),'INCOMPLETE')
 mark(result[:460])
 health(mode)
 return '_OK' in result
if not (w/'Build/candidate-capture.txt').exists() or 'BUILD SUCCESSFUL' not in (w/'Build/candidate-capture.txt').read_text(errors='ignore').replace('\0',''):
 mark('waiting for common test instrumentation')
 for step in range(120):
  if (w/'Build/candidate-capture.txt').exists() and 'BUILD SUCCESSFUL' in (w/'Build/candidate-capture.txt').read_text(errors='ignore').replace('\0',''):break
  time.sleep(7)
ready()
assert sh('cmd connectivity airplane-mode')=='enabled'
assert not sh('pm list packages '+cap)
for file in [w/'Retrieved'/'app/build/outputs/apk/debug/app-debug.apk',w/'Retrieved/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk']:
 assert 'Success' in device('install',file,timeout=200)
time.sleep(15)
ready()
def display_rate():
 raw=sh("dumpsys display")
 for x in raw.splitlines():
  if 'mBaseDisplayInfo' in x or 'mDisplayInfo=' in x:
   rate=re.search(r'(?:fps=|fps |refreshRate=|refreshRate )([0-9.]+)',x)
   if rate:
    mark('capture fps '+rate[1])
    break
display_rate()
def extra_health():
 for name in [pkg,cap]:
  info=sh("dumpsys activity exit-info "+name)
  reasons=re.findall(r'\breason=(\d+)\s',info)
  mark('capture exit-reasons '+name.split('.')[-1]+' '+','.join(reasons))
extra_health()

mark('capture begin')
instrument('idle')
if instrument('independent'):
 raw=sp.run([adb,'-s',serial,'exec-out','run-as',cap,'cat','files/independent.csv'],capture_output=True,timeout=60).stdout
 if re.fullmatch(rb'slot,create_ms,unlock_ms,restores,fields[0-9,\r\n]+',raw):
  (out/'independent.csv').write_bytes(raw)
extra_health()
import threading
done=threading.Event()
def sample():
 with (out/'samples.csv').open('w') as snap, (out/'stages.csv').open('w') as phases:
  print('s,rss,threads,fd,cpu_ticks,pss,mem_available',file=snap)
  print('time,stage,us',file=phases)
  seen=set()
  while not done.is_set():
   try:
    raw=sh("logcat -b main -v threadtime -d -s MeshTiming:I")
    for line in raw.splitlines():
     m=re.search(r'MeshTiming\s*: ([A-Z_]+) (\d+)$',line)
     if m and line not in seen:
      print(line.split()[1],m[1],m[2],file=phases,sep=',',flush=True)
      seen.add(line)
    extract('cycles.csv')
    line=sh('p=$(pidof '+cap+'); if [ -n "$p" ];then grep -E "VmRSS|Threads" /proc/$p/status; run-as '+cap+' ls /proc/$p/fd | wc -l; awk \'{print $14+$15}\' /proc/$p/stat; dumpsys meminfo -s '+cap+'|grep "TOTAL PSS"; grep MemAvailable /proc/meminfo; fi')
    values=[re.search(r'\d+',l)[0] for l in line.splitlines() if re.search(r'\d+',l)]
    if len(values)==6:print(round(time.monotonic()-start,1),*values,sep=',',file=snap,flush=True)
   except Exception:mark('sample incomplete')
   done.wait(20)
t=threading.Thread(target=sample,daemon=True)
t.start()
try:ok=instrument('endurance')
finally:
 done.set()
 t.join(40)
extract('cycles.csv')
readmetrics()
if ok:
 for lang in ('en','ar'):
  for n in range(5):extract(f'{lang}-{n}.png')
 if instrument('recreate') and instrument('restore') and instrument('reopen') and instrument('seed'):instrument('check-records')
extra_health()
health('post')
mark(f'workload_s={time.monotonic()-start:.1f}')
def continuous(label,seconds):
 began=time.monotonic()
 count=0
 while time.monotonic()-began < seconds:
  count+=1
  trials(label+str(count),[3,3,12,6])
  if count%5==0 and ok:instrument('check-records')
  mark(f'{label}_s={time.monotonic()-began:.1f}')
 extra_health()
 mark(label+' complete '+str(count))
if not tag.startswith('soak'):continuous('stress',7200)
if ok and tag.startswith('soak') and not re.search(r'(am_anr|am_crash).*com.nexvary.privacymesh',sh('logcat -b events -d -s am_anr am_crash')):
 continuous('soak',28800)
