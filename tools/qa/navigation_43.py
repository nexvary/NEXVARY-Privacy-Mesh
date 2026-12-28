"""Exercise Mesh 43 on a Windows Android 15 disposable lab AVD.

Use a 720x1280 English MeshUI42 emulator on 5087/emulator-5592.
Install the debug build with a fresh or unlocked synthetic English profile.
The test changes the app language and navigates without saving contacts.
"""
import os, subprocess as sp, re, time, xml.etree.ElementTree as ET
pkg = 'com.nexvary.privacymesh.debug'

def adb(*args):
    return sp.check_output([os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb.exe'), '-P', '5087', '-s', 'emulator-5592', *map(str, args)], timeout=150, encoding='utf8', errors='replace').strip()

def sh(*args):
    return adb('shell', *args)

def view():
    path = '/data/local/tmp/qa42.xml'
    try:
        sh('uiautomator', 'dump', path)
        return [n for n in ET.fromstring(sh('cat', path)).iter('node') if n.get('package') == pkg]
    finally:
        sh('rm', '-f', path)

def find(ns, s):
    return next((n for n in ns if n.get('class') == 'android.widget.Button' and s in (n.get('text'), n.get('content-desc')) and (n.get('clickable') == 'true')), None)

def wait(s):
    for i in range(12):
        try:
            ns = view()
        except (sp.CalledProcessError, ET.ParseError):
            continue
        if find(ns, s) is not None:
            return ns
        time.sleep(1)
    raise RuntimeError(s)

def tap(n):
    a, b, c, d = map(int, re.findall('\\d+', n.get('bounds')))
    assert c > a and d > b
    sh('input', 'tap', (a + c) // 2, (b + d) // 2)
    time.sleep(1)

def click(s, ns=None):
    tap(find(wait(s) if ns is None else ns, s))
    print('TAP', s)

def cycle(tabs):

    def bounds(ns):
        return [find(ns, s).get('bounds') for s in tabs]
    ns = wait(tabs[0])
    initial = bounds(ns)
    assert len(set(initial)) == 5
    assert (int(re.findall('\\d+', initial[0])[0]) < int(re.findall('\\d+', initial[-1])[0])) == (tabs[0] == 'Chats')
    for s in tabs:
        click(s, ns)
        ns = wait(s)
        assert find(ns, s).get('selected') == 'true', s
        assert bounds(ns) == initial
    sh('input', 'swipe', 350, 855, 350, 230, 450)
    assert bounds(wait(tabs[-1])) == initial
    sh('input', 'swipe', 350, 235, 350, 960, 200)
    time.sleep(2)
    print('DOCK_OK', tabs[0])
assert adb('emu', 'avd', 'name').splitlines()[0] == 'MeshUI42'
assert 'versionCode=43 ' in sh('dumpsys', 'package', pkg)
sh('am', 'force-stop', pkg)
sh('am', 'start', '-W', '-n', pkg + '/com.nexvary.privacymesh.MainActivity')
time.sleep(3)
if find(view(), 'Chats') is None:
    ns = wait('Create a separate lab identity')
    assert not any((n.get('class') == 'android.widget.EditText' for n in ns))
    click('Create a separate lab identity', ns)
wait('Chats')
cycle(['Chats', 'Contacts', 'Calls', 'Networks', 'Settings'])
click('Checks')
sh('input', 'keyevent', 4)
click('العربية')
cycle(['المحادثات', 'جهات الاتصال', 'المكالمات', 'الشبكات', 'الإعدادات'])
click('English')
click('Contacts')
click('Add contact')
sh('input', 'keyevent', 4)
assert find(wait('Contacts'), 'Contacts').get('selected') == 'true'
print('UI43_PASS')
