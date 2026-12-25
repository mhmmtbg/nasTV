#!/usr/bin/env python3
"""Gerçek APK'yı emülatörde gezdirip ekran görüntüsü alır (telefon, tablet, TV)."""
import os, re, subprocess, sys, time, xml.etree.ElementTree as ET
PKG = 'com.mhmmtbg.nastv'; OUT = 'shots'; os.makedirs(OUT, exist_ok=True)
def sh(*a, t=60):
    try: return subprocess.run(['adb', 'shell', *a], capture_output=True, text=True, timeout=t).stdout
    except subprocess.TimeoutExpired: return ''
def shot(n):
    time.sleep(.6); raw = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout
    open(f'/tmp/s.png', 'wb').write(raw)
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', '/tmp/s.png', '-q:v', '4', f'{OUT}/{n}.jpg'])
    print('shot', n, flush=True)
KEY = dict(L=21, R=22, U=19, D=20, OK=23, B=4)
def key(s, d=.35):
    for k in s.split(): sh('input', 'keyevent', str(KEY[k])); time.sleep(d)
def dump():
    sh('uiautomator', 'dump', '/sdcard/u.xml'); x = sh('cat', '/sdcard/u.xml')
    try: return ET.fromstring(x[x.index('<?xml'):] if '<?xml' in x else x)
    except Exception: return None
def find(txt):
    r = dump()
    if r is None: return None
    for exact in (True, False):
        for n in r.iter('node'):
            v = n.get('text') or n.get('content-desc') or ''
            if (v == txt) if exact else (txt in v):
                a = list(map(int, re.findall(r'\d+', n.get('bounds'))))
                return (a[0]+a[2])//2, (a[1]+a[3])//2
def tap(txt, wait=2.0):
    p = find(txt)
    if not p: print('!! bulunamadi:', txt, flush=True); return False
    sh('input', 'tap', str(p[0]), str(p[1])); time.sleep(wait); return True
def film():
    """Filmler ızgarasında filmi görünene dek kaydırıp aç."""
    for _ in range(5):
        if find('Yıldızlararası'): return tap('Yıldızlararası', 5)
        swipe(.4)
    print('!! film yok'); return False
