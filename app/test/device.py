#!/usr/bin/env python3
"""Drives the app on a connected phone or emulator, and checks what is on screen. Usage: device.py WorldEnd.apk shots/"""
import sys, runpy
if 'old.apk' in sys.argv[1]:
    sys.argv = ['bench', 'app/test/old.apk', 'release/WorldEnd.apk']; runpy.run_path('app/test/bench2.py', run_name='__main__'); sys.exit()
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

# A cold emulator's home screen often freezes, and Android's pop-up about it would catch the taps meant for this app
sh('settings put global hide_error_dialogs 1')
for _ in range(40):  # let it finish starting
    if float(sh('cat /proc/loadavg').split()[0]) < 3: break
    time.sleep(5)
print('load', sh('cat /proc/loadavg').strip())
def frozen(): return [l[-160:] for l in adb('logcat', '-d', '-b', 'events').splitlines() if 'input_focus' in l and 'Not Responding' in l][-3:]
import atexit; atexit.register(lambda: print('other apps frozen over this one:', frozen()))
adb('install', '-r', apk, check=True)
sh(f'pm clear {PKG}'); sh('settings put global window_animation_scale 0'); adb('logcat', '-c')
adb('shell', 'svc', 'wifi', 'disable'); adb('shell', 'svc', 'data', 'disable')
sh('cmd connectivity airplane-mode enable')
sh('settings put global auto_time_zone 0; settings put global auto_time 0'); sh('setprop persist.sys.timezone Europe/Madrid; service call alarm 3 s16 Europe/Madrid')

go(); want('World End', 'Someone is hurt', 'Guides', 'My plan'); shot('01-now')
tap('Someone is hurt'); want('Danger, bleeding, breathing'); shot('02-hurt')
tap('Heavy bleeding'); want('Press hard, straight on the wound'); shot('03-bleeding')
sh('input keyevent 4'); time.sleep(.7); want('Heavy bleeding'); sh('input keyevent 4'); time.sleep(.7); want('World End')
tap('Start counting from today'); want('Day 1'); shot('04-day-one')
tap('Guides'); want('Start here', 'The first ten minutes'); shot('05-guides')
tap('Search, such as burn or bleach'); time.sleep(4); type_in('snake')
if 'snake' not in seen(): type_in('snake')  # the first keyboard is slow to appear
want('Poison, fumes, bites and seizures'); shot('06-search')
tap('Tools'); want('Torch', 'SOS signal'); shot('07-tools')
tap('CPR beat'); shot('08-cpr'); tap('Start the beat')
time.sleep(4); shot('09-cpr-running'); sh('input keyevent 4'); time.sleep(1); want('Start the beat')
go('t:sos'); shot('10-sos'); tap('Start signal'); time.sleep(1); shot('11-sos-running'); want('Sending SOS'); tap('Stop'); want('Pause between')
go('t:bleach'); want('2 drops'); tap('The water is cloudy, coloured or very cold'); want('4 drops'); shot('12-bleach')
go('t:compass'); time.sleep(1.5); shot('13-compass')
go('t:sun'); want('Sunrise', 'Moon'); shot('14-sun')
go('t:position'); tap('Get my position'); time.sleep(1.5); shot('15-permission')
sh(f'pm grant {PKG} android.permission.ACCESS_FINE_LOCATION; pm grant {PKG} android.permission.ACCESS_COARSE_LOCATION')
sh('settings put secure location_mode 3; settings put secure location_providers_allowed +gps')
go('t:position'); tap('Get my position')
for _ in range(20):
    adb('emu', 'geo', 'fix', '2.17', '41.38', '30'); time.sleep(1)
    if '41.38' in seen(): break
want('41.38'); shot('16-position')
tap('Name, such as Home'); type_in('Home'); sh('input keyevent 111'); tap('Save place'); time.sleep(.5); tap('Home'); want('Point me there'); shot('17-place')
tap('Point me there'); time.sleep(1.5); shot('18-compass-to')
# Map: the emulator is put in Cranleigh
adb('emu', 'geo', 'fix', '-0.4836', '51.1411', '60')
go('t:map'); want('Find', 'Save spot', 'Zoom in'); time.sleep(1); shot('21-map')
tap('Me')
for _ in range(25):
    adb('emu', 'geo', 'fix', '-0.4836', '51.1411', '60'); time.sleep(1)
    if 'where you are' in seen(): break
