"""Windows synthetic lab only. Two fresh English AVDs with emulated cameras,
names MeshCall460 and MeshCall461, ADB 5087, ports 5594 and 5596.
Installs no apps. Grants camera and microphone to the debug APK on these guests.
No host microphone or webcam is required. Verify packet and frame delivery only.
"""
import subprocess as sp, os, time, re, sys, xml.etree.ElementTree as ET
from concurrent.futures import ThreadPoolExecutor
pkg = 'com.nexvary.privacymesh.debug'

def adb(i, *args):
    return sp.check_output([os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb.exe'), '-P', '5087', '-s', 'emulator-' + str(5594 + 2 * i), *map(str, args)], timeout=180, encoding='utf8', errors='replace').strip()

def sh(i, *args):
    return adb(i, 'shell', *args)

def both(f):
    with ThreadPoolExecutor(2) as pool:
        return list(pool.map(f, [0, 1]))

def view(i):
    p = '/data/local/tmp/room46.xml'
    for j in range(5):
        try:
            sh(i, 'uiautomator', 'dump', p)
            ns = list(ET.fromstring(sh(i, 'cat', p)).iter('node'))
            for n in ns:
                if n.get('resource-id') == 'android:id/aerr_wait' and n.get('text') == 'Wait':
                    print(i, 'ANR_WAIT')
                    tap(i, n)
                    break
            else:
                return [n for n in ns if n.get('package') == pkg]
        except (ET.ParseError, sp.CalledProcessError):
            time.sleep(2)
        finally:
            sh(i, 'rm', '-f', p)
    raise RuntimeError('dump')

def tap(i, n):
    a, b, c, d = map(int, re.findall('\\d+', n.get('bounds')))
    sh(i, 'input', 'tap', (a + c) // 2, (b + d) // 2)
    time.sleep(0.7)

def find(ns, label):
    return next((n for n in ns if n.get('text') == label and n.get('clickable') == 'true'), None)

def click(i, label, scroll=False):
    for j in range(7):
        ns = view(i)
        n = find(ns, label)
        if n is not None:
            tap(i, n)
            print(i, 'TAP', label)
            return
        if scroll:
            sh(i, 'input', 'swipe', 340, 940, 340, 380, 430)
    raise RuntimeError((i, label))

def put(i, n, text):
    tap(i, n)
    sh(i, 'input', 'text', text)
    sh(i, 'input', 'keyevent', '111')
    time.sleep(0.7)

def setup(i):
    assert adb(i, 'emu', 'avd', 'name').splitlines()[0] == 'MeshCall46' + str(i)
    assert 'versionCode=47 ' in sh(i, 'dumpsys', 'package', pkg)
    sh(i, 'wm', 'dismiss-keyguard')
    for perm in ['CAMERA', 'RECORD_AUDIO']:
        sh(i, 'pm', 'grant', pkg, 'android.permission.' + perm)
    sh(i, 'am', 'force-stop', pkg)
    sh(i, 'am', 'start', '-W', '-n', pkg + '/com.nexvary.privacymesh.MainActivity')
    for j in range(14):
        ns = view(i)
        create = find(ns, 'Create a separate lab identity')
        if create is not None:
            tap(i, create)
        if find(ns, 'Calls') is not None:
            break
    click(i, 'Calls')
    click(i, 'Pair over Wi-Fi', True)
    for j in range(10):
        ns = view(i)
        for n in ns:
            m = re.search('(10\\.0\\.2\\.\\d+)\\s+([A-F0-9]{64})', n.get('text', ''))
            if m:
                return m.groups()
    raise RuntimeError('pair details')

def field(i, k, value):
    ns = view(i)
    edits = [n for n in ns if n.get('class') == 'android.widget.EditText']
    put(i, edits[k], value)

def message(i, msg):
    field(i, 0, msg)
    click(i, 'Send')
    for j in range(5):
        if any((msg in n.get('text', '') and 'Delivered' in n.get('text', '') for n in view(i))):
            print('ACK', i)
            return
    raise RuntimeError('ack')

def media(i, video):
    for j in range(16):
        for n in view(i):
            m = re.search('RX audio (\\d+) · video (\\d+)', n.get('text', ''))
            if m:
                a, v = map(int, m.groups())
                print('RX', i, a, v)
                if a > 10 and (not video or v > 2):
                    return
    raise RuntimeError(('media', i))

def call(i, video):
    click(i, 'Video' if video else 'Voice')
    click(1 - i, 'ACCEPT')
    both(lambda k: media(k, video))
    click(i, 'Mute')
    click(i, 'Unmute')
    click(i, 'Hang up')
    time.sleep(3)
    print('PASS', i, video)
if __name__ == '__main__':
    pairs = both(setup)
    assert pairs[0][0] != pairs[1][0] and pairs[0][1] != pairs[1][1]
    print('PAIR_READY')
    both(lambda i: field(i, 0, pairs[1 - i][1]))
    click(0, 'Listen', True)
    for j in range(6):
        note = next((n.get('text') for n in view(0) if re.fullmatch('Port [0-9]+', n.get('text', ''))), None)
        if note:
            break
    assert note
    field(1, 1, pairs[0][0])
    field(1, 2, note.split()[1])
    click(1, 'Connect', True)
    time.sleep(4)
    message(0, 'MeshAlpha')
    message(1, 'MeshBeta')
    call(0, False)
    call(1, True)
    click(0, 'Video')
    click(1, 'DECLINE')
    time.sleep(2)
    assert all((find(ns, 'Voice') is not None and find(ns, 'Hang up') is None for ns in both(view)))
    print('DECLINE_OK')
    click(0, 'Video')
    click(1, 'ACCEPT')
    both(lambda k: media(k, True))

    def count(i):
        return int(next((re.search('video (\\d+)', n.get('text', '')).group(1) for n in view(i) if n.get('text', '').startswith('RX audio'))))
    initial = count(1)
    click(0, 'Flip')
    time.sleep(6)
    after = count(1)
    print('FLIP_COUNTS', initial, after)
    assert after > initial
    click(1, 'Hang up')
    time.sleep(2)
    message(1, 'PostCall')
    print('POSTCALL_OK')
    click(1, 'Exit')
    time.sleep(3)
    assert all((find(ns, 'Calls') is not None for ns in both(view)))
    print('BOTH_CLOSED')
