#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""hunt.py'yi emulator OLMADAN (sahte adb + sanal saat) bastan sona kosturur: yazim/isim/akis hatalarini CI'dan once yakalar.

Kullanim:  python3 mock_run.py [FAZ]      (ornek: python3 mock_run.py F,P,L,S)
Gerekli: /tmp/gt/*.json ve /tmp/mockassets/*.png  ->  python3 make_scene.py --toplu /tmp/mockassets /tmp/gt 720x1280 1,2
Sahte dunya: sahne resmi ekrandir; servis calisinca (3 sn sonra) her ogenin ustune beyaz/siyah kare "simge" cizilir.
ESKI APK'da rastgele %30 baslatmada simge hic gelmez (basarisizlik yolu denensin diye).
Bu bir dogruluk testi degildir; yalniz kodun cokmeden akisi tamamladigini gosterir.
"""
import json
import os
import random
import re
import struct
import sys
import time

import numpy as np
from PIL import Image

# ---- sanal saat: sleep beklemez, saat ilerler; her sahte adb cagrisi 0.4 sn surer
VT = [1_000_000.0]
time.time = lambda: VT[0]
time.sleep = lambda s: VT.__setitem__(0, VT[0] + max(0.0, s))

os.environ.setdefault('GT_DIR', '/tmp/gt')
os.environ['FAZ'] = sys.argv[1] if len(sys.argv) > 1 else 'F,P,L,S'
os.environ.setdefault('STARTS_YENI', '6')
os.environ.setdefault('STARTS_ESKI', '4')
os.environ.setdefault('UZUN_PENCERE', '4')
os.environ.setdefault('UZUN_PENCERE_SN', '20')
os.environ.setdefault('BOYUT', '720x1280')
os.environ['APK_YENI_DIAG'] = '/tmp/yok.apk'

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import emutest as E  # noqa: E402

ASSETS = os.environ.get('MOCK_ASSETS', '/tmp/mockassets')
RND = random.Random(7)
ST = {'scene': None, 'service': False, 'main': False, 'since': 0.0, 'apk': '', 'nav': 2, 'kesik': False,
      'size': (720, 1280), 'dens': 320, 'imm': True, 'ticks': 0, 'fail': False, 'noise': False}
IMGS = {}


def scene_img(name):
    if name not in IMGS:
        p = os.path.join(ASSETS, name + '.png')
        IMGS[name] = np.asarray(Image.open(p).convert('RGB')).copy() if os.path.exists(p) else None
    return IMGS[name]


def frame():
    w, h = ST['size']
    n = ST['scene']
    base = scene_img(n) if n else None
    if base is None or base.shape[:2] != (h, w):
        f = np.full((h, w, 3), 0x30, np.uint8)
        f[int(h * 0.4):int(h * 0.5), 100:300] = (200, 60, 60)
        base = f
    f = base.copy()
    if ST['noise']:
        f = np.clip(f.astype(int) - int(2 + 2 * np.sin(time.time())), 0, 255).astype(np.uint8)
    if ST['service'] and time.time() - ST['since'] > 3.0 and not ST['fail']:
        try:
            gt = json.load(open(os.path.join(os.environ['GT_DIR'], n + '.json')))
            for o in gt['ogeler']:
                if not o['tarama']:
                    continue
                r = int(0.35 * o['r'])
                x0, x1, y0, y1 = int(o['cx'] - r), int(o['cx'] + r), int(o['cy'] - r), int(o['cy'] + r)
                f[max(0, y0):y1, max(0, x0):x1] = (255, 255, 255)
                f[max(0, y0 + 2):y1 - 2, max(0, x0 + 2):x1 - 2] = (0, 0, 0)
        except Exception:  # noqa
            pass
    if ST['service']:
        f[int(h * 0.2):int(h * 0.2) + 100, 14:300] = (20, 20, 20)     # yuzen dugme
    return f


def fake_run(cmd, timeout=60, binary=False):
    time.sleep(0.4)
    c = [str(x) for x in cmd]
    j = ' '.join(c)
    out = ''
    if c[:3] == ['adb', 'exec-out', 'screencap']:
        f = frame()
        h, w = f.shape[:2]
        data = struct.pack('<4I', w, h, 1, 0) + np.dstack([f, np.full((h, w, 1), 255, np.uint8)]).tobytes()
        return 0, data, ''
    if c[:3] == ['adb', 'exec-out', 'cat']:
        if ST['main'] and not ST['service']:
            out = ('<?xml version="1.0"?><hierarchy><node text="2. Başlat" resource-id="" class="android.widget.Button" '
                   'package="com.renkayirt.oyun" clickable="true" bounds="[100,500][600,600]"/></hierarchy>')
        else:
            out = '<?xml version="1.0"?><hierarchy></hierarchy>'
    elif 'wm size' in j:
        out = 'Physical size: %dx%d' % ST['size'] if 'wm size' == ' '.join(c[2:]) else ''
    elif 'wm density' in j:
        out = 'Physical density: %d' % ST['dens'] if ' '.join(c[2:]) == 'wm density' else ''
    elif 'getprop sys.boot_completed' in j:
        out = '1'
    elif 'navigation_mode' in j:
        out = str(ST['nav'])
    elif 'am start -n com.renkayirt.sahne' in j:
        m = re.search(r'--es resim (\S+)\.png', j)
        ST['scene'] = m.group(1) if m else None
        ST['imm'] = 'navgizle false' not in j
        ST['noise'] = 'gurultu true' in j
    elif 'am start -n com.renkayirt.oyun/.MainActivity' in j:
        ST['main'] = True
    elif 'input tap' in j:
        if ST['main'] and not ST['service']:
            ST['service'] = True
            ST['since'] = time.time()
            ST['fail'] = ST['apk'].endswith('eski.apk') and RND.random() < 0.3
    elif 'force-stop' in j:
        ST['service'] = False
        ST['main'] = False
    elif c[:2] == ['adb', 'uninstall']:
        ST['service'] = False
    elif c[:2] == ['adb', 'install']:
        ST['apk'] = c[-1]
        out = 'Success'
    elif 'dumpsys activity services' in j:
        out = 'ServiceRecord{x u0 com.renkayirt.oyun/.CaptureService}' if ST['service'] else ''
    elif 'pidof' in j:
        out = '1234' if ST['service'] else ''
    elif 'cat /proc/1234/stat' in j:
        ST['ticks'] += 7
        out = '1234 (oyun) S ' + ' '.join(['0'] * 11 + [str(ST['ticks']), '3'] + ['0'] * 10)
    elif 'dumpsys meminfo' in j:
        out = '       TOTAL PSS:   104857    TOTAL RSS: 200000'
    elif 'dumpsys battery' in j:
        out = '  temperature: 301'
    elif 'logcat' in j and 'SAHNE:I' in j:
        if ST['scene'] and ST['imm']:
            out = 'I/SAHNE( 1): yer x=0 y=0 w=%d h=%d ekran=%dx%d resim=%dx%d' % (ST['size'] + ST['size'] + ST['size'])
        elif ST['scene']:
            w, h = ST['size']
            out = 'I/SAHNE( 1): yer x=0 y=48 w=%d h=%d ekran=%dx%d resim=%dx%d' % (w, h - 144, w, h, w, h)
    elif 'cmd overlay enable' in j and 'navbar.threebutton' in j:
        ST['nav'] = 0
    elif 'cmd overlay enable' in j and 'navbar.gestural' in j:
        ST['nav'] = 2
    elif 'wm size' in j and len(c) > 3:
        pass
    return 0, (out.encode() if binary else out), ''


E.run = fake_run
_orig_sh = E.sh


def sh_patch(cmd, timeout=60):
    m = re.match(r'wm size (\d+)x(\d+)', cmd)
    if m:
        ST['size'] = (int(m.group(1)), int(m.group(2)))
        return ''
    m = re.match(r'wm density (\d+)', cmd)
    if m:
        ST['dens'] = int(m.group(1))
        return ''
    return _orig_sh(cmd, timeout)


E.sh = sh_patch
import hunt  # noqa: E402

hunt.sh = sh_patch
hunt.adb = E.adb
hunt.E.DEADLINE = E.T0 + 10 * 3600
if __name__ == '__main__':
    t0 = time.time()
    hunt.main()
    print('MOCK TAMAM, sanal sure %.0f sn' % (time.time() - t0))
