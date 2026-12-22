"""Fresh offline emulator, prior signed internal packages only. Never clear storage."""
from pathlib import Path
import os,re,secrets,subprocess as sp,sys,time,xml.etree.ElementTree as ET,hashlib
serial=sys.argv[1]
assert serial=='emulator-5588' and sys.flags.optimize==0
p='com.nexvary.privacymesh.internal'
a=['adb','-s',serial]
def call(*args,stdin=None,timeout=150):
 r=sp.run(args,input=stdin,stdout=sp.PIPE,stderr=sp.PIPE,encoding='utf8',errors='replace',timeout=timeout)
 if r.returncode: raise RuntimeError('tool failure '+str(args[0])+' '+str(r.returncode))
 return r.stdout.strip()
def adb(*args,**kwargs):return call(*a,*args,**kwargs)
def sh(cmd):return adb('shell',cmd)
def mark(s):print(time.strftime('%H:%M:%S'),s,flush=True)
def snap():
 for attempt in range(16):
  raw=adb("shell","-tt","uiautomator dump /dev/tty")
  if '<hierarchy' in raw:
   tree=ET.fromstring(raw[raw.index('<hierarchy'):raw.index('</hierarchy>')+12])
   return [i for i in tree.iter('node') if i.get('package')==p]
  time.sleep(4)
 raise RuntimeError('no UI snapshot')
def focus():return p+'/' in sh('dumpsys window windows|grep mCurrentFocus')
def tap(el):
 assert focus()
 l,t,r,b=map(int,re.findall(r'\d+',el.get('bounds')))
 sh(f'input tap {(l+r)//2} {(t+b)//2}')
def find(nodes,labels):
 return next((n for n in nodes if n.get('text') in labels),None)
def login(first):
 sent=False
 for attempt in range(55):
  if sent:time.sleep(10)
  nodes=snap()
  if find(nodes,['Networks','الشبكات','Settings','الإعدادات']) is not None:
   assert sent
   mark('AUTHENTICATED')
   return nodes
  action=find(nodes,['Create a separate lab identity','Unlock','فتح القفل'])
  field=next((n for n in nodes if n.get('class','').endswith('EditText') and n.get('password')=='true'),None)
  if not sent and action is not None and field is not None:
   assert (action.get('text').startswith('Create'))==first
   tap(field)
   time.sleep(2)
   assert focus()
   # Transient synthetic digits via stdin. No file or shell-history entry.
   adb('shell','-T',stdin='input text '+secret+'\nexit\n')
   if 'mInputShown=true' in sh('dumpsys input_method|grep mInputShown'): sh('input keyevent BACK');time.sleep(2)
   tap(action)
   sent=True
   mark('SUBMITTED')
  time.sleep(5)
 raise RuntimeError('login not confirmed')
assert sh('getprop ro.kernel.qemu')=='1' and sh('getprop ro.build.version.sdk')=='26'
assert adb('emu','avd','name').splitlines()[0]=='Mesh26'
assert sh('settings get global airplane_mode_on')=='1'
assert sh('pm list packages '+p)==''
secret=str(100000+secrets.randbelow(900000))
prior=None
for v in {"35":[35,38],"36":[36,38],"37":[37,38],"chain":[35,36,37,38]}[sys.argv[2]]:
 apk={35:'../../rc/final-internal.apk',36:'../../perf/final-internal.apk',37:'../../r12/internal.apk',38:'../internal.apk'}[v]
 assert 'certificate SHA-256 digest: ca76514fe15e22648dd38c2c76861744c45be6b1cda812c1f9c16108cc28daff' in call('apksigner','verify','--print-certs',apk)
 assert call('aapt2','dump','badging',apk).startswith(f"package: name='{p}' versionCode='{v}' ")
 mark('APK '+str(v)+' '+hashlib.sha256(Path(apk).read_bytes()).hexdigest())
 assert "Success" in adb('install','--no-streaming',*(['-r'] if prior else []),apk,timeout=360)
 info=sh("dumpsys package "+p+"|grep -E 'firstInstallTime=|versionCode=|userId='")
 assert 'versionCode='+str(v)+' ' in info
 ident=(re.search('userId=(\\d+)',info)[1],re.search(r'firstInstallTime=([^\n]+)',info)[1])
 mark(str(ident))
 if prior:assert prior==ident
 sh('am start -W -n '+p+'/com.nexvary.privacymesh.MainActivity')
 time.sleep(5)
 nodes=login(prior is None)
 prior=ident
 mark('PASS '+str(v))
mark('CHAIN_COMPLETE')
