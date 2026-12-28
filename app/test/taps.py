import subprocess, sys, time, io, re
from PIL import Image
apk = sys.argv[1]; PKG = 'org.worldend.app'
def adb(*a): return subprocess.run(['adb', *a], capture_output=True, timeout=120).stdout
def sh(c): return adb('shell', c).decode(errors='replace')
adb('install', '-r', apk); sh('settings put global window_animation_scale 0'); sh('svc wifi disable'); sh('svc data disable')
sh(f'am start -W -n {PKG}/.MainActivity'); time.sleep(6)
def tab():
    im = Image.open(io.BytesIO(adb('exec-out', 'screencap', '-p'))).convert('RGB'); w, h = im.size
    for y in range(int(h * .8), h - 60):
        lit = [im.getpixel((int(w * (i + .5) / 4), y))[0] > 200 for i in range(4)]
        if sum(lit) == 1 and all(im.getpixel((int(w * (lit.index(True) + f) / 4), y))[0] > 200 for f in (.1, .3, .7, .9)): return lit.index(True), y, w
    return None, 0, w
_, y, w = tab(); print('bar at', y)
def go(i): sh(f'input tap {int(w*(i+.5)/4)} {y+60}')
for name, before in (('plain taps', None), ('taps right after uiautomator', 'uiautomator dump /sdcard/w.xml')):
    lost, n = 0, 150 if before is None else 60
    for k in range(n):
        want = 1 + k % 3 if k % 2 else 0
        if before: sh(before)
        go(want); time.sleep(.6)
        got = tab()[0]
        if got != want:
            lost += 1; print(' lost', k, 'wanted', want, 'got', got, sh('date +%T').strip())
            print('\n'.join(l for l in adb('logcat', '-d', '-t', '150').decode(errors='replace').splitlines() if re.search('InputDispatcher|Accessib|InputManager|InputFilter', l))[-900:])
    print(f'{name}: {lost} lost of {n}', flush=True)
