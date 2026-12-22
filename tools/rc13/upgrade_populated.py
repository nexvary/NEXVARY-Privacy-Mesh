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
# Offline synthetic interop oracle, independent of Android's NXB1 codec.
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
import base64,tempfile
def enc(b):return base64.urlsafe_b64encode(b).rstrip(b'=')
def dec(b):return base64.urlsafe_b64decode(b+b'='*(-len(b)%4))
def key(salt):return hashlib.pbkdf2_hmac('sha256',phrase.encode(),salt,120000,32)
def fixture():
 global phrase,original
 phrase=''.join(secrets.choice('123456789') for i in range(16))
 original=b'nx-'+enc(os.urandom(18))+b'\n'+b'\n'.join(b'|'.join((enc(('رفيق 🌿 Mesh '+str(i%7)).ljust(39,'x').encode()),enc(b'nx-'+enc(os.urandom(18))),str(i).encode(),str(i%2).encode())) for i in range(250))
 salt,iv=os.urandom(16),os.urandom(12)
 blob=b'.'.join([b'NXB1',enc(salt),enc(iv),enc(AESGCM(key(salt)).encrypt(iv,original,b'NXB1'))])
 with tempfile.TemporaryDirectory() as d:
  f=Path(d)/'lab250.txt'
  f.write_bytes(blob)
  assert sh('test ! -e /sdcard/Download/lab250.txt && echo fresh')=='fresh'
  adb('push',str(f),'/sdcard/Download/lab250.txt')
  sh('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/lab250.txt')
 mark('Synthetic encrypted fixture 250 x 4')
def allnodes():
 for i in range(8):
  raw=adb('shell','-tt','uiautomator dump /dev/tty')
  if '<hierarchy' in raw:
   root=ET.fromstring(raw[raw.index('<hierarchy'):raw.index('</hierarchy>')+12])
   return list(root.iter('node'))
  time.sleep(2)
 raise RuntimeError('hierarchy unavailable')
def clicknode(el,package):
 assert package+'/' in sh('dumpsys window windows|grep mCurrentFocus')
 l,t,r,b=map(int,re.findall(r'\d+',el.get('bounds')))
 assert r>l and b>t
 sh(f'input tap {(l+r)//2} {(t+b)//2}')
 time.sleep(3)
def press(label,scroll=False):
 for i in range(14):
  nodes=snap()
  el=find(nodes,[label,label.upper()])
  if label=='Confirm':
   seen=any('250' in n.get('text','') and '→' in n.get('text','') for n in nodes)
   mark('Restore preview count visible '+str(seen)+' positive='+str(el is not None))
   if not seen:el=None
  if el is not None:
   l,t,r,b=map(int,re.findall(r'\d+',el.get('bounds')))
   if b>t+25 and r>l:
    clicknode(el,p)
    return
  if scroll and i>=1 and focus():sh('input swipe 390 710 390 375 500')
  time.sleep(3)
 raise RuntimeError('button unavailable: '+label)
def documents(importing):
 label='Import NXB1' if importing else 'Export NXB1'
 press(label,True)
 pkg='com.android.documentsui'
 folder=False
 for i in range(14):
  ns=[n for n in allnodes() if n.get('package')==pkg]
  if not ns:
   time.sleep(4)
   continue
  if importing:
   el=find(ns,['lab250.txt','lab250'])
  else:
   el=find(ns,['SAVE','Save'])
  if el is not None and el.get('enabled')=='true' and (importing or find(ns,['Downloads']) is not None or folder):
   clicknode(el,pkg)
   break
  dest=find(ns,['Downloads'])
  if dest is not None and dest.get('clickable')=='true' and not folder:
   clicknode(dest,pkg)
   folder=True
   continue
  if not folder:
   menu=next((x for x in ns if x.get('content-desc') in ['Show roots','Navigate up','Open navigation drawer']),None)
   if menu is not None:clicknode(menu,pkg)
   dest=find([x for x in allnodes() if x.get('package')==pkg],['Downloads'])
   if dest is not None:
    clicknode(dest,pkg)
    folder=True
  time.sleep(3)
 else:raise RuntimeError('local picker not ready')
 mark('Local file selected')
 submitted=False
 for i in range(28):
  ns=snap()
  field=next((n for n in ns if n.get('class','').endswith('EditText') and n.get('password')=='true'),None)
  unlock=find(ns,['Unlock'])
  btn=find(ns,[label])
  if field is not None and (btn is not None or (unlock is not None and not submitted)):
   tap(field)
   time.sleep(2)
   assert focus()
   adb('shell','-T',stdin='input text '+(secret if unlock is not None else phrase)+'\nexit\n')
   if 'mInputShown=true' in sh('dumpsys input_method|grep mInputShown'):
    sh('input keyevent BACK')
    time.sleep(2)
   if unlock is not None:
    tap(unlock)
    submitted=True
    mark('Picker reauthentication')
   else:
    tap(btn)
    mark('Backup request')
    break
  time.sleep(5)
 else:raise RuntimeError('picker authentication')
 if importing:
  press('Confirm')
  time.sleep(6)
  assert find(snap(),['Settings','Export NXB1']) is not None
  mark('Confirmed restore')
 else:
  for i in range(30):
   time.sleep(4)
   f=sh("find /sdcard/Download -type f -name 'mesh*.nxb1*' |head -1")
   if re.fullmatch(r'/sdcard/Download/mesh[a-z0-9. ()]*',f):
    data=adb('exec-out','cat',f).encode().strip()
    if not data:continue
    version,salt,iv,body=data.split(b'.')
    assert version==b'NXB1'
    actual=AESGCM(key(dec(salt))).decrypt(dec(iv),dec(body),b'NXB1')
    assert actual==original
    mark('Export independent exact match 250 rows 1000 fields and identity')
    return
  raise RuntimeError('export unavailable')
fixture()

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
 if not prior:
  press("Settings")
  documents(True)
 if v==38:
  press("Settings")
  documents(False)
 prior=ident
 mark('PASS '+str(v))
mark('CHAIN_COMPLETE')
