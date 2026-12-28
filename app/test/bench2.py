import time
src = open('app/test/bench.py').read().split("JOBS = [")[0].replace('"""Compares', 'r"""Compares'); exec(src)
sh('settings put global hide_error_dialogs 1; settings put global window_animation_scale 0'); sh('svc wifi disable'); sh('svc data disable')
time.sleep(100); sh('pm disable-user --user 0 com.google.android.apps.nexuslauncher'); time.sleep(10)
def moved():  # proof that touches arrive: the text under the map changes
    sh('uiautomator dump /sdcard/w.xml'); return re.search(r'Middle: [-\d., ]+', sh('cat /sdcard/w.xml')).group(0)
def one_way(n, dx, dy):
    start('t:map'); time.sleep(4); m = moved(); a = cpu()
    for i in range(n): s = 1 if i % 2 else -1; sh(f'input swipe {540 - s * dx // 2} {900 - s * dy // 2} {540 + s * dx // 2} {900 + s * dy // 2} 400')
    sh(f'input swipe 700 900 500 800 400'); time.sleep(1); c = cpu() - a; return c if moved() != m else 'NO TOUCH'
R = {}
for rnd in range(3):
    for apk in ('app/test/old.apk', 'release/WorldEnd.apk'):
        adb('uninstall', PKG); adb('install', apk); sh(f'cmd package compile -m verify -f {PKG}'); start(); time.sleep(5)
        for name, f in (('start x5', lambda: sum((start(), time.sleep(2.5), cpu())[2] for _ in range(5))), ('open map x3', lambda: sum((start('t:map'), time.sleep(3.5), cpu())[2] for _ in range(3))),
                        ('13 small moves', lambda: one_way(12, 150, 150)), ('13 big moves', lambda: one_way(12, 700, 500)), ('notes', notes), ('pages', pages), ('now page 3 min', after(None, 180))):
            R.setdefault(name, {}).setdefault(apk[:3], []).append(f())
        print(rnd, apk, {k: v.get(apk[:3]) for k, v in R.items()}, flush=True)
