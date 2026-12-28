#!/usr/bin/env python3
"""Drives the app on a connected phone or emulator, and checks what is on screen. Usage: device.py WorldEnd.apk shots/"""
import os, re, subprocess, sys, time, html
apk, shots = sys.argv[1], sys.argv[2]
os.makedirs(shots, exist_ok=True)
PKG = 'org.worldend.app'

def adb(*a, raw=False, check=False):
    r = subprocess.run(['adb', *a], capture_output=True, timeout=180)
    if check and r.returncode: sys.exit(f'adb {a}: {r.stderr.decode()} {r.stdout.decode()}')
    return r.stdout if raw else r.stdout.decode(errors='replace')
def sh(c): return adb('shell', c)

def nodes():
    for _ in range(4):
        sh('uiautomator dump /sdcard/w.xml')
        x = adb('exec-out', 'cat', '/sdcard/w.xml')
        out = []
        for n in re.findall(r'<node [^>]*>', x):
            at = {k: html.unescape(v) for k, v in re.findall(r'([\w-]+)="([^"]*)"', n)}
            b = list(map(int, re.findall(r'-?\d+', at.get('bounds', '')))) or [0]*4
            out.append((at.get('text', ''), at.get('content-desc', ''), b, at))
        if any(n[3].get('package') == PKG for n in out): return out
        # A slow emulator can show "System UI isn't responding" over the app
        for t, _, b, _ in out:
            if t == 'Wait': sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}')
        time.sleep(1.5)
    return out
def seen(): return '\n'.join(t + '\n' + d for t, d, _, _ in nodes())
def want(*words):
    s = seen()
    for w in words:
        if w not in s: shot('FAILED'); print('\n'.join(l for l in adb('logcat', '-d').splitlines() if 'AndroidRuntime' in l or PKG + '/' in l)[-3000:]); sys.exit(f'Expected "{w}" on screen. Saw:\n{s}')
    print('ok ', *words)
def tap(word, scroll=8):
    for i in range(scroll + 1):
        for t, d, b, _ in nodes():
            if (t == word or d == word) and b[3] - b[1] > 8:
                sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(0.8); return
        sh('input swipe 300 1100 300 500 300'); time.sleep(0.4)
    shot('FAILED'); sys.exit(f'Could not find "{word}" to tap. Saw:\n{seen()}')
def shot(name): open(f'{shots}/{name}.png', 'wb').write(adb('exec-out', 'screencap', '-p', raw=True))
def go(route=None):
    sh(f'am force-stop {PKG}')
    sh(f'am start -W -n {PKG}/.MainActivity' + (f' --es open {route}' if route else '')); time.sleep(1.2)
def type_in(s): sh("input text '" + s.replace(' ', '%s') + "'"); time.sleep(0.5)


adb('install', '-r', apk, check=True)
sh('settings put global window_animation_scale 0'); sh('svc wifi disable'); sh('svc data disable')
bad = 0
sh('logcat -G 8M')
import atexit
def save():
    open(f'{shots}/events.txt','wb').write(adb('logcat','-d','-b','events,main,system,crash','-v','threadtime',raw=True)[-6000000:])
atexit.register(save)
for n in range(5):
    sh(f'pm clear {PKG}'); go()
    tap('Someone is hurt'); tap('Heavy bleeding'); sh('input keyevent 4'); time.sleep(.7); sh('input keyevent 4'); time.sleep(.7)
    tap('Start counting from today'); seen(); shot('x')
    a = sh('date +%T.%N').strip()[:12]
    pid = sh(f'pidof {PKG}').strip()
    for t, d, b, _ in nodes():
        if t == 'Guides': break
    x, y = (b[0]+b[2])//2, (b[1]+b[3])//2
    sh(f'input tap {x} {y}'); c = sh('date +%T.%N').strip()[:12]; time.sleep(.8)
    good = 'Start here' in seen()
    print(n, 'ok' if good else 'LOST', a, c, (x, y), 'pid', pid, sh(f'pidof {PKG}').strip(), flush=True)
    if not good:
        bad += 1
        lines = adb('logcat', '-d').splitlines()
        print('\n'.join(l[:230] for l in lines if re.search(r'InputDisp|InputTrans|ViewRoot|Choreo|Skipped|WindowManager|ActivityTaskM|ANR|Displayed|' + PKG, l) and 'AccessibilityNode' not in l)[-3500:])
        print(sh('dumpsys window | grep -E "mCurrentFocus|mFocusedApp"'))
        time.sleep(3); print('later:', 'Start here' in seen())
print('LOST', bad, 'of 5')
