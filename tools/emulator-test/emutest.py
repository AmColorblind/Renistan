#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""RenkAyirt emulator testi (CI'da calisir). Urun APK'sina kod eklenmez.

Bir Android emulatorunde eski ve yeni APK'yi ayni sahnede dener:
  temiz sabit sahne, gurultulu (canli) sabit sahne, hareketli top, sahne degisimi.
Olcum:
  - ekran goruntusu serisinden simge haritasi (sahne ile fark): titreme, simge sayisi, sahne degisimi sonrasi oturma suresi,
  - urunun kendi olcum yazisi (tarama/sn, kare/sn, titreme D/T): her ~1.3 sn'de kirpilip OCR ile okunur ve ortalanir,
  - islem CPU suresi (/proc/<pid>/stat).
Sonuclar yazi olarak gunluge basilir (CI artefaktlari indirilemiyor); ekran goruntuleri kucultulup
base64 'IMG:' satirlari olarak yazilir.

Yerel deneme (adb olmadan, yalniz analiz kodu):  python3 emutest.py --selftest
"""
import base64
import io
import os
import random
import re
import shutil
import statistics
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET

import numpy as np
from PIL import Image, ImageOps

PKG = 'com.renkayirt.oyun'
SAHNE = 'com.renkayirt.sahne'
APKS = [('ESKI', os.environ.get('APK_ESKI', '/tmp/apks/eski.apk')),
        ('YENI', os.environ.get('APK_YENI', '/tmp/apks/yeni.apk'))]
SAHNE_APK = os.environ.get('APK_SAHNE', '/tmp/apks/sahne.apk')
CELL = 12          # piksel: simge haritasi hucre boyu
CELL_MIN_PX = 6    # bir hucre "dolu" sayilmak icin sahneden farkli piksel sayisi
DIFF_TH = 40       # sahne ile kanal farki esigi (sahnedeki parlak serit +30 ekler: sayilmasin)
REPEAT = int(os.environ.get("REPEAT", "2"))   # eski/yeni sirasi kac tur tekrarlansin (ABBA)
STARTS = int(os.environ.get("STARTS", "3"))   # her surum icin kac soguk baslatma denemesi
T0 = time.time()
DEADLINE = T0 + 48 * 60


def log(*a):
    print(*a, flush=True)


def run(cmd, timeout=60, binary=False):
    try:
        r = subprocess.run(cmd, capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        return 124, (b'' if binary else ''), 'zaman asimi'
    except Exception as e:  # noqa
        return 125, (b'' if binary else ''), str(e)
    out = r.stdout if binary else r.stdout.decode('utf-8', 'replace')
    return r.returncode, out, r.stderr.decode('utf-8', 'replace')


def adb(*args, timeout=60):
    rc, out, err = run(['adb'] + [str(a) for a in args], timeout)
    s = out.strip()
    if rc != 0 and err.strip():
        s += '\n[hata] ' + err.strip()
    return s


def sh(cmd, timeout=60):
    return adb('shell', cmd, timeout=timeout)


# ---------------------------------------------------------------- ekran goruntusu

def grab():
    """Ham ekran goruntusu (H, W, 3) uint8; olmazsa None."""
    rc, d, _ = run(['adb', 'exec-out', 'screencap'], timeout=40, binary=True)
    if rc != 0 or len(d) < 64:
        return None
    w = int.from_bytes(d[0:4], 'little')
    h = int.from_bytes(d[4:8], 'little')
    n = w * h * 4
    if not (100 < w < 6000 and 100 < h < 10000) or not (8 <= len(d) - n <= 64):
        return None
    a = np.frombuffer(d, dtype=np.uint8, count=n, offset=len(d) - n).reshape(h, w, 4)
    return a[:, :, :3].copy()


def grab_png():
    rc, d, _ = run(['adb', 'exec-out', 'screencap', '-p'], timeout=40, binary=True)
    if rc != 0 or len(d) < 100:
        return None
    try:
        return Image.open(io.BytesIO(d)).convert('RGB')
    except Exception:  # noqa
        return None


def emit_image(name, img, scale=3):
    """Kucuk JPEG'i base64 satirlari olarak gunluge yazar (sonra burada geri cozulup gorulur)."""
    if img is None:
        log('IMG-YOK %s' % name)
        return
    if isinstance(img, np.ndarray):
        img = Image.fromarray(img)
    w, h = img.size
    img = img.convert('RGB').resize((max(1, w // scale), max(1, h // scale)))
    buf = io.BytesIO()
    img.save(buf, 'JPEG', quality=60)
    b = base64.b64encode(buf.getvalue()).decode()
    log('IMG-BASLA %s %dx%d %d' % (name, img.size[0], img.size[1], len(b)))
    for i in range(0, len(b), 400):
        log('IMG:%s:%s' % (name, b[i:i + 400]))
    log('IMG-BITTI %s' % name)


def emit_crop(name, frame, rect, up=2):
    """Ekran goruntusunden bir dikdortgeni (olcum yazisi) buyutup PNG olarak gunluge yazar."""
    if frame is None:
        log('IMG-YOK %s' % name)
        return
    x0, y0, x1, y1 = rect
    img = Image.fromarray(frame[y0:y1, x0:x1]).resize(((x1 - x0) * up, (y1 - y0) * up), Image.NEAREST)
    buf = io.BytesIO()
    img.save(buf, 'PNG', optimize=True)
    b = base64.b64encode(buf.getvalue()).decode()
    log('IMG-BASLA %s %dx%d %d PNG' % (name, img.size[0], img.size[1], len(b)))
    for i in range(0, len(b), 400):
        log('IMG:%s:%s' % (name, b[i:i + 400]))
    log('IMG-BITTI %s' % name)


# ---------------------------------------------------------------- simge haritasi

def cellmap(frame, base, mask):
    """Sahne (base) ile fark: simge dolu hucre haritasi. mask = (x0, y0, x1, y1) yuzen dugme bolgesi (sayilmaz)."""
    diff = np.abs(frame.astype(np.int16) - base.astype(np.int16)).max(axis=2) > DIFF_TH
    x0, y0, x1, y1 = mask
    diff[y0:y1, x0:x1] = False
    h, w = diff.shape
    ch, cw = h // CELL, w // CELL
    d = diff[:ch * CELL, :cw * CELL].reshape(ch, CELL, cw, CELL).sum(axis=(1, 3))
    return d >= CELL_MIN_PX


def nblobs(m):
    try:
        from scipy import ndimage
        return int(ndimage.label(m, structure=np.ones((3, 3)))[1])
    except Exception:  # noqa
        pass
    h, w = m.shape
    seen = np.zeros(m.shape, dtype=bool)
    n = 0
    for y in range(h):
        for x in range(w):
            if m[y, x] and not seen[y, x]:
                n += 1
                seen[y, x] = True
                stack = [(y, x)]
                while stack:
                    cy, cx = stack.pop()
                    for dy in (-1, 0, 1):
                        for dx in (-1, 0, 1):
                            ny, nx = cy + dy, cx + dx
                            if 0 <= ny < h and 0 <= nx < w and m[ny, nx] and not seen[ny, nx]:
                                seen[ny, nx] = True
                                stack.append((ny, nx))
    return n


def summarize(maps):
    n = len(maps)
    if n == 0:
        return {}
    cells = [int(m.sum()) for m in maps]
    blobs = [nblobs(m) for m in maps]
    tg = [int((maps[i] ^ maps[i - 1]).sum()) for i in range(1, n)]
    return {
        'kare': n,
        'simge_hucre': '%d-%d' % (min(cells), max(cells)),
        'simge_blob': '%d-%d' % (min(blobs), max(blobs)),
        'degisen_cift': '%d/%d' % (sum(1 for t in tg if t > 0), len(tg)),
        'degisim_toplam': sum(tg),
        'degisim_max': max(tg) if tg else 0,
        'farkli_harita': len(set(m.tobytes() for m in maps)),
    }


def settle_time(post, tswap, tol_frac=0.03, tol_min=3):
    """post = [(zaman, harita)] sahne degisiminden sonra. Son haritaya yaklasip orada kalma suresi (sn)."""
    if len(post) < 3:
        return None, None
    final = post[-1][1]
    tol = max(tol_min, int(tol_frac * int(final.sum())))
    d = [int((m ^ final).sum()) for _, m in post]
    k = len(d) - 1
    while k > 0 and d[k - 1] <= tol:
        k -= 1
    return round(post[k][0] - tswap, 1), k


# ---------------------------------------------------------------- uiautomator

def ui_dump(retries=4):
    for _ in range(retries):
        sh('rm -f /sdcard/w.xml')
        sh('uiautomator dump /sdcard/w.xml', timeout=40)
        rc, xml, _ = run(['adb', 'exec-out', 'cat', '/sdcard/w.xml'])
        if '<hierarchy' in xml:
            return xml
        time.sleep(1.0)
    return ''


def parse_nodes(xml):
    out = []
    try:
        root = ET.fromstring(xml)
    except Exception:  # noqa
        return out
    for n in root.iter('node'):
        b = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.get('bounds', ''))
        if not b:
            continue
        out.append({
            'text': n.get('text', ''), 'desc': n.get('content-desc', ''), 'rid': n.get('resource-id', ''),
            'cls': n.get('class', ''), 'pkg': n.get('package', ''), 'clickable': n.get('clickable') == 'true',
            'bounds': tuple(int(v) for v in b.groups()),
        })
    return out


def center(nd):
    x1, y1, x2, y2 = nd['bounds']
    return (x1 + x2) // 2, (y1 + y2) // 2


def tap(x, y):
    sh('input tap %d %d' % (x, y))


def label_of(n):
    return (n['text'] or n['desc']).strip()


START_WORDS = ('start now', 'start', 'share screen', 'share', 'allow', 'next', 'continue', 'accept')


def pick_dialog_action(ns):
    """Sistem ekran yakalama penceresinde ne yapilacagi: ('tap', node) ya da None."""
    sysn = [n for n in ns if n['pkg'] == 'com.android.systemui']
    if not sysn:
        return None
    spinner = [n for n in sysn if 'spinner' in n['rid'].lower() or n['cls'].endswith('Spinner')]
    sp_ids = set(id(s) for s in spinner)
    # acik listede "tum ekran" secenegi
    for n in sysn:
        if id(n) not in sp_ids and 'entire screen' in label_of(n).lower() and 'share' in label_of(n).lower():
            return ('tap', n)
    # secili olan "tek uygulama" ise listeyi ac
    if spinner and 'one app' in label_of(spinner[0]).lower():
        return ('tap', spinner[0])
    for word in START_WORDS:
        for n in sysn:
            if label_of(n).lower() == word and (n['clickable'] or n['cls'].endswith('Button')):
                return ('tap', n)
    return None


def service_up():
    out = sh('dumpsys activity services %s' % PKG)
    return 'ServiceRecord' in out and 'CaptureService' in out


def start_capture(disp):
    """MainActivity'de '2. Baslat' dugmesine, sonra sistem onay penceresine dokun. True: servis calisiyor."""
    w, h, _ = disp
    sh('am start -n %s/.MainActivity' % PKG)
    time.sleep(3)
    taps_main = 0
    swiped = False
    for i in range(26):
        if time.time() > DEADLINE:
            return False
        if service_up():
            log('  servis calisiyor (adim %d)' % i)
            return True
        ns = parse_nodes(ui_dump())
        shown = ['%s:%s' % (n['pkg'].split('.')[-1], label_of(n)[:34]) for n in ns if label_of(n)]
        log('  [ui %d] %s' % (i, ' | '.join(shown[:16])))
        # a) bildirim izni
        allow = [n for n in ns if n['rid'].endswith('permission_allow_button')
                 or n['rid'].endswith('permission_allow_foreground_only_button')]
        if allow:
            tap(*center(allow[0]))
            time.sleep(1.5)
            continue
        # b) sistem uyarisi (ANR vb.)
        anr = [n for n in ns if n['pkg'] == 'android' and label_of(n).lower() in ('wait', 'close app', 'ok')]
        if anr:
            pref = [n for n in anr if label_of(n).lower() == 'wait'] or anr
            tap(*center(pref[0]))
            time.sleep(1.5)
            continue
        # c) ekran yakalama onay penceresi
        act = pick_dialog_action(ns)
        if act:
            log('  dialog: dokun -> %r' % label_of(act[1]))
            tap(*center(act[1]))
            time.sleep(2.0)
            continue
        # d) uygulamanin kendi ekrani
        # '2. Baslat' (Turkce) ya da '2. Start' (Ingilizce: emulator dili; ayar dil=1 yazilamadiysa)
        mb = [n for n in ns if n['pkg'] == PKG and (n['text'].startswith('2. Ba') or n['text'].startswith('2. Start'))]
        if mb and taps_main < 4:
            log('  "2. Baslat" dugmesine dokun (%d)' % (taps_main + 1))
            tap(*center(mb[0]))
            taps_main += 1
            time.sleep(2.5)
            continue
        if not mb and not swiped and any(n['pkg'] == PKG for n in ns):
            sh('input swipe %d %d %d %d 300' % (w // 2, int(h * 0.75), w // 2, int(h * 0.35)))
            swiped = True
        time.sleep(1.5)
    return service_up()


# ---------------------------------------------------------------- sahne / olcum

def scene(v=1, noise=False, move=False):
    sh('am start -n %s/.SahneActivity --ei varyant %d --ez gurultu %s --ez hareket %s'
       % (SAHNE, v, str(noise).lower(), str(move).lower()))


def display_info():
    s = sh('wm size')
    m = re.findall(r'(\d+)x(\d+)', s)
    w, h = (int(m[-1][0]), int(m[-1][1])) if m else (1080, 1920)
    d = re.findall(r'(\d+)', sh('wm density'))
    return w, h, (int(d[-1]) if d else 420)


def hud_mask(disp):
    """Yuzen dugme penceresi (urunde: x=%2 genislik, y=%20 yukseklik, boy 52dp; olcum yazisi acikken genislik
    4.6 kat = 2.8 kat ilk kutu + 1.8 kat '1 dk once' yan kutusu; ilk kutu / OCR kirpimi hud_boxes'ta 2.8 kat kalir)."""
    w, h, dens = disp
    size = round(52 * dens / 160.0)
    x0, y0 = round(w * 0.02), round(h * 0.20)
    m = 24
    return max(0, x0 - m), max(0, y0 - m), min(w, x0 + round(size * 4.6) + m), min(h, y0 + size + m)


def pid_of(pkg):
    out = adb('shell', 'pidof', pkg).split()
    return out[0] if out and out[0].isdigit() else None


def ticks(pid):
    if not pid:
        return None
    s = sh('cat /proc/%s/stat' % pid)
    try:
        rest = s[s.rindex(')') + 2:].split()
        return int(rest[11]) + int(rest[12])
    except Exception:  # noqa
        return None


# ---------------------------------------------------------------- olcum yazisi (HUD) okuma

def hud_boxes(disp):
    """Urunun yuzen dugmesi: x=%2 genislik, y=%20 yukseklik, boy 52dp, olcum yazisi acikken genislik 2.8 kat."""
    w, h, dens = disp
    size = round(52 * dens / 160.0)
    x0, y0 = round(w * 0.02), round(h * 0.20)
    text = (x0 + size + 3, y0 + 3, min(w, x0 + round(size * 2.8) - 2), y0 + size - 3)
    return text


def _digits(t):
    return int(t.replace('O', '0').replace('o', '0').replace('I', '1').replace('l', '1'))


def parse_hud(t):
    t = t.replace('\n', ' ')
    out = {}
    m = re.search(r'(\d+(?:\.\d+)?)\s*ms', t)
    if m:
        out['ms'] = float(m.group(1))
    m = re.search(r'(\d+(?:\.\d+)?)\s*tarama\s*/\s*sn', t)
    if m:
        out['tsn'] = float(m.group(1))
    m = re.search(r'(\d+)\s*kare\s*/\s*sn', t)
    if m:
        out['ksn'] = int(m.group(1))
    m = re.search(r'(\d+)\s*MB', t)  # kare/sn satirinin sonundaki uygulama bellegi (PSS); yoksa eski surum
    if m:
        out['mb'] = int(m.group(1))
    # Eski yazi: "titreme D<n> T<n>" (toplam). 9aa98b7'den beri: "titreme/dk D<n> T<n>" (son 60 saniye).
    m = re.search(r'titreme\s*(/\s*dk)?\s*D\s*([0-9OoIl]+)\s*T\s*([0-9OoIl]+)', t)
    if m:
        out['D'], out['T'] = _digits(m.group(2)), _digits(m.group(3))
        if m.group(1):
            out['dk'] = True
    return out if ('tsn' in out or 'ksn' in out) else None


def ocr_crops(crops):
    """Kirpilmis olcum yazilarini (ndarray) tesseract ile okur; yoksa bos liste."""
    if not crops or not shutil.which('tesseract'):
        return []
    texts = []
    tmp = '/tmp/hud_ocr.png'
    for c in crops:
        g = ImageOps.invert(Image.fromarray(c).convert('L'))
        g = g.resize((g.width * 3, g.height * 3), Image.BICUBIC)
        g = ImageOps.expand(g, border=20, fill=255)
        g.save(tmp)
        rc, out, _ = run(['tesseract', tmp, 'stdout', '--psm', '6'], timeout=30)
        texts.append(out if rc == 0 else '')
    return texts


def hud_summary(texts):
    rows = [r for r in (parse_hud(t) for t in texts) if r]
    out = {'hud_ornek': '%d/%d' % (len(rows), len(texts))}

    def col(k):
        return [r[k] for r in rows if k in r]

    for k, name, nd in (('tsn', 'tarama_sn', 2), ('ksn', 'kare_sn', 1), ('ms', 'tarama_ms', 1)):
        v = col(k)
        out[name] = round(sum(v) / len(v), nd) if v else None
    prod = [r['tsn'] * r['ms'] / 10.0 for r in rows if 'tsn' in r and 'ms' in r]
    out['tarama_yuku_cekirdek_yuzde'] = round(sum(prod) / len(prod), 1) if prod else None
    d, t = col('D'), col('T')
    if rows and any(r.get('dk') for r in rows):
        # dakika sayaci (son 60 sn): fark anlamsiz; son okunan deger = o dakikadaki olay sayisi
        out['D_artis'] = None
        out['T_artis'] = None
        out['D_dk'] = d[-1] if d else None
        out['T_dk'] = t[-1] if t else None
    else:
        out['D_artis'] = (d[-1] - d[0]) if d else None
        out['T_artis'] = (t[-1] - t[0]) if t else None
    return out


def emit_montage(name, crops, cols=2):
    """Birkac olcum yazisi kirpimini tek resimde alt alta dizip gunluge yazar (OCR'i gozle dogrulamak icin)."""
    crops = crops[:8]
    if not crops:
        return
    ch, cw = crops[0].shape[:2]
    rows = (len(crops) + cols - 1) // cols
    img = np.zeros((rows * ch, cols * cw, 3), np.uint8)
    for i, c in enumerate(crops):
        r, k = divmod(i, cols)
        img[r * ch:(r + 1) * ch, k * cw:(k + 1) * cw] = c
    emit_crop(name, img, (0, 0, img.shape[1], img.shape[0]), up=1)


# ---------------------------------------------------------------- olcum evreleri

def observe(label, base, mask, tbox, args, settle=8, secs=30, hud_every=1.3):
    """Sahneyi kurar, 'settle' sn bekler, 'secs' sn boyunca ekran goruntusu + olcum yazisi + CPU toplar."""
    scene(*args)
    time.sleep(settle)
    pid = pid_of(PKG)
    t0, tm0 = ticks(pid), time.time()
    maps, crops = [], []
    last_hud = 0.0
    x0, y0, x1, y1 = tbox
    while time.time() - tm0 < secs:
        f = grab()
        if f is None:
            time.sleep(0.3)
            continue
        maps.append(cellmap(f, base, mask))
        if time.time() - last_hud >= hud_every:
            last_hud = time.time()
            crops.append(f[y0:y1, x0:x1].copy())
    el = time.time() - tm0
    t1 = ticks(pid)
    res = summarize(maps)
    res['sure_sn'] = round(el, 1)
    res['cpu_yuzde'] = round((t1 - t0) / 100.0 / el * 100.0, 1) if (t0 is not None and t1 is not None and el > 0) else None
    texts = ocr_crops(crops)
    res.update(hud_summary(texts))
    log('SONUC %s: %s' % (label, ' '.join('%s=%s' % kv for kv in res.items())))
    for i, t in enumerate(texts[:3]):
        log('  OCR[%d] %r' % (i, t.strip().replace('\n', ' | ')))
    emit_montage('hud-' + label.replace(' ', '_'), crops)
    return res


def swap_test(label, B, mask, tbox, n=5, win=6.0):
    """Sahneyi n kez degistirir (1<->2); her seferinde simge haritasinin son haline oturma suresini olcer."""
    rnd = random.Random(1234)
    scene(1)
    time.sleep(8)
    cur = 1
    settles, churns, nframes = [], [], []
    hud_first = None
    x0, y0, x1, y1 = tbox
    f0 = grab()
    crops = [f0[y0:y1, x0:x1].copy()] if f0 is not None else []
    for i in range(n):
        tgt = 2 if cur == 1 else 1
        time.sleep(rnd.uniform(0.0, 0.4))   # ornekleme evresi rastgele olsun (ortalamada yanlilik olmasin)
        scene(tgt)
        tswap = time.time()
        frames = []
        while time.time() - tswap < win:
            f = grab()
            if f is not None:
                frames.append((time.time(), cellmap(f, B[tgt], mask)))
        st, k = settle_time(frames, tswap)
        settles.append(st)
        nframes.append(len(frames))
        churns.append(sum(int((frames[j][1] ^ frames[j - 1][1]).sum()) for j in range(1, len(frames))))
        cur = tgt
    f1 = grab()
    if f1 is not None:
        crops.append(f1[y0:y1, x0:x1].copy())
    ok = [s for s in settles if s is not None]
    res = {
        'oturma_sn_liste': settles,
        'oturma_sn_medyan': round(statistics.median(ok), 2) if ok else None,
        'oturma_sn_ort': round(sum(ok) / len(ok), 2) if ok else None,
        'oturma_sn_en_kotu': max(ok) if ok else None,
        'kare_ort': round(sum(nframes) / len(nframes), 1),
        'degisim_ort': round(sum(churns) / len(churns), 1),
    }
    texts = ocr_crops(crops)
    h = hud_summary(texts)
    res['D_artis'], res['T_artis'] = h.get('D_artis'), h.get('T_artis')
    log('SONUC %s: %s' % (label, ' '.join('%s=%s' % kv for kv in res.items())))
    return res


def overlay_info():
    out = sh('dumpsys window windows')
    lines = [l.strip() for l in out.splitlines() if PKG in l and 'Window{' in l]
    log('  uygulamanin pencereleri: %d' % len(lines))
    for l in lines[:6]:
        log('    ' + l[:150])


def crash_log(label):
    out = adb('logcat', '-d', '-b', 'crash', '-t', '80')
    out = '\n'.join(l for l in out.splitlines() if l.strip() and 'beginning of' not in l)
    log('--- %s: cokme gunlugu: %s' % (label, 'YOK' if not out else ''))
    if out:
        log(out[:3000])
    lc = adb('logcat', '-d', '-t', '400')
    hits = [l for l in lc.splitlines() if PKG in l and (' E ' in l or ' W ' in l)]
    if hits:
        log('--- %s: uygulama uyari/hatalari (son 15):' % label)
        for l in hits[-15:]:
            log('    ' + l[:200])


def ilk_ayar(pkg=None):
    """Kurulumdan hemen sonra: Turkce arayuz (emulator dili Ingilizce olabilir; dokunuslar Turkce metin arar), olcum
    yazisi acik (8 Aralik'tan beri varsayilan kapali; hiz ve titreme o yazidan okunur) ve ilk acilis tanitimi gosterilmis
    sayilir (10 Aralik'tan beri ilk acilista tam ekran tanitim cikar; dugmeleri kapatirdi)."""
    import tempfile
    pkg = pkg or PKG
    xml = ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n"
           "    <int name=\"dil\" value=\"1\" />\n    <boolean name=\"olcum\" value=\"true\" />\n"
           "    <boolean name=\"rehber\" value=\"true\" />\n</map>\n")
    fd, yol = tempfile.mkstemp(suffix='.xml')
    with os.fdopen(fd, 'w') as f:
        f.write(xml)
    adb('push', yol, '/data/local/tmp/ayar_ilk.xml')
    sh('chmod 644 /data/local/tmp/ayar_ilk.xml')
    sh('run-as %s mkdir -p shared_prefs' % pkg)
    sh('run-as %s cp /data/local/tmp/ayar_ilk.xml shared_prefs/ayar.xml' % pkg)
    log('  ilk ayar: %s' % sh('run-as %s cat shared_prefs/ayar.xml' % pkg).strip().replace('\n', ' ')[:200])


def cold_start(label, apk, disp):
    """Eski kurulumu siler, APK'yi kurar, izinleri verir, sahneyi acar, yakalamayi baslatir. True: servis calisiyor."""
    adb('uninstall', PKG)
    log(adb('install', '-r', apk, timeout=180))
    ilk_ayar()
    sh('pm grant %s android.permission.POST_NOTIFICATIONS' % PKG)
    sh('appops set %s SYSTEM_ALERT_WINDOW allow' % PKG)
    sh('appops set %s PROJECT_MEDIA allow' % PKG)   # varsa onay penceresini atlatir; yoksa pencere dokunusla gecilir
    adb('logcat', '-c')
    scene(1)
    time.sleep(2.5)
    ok = start_capture(disp)
    log('baslatma: %s' % ('TAMAM' if ok else 'BASARISIZ'))
    return ok


def test_variant(label, apk, B1, B2, disp, mask, tbox):
    log('\n##### %s (%s) #####' % (label, apk))
    res = {}
    if not os.path.exists(apk):
        log('APK yok')
        return res
    ok = cold_start(label, apk, disp)
    res['baslatma'] = ok
    if not ok:
        emit_image('%s-basarisiz' % label, grab_png())
        crash_log(label)
        return res
    time.sleep(2)
    scene(1)
    time.sleep(5)
    overlay_info()
    emit_image('%s-ilk' % label, grab_png())
    res['temiz'] = observe('%s temiz-sabit' % label, B1, mask, tbox, (1, False, False), settle=8, secs=22)
    emit_image('%s-temiz' % label, grab_png())
    res['gurultulu'] = observe('%s gurultulu-sabit' % label, B1, mask, tbox, (1, True, False), settle=6, secs=26)
    emit_image('%s-gurultulu' % label, grab_png())
    res['hareket'] = observe('%s hareketli-nesne' % label, B1, mask, tbox, (1, False, True), settle=6, secs=36)
    emit_image('%s-hareket' % label, grab_png())
    res['swap'] = swap_test('%s sahne-degisimi' % label, {1: B1, 2: B2}, mask, tbox)
    emit_image('%s-swap' % label, grab_png())
    log(sh('dumpsys meminfo %s | grep -E "TOTAL|Java Heap|Native Heap"' % PKG)[:600])
    crash_log(label)
    adb('shell', 'am', 'force-stop', PKG)
    return res


def selftest():
    """Analiz kodunu yapay goruntulerle dene (adb gerekmez)."""
    rng = np.random.RandomState(1)
    h, w = 1280, 720
    base = np.full((h, w, 3), 0x30, np.uint8)
    for k in range(6):
        base[400 + k * 120:400 + k * 120 + 100, 100:300] = rng.randint(80, 255, 3)
    mask = (14, 256, 14 + 300, 256 + 140)

    def with_discs(centers):
        f = base.copy()
        yy, xx = np.mgrid[0:h, 0:w]
        for cx, cy in centers:
            f[(xx - cx) ** 2 + (yy - cy) ** 2 < 30 ** 2] = 255
        return f

    cs = [(200, 450), (200, 570), (200, 690), (200, 810)]
    m0 = cellmap(with_discs(cs), base, mask)
    assert nblobs(m0) == 4, nblobs(m0)
    maps = [m0.copy() for _ in range(6)]
    s = summarize(maps)
    assert s['degisim_toplam'] == 0 and s['farkli_harita'] == 1, s
    maps2 = maps[:3] + [cellmap(with_discs(cs[:3]), base, mask)] + maps[3:]
    s2 = summarize(maps2)
    assert s2['degisim_toplam'] > 0 and s2['farkli_harita'] == 2, s2
    # dugme bolgesindeki degisim sayilmaz
    f = with_discs(cs)
    f[260:380, 20:300] = 0
    assert nblobs(cellmap(f, base, mask)) == 4
    # oturma suresi
    t = 100.0
    post = [(t + 0.5 * i, maps2[3] if i < 5 else m0) for i in range(12)]
    st, k = settle_time(post, t)
    assert k == 5 and abs(st - 2.5) < 1e-6, (st, k)
    # uiautomator ayristirma + dialog secimi
    xml = ('<?xml version="1.0"?><hierarchy>'
           '<node text="Share your screen" resource-id="" class="android.widget.TextView" package="com.android.systemui" clickable="false" bounds="[0,100][1080,200]"/>'
           '<node text="Share one app" resource-id="com.android.systemui:id/screen_share_mode_spinner" class="android.widget.Spinner" package="com.android.systemui" clickable="true" bounds="[100,400][900,500]"/>'
           '<node text="Cancel" resource-id="android:id/button2" class="android.widget.Button" package="com.android.systemui" clickable="true" bounds="[100,900][400,1000]"/>'
           '<node text="Next" resource-id="android:id/button1" class="android.widget.Button" package="com.android.systemui" clickable="true" bounds="[600,900][900,1000]"/>'
           '</hierarchy>')
    ns = parse_nodes(xml)
    assert len(ns) == 4
    a = pick_dialog_action(ns)
    assert a and 'one app' in label_of(a[1]).lower(), a          # once liste acilir
    xml2 = xml.replace('Share one app', 'Share entire screen')
    a2 = pick_dialog_action(parse_nodes(xml2))
    assert a2 and label_of(a2[1]) == 'Next', a2                   # tum ekran secili: dugmeye bas
    xml3 = xml.replace('</hierarchy>',
                       '<node text="Share entire screen" resource-id="android:id/text1" class="android.widget.TextView" package="com.android.systemui" clickable="true" bounds="[100,520][900,600]"/></hierarchy>')
    a3 = pick_dialog_action(parse_nodes(xml3))
    assert a3 and 'entire screen' in label_of(a3[1]).lower() and a3[1]['rid'].endswith('text1'), a3  # acik liste: tum ekrani sec
    xml4 = ('<hierarchy><node text="Start now" resource-id="android:id/button1" class="android.widget.Button" package="com.android.systemui" clickable="true" bounds="[600,900][900,1000]"/>'
            '<node text="Cancel" resource-id="android:id/button2" class="android.widget.Button" package="com.android.systemui" clickable="true" bounds="[100,900][400,1000]"/></hierarchy>')
    a4 = pick_dialog_action(parse_nodes(xml4))
    assert a4 and label_of(a4[1]) == 'Start now', a4
    # maske
    mk = hud_mask((720, 1280, 320))
    assert mk[0] == 0 and mk[1] == 232 and mk[2] > 14 + 120, mk
    # olcum yazisi ayristirma (OCR bazen 0 yerine O okur)
    p = parse_hud('tarama 25.4 ms\n2.0 tarama/sn\n5 kare/sn 25.0\u00b0\ntitreme DO T12\nson -')
    assert p == {'ms': 25.4, 'tsn': 2.0, 'ksn': 5, 'D': 0, 'T': 12}, p
    p2 = parse_hud('tarama 25.4 ms\n2.0 tarama/sn\n5 kare/sn 25.0\u00b0 183MB\ntitreme/dk D0 T2\nson -')
    assert p2 == {'ms': 25.4, 'tsn': 2.0, 'ksn': 5, 'mb': 183, 'D': 0, 'T': 2, 'dk': True}, p2
    assert parse_hud('bos metin') is None
    hs = hud_summary(['tarama 21.8 ms\n0.0 tarama/sn\n4 kare/sn\ntitreme D0 T1', 'tarama 21.8 ms\n1.0 tarama/sn\n6 kare/sn\ntitreme D0 T4'])
    assert hs['tarama_sn'] == 0.5 and hs['kare_sn'] == 5.0 and hs['T_artis'] == 3 and hs['D_artis'] == 0, hs
    assert hs['tarama_yuku_cekirdek_yuzde'] == 1.1, hs   # (0*21.8/10 + 1*21.8/10) / 2
    tb = hud_boxes((720, 1280, 320))
    assert tb == (14 + 104 + 3, 256 + 3, 14 + round(104 * 2.8) - 2, 256 + 104 - 3), tb
    # tablo duzlestirme
    r = {'baslatma': True, 'temiz': {'degisen_cift': '0/35', 'cpu_yuzde': 1.5}, 'swap': {'oturma_sn_medyan': 0.6}}
    fl = dict(flat(r))
    assert fl['temiz.cpu_yuzde'] == 1.5 and fl['swap.oturma_sn_medyan'] == 0.6 and fl['hareket.cpu_yuzde'] is None, fl
    log('SELFTEST TAMAM')


def btn_center(disp):
    w, h, dens = disp
    size = round(52 * dens / 160.0)
    return round(w * 0.02) + size // 2, round(h * 0.20) + size // 2


def diag_dump():
    """Simge gelmeyince: sanal ekran / projeksiyon / uygulama gunlugu durumu (neden anlasilsin)."""
    out = sh('dumpsys display', timeout=40)
    lines = [l.strip() for l in out.splitlines() if re.search(r'Virtual|renkayirt|mirror', l, re.I)]
    log('  [display] ' + ' || '.join(l[:170] for l in lines[:10]))
    out = sh('dumpsys media_projection', timeout=40)
    log('  [mproj] ' + ' | '.join(l.strip() for l in out.splitlines() if l.strip())[:600])
    lc = adb('logcat', '-d', '-t', '400', timeout=40)
    hits = [l for l in lc.splitlines() if re.search(r'renkayirt|VirtualDisplay|MediaProjection|ImageReader', l, re.I)]
    log('  [logcat] %d satir; son 12:' % len(hits))
    for l in hits[-12:]:
        log('     ' + l[:190])


def symbols_visible(frame, base, mask, need=300):
    return int(cellmap(frame, base, mask).sum()) >= need


def startup_trial(label, apk, B1, B2, disp, mask, tbox):
    """Soguk baslatma: yakalama baslayinca sahne on plana gelir; simgelerin kac sn'de geldigi olculur."""
    log('\\n##### %s #####' % label)
    r = {'servis': False, 'ilk_simge_sn': None, 'dokununca_geldi': None}
    ok = cold_start(label, apk, disp)
    r['servis'] = ok
    if not ok:
        return r
    time.sleep(2)
    scene(1)
    t0 = time.time()
    last = None
    while time.time() - t0 < 25:
        f = grab()
        if f is None:
            continue
        last = f
        if symbols_visible(f, B1, mask):
            r['ilk_simge_sn'] = round(time.time() - t0, 1)
            break
    if r['ilk_simge_sn'] is None:
        log('  SIMGE GELMEDI (25 sn). tani:')
        x0, y0, x1, y1 = tbox
        if last is not None:
            for t in ocr_crops([last[y0:y1, x0:x1].copy()]):
                log('   olcum yazisi: %r' % t.strip().replace('\\n', ' | '))
            emit_image('%s-gelmedi' % label, last)
        overlay_info()
        diag_dump()
        scene(2)     # ekran degisince geliyor mu? (boru hatti canli mi, yoksa sabit ekranda mi takildi)
        t1 = time.time()
        r['dokununca_geldi'] = False
        while time.time() - t1 < 8:
            f = grab()
            if f is not None and symbols_visible(f, B2, mask):
                r['dokununca_geldi'] = round(time.time() - t1, 1)
                break
        if r['dokununca_geldi'] is False:
            # yuzen dugmeye iki kez dokun (kapat-ac): uygulama zorla yeniden taransin
            cx, cy = btn_center(disp)
            tap(cx, cy)
            time.sleep(1.2)
            tap(cx, cy)
            t2 = time.time()
            r['dugme_ile_geldi'] = False
            while time.time() - t2 < 8:
                f = grab()
                if f is not None and symbols_visible(f, B2, mask):
                    r['dugme_ile_geldi'] = round(time.time() - t2, 1)
                    break
            if f is not None:
                x0, y0, x1, y1 = tbox
                for t in ocr_crops([f[y0:y1, x0:x1].copy()]):
                    log('   olcum yazisi (dugme denemesi sonrasi): %r' % t.strip().replace('\n', ' | '))
    log('SONUC %s: %s' % (label, ' '.join('%s=%s' % kv for kv in r.items())))
    adb('shell', 'am', 'force-stop', PKG)
    return r


def flat(r):
    """Bir surumun sonuc sozlugunu (anahtar, deger) listesine duzlestirir."""
    rows = [('baslatma', r.get('baslatma'))]
    for ph, keys in (
            ('temiz', ('degisen_cift', 'farkli_harita', 'simge_hucre', 'cpu_yuzde', 'tarama_sn', 'tarama_ms',
                       'tarama_yuku_cekirdek_yuzde', 'kare_sn', 'D_artis', 'T_artis')),
            ('gurultulu', ('degisen_cift', 'farkli_harita', 'cpu_yuzde', 'tarama_sn', 'tarama_ms',
                           'tarama_yuku_cekirdek_yuzde', 'kare_sn', 'D_artis', 'T_artis')),
            ('hareket', ('degisen_cift', 'farkli_harita', 'degisim_toplam', 'cpu_yuzde', 'tarama_sn', 'tarama_ms',
                         'tarama_yuku_cekirdek_yuzde', 'kare_sn', 'D_artis', 'T_artis')),
            ('swap', ('oturma_sn_medyan', 'oturma_sn_ort', 'oturma_sn_en_kotu', 'degisim_ort', 'D_artis', 'T_artis'))):
        d = r.get(ph) or {}
        for k in keys:
            rows.append(('%s.%s' % (ph, k), d.get(k)))
    return rows


def print_table(allres, starts=None):
    labels = list(allres.keys())
    if starts:
        log('\n=== SOGUK BASLATMA ===')
        for name, lst in starts.items():
            t = [x['ilk_simge_sn'] for x in lst]
            fails = sum(1 for x in lst if x['ilk_simge_sn'] is None)
            log('%s: deneme=%d simge_gelmedi=%d ilk_simge_sn=%s | gelmeyenlerde: ekran_degisince=%s dugme_kapat_ac=%s' % (name, len(lst), fails, t, [x['dokununca_geldi'] for x in lst if x['ilk_simge_sn'] is None], [x.get('dugme_ile_geldi') for x in lst if x['ilk_simge_sn'] is None]))
    if not labels:
        return
    log('\n=== KARSILASTIRMA ===')
    tables = [dict(flat(allres[l])) for l in labels]
    keys = [k for k, _ in flat(allres[labels[0]])]
    log('%-34s' % 'olcum' + ''.join('%-14s' % l for l in labels))
    for k in keys:
        log('%-34s' % k + ''.join('%-14s' % str(t.get(k)) for t in tables))
    log('\n=== HAM OZET ===')
    for l in labels:
        log(l, allres[l])


def main():
    log('=== ORTAM ===')
    adb('wait-for-device', timeout=120)
    for _ in range(60):
        if sh('getprop sys.boot_completed').strip() == '1':
            break
        time.sleep(2)
    sh('input keyevent 224')
    sh('wm dismiss-keyguard')
    sh('input keyevent 82')
    sh('svc power stayon true')
    sh('settings put secure immersive_mode_confirmations confirmed')
    sh('wm size 720x1280')
    sh('wm density 320')
    time.sleep(2)
    log('sdk', sh('getprop ro.build.version.sdk'), 'surum', sh('getprop ro.build.version.release'),
        'model', sh('getprop ro.product.model'), 'abi', sh('getprop ro.product.cpu.abi'))
    log('ekran:', sh('wm size').replace('\n', ' | '), '|', sh('wm density').replace('\n', ' | '))
    log('gezinme modu:', sh('settings get secure navigation_mode'))
    disp = display_info()
    mask = hud_mask(disp)
    tbox = hud_boxes(disp)
    log('ekran (w,h,dpi)=%s dugme maskesi=%s olcum yazisi kutusu=%s' % (disp, mask, tbox))
    log('tesseract:', shutil.which('tesseract'), '| tekrar turu:', REPEAT)
    log(adb('install', '-r', SAHNE_APK, timeout=180))

    scene(1)
    time.sleep(3)
    B1 = grab()
    scene(2)
    time.sleep(2.5)
    B2 = grab()
    scene(1)
    time.sleep(1.5)
    if B1 is None or B2 is None:
        log('SAHNE GORUNTUSU ALINAMADI: test iptal')
        return
    log('sahne: %s, benzersiz renk: %d, B1-B2 farkli piksel: %d' % (
        B1.shape, len(np.unique(B1.reshape(-1, 3), axis=0)), int((np.abs(B1.astype(int) - B2.astype(int)).max(axis=2) > 30).sum())))
    emit_image('sahne-1', B1)
    emit_image('sahne-2', B2)

    # isinma turu: emulatorun acilis sonrasi yavasligi ilk olculen surumu haksiz etkilemesin (sonucu sayilmaz)
    try:
        log('\n##### ISINMA (sayilmaz) #####')
        if cold_start('isinma', APKS[1][1], disp):
            time.sleep(2)
            scene(1)
            time.sleep(20)
        adb('shell', 'am', 'force-stop', PKG)
    except Exception:  # noqa
        log('HATA isinma:\n' + traceback.format_exc())

    allres = {}
    for rnd in range(1, REPEAT + 1):
        order = APKS if rnd % 2 == 1 else APKS[::-1]       # ABBA: siralama etkisi dengelensin
        for name, apk in order:
            label = '%s%d' % (name, rnd)
            if time.time() > DEADLINE:
                log('SURE DOLDU: %s atlandi' % label)
                continue
            try:
                allres[label] = test_variant(label, apk, B1, B2, disp, mask, tbox)
            except Exception:  # noqa
                log('HATA %s:\n%s' % (label, traceback.format_exc()))
    starts = {}
    for rnd in range(1, STARTS + 1):
        order = APKS if rnd % 2 == 1 else APKS[::-1]
        for name, apk in order:
            if time.time() > DEADLINE:
                log('SURE DOLDU: baslatma denemesi atlandi')
                continue
            try:
                starts.setdefault(name, []).append(startup_trial('%s-baslatma%d' % (name, rnd), apk, B1, B2, disp, mask, tbox))
            except Exception:  # noqa
                log('HATA baslatma %s:\n%s' % (name, traceback.format_exc()))
    print_table(allres, starts)
    log('BITTI (%.0f sn)' % (time.time() - T0))


if __name__ == '__main__':
    if '--selftest' in sys.argv:
        selftest()
    else:
        try:
            main()
        except Exception:  # noqa
            log('ANA HATA:\n' + traceback.format_exc())
        sys.exit(0)
