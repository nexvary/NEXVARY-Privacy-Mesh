"""Operate only the newly provisioned, disposable Windows AVD with the selected name."""
import os,sys,subprocess as sp,time,json,hashlib,re,shutil
from pathlib import Path
api=int(sys.argv[1])
assert api in (35,36)
w=Path.cwd()
old=Path(os.environ['ANDROID_AVD_HOME']).parent
assert old.name=='NEXVARY-Privacy-Mesh-RC1.2-Lab' and w.name=='PrivacyMesh-RC1.3-B38'
assert sys.flags.optimize==0 and re.fullmatch(r'(run|retry|soak)3[56]',sys.argv[3])
case=sys.argv[2]; tag=sys.argv[3]; prior=Path(os.environ['ANDROID_HOME']).parent
out=w/tag
out.mkdir(exist_ok=False)
serial='emulator-'+str(5610 if api==35 else 5612)
avd='MeshR'+str(api)
emu=prior/'mobile-tools-16970787/emulator/emulator.exe'
adb=prior/'sdk/platform-tools/adb.exe'
env=os.environ
env['PATH']=str(adb.parent)+';'+str(prior/'sdk/build-tools/37.0.0')+';'+env['PATH']
env['ANDROID_SDK_ROOT']=env['ANDROID_HOME']=str(prior/'sdk')
env['ANDROID_AVD_HOME']=str(Path(os.environ['ANDROID_AVD_HOME']))
env['ANDROID_EMULATOR_HOME']=env['ANDROID_EMULATOR_HOME']
env.pop('ANDROID_SERIAL',None)
env.pop('ANDROID_ADB_SERVER_PORT',None)
def cmd(*a,timeout=80,check=True):
 r=sp.run(a,stdout=sp.PIPE,stderr=sp.PIPE,text=True,timeout=timeout,encoding='utf-8',errors='replace')
 if check and r.returncode:raise RuntimeError(str(a[0])+' '+str(r.returncode)+' '+r.stderr[-180:])
 return r.stdout.strip()
def device(*a,**kw):return cmd(adb,'-s',serial,*a,**kw)
def sh(s):return device('shell',s)
def mark(status):
 print(time.strftime('%H:%M:%S'),status,flush=True)