def swipe(dy, n=1):
    w, h = SIZE
    for _ in range(n): sh('input', 'swipe', str(w//2), str(int(h*.7)), str(w//2), str(int(h*(.7-dy))), '350'); time.sleep(.5)
def prefs(ui):
    uid = sh('stat', '-c', '%u', f'/data/data/{PKG}').strip()
    x = f'''<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name="host">10.0.2.2</string><string name="hostName">MyCloud-Home</string><string name="share">Public</string><string name="basePath">plex</string><string name="uiMode">{ui}</string></map>'''
    open('/tmp/p.xml', 'w').write(x); subprocess.run(['adb', 'push', '/tmp/p.xml', '/data/local/tmp/p.xml'], capture_output=True)
    d = f'/data/data/{PKG}/shared_prefs'
    sh(f'mkdir -p {d}; cp /data/local/tmp/p.xml {d}/settings.xml; chown -R {uid}:{uid} {d}; restorecon -R /data/data/{PKG}')
def start(): sh('am', 'force-stop', PKG); sh('am', 'start', '-W', '-n', f'{PKG}/.MainActivity'); time.sleep(4)
def display(w, h, dpi):
    global SIZE; SIZE = (w, h); sh('wm', 'size', f'{w}x{h}'); sh('wm', 'density', str(dpi)); time.sleep(3)
def wait_scan(limit=420):
    t = time.time(); lib = '/srv/nas/plex/.nastv/library.json'
    while time.time()-t < limit:
        if os.path.exists(lib):
            import json
            try:
                d = json.load(open(lib)); print('kutuphane', len(d['movies']), len(d['shows']), 'afisli', sum(1 for m in d['movies'] if m.get('poster')), flush=True)
                for m in d['movies'][:40]: print('  ', m.get('title'), m.get('year'), m.get('rating'), m.get('ratings'), 'oyuncu', len(m.get('cast') or []), 'foto', sum(1 for c in m.get('cast') or [] if c.get('profile')), 'trOzet', bool(m.get('overview')) and m.get('overview') != m.get('overviewEn'), flush=True)
                return True
            except Exception as e: print(e)
        time.sleep(5)
    print('!! tarama bitmedi'); return False
def gfx(n): 
    o = sh('dumpsys', 'gfxinfo', PKG); print(n, [l.strip() for l in o.splitlines() if re.search(r'Total frames|Janky frames:|50th|90th|95th', l)][:5], flush=True); sh('dumpsys', 'gfxinfo', PKG, 'reset')

def tab(n):
    """Sol menüden sekmeye git: odak menüye girince bulunulan sekmede (yeni açılışta Ana Sayfa) olmalı."""
    start(); time.sleep(2); key('L', .5); key('D '*n, .3); key('OK'); time.sleep(3)
def tv():
    display(1920, 1080, 320); prefs('tv'); start(); key('D', .5); key('U'); time.sleep(4); shot('tv-01-home')
    gfx('tv ac'); key('R R', .5); time.sleep(1.5); shot('tv-02-home-sag'); key('D D', .7); time.sleep(1.5); shot('tv-03-home-asagi')
    for _ in range(4): key('R R R R', .12)
    key('D', .4); key('U U U', .3); gfx('tv gezinme')
    start(); time.sleep(2); key('R R', .4); key('L L L', .4); time.sleep(.6); shot('tv-04-menu')
    tab(1); shot('tv-05-filmler'); key('D D R R', .5); shot('tv-06-filmler-alt')
    key('OK'); time.sleep(5); shot('tv-07-film'); key('D', .8); time.sleep(1); shot('tv-08-film-oyuncu'); key('D D', .8); time.sleep(1); shot('tv-09-film-alt'); key('B'); time.sleep(2); shot('tv-10-geri-odak')
    tab(2); shot('tv-11-diziler'); key('OK'); time.sleep(5); shot('tv-12-dizi'); key('D D', .8); time.sleep(1); shot('tv-13-dizi-bolum')
    key('R', .5); key('OK'); time.sleep(9); key('D'); time.sleep(.8); shot('tv-14-oynatici'); key('U', .5); key('R R R', .15); shot('tv-15-sarma'); time.sleep(2.5); key('D', .4); key('R R', .3); shot('tv-16-dugme'); key('OK'); time.sleep(1.5); shot('tv-17-panel'); key('B', .8); key('R R R OK', .3); time.sleep(1.2); shot('tv-17b-ayar')
    key('B', .6); time.sleep(22); key('B'); time.sleep(3); shot('tv-17c-diziye-donus'); key('OK'); time.sleep(4); shot('tv-17d-devam')
    tab(3); time.sleep(3); shot('tv-18-kesfet'); key('R R', .5); key('OK'); time.sleep(7); shot('tv-19-kesfet-film'); key('D', .8); time.sleep(1); shot('tv-20-kesfet-nerede')
    key('B', 2); time.sleep(1); shot('tv-20b-kesfet-donus')
    tab(5); shot('tv-21-ayarlar'); tab(0); shot('tv-23-home-devam')
    tab(1); key('D D OK', .5); time.sleep(3); key('OK'); time.sleep(8); key('D'); time.sleep(.6); shot('tv-24-film-altyazi'); key('R R R OK', .3) ; time.sleep(1.2); shot('tv-25-zamanlama')
    start(); time.sleep(3); key('D D R R', .6); time.sleep(1); shot('tv-26-home-once'); key('OK'); time.sleep(5); key('B'); time.sleep(2.5); shot('tv-27-home-donus')
def touch(tag, w, h, dpi, land=False):
    display(w, h, dpi); prefs(''); start(); time.sleep(4); shot(f'{tag}-01-home'); swipe(.55); time.sleep(1); shot(f'{tag}-02-home-alt'); swipe(.55, 2); shot(f'{tag}-03-home-son')
    tap('Filmler'); time.sleep(2); shot(f'{tag}-04-filmler'); swipe(.5, 1); gfx(tag+' filmler')
    start(); tap('Filmler'); film(); shot(f'{tag}-05-film'); swipe(.55); shot(f'{tag}-06-film-alt'); swipe(.6, 2); shot(f'{tag}-07-film-son')
    start(); tap('Diziler'); tap('Silo', 4) or tap('Dark', 4); shot(f'{tag}-08-dizi'); swipe(.5); shot(f'{tag}-09-dizi-bolum')
    start(); tap('Keşfet', 6); shot(f'{tag}-10-kesfet'); start(); tap('Ayarlar', 3); shot(f'{tag}-11-ayarlar'); start(); tap('Keşfet', 5); tap('Dune', 6); shot(f'{tag}-12-kesfet-film'); swipe(.5); shot(f'{tag}-13-kesfet-film-alt')
def play_phone():
    start(); tap('Filmler'); film()
    if tap('Oynat', 9) or tap('Devam et', 9):
        W, H = SIZE[1], SIZE[0]; sh('input', 'tap', str(W//2), str(H//2)); time.sleep(.8); shot('tel-20-oynatici'); c = lambda: sh('input', 'tap', str(W//2), str(int(H*.3)))
        p = find('Altyazı ve ses')
        if not p: time.sleep(5); c(); p = find('Altyazı ve ses')
        time.sleep(6); c(); time.sleep(.7); print('panel', p); p and sh('input', 'tap', str(p[0]), str(p[1])); time.sleep(1.5); shot('tel-21-panel'); key('B', 1); key('B', 1); key('B', 2); shot('tel-22-devam')
def light():
    sh('cmd', 'uimode', 'night', 'no'); start(); time.sleep(3); shot('tel-30-acik-home'); tap('Filmler'); shot('tel-31-acik-filmler'); sh('am', 'start', '-a', 'android.settings.APPLICATION_DETAILS_SETTINGS', '-d', f'package:{PKG}'); time.sleep(3); shot('tel-32-simge'); sh('cmd', 'uimode', 'night', 'yes')
subprocess.run(['adb', 'root'], capture_output=True); time.sleep(4); subprocess.run(['adb', 'wait-for-device'])
sh('settings', 'put', 'global', 'heads_up_notifications_enabled', '0'); sh('cmd', 'uimode', 'night', 'yes')
subprocess.run(['adb', 'logcat', '-c'])
r = subprocess.run(['adb', 'install', '-r', sys.argv[1]], capture_output=True, text=True); print(r.stdout, r.stderr)
start(); display(1080, 2340, 420); shot('tel-00-ilk'); prefs(''); start(); time.sleep(8); shot('tel-00-tarama')
wait_scan()
for f in (tv, lambda: touch('tel', 1080, 2340, 420), play_phone, light, lambda: touch('tablet', 2560, 1600, 320)):
    try: f()
    except Exception as e: print('!! hata', e, flush=True)
print(sh('dumpsys', 'meminfo', PKG)[:1800])
log = subprocess.run(['adb', 'logcat', '-d'], capture_output=True, text=True, errors='replace').stdout
open(f'{OUT}/logcat.txt', 'w').write('\n'.join(l for l in log.splitlines() if re.search(r'AndroidRuntime|nastv|FATAL|ExoPlayer|jcifs|ANR in', l))[-300000:])
crash = 'FATAL EXCEPTION' in log and PKG in log[log.index('FATAL EXCEPTION'):][:4000]
print('COKME VAR' if crash else 'cokme yok')