want('where you are'); shot('22-map-me')
for _ in range(3): tap('Zoom out')
shot('23-map-out')
for _ in range(3): tap('Zoom out')
shot('24-map-far')
for _ in range(8): tap('Zoom in')
sh('input swipe 700 900 300 1300 400'); time.sleep(.5); want('of you'); shot('25-map-near')
tap('Save spot'); want('Saved places'); tap('Name, such as Home'); type_in('Well'); sh('input keyevent 111'); tap('Save place'); tap('Well'); want('Show on map'); tap('Show on map'); time.sleep(1); shot('26-map-place')
tap('Find'); want('Emergency hospital (A&E)  [A&E]', 'Royal Surrey', 'Pharmacy  [Ph]'); shot('27-find')
tap('Emergency hospital (A&E)  [A&E]'); want('Show them on the map'); shot('28-hospitals'); tap('Show them on the map'); time.sleep(1); shot('29-map-hospitals')
go('t:find'); tap('Street, village or place'); type_in('guildford'); want('Town'); shot('29b-search'); sh('input keyevent 111')
go('t:map')
pid = sh(f'pidof {PKG}').split()[0]; time.sleep(4)
def cpu0(): return sum(map(int, sh(f'cat /proc/{pid}/stat').rsplit(')', 1)[1].split()[11:13]))
c0 = cpu0(); time.sleep(20); print(f'IDLE with the map open for 20 s: {(cpu0()-c0)*10} ms of processor time')
c0 = cpu0()
for q in range(10): sh(f'input swipe {300 + q % 2 * 400} 1000 {700 - q % 2 * 400} {700 + q * 30} 300')
print(f'Ten map drags: {(cpu0()-c0)*10} ms of processor time')
go('g:cranleigh'); shot('29c-cranleigh')
go('t:supplies'); tap('Add an item'); tap('Rice'); type_in('Beans'); sh('input keyevent 111'); tap('2027-06'); type_in('2028-01'); sh('input keyevent 111'); tap('Save item'); want('Beans', 'Use by 2028-01'); shot('19-supplies')
go('t:rations'); shot('20-days-left')
for r in 'battery storm timelog medical people notes check-kit backup share morse torch sign'.split():
    go('t:' + r); shot('30-' + r); want('Back')
go('t:sign'); tap('Show it'); time.sleep(3); shot('31-sign-big')
sign = [n for n in nodes() if n[0] == 'NEED HELP']
size = sorted(map(int, re.findall(r'(\d+)x(\d+)', sh('wm size'))[-1]))
assert sign and 'Ready-made' not in seen(), 'sign closed itself'
print('sign', sign[0][2], 'on', size); assert sign[0][2][3] < size[0] - 40, 'sign runs off the bottom'
time.sleep(0); sh('input keyevent 4'); time.sleep(3); want('Big sign')
go('t:timelog'); tap('Tourniquet on'); want('Recorded', 'just now'); shot('32-log')
go('plan'); want('Medical card', 'Get ready'); shot('33-plan')
go('g:water-safe'); shot('34-water')
go(); tap('Screen colours: Saver. Tap to change.'); shot('40-night'); tap('Screen colours: Night. Tap to change.'); shot('41-daylight')
go('g:cpr'); shot('42-daylight-guide')
go(); tap('Screen colours: Daylight. Tap to change.')
sh('settings put system font_scale 1.6'); go(); shot('50-large-text'); go('g:start'); shot('51-large-text-guide'); sh('settings put system font_scale 1.0')
sh('settings put system accelerometer_rotation 0; settings put system user_rotation 1'); go(); time.sleep(1); shot('52-sideways'); go('t:map'); time.sleep(1); shot('53-map-sideways'); sh('settings put system user_rotation 0')

# Idle cost: with nothing being touched, the app must draw nothing and use no processor time
go('g:start'); time.sleep(3)
pid = sh(f'pidof {PKG}').split()[0]
cpu = lambda: sum(map(int, sh(f'cat /proc/{pid}/stat').rsplit(')', 1)[1].split()[11:13]))
sh(f'dumpsys gfxinfo {PKG} reset'); a = cpu(); time.sleep(20); b = cpu()
frames = re.search(r'Total frames rendered: (\d+)', sh(f'dumpsys gfxinfo {PKG}'))
print(f'IDLE on screen for 20 s: {(b-a)*10} ms of processor time, {frames.group(1) if frames else "?"} frames drawn')
sh('input keyevent 3'); time.sleep(2); a = cpu(); time.sleep(20); b = cpu()
print(f'IDLE in background for 20 s: {(b-a)*10} ms of processor time')
print('Memory:', re.findall(r'TOTAL.*', sh(f'dumpsys meminfo {PKG}'))[:1])
sv = sh(f'dumpsys activity services {PKG}'); assert 'ServiceRecord' not in sv, sv
print(sh(f'am start -W -S -n {PKG}/.MainActivity'))

# Random taps
sh(f'monkey -p {PKG} --throttle 40 --pct-syskeys 0 --pct-appswitch 0 -s 7 -v 4000 > /sdcard/monkey.txt 2>&1')
log = adb('logcat', '-d')
i = log.find('FATAL EXCEPTION')
if PKG in log[i:i+3000] and i >= 0: print(log[i-200:i+4000]); sys.exit('The app crashed.')
if f'ANR in {PKG}' in log: sys.exit('The app froze.')
print('No crash after 4000 random events.')