with (out/'status.txt').open('a',encoding='utf-8') as f:
 sys.stdout=f
 sys.stderr=f
 try:
  assert (Path(os.environ['ANDROID_AVD_HOME'])/f'{avd}.ini').exists()
  assert serial not in cmd(adb,'devices')
  assert 'usable' in cmd(emu,'-accel-check')
  mark('starting '+avd)
  log=(out/'emulator.txt').open('w')
  proc=sp.Popen([emu,'-avd',avd,'-port',serial.split('-')[1],'-accel','on','-read-only','-no-snapshot','-show-kernel','-no-window','-no-audio','-no-boot-anim','-gpu','swiftshader','-no-metrics','-dns-server','127.0.0.1','-http-proxy','http://127.0.0.1:9','-feature','-BluetoothEmulation'],stdout=log,stderr=sp.STDOUT)
  try:
   for i in range(150):
    if proc.poll()!=None: raise RuntimeError('emulator exited '+str(proc.returncode))
    if device('shell','getprop sys.boot_completed',check=False,timeout=25)=='1':break
    time.sleep(3)
   assert device('emu','avd','name').splitlines()[0]==avd
   assert sh('getprop ro.kernel.qemu')=='1' and sh('getprop ro.build.version.sdk')==str(api)
   sh('cmd connectivity airplane-mode enable; svc wifi disable; wm dismiss-keyguard; input keyevent KEYCODE_WAKEUP')
   assert sh('cmd connectivity airplane-mode')=='enabled'
   mark('booted, airplane enabled. page '+sh('getconf PAGE_SIZE')+', animator '+sh('settings get global animator_duration_scale'))
   time.sleep(45)
   pkg='com.nexvary.privacymesh.debug'
   def health(key):
    raw=sh("logcat -b events -d -s am_anr am_crash")
    for kind in ['am_anr','am_crash']:
     lines=[x for x in raw.splitlines() if kind in x]
     mark(f'{key} {kind} app={sum("com.nexvary.privacymesh." in x for x in lines)} all={len(lines)}')
    mark(key+' load '+sh('cat /proc/loadavg; grep MemAvailable /proc/meminfo').replace('\n',' '))
   def frames(key):
    for x in sh('dumpsys gfxinfo '+pkg).splitlines():
     if x.startswith(('Total frames rendered:','Janky frames:','50th percentile:','90th percentile:','95th percentile:','99th percentile:')):mark(key+' '+x)
    dump=sh('dumpsys gfxinfo '+pkg+' framestats')
    with (out/(key+'-frames.csv')).open('w') as dst:
     dst.write('ns\n')
     for line in dump.splitlines():
      if line.startswith('Flags,'): names=line.split(',')
      if line.startswith('0,'):
       r=dict(zip(names,line.split(',')))
       dt=int(r['FrameCompleted'])-int(r['IntendedVsync'])
       if 0<dt<60000000000:print(dt,file=dst)
   def ready():
    for n in range(20):
     focus=sh('dumpsys window | grep mCurrentFocus')
     if 'Application Not Responding: com.android.' in focus:
      mark('System dialog before run')
      if n>=2 and not (out/'launch.csv').exists():
       raw=device('shell','-tt','uiautomator','dump','/dev/tty',check=False,timeout=65)
       import xml.etree.ElementTree as ET
       if '<hierarchy' in raw and '</hierarchy>' in raw:
        nodes=ET.fromstring(raw[raw.index('<hierarchy'):raw.index('</hierarchy>')+12])
        wait=next((x for x in nodes.iter('node') if x.get('resource-id')=='android:id/aerr_wait' and x.get('package')=='android' and x.get('text')=='Wait'),None)
        if wait is not None and focus==sh('dumpsys window | grep mCurrentFocus'):
         a,b,c,d=map(int,re.findall(r'\d+',wait.get('bounds')))
         sh(f'input tap {(a+c)//2} {(b+d)//2}')
      else:sh('input keyevent KEYCODE_BACK')
     elif 'Application Not Responding' not in focus and 'null' not in focus and focus:return
     time.sleep(8)
    raise RuntimeError('Guest not ready')
   health('initial')
   ready()
   assert sh('settings get global animator_duration_scale') in ['null','1','1.0']
   assert sh('pm list packages com.nexvary.privacymesh')==''
   mark('refresh '+next((x.strip()[:160] for x in sh('dumpsys display').splitlines() if 'refreshRate' in x and 'fps' in x),'unknown'))
   apk=old/'base.apk'
   mark('debug '+hashlib.sha256(apk.read_bytes()).hexdigest())
   assert 'Success' in device('install',apk,timeout=200)
   assert sh('cmd connectivity airplane-mode')=='enabled'
   time.sleep(8)
   start=time.monotonic()
   def trials(name,counts):
    mark('checkpoint '+name+' seconds='+str(round(time.monotonic()-start)))
    mark('host '+cmd('powershell.exe','-NoProfile','-Command','[string](Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory+" "+(Get-CimInstance Win32_Processor).LoadPercentage'))
    ready()
    sh('dumpsys gfxinfo '+pkg+' reset')
    t=time.monotonic()
    p=sp.run([sys.executable,'-B','Retrieved/tools/lab35.py','--emulator',serial,'--api',str(api),'--dedicated-offline-lab','--settle-home','--output',str(out/(name+'.csv')),'--counts',*map(str,counts),'--stop-after','6'],stdout=f,stderr=f,timeout=2400)
    mark(f'{name} duration={time.monotonic()-t:.2f} exit={p.returncode}')
    frames(name)
    health(name)
   for code,apk in [(36,old/'base.apk'),(37,old/'candidate.apk'),(38,w/'Build/candidate.apk')]:
    if code==38:assert hashlib.sha256(apk.read_bytes()).hexdigest()=="11260d5d0b449b3498638d4256893e60cf09b47081d819ccd48dfa759529339e"
    if code!=36:
     assert 'Success' in device('install','-r',apk,timeout=200)
     time.sleep(8)
    assert 'versionCode='+str(code)+' ' in sh('dumpsys package '+pkg)
    assert sh('cmd connectivity airplane-mode')=='enabled'
    mark('debug '+str(code)+' '+hashlib.sha256(apk.read_bytes()).hexdigest())
    mark('load '+sh('cat /proc/loadavg; grep MemAvailable /proc/meminfo').replace('\n',' '))
    assert 'Success' in sh('cmd package compile -m speed -f '+pkg)
    since=sh("date '+%m-%d %H:%M:%S.000'")
    trials('launch'+str(code),[50,50,0,0])
    log=sh("logcat -b system -b main -d -T '"+since+"' -v threadtime -s ActivityTaskManager ActivityManager | grep privacymesh.debug")
    with (out/f'display{code}.csv').open('w') as dst:
     print('build,timestamp,phase,ms,cold',file=dst)
     for line in log.splitlines():
      m=re.search(r'(Displayed|Fully drawn) com.nexvary.privacymesh.debug/.*?: \+(?:(\d+)s)?(\d+)ms',line)
      if m:print(code,line.split()[1],m[1],int(m[2] or 0)*1000+int(m[3]),int('cold' in line.lower()),sep=',',file=dst)
    trials('return'+str(code),[0,0,200 if code==38 else 50,0])
   trials('rotate',[0,0,0,100])
   if Path('exercise.py').exists():
    exec(compile(Path('exercise.py').read_text(encoding='utf8'),'exercise.py','exec'))
   else:mark('no exercise')
   mark('FINISHED')
  finally:
   if proc.poll() is None and device('emu','avd','name',check=False).splitlines()[:1]==[avd]:
    device('emu','kill',check=False)
   proc.wait(timeout=80)
 except Exception as exc:
  mark('FAILED '+str(exc)[:250])
  sys.exit(1)
