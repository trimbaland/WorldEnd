#!/usr/bin/env python3
"""Compares the processor time two builds use for the same jobs. Usage: bench.py old.apk new.apk"""
import re, subprocess, sys, time
PKG = 'org.worldend.app'
def adb(*a): return subprocess.run(['adb', *a], capture_output=True, timeout=300).stdout.decode(errors='replace')
def sh(c): return adb('shell', c)
def pid(): return sh(f'pidof {PKG}').split()[0]
def cpu():
    """The app's own thread. An emulator has no graphics chip, so its drawing thread says nothing about a real phone."""
    p = pid(); return sum(map(int, sh(f'cat /proc/{p}/task/{p}/stat').rsplit(')', 1)[1].split()[11:13])) * 10
def start(route=None): sh(f'am force-stop {PKG}'); sh(f'am start -W -n {PKG}/.MainActivity' + (f' --es open {route}' if route else ''))
def middle(v): v = sorted(v); return v[len(v) // 2]
def job(f, n): return middle([f() for _ in range(n)])
def cold():
    start(); time.sleep(3); return cpu()
def after(route, secs):
    def f(): start(route); time.sleep(5); a = cpu(); time.sleep(secs); return cpu() - a
    return f
def open_map(): start('t:map'); time.sleep(4); return cpu()
def drags(n, dx, dy):
    def f():
        start('t:map'); time.sleep(4); a = cpu()
        for i in range(n):
            s = 1 if i % 4 < 2 else -1
            sh(f'input swipe {540 - s * dx // 2} {900 - s * dy // 2} {540 + s * dx // 2} {900 + s * dy // 2} 400')
        time.sleep(1); return cpu() - a
    return f
def pages():
    start(); time.sleep(3); a = cpu()
    for i in range(6): sh('input tap 405 2202'); time.sleep(.4); sh('input tap 135 2202'); time.sleep(.4)
    return cpu() - a
def notes():
    start('t:notes'); time.sleep(2); sh('input tap 540 900'); time.sleep(3); a = cpu()
    for _ in range(6): sh('input text checkthewaterandthefood'); time.sleep(.2)
    time.sleep(2); return cpu() - a
JOBS = [('Start the app', cold, 9), ('Now page, 5 minutes', after(None, 300), 1), ('A guide open, 1 minute', after('g:cpr', 60), 1), ('Switch pages 12 times', pages, 3),
        ('Open the map', open_map, 5), ('Map: 12 small moves', drags(12, 150, 150), 3), ('Map: 12 big moves', drags(12, 700, 500), 3), ('Compass, 30 seconds', after('t:compass', 30), 1), ('Type 140 letters of notes', notes, 3)]
sh('settings put global hide_error_dialogs 1; settings put global window_animation_scale 0'); sh('svc wifi disable'); sh('svc data disable'); time.sleep(60)
got = []
for apk in sys.argv[1:3]:
    adb('uninstall', PKG); print(adb('install', apk).strip()); sh(f'cmd package compile -m verify -f {PKG}'); start(); time.sleep(5)
    r = []
    for name, f, n in JOBS: r.append(job(f, n)); print(' ', name, r[-1], 'ms', flush=True)
    start(); time.sleep(4); r.append(int(re.search(r'TOTAL(?: PSS:)?\s+(\d+)', sh(f'dumpsys meminfo {PKG}')).group(1)) // 1024)
    start('t:map'); time.sleep(4); r.append(int(re.search(r'TOTAL(?: PSS:)?\s+(\d+)', sh(f'dumpsys meminfo {PKG}')).group(1)) // 1024)
    got.append(r)
    sh('input keyevent 3'); time.sleep(3); a = cpu(); time.sleep(60); print('  In the background, 1 minute', cpu() - a, 'ms')
    print('  wake locks:', [l.strip() for l in sh('dumpsys power').splitlines() if PKG in l and 'WAKE_LOCK' in l], ' alarms:', sh('dumpsys alarm').count(PKG + '/'), ' jobs:', sh(f'dumpsys jobscheduler {PKG}').count('JOB #'))
    print('  sensors in use:', [l.strip()[:90] for l in sh('dumpsys sensorservice').split('Active connections')[-1].split('Direct connections')[0].splitlines() if PKG in l][:4])
print('\n%-28s %8s %8s' % ('', 'before', 'after'))
for (n, u), o, w in zip([(j[0], 'ms') for j in JOBS] + [('Memory, Now page', 'MB'), ('Memory, map open', 'MB')], *got): print('%-28s %8s %8s %s' % (n, o, w, u))
