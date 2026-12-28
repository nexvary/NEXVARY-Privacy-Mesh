"""Windows, English Android 15 disposable AVD MeshUpgrade41, 720x1280.
Run from the checkout with the two original APKs in build/ and ANDROID_HOME set.
Leaves synthetic data installed. Never use on a personal device.
"""
import os
import re
import subprocess as sp
import time
import xml.etree.ElementTree as ET
import hashlib
import secrets
from pathlib import Path
if not __debug__:
    raise RuntimeError('Assertions required')
pin = str(100000 + secrets.randbelow(900000))
exe = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb.exe')
pkg = 'com.nexvary.privacymesh.debug'


def adb(*args):
    return sp.check_output([exe, '-P', '5087', '-s', 'emulator-5592', *map(str, args)], timeout=90, encoding='utf8', errors='replace').strip()


def sh(*args):
    return adb('shell', *args)


def enter_pin():
    try:
        sh('input', 'text', pin)
    except sp.SubprocessError:
        raise RuntimeError('Synthetic PIN input failed') from None


def view():
    for _ in range(4):
        try:
            sh('rm', '-f', '/data/local/tmp/mesh20.xml')
            sh('uiautomator', 'dump', '/data/local/tmp/mesh20.xml')
            return list(ET.fromstring(sh('cat', '/data/local/tmp/mesh20.xml')).iter('node'))
        except (sp.CalledProcessError, ET.ParseError):
            time.sleep(1)
        finally:
            sh('rm', '-f', '/data/local/tmp/mesh20.xml')
    raise RuntimeError('view')


def match(ns, label):
    return next((n for n in ns if n.get('text', '').lower().startswith(label.lower()) and n.get('package') == pkg), None)


def tap(n):
    x, y, a, b = map(int, re.findall('\\d+', n.get('bounds')))
    assert a > x and b > y
    sh('input', 'tap', (x + a) // 2, (y + b) // 2)
    time.sleep(0.65)


def btn(label, ns=None):
    if ns is None:
        ns = view()
    n = match(ns, label)
    if n is None:
        raise ValueError('missing ' + label)
    tap(n)
    print('clicked', label, flush=True)


def wait(label):
    for i in range(18):
        ns = view()
        if match(ns, label) is not None:
            return ns
        time.sleep(1)
    raise RuntimeError(label)


def launch():
    sh('am', 'start', '-W', '-n', pkg + '/com.nexvary.privacymesh.MainActivity')
    time.sleep(2)


def unlock():
    ns = wait('Unlock')
    assert match(ns, 'Home') is None
    tap(next((n for n in ns if n.get('class') == 'android.widget.EditText')))
    enter_pin()
    sh('input', 'keyevent', '111')
    btn('Unlock')
    wait('Home')


def identity():
    btn('Share', wait('Share'))
    for i in range(14):
        for n in view():
            v = re.search('nx-[a-zA-Z0-9_-]{24}', n.get('text', ''))
            if v:
                return v[0]
        sh('input', 'swipe', 360, 780, 360, 485, 600)
        time.sleep(0.5)
    raise RuntimeError('identity unavailable')


def digest():
    return sh('run-as', pkg, 'sha256sum', 'no_backup/vault2').split()[0]


def restart():
    sh('am', 'force-stop', pkg)
    launch()


def settings():
    btn('Settings', wait('Settings'))


def main():
    assert adb('emu', 'avd', 'name').splitlines()[0] == 'MeshUpgrade41'
    assert sh('getprop', 'ro.kernel.qemu') == '1'
    installed = sh('pm', 'list', 'packages', '-u')
    if 'package:android' not in installed or pkg in installed:
        raise RuntimeError('Fresh disposable emulator required')
    artifacts = []
    for i, expected in enumerate(('ede6a8cbc816173e5e8efa190a517f5df27b74920ceafd2a4de5eefc5d25dc42', '03b5b95c15a0d165f3d2f618134ba7973bc955fd0370bc0d5275564f26df15b1'), 1):
        apk = Path(f'build/NEXVARY-Privacy-Mesh-2.0.0-dev.{i}-Debug.apk')
        assert hashlib.sha256(apk.read_bytes()).hexdigest() == expected
        artifacts.append(apk)
    assert 'Success' in adb('install', artifacts[0])
    assert 'versionCode=40 ' in sh('dumpsys', 'package', pkg)
    launch()
    ns = wait('Create a separate')
    if match(ns, 'Create a separate') is not None:
        tap(next((n for n in ns if n.get('class') == 'android.widget.EditText' and n.get('package') == pkg)))
        enter_pin()
        sh('input', 'keyevent', '111')
        btn('Create a separate')
    wait('Home')
    sh('input', 'keyevent', '3')
    time.sleep(2)
    launch()
    assert match(wait('Home'), 'Unlock') is None
    print('RESUME_OK')
    sh('am', 'force-stop', pkg)
    launch()
    btn('Settings', wait('Settings'))
    ns = wait('Enable App Lock')
    before = match(ns, 'Networks').get('bounds')
    sh('input', 'swipe', 340, 780, 340, 230, 450)
    assert match(view(), 'Networks').get('bounds') == before
    print('FIXED_DOCK_OK')
    sh('input', 'swipe', 340, 220, 340, 850, 450)
    btn('Enable App Lock', wait('Enable App Lock'))
    wait('Disable App Lock')
    sh('am', 'force-stop', pkg)
    launch()
    assert match(wait('Unlock'), 'Home') is None
    print('LOCKED_RESTART_OK')
    unlock()
    old = identity()
    print('OLD_ID_READ')
    sh('am', 'force-stop', pkg)
    before = digest()
    assert len(before) == 64
    assert 'Success' in adb('install', '-r', artifacts[1])
    assert 'versionCode=41 ' in sh('dumpsys', 'package', pkg)
    assert before == digest()
    print('CIPHERTEXT_PRESERVED')
    launch()
    unlock()
    assert old == identity()
    print('UPGRADE_40_41_LOCK_AND_ID_OK')
    settings()
    btn('Disable App Lock', wait('Disable App Lock'))
    btn('Cancel', wait('Cancel'))
    restart()
    unlock()
    print('CANCEL_KEPT_LOCK')
    settings()
    btn('Disable App Lock', wait('Disable App Lock'))
    btn('Confirm', wait('Confirm'))
    wait('Enable App Lock')
    restart()
    assert match(wait('Home'), 'Unlock') is None
    assert old == identity()
    print('CONSENT_UNLOCKED_SAME_ID')
    settings()
    btn('Enable App Lock', wait('Enable App Lock'))
    wait('Disable App Lock')
    restart()
    unlock()
    assert old == identity()
    print('RELOCK_SAME_PIN_AND_ID')


if __name__ == '__main__':
    main()
