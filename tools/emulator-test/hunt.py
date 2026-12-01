#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""RenkAyirt "hata avi" (CI'da calisir). Urun APK'sina kod eklenmez.

emutest.py ESKI/YENI'yi duz renkli sahnelerde karsilastirir. Bu dosya ise gercege daha yakin, oyun benzeri
(make_scene.py: parlak topler, yigin, blok izgarasi; kendi cizimimiz) sahnede dort soruyu ayri ayri sorar:

  F  Titreme: sabit (nefes alan) ve yavas hareketli sahnede eski/yeni simge haritasi oynuyor mu?
  P  Konum: her simge, resimdeki gercek oge konumuna ne kadar yakin? Gezinme cubugu / kesik (notch) acikken de.
  L  Uzun kosu: YENI 8 dakika calisinca CPU, bellek, tarama hizi, titreme bozuluyor mu?
  S  Baslatma: soguk baslatinca simgeler geliyor mu? (kac denemede gelmedi; gelmediyse neden)

Ortam degiskenleri: FAZ (virgullu: F,P,L,S), STARTS_YENI, STARTS_ESKI, BOYUT (720x1280 gibi), YOGUNLUK, DEADLINE_MIN.
Yerel deneme (adb olmadan, yalniz analiz kodu):  python3 hunt.py --selftest
"""
import json
import os
import re
import statistics
import sys
import time
import traceback

import numpy as np

import emutest as E
from emutest import (adb, sh, log, grab, grab_png, emit_image, cellmap, nblobs, summarize, ocr_crops, hud_summary,
                     emit_montage, hud_mask, hud_boxes, pid_of, ticks, display_info, overlay_info, crash_log,
                     start_capture, btn_center, tap, PKG, SAHNE, DIFF_TH)

FAZ = [x.strip().upper() for x in os.environ.get('FAZ', 'F,P,L').split(',') if x.strip()]
STARTS_YENI = int(os.environ.get('STARTS_YENI', '40'))
STARTS_ESKI = int(os.environ.get('STARTS_ESKI', '16'))
BOYUT = os.environ.get('BOYUT', '720x1280')
YOGUNLUK = int(os.environ.get('YOGUNLUK', '320'))
LONG_WIN = int(os.environ.get('UZUN_PENCERE_SN', '60'))
LONG_N = int(os.environ.get('UZUN_PENCERE', '8'))
GT_DIR = os.environ.get('GT_DIR', '/tmp/gt')
APK_ESKI = os.environ.get('APK_ESKI', '/tmp/apks/eski.apk')
APK_YENI = os.environ.get('APK_YENI', '/tmp/apks/yeni.apk')
APK_YENI_DIAG = os.environ.get('APK_YENI_DIAG', '/tmp/apks/yenidiag.apk')
SAHNE_APK = os.environ.get('APK_SAHNE', '/tmp/apks/sahne.apk')
E.DEADLINE = E.T0 + int(os.environ.get('DEADLINE_MIN', '75')) * 60


def sure_doldu():
    return time.time() > E.DEADLINE


# ------------------------------------------------------------------ sahne

def sahne_resim(ad, noise=False, move=False, nav_gizle=True):
    """Oyun benzeri resim sahnesini one getirir (ad: oyun_1_720x1280)."""
    sh('am start -n %s/.SahneActivity --es resim %s.png --ez gurultu %s --ez hareket %s --ez navgizle %s'
       % (SAHNE, ad, str(noise).lower(), str(move).lower(), str(nav_gizle).lower()))


def asset_adi(seed, w, h):
    return 'oyun_%d_%dx%d' % (seed, w, h)


def gt_yukle(ad):
    with open(os.path.join(GT_DIR, ad + '.json'), encoding='utf-8') as f:
        return json.load(f)


def parse_yer(text):
    """logcat SAHNE satirlarindan son 'yer' bilgisini ayiklar: (x, y, w, h, ekran_w, ekran_h, resim_w, resim_h) ya da None."""
    best = None
    for l in text.splitlines():
        m = re.search(r'yer x=(-?\d+) y=(-?\d+) w=(\d+) h=(\d+) ekran=(\d+)x(\d+) resim=(\d+)x(\d+)', l)
        if m:
            best = tuple(int(v) for v in m.groups())
    return best


def yer_oku():
    return parse_yer(adb('logcat', '-d', '-s', 'SAHNE:I', timeout=30))


# ------------------------------------------------------------------ ortam

def setup_env(w, h, dens):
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
    sh('wm size %dx%d' % (w, h))
    sh('wm density %d' % dens)
    time.sleep(2)
    log('sdk', sh('getprop ro.build.version.sdk'), 'surum', sh('getprop ro.build.version.release'),
        'model', sh('getprop ro.product.model'), 'abi', sh('getprop ro.product.cpu.abi'))
    log('ekran:', sh('wm size').replace('\n', ' | '), '|', sh('wm density').replace('\n', ' | '))
    log('gezinme modu (0=3 tus, 1=2 tus, 2=hareket):', sh('settings get secure navigation_mode'))


NAV_PKG = 'com.android.internal.systemui.navbar.'
KESIK_PKG = 'com.android.internal.display.cutout.emulation.tall'


def set_nav(mod):
    """mod: 'threebutton' ya da 'gestural'."""
    out = sh('cmd overlay enable %s%s' % (NAV_PKG, mod))
    time.sleep(3)
    log('  gezinme -> %s (%s) ayar=%s' % (mod, out.strip().replace('\n', ' ')[:80], sh('settings get secure navigation_mode').strip()))


def set_kesik(acik):
    out = sh('cmd overlay %s %s' % ('enable' if acik else 'disable', KESIK_PKG))
    time.sleep(2)
    log('  kesik (notch) %s (%s)' % ('ACIK' if acik else 'kapali', out.strip().replace('\n', ' ')[:80]))


def cold_start2(label, apk, disp, sahne_fn):
    """Eski kurulumu siler, APK'yi kurar, izinleri verir, sahneyi acar, yakalamayi baslatir. True: servis calisiyor."""
    adb('uninstall', PKG)
    log(adb('install', '-r', apk, timeout=180))
    sh('pm grant %s android.permission.POST_NOTIFICATIONS' % PKG)
    sh('appops set %s SYSTEM_ALERT_WINDOW allow' % PKG)
    sh('appops set %s PROJECT_MEDIA allow' % PKG)
    adb('logcat', '-c')
    sahne_fn()
    time.sleep(2.5)
    ok = start_capture(disp)
    log('baslatma %s: %s' % (label, 'TAMAM' if ok else 'BASARISIZ'))
    return ok


def stop_app():
    adb('shell', 'am', 'force-stop', PKG)


# ------------------------------------------------------------------ konum analizi (saf: adb gerekmez)

def diff_components(frame, base, mask, th=DIFF_TH, grow=3, min_area=8):
    """Ekran ile sahne arasindaki farktan simge parcalari. Her parca: merkez (agirlik merkezi), alan, kutu."""
    from scipy import ndimage
    d = np.abs(frame.astype(np.int16) - base.astype(np.int16)).max(axis=2) > th
    x0, y0, x1, y1 = mask
    d[y0:y1, x0:x1] = False
    g = ndimage.binary_dilation(d, structure=np.ones((3, 3), bool), iterations=grow)
    lab, n = ndimage.label(g)
    comps = []
    if n == 0:
        return comps
    idx = np.arange(1, n + 1)
    area = ndimage.sum(d, lab, idx)
    com = ndimage.center_of_mass(d, lab, idx)
    sl = ndimage.find_objects(lab)
    for i in range(n):
        if area[i] < min_area:
            continue
        cy, cx = com[i]
        ys, xs = sl[i]
        comps.append({'cx': float(cx), 'cy': float(cy), 'area': int(area[i]),
                      'w': int(xs.stop - xs.start), 'h': int(ys.stop - ys.start)})
    return comps


def gorunen_mi(it, vis, pay=2):
    vx0, vy0, vx1, vy1 = vis
    return (it['cx'] - it['r'] >= vx0 + pay and it['cx'] + it['r'] <= vx1 - pay and
            it['cy'] - it['r'] >= vy0 + pay and it['cy'] + it['r'] <= vy1 - pay)


def uydur(P0, R, C):
    """Gercek oge merkezlerini (P0, n x 2; R yaricaplari) simge parcalarinin merkezlerine (C, m x 2) en iyi oturtan
    dogrusal donusumu bulur: x' = ax*x + bx, y' = ay*y + by. Once (ay, by) izgarasinda en cok ogeyi tutturan secilir
    (buyuk ama duzgun kaymalar da bulunur), sonra en kucuk kareler ile inceltilir. Dondurur: (ax, bx, ay, by) ya da None."""
    from scipy.spatial import cKDTree
    if len(P0) < 6 or len(C) < 6:
        return None
    tree = cKDTree(C)

    def skor(ay, by):
        Q = np.column_stack([P0[:, 0], ay * P0[:, 1] + by])
        d, _ = tree.query(Q)
        ok = d <= 0.6 * R
        return int(ok.sum()), float(np.minimum(d, 0.6 * R).sum())

    en = None
    for ay in np.arange(0.88, 1.1201, 0.004):
        for by in np.arange(-140.0, 140.1, 3.0):
            n, s = skor(ay, by)
            if en is None or n > en[0] or (n == en[0] and s < en[1]):
                en = (n, s, float(ay), float(by))
    if en is None or en[0] < max(6, int(0.3 * len(P0))):
        return None
    ax, bx, ay, by = 1.0, 0.0, en[2], en[3]
    for _ in range(4):
        Q = np.column_stack([ax * P0[:, 0] + bx, ay * P0[:, 1] + by])
        d, idx = tree.query(Q)
        sel = d <= 1.0 * R
        if sel.sum() < 6:
            break
        py = np.polyfit(P0[sel, 1], C[idx[sel], 1], 1)
        ay, by = float(py[0]), float(py[1])
        if np.ptp(P0[sel, 0]) > 50:
            px = np.polyfit(P0[sel, 0], C[idx[sel], 0], 1)
            ax, bx = float(px[0]), float(px[1])
        else:
            bx = float(np.median(C[idx[sel], 0] - P0[sel, 0]))
    return ax, bx, ay, by


def konum_istatistik(comps, ogeler, vis, H=None):
    """comps: diff_components; ogeler: gercek konumlar (make_scene gt['ogeler']); vis: pencerenin ekrandaki dikdortgeni.
    1) 'dogru_yerde': simge parcasi, gercek ogenin 0.9 yaricap icinde mi (kayma yok demektir).
    2) 'uydur': ogeler -> simgeler en iyi dogrusal donusum (ay=1, by=0 ideal). Gezinme cubugu hatasi ay<1 olarak gorunur.
    Dondurur: sozluk (kayma ust/orta/alt, kalan hata, eksik ve yanlis simgeler ...)."""
    H = H or vis[3]
    W = vis[2]
    tum = [o for o in ogeler if o['tarama'] and gorunen_mi(o, vis)]
    iso = [o for o in tum if o['k'] != 'top' and o['izole']]
    cs = [c for c in comps if c['area'] >= 30]
    C = np.array([[c['cx'], c['cy']] for c in cs]) if cs else np.zeros((0, 2))
    res = {'iso_oge': len(iso), 'simge_parcasi': len(cs)}
    if not iso or len(cs) == 0:
        res['eslesen'] = 0
        return res
    P0 = np.array([[o['cx'], o['cy']] for o in iso])
    R = np.array([o['r'] for o in iso])
    from scipy.spatial import cKDTree
    tree = cKDTree(C)
    d0, _ = tree.query(P0)
    res['dogru_yerde'] = int((d0 <= 0.9 * R).sum())
    fit = uydur(P0, R, C)
    if fit is None:
        res['eslesen'] = 0
        res['uydurma'] = 'BASARISIZ'
        return res
    ax, bx, ay, by = fit
    res['ax'], res['bx'], res['ay'], res['by'] = round(ax, 4), round(bx, 1), round(ay, 4), round(by, 1)
    for ad, yy in (('ust', 0.35 * H), ('orta', 0.65 * H), ('alt', 0.95 * H)):
        res['kayma_' + ad] = (round((ax - 1.0) * (W / 2.0) + bx, 1), round((ay - 1.0) * yy + by, 1))
    # donusumden sonra eslestirme: eksik / yanlis / kalan hata
    Q = np.column_stack([ax * P0[:, 0] + bx, ay * P0[:, 1] + by])
    d1, i1 = tree.query(Q)
    ok = d1 <= 1.0 * R
    res['eslesen'] = int(ok.sum())
    res['kalan_hata_medyan'] = round(float(np.median(d1[ok])), 1) if ok.any() else None
    res['eksik'] = [(iso[i]['k'], round(iso[i]['cx']), round(iso[i]['cy'])) for i in range(len(iso)) if not ok[i]][:8]
    # yigin: yalniz "simge var mi" (toplar birbirini ortuyor, konum guvenilmez)
    yigin = [o for o in tum if o['k'] == 'top']
    if yigin:
        PY = np.array([[ax * o['cx'] + bx, ay * o['cy'] + by] for o in yigin])
        dy_, _ = tree.query(PY)
        res['yigin_oge'] = len(yigin)
        res['yigin_simgeli'] = int((dy_ <= 1.0 * np.array([o['r'] for o in yigin])).sum())
    # yanlis simge: donusturulmus hicbir gercek ogeye (yigin dahil) 1.3 yaricap yakin olmayan parca
    hepsi = [o for o in ogeler if o['tarama']]          # kismen gorunen (gezinme cubugunun altina tasan) ogeler de gecerli sayilir
    TUM = np.array([[ax * o['cx'] + bx, ay * o['cy'] + by] for o in hepsi])
    RT = np.array([o['r'] for o in hepsi])
    vx0, vy0, vx1, vy1 = vis
    yanlis, sistem = [], []
    for c in cs:
        yakin = bool((np.hypot(TUM[:, 0] - c['cx'], TUM[:, 1] - c['cy']) <= 1.3 * RT).any())
        if yakin:
            continue
        icinde = vx0 <= c['cx'] < vx1 and vy0 <= c['cy'] < vy1
        (yanlis if icinde else sistem).append((round(c['cx']), round(c['cy']), c['area']))
    res['yanlis_simge'] = len(yanlis)
    res['yanlis_liste'] = yanlis[:6]
    res['sistem_cubugunda'] = len(sistem)
    return res


def konum_karar(st, ref=None):
    """Sade karar. Olcut: uc yukseklikte (ust/orta/alt) kayma <= 4 px, kalan hata <= 6 px, eslesen >= %80.
    Eslesen az ya da uydurma basarisizsa: OLCULEMEDI."""
    if not st.get('eslesen') or st.get('uydurma'):
        return 'OLCULEMEDI (simge ile oge eslesmedi: %s)' % (st.get('uydurma') or 'eslesen=0')
    prob = []
    for ad in ('ust', 'orta', 'alt'):
        dx, dy = st['kayma_' + ad]
        if abs(dx) > 4.0 or abs(dy) > 4.0:
            prob.append('kayma_%s=(%+.1f,%+.1f)px' % (ad, dx, dy))
    if st.get('kalan_hata_medyan') is not None and st['kalan_hata_medyan'] > 6.0:
        prob.append('kalan_hata_medyan=%.1f' % st['kalan_hata_medyan'])
    if st['eslesen'] < 0.8 * st['iso_oge']:
        prob.append('eslesen %d/%d' % (st['eslesen'], st['iso_oge']))
    if ref and ref.get('kayma_orta') and st.get('kayma_orta'):
        fark = max(abs(st['kayma_orta'][0] - ref['kayma_orta'][0]), abs(st['kayma_orta'][1] - ref['kayma_orta'][1]))
        if fark > 3.0:
            prob.append('tam ekrana gore orta kayma farki %.1f px' % fark)
    return 'SORUN: ' + ', '.join(prob) if prob else 'TAMAM'


# ------------------------------------------------------------------ P: konum

def faz_konum(w, h, dens, apk, label_ek=''):
    log('\n########## P: KONUM DOGRULUGU %dx%d %s ##########' % (w, h, label_ek))
    ad = asset_adi(1, w, h)
    try:
        gt = gt_yukle(ad)
    except Exception:  # noqa
        log('HATA: gercek konum dosyasi yok: %s\n%s' % (ad, traceback.format_exc()))
        return {}
    disp = display_info()
    mask = hud_mask(disp)
    sonuc = {}
    ref = None
    log('  overlay paketleri: ' + sh('cmd overlay list | grep -i -E "cutout|navbar"').replace('\n', ' | ')[:600])
    # (ad, gezinme, kesik, sistem cubuklari gizli mi)
    cfgs = [('tam-ekran', None, False, True),
            ('nav-3tus', 'threebutton', False, False),
            ('nav-3tus+kesik', 'threebutton', True, False),
            ('nav-hareket', 'gestural', False, False)]
    for (cad, nav, kesik, gizle) in cfgs:
        if sure_doldu():
            log('SURE DOLDU: %s atlandi' % cad)
            continue
        try:
            if nav:
                set_nav(nav)
            set_kesik(kesik)
            sahne_resim(ad, nav_gizle=gizle)
            time.sleep(3.5)
            base = grab()
            yer = yer_oku()
            if base is None:
                log('  %s: sahne goruntusu alinamadi' % cad)
                continue
            log('  %s: ekran goruntusu %s, pencere yeri=%s' % (cad, base.shape, yer))
            if base.shape[0] != h or base.shape[1] != w:
                log('  UYARI: goruntu boyutu (%dx%d) ayarlanan boyuttan (%dx%d) farkli: konum olcumu atlandi' % (base.shape[1], base.shape[0], w, h))
                sonuc[cad] = {'durum': 'boyut uyusmuyor'}
                continue
            vis = (yer[0], yer[1], yer[0] + yer[2], yer[1] + yer[3]) if yer else (0, 0, w, h)
            if not cold_start2('konum-' + cad, apk, disp, lambda: sahne_resim(ad, nav_gizle=gizle)):
                emit_image('konum-%s-basarisiz' % cad, grab_png())
                sonuc[cad] = {'durum': 'baslamadi'}
                stop_app()
                continue
            time.sleep(2)
            sahne_resim(ad, nav_gizle=gizle)
            time.sleep(12)
            frames = []
            for _ in range(3):
                f = grab()
                if f is not None:
                    frames.append(f)
                time.sleep(1.0)
            if not frames:
                sonuc[cad] = {'durum': 'goruntu yok'}
                continue
            f = frames[-1]
            comps = diff_components(f, base, mask)
            st = konum_istatistik(comps, gt['ogeler'], vis, gt['h'])
            st['pencere'] = yer
            st['karar'] = konum_karar(st, ref)
            if ref is None and st.get('eslesen'):
                ref = st
            sonuc[cad] = st
            log('SONUC konum %s: %s' % (cad, ' '.join('%s=%s' % kv for kv in st.items())))
            emit_image('konum-%s' % cad, f)
            if cad == 'tam-ekran':
                emit_image('konum-sahne', base)
            overlay_info()
            stop_app()
        except Exception:  # noqa
            log('HATA konum %s:\n%s' % (cad, traceback.format_exc()))
            stop_app()
        finally:
            pass
    # eski haline don
    try:
        set_kesik(False)
        set_nav('gestural')
    except Exception:  # noqa
        pass
    for cad, st in sonuc.items():
        if 'karar' in st:
            log('BULGU P %dx%d %s: %s | dogru_yerde=%s/%s eslesen=%s yanlis=%s eksik=%s kayma(ust/orta/alt)=%s/%s/%s'
                % (w, h, cad, st['karar'], st.get('dogru_yerde'), st.get('iso_oge'), st.get('eslesen'), st.get('yanlis_simge'),
                   len(st.get('eksik') or []), st.get('kayma_ust'), st.get('kayma_orta'), st.get('kayma_alt')))
        else:
            log('BULGU P %dx%d %s: %s' % (w, h, cad, st.get('durum')))
    return sonuc


# ------------------------------------------------------------------ F: titreme

BOS_RESIM = [0]            # L fazinda yakalanan "simgeler kayboldu" resimlerinin sayisi (en cok 8)
RADIAG_SON = [0.0]         # en son basilan olay satirinin (cihaz) zamani


def radiag_olaylar(etiket, en_cok=int(os.environ.get('RADIAG_COK', '60'))):
    """Urunun (tani surumu) RADIAG OLAY satirlarini (son dokumden beri) zaman damgasiyla gunluge basar."""
    out = adb('logcat', '-d', '-v', 'epoch', '-s', 'RADIAG:I', timeout=40)
    yeni, son = [], RADIAG_SON[0]
    for l in out.splitlines():
        m = re.match(r'\s*(\d+\.\d+)\s', l)
        if not m or 'OLAY' not in l:
            continue
        ts = float(m.group(1))
        if ts > RADIAG_SON[0]:
            yeni.append((ts, l))
            son = max(son, ts)
    RADIAG_SON[0] = son
    log('  [RADIAG olay] %s: %d yeni satir (cihaz saati %.3f)' % (etiket, len(yeni), time.time()))
    for ts, l in yeni[-en_cok:]:
        log('    ' + re.sub(r'\s+', ' ', l)[:220])


def gozle(label, base, mask, tbox, secs, settle):
    """Sahne zaten acik: 'settle' sn bekler, 'secs' sn ekran goruntusu + olcum yazisi + CPU toplar."""
    time.sleep(settle)
    pid = pid_of(PKG)
    t0, tm0 = ticks(pid), time.time()
    maps, crops = [], []
    last_hud = 0.0
    x0, y0, x1, y1 = tbox
    uzun = label.startswith('L ')
    prev_cells, peak, bos_t0, bos_ikinci = None, 0, None, False
    while time.time() - tm0 < secs:
        f = grab()
        if f is None:
            time.sleep(0.3)
            continue
        m = cellmap(f, base, mask)
        maps.append(m)
        if uzun:
            # simgeler bir anda kayboldu mu? (kayip aninin ekran goruntusu + zaman damgasi; urun olay gunlugu ile eslestirilir)
            tn = time.time()
            cells = int(m.sum())
            peak = max(peak, cells)
            if prev_cells is not None:
                if bos_t0 is None and prev_cells > 100 and cells < 0.25 * prev_cells:
                    bos_t0, bos_ikinci = tn, False
                    log('  BOS-BASLADI %s epoch=%.3f hucre %d -> %d' % (label, tn, prev_cells, cells))
                    if BOS_RESIM[0] < 8:
                        BOS_RESIM[0] += 1
                        emit_image('L-bos-%d' % BOS_RESIM[0], f)
                elif bos_t0 is not None:
                    if cells > 0.6 * peak:
                        log('  BOS-BITTI %s epoch=%.3f sure=%.1f sn hucre=%d' % (label, tn, tn - bos_t0, cells))
                        bos_t0 = None
                    elif not bos_ikinci and tn - bos_t0 > 2.0 and BOS_RESIM[0] < 8:
                        bos_ikinci = True
                        BOS_RESIM[0] += 1
                        emit_image('L-bos-%d-devam' % BOS_RESIM[0], f)
                        log('  BOS-DEVAM %s epoch=%.3f hucre=%d' % (label, tn, cells))
            prev_cells = cells
        if time.time() - last_hud >= 1.3:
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
    for i, t in enumerate(texts[:2]):
        log('  OCR[%d] %r' % (i, t.strip().replace('\n', ' | ')))
    emit_montage('hud-' + label.replace(' ', '_'), crops)
    return res, maps


def faz_titreme(w, h, dens):
    log('\n########## F: TITREME (oyun benzeri sahne) ##########')
    disp = display_info()
    mask, tbox = hud_mask(disp), hud_boxes(disp)
    ad = asset_adi(1, w, h)
    sahne_resim(ad, noise=True)
    time.sleep(3)
    B = grab()
    if B is None:
        log('sahne goruntusu alinamadi: F iptal')
        return {}
    emit_image('F-sahne', B)
    out = {}
    surumler = [('ESKI', APK_ESKI), ('YENI', APK_YENI)]
    if os.environ.get('F_SADECE_YENI'):
        surumler = [('YENI', APK_YENI)]   # tani deneyi: eski surum atlanir (sure kisalir)
    for rnd in range(1, 3):
        order = surumler if rnd % 2 == 1 else surumler[::-1]
        for name, apk in order:
            if sure_doldu():
                log('SURE DOLDU: F %s%d atlandi' % (name, rnd))
                continue
            lab = '%s%d' % (name, rnd)
            try:
                log('\n##### %s #####' % lab)
                if not cold_start2(lab, apk, disp, lambda: sahne_resim(ad, noise=True)):
                    out[lab] = {'baslatma': False}
                    stop_app()
                    continue
                time.sleep(2)
                sahne_resim(ad, noise=True)
                r1, m1 = gozle('F %s nefesli-sabit' % lab, B, mask, tbox, secs=36, settle=10)
                emit_image('F-%s-sabit' % lab, grab_png())
                flip_goster('F-%s-sabit' % lab, B, m1, mask)
                sahne_resim(ad, noise=True, move=True)
                r2, m2 = gozle('F %s hareketli' % lab, B, mask, tbox, secs=36, settle=6)
                emit_image('F-%s-hareket' % lab, grab_png())
                flip_goster('F-%s-hareket' % lab, B, m2, mask)
                out[lab] = {'sabit': r1, 'hareket': r2}
                crash_log(lab)
                stop_app()
            except Exception:  # noqa
                log('HATA F %s:\n%s' % (lab, traceback.format_exc()))
                stop_app()
    # ozet tablo
    log('\n=== F OZET (degisen_cift = ardisik goruntu ciftlerinden simge haritasi degisenlerin orani; 0 olmali) ===')
    for lab, r in out.items():
        for k in ('sabit', 'hareket'):
            d = r.get(k) or {}
            log('F %-6s %-8s degisen_cift=%s farkli_harita=%s simge_blob=%s degisim_toplam=%s cpu=%s tarama_sn=%s D_artis=%s T_artis=%s D_dk=%s T_dk=%s'
                % (lab, k, d.get('degisen_cift'), d.get('farkli_harita'), d.get('simge_blob'), d.get('degisim_toplam'),
                   d.get('cpu_yuzde'), d.get('tarama_sn'), d.get('D_artis'), d.get('T_artis'), d.get('D_dk'), d.get('T_dk')))
    for name in ('ESKI', 'YENI'):
        ch = tot = bmax = 0
        for lab, r in out.items():
            if not lab.startswith(name):
                continue
            for k in ('sabit', 'hareket'):
                d = r.get(k) or {}
                m = re.match(r'(\d+)/(\d+)', str(d.get('degisen_cift') or ''))
                if m:
                    ch += int(m.group(1))
                    tot += int(m.group(2))
                b = re.findall(r'\d+', str(d.get('simge_blob') or ''))
                if b:
                    bmax = max(bmax, int(b[-1]))
        if not tot:
            continue
        hata = 'SIMGE HIC GELMEDI' if bmax == 0 else ('TITREME VAR' if ch > 0.02 * tot else 'titreme yok')
        log('BULGU F %s: ardisik goruntu ciftlerinden %d/%d (%%%.1f) simge haritasi degisti, en cok simge=%d -> %s'
            % (name, ch, tot, 100.0 * ch / tot, bmax, hata))
    return out


# ------------------------------------------------------------------ L: uzun kosu

def pss_kb(pkg=PKG):
    out = sh('dumpsys meminfo %s' % pkg, timeout=40)
    m = re.search(r'TOTAL PSS:\s*(\d+)', out) or re.search(r'^\s*TOTAL\s+(\d+)', out, re.M)
    return int(m.group(1)) if m else None


def meminfo_ayrinti(pkg=PKG):
    """dumpsys meminfo 'App Summary' + 'Objects' satirlari (KB / adet): bellegin hangi bolumde buyudugu gorulsun."""
    out = sh('dumpsys meminfo %s' % pkg, timeout=40)
    d, o = {}, {}
    for k in ('Java Heap', 'Native Heap', 'Code', 'Stack', 'Graphics', 'Private Other', 'System', 'Unknown', 'TOTAL PSS'):
        m = re.search(r'^\s*%s:\s+(\d+)' % re.escape(k), out, re.M)
        if m:
            d[k] = int(m.group(1))
    for k in ('Views', 'ViewRootImpl', 'AppContexts', 'Activities', 'Assets', 'AssetManagers', 'Local Binders',
              'Proxy Binders', 'Parcel memory', 'Parcel count', 'Death Recipients'):
        m = re.search(r'^\s*%s:\s+(\d+)' % re.escape(k), out, re.M)
        if m:
            o[k] = int(m.group(1))
    return d, o


def gfx_ozet(pkg=PKG):
    """dumpsys gfxinfo: onbellek / bellek kullanimi iceren satirlar (en cok 8)."""
    out = sh('dumpsys gfxinfo %s' % pkg, timeout=40)
    sat = [re.sub(r'\s+', ' ', l).strip() for l in out.splitlines()
           if re.search(r'memory usage|cache|Cache|texture|Texture|font|Font', l)]
    return sat[:8]


def flip_goster(name, base, maps, mask):
    """Ardisik simge haritalarinin hangi hucrelerde degistigini resim yapar: sari = 1-3 kez, kirmizi = 4+ kez,
    mavi cerceve = olcum yazisi maskesi. Titremenin simge kenarlarinda mi, baska yerde mi oldugu gorulsun."""
    try:
        if base is None or len(maps) < 2:
            return
        cnt = np.zeros(maps[0].shape, np.int32)
        for i in range(1, len(maps)):
            cnt += (maps[i] ^ maps[i - 1]).astype(np.int32)
        img = (base.astype(np.float32) * 0.45).astype(np.uint8)
        c = E.CELL
        for cy, cx in zip(*np.nonzero(cnt)):
            img[cy * c:(cy + 1) * c, cx * c:(cx + 1) * c] = (255, 40, 40) if cnt[cy, cx] >= 4 else (255, 220, 0)
        mx0, my0, mx1, my1 = mask
        img[my0:my1, mx0:mx0 + 3] = (0, 160, 255)
        img[my0:my1, max(mx0, mx1 - 3):mx1] = (0, 160, 255)
        img[my0:my0 + 3, mx0:mx1] = (0, 160, 255)
        img[max(my0, my1 - 3):my1, mx0:mx1] = (0, 160, 255)
        log('FLIP %s: degisen_hucre=%d (4+ kez: %d) cift=%d hucre_toplam=%d' % (
            name, int((cnt > 0).sum()), int((cnt >= 4).sum()), len(maps) - 1, int(cnt.size)))
        emit_image('FLIP-' + name, img, scale=2)
    except Exception:  # noqa
        log('HATA flip_goster %s:\n%s' % (name, traceback.format_exc()))


def pil_sicakligi():
    out = sh('dumpsys battery')
    m = re.search(r'temperature:\s*(\d+)', out)
    return int(m.group(1)) / 10.0 if m else None


def faz_uzun(w, h, dens):
    log('\n########## L: UZUN KOSU (YENI, %d x %d sn) ##########' % (LONG_N, LONG_WIN))
    disp = display_info()
    mask, tbox = hud_mask(disp), hud_boxes(disp)
    ad = asset_adi(1, w, h)
    sahne_resim(ad, noise=True, move=True)
    time.sleep(3)
    B = grab()
    if B is None:
        log('sahne goruntusu alinamadi: L iptal')
        return {}
    uzun_apk = APK_YENI_DIAG if os.path.exists(APK_YENI_DIAG) else APK_YENI
    log('uzun kosu surumu: %s' % ('TANI (RADIAG olay gunlugu)' if uzun_apk == APK_YENI_DIAG else 'normal'))
    if not cold_start2('uzun', uzun_apk, disp, lambda: sahne_resim(ad, noise=True, move=True)):
        log('baslamadi: L iptal')
        emit_image('L-basarisiz', grab_png())
        return {}
    time.sleep(2)
    sahne_resim(ad, noise=True, move=True)
    rows = []
    for i in range(LONG_N):
        if sure_doldu():
            log('SURE DOLDU: L pencere %d atlandi' % (i + 1))
            break
        try:
            r, maps = gozle('L pencere%d' % (i + 1), B, mask, tbox, secs=LONG_WIN, settle=2 if i else 10)
            r['pss_kb'] = pss_kb()
            r['pil_C'] = pil_sicakligi()
            r['t_dk'] = round((time.time() - E.T0) / 60.0, 1)
            if maps:
                r['son_simge_blob'] = nblobs(maps[-1])
            rows.append(r)
            log('L pencere %d: pss_kb=%s pil=%s son_simge_blob=%s' % (i + 1, r['pss_kb'], r['pil_C'], r.get('son_simge_blob')))
            try:
                md, mo = meminfo_ayrinti()
                log('L MEM pencere %d: %s | nesne: %s' % (i + 1, ' '.join('%s=%s' % kv for kv in md.items()),
                                                          ' '.join('%s=%s' % kv for kv in mo.items())))
                for gl in gfx_ozet():
                    log('L GFX pencere %d: %s' % (i + 1, gl))
            except Exception:  # noqa
                log('HATA L MEM pencere %d:\n%s' % (i + 1, traceback.format_exc()))
            if i in (0, LONG_N - 1):
                flip_goster('L-pencere%d' % (i + 1), B, maps, mask)
            if uzun_apk == APK_YENI_DIAG:
                radiag_olaylar('pencere%d' % (i + 1))
            if i in (0, LONG_N - 1):
                emit_image('L-pencere%d' % (i + 1), grab_png())
        except Exception:  # noqa
            log('HATA L pencere %d:\n%s' % (i + 1, traceback.format_exc()))
    log('\n=== L OZET ===')
    log('%-3s %-9s %-8s %-9s %-9s %-9s %-9s %-8s %-6s' % ('pen', 'degisen', 'cpu%', 'tarama/sn', 'kare/sn', 'ms', 'pss_kb', 'blob', 'pil'))
    for i, r in enumerate(rows):
        log('%-3d %-9s %-8s %-9s %-9s %-9s %-9s %-8s %-6s' % (
            i + 1, r.get('degisen_cift'), r.get('cpu_yuzde'), r.get('tarama_sn'), r.get('kare_sn'), r.get('tarama_ms'),
            r.get('pss_kb'), r.get('son_simge_blob'), r.get('pil_C')))
    log('BULGU L: %s' % uzun_karar(rows))
    crash_log('uzun')
    stop_app()
    return {'pencereler': rows}


def uzun_karar(rows):
    """Ilk ile son yarinin karsilastirmasi: bellek, CPU, tarama hizi, titreme bozuluyor mu?"""
    if len(rows) < 4:
        return 'YETERSIZ VERI (%d pencere)' % len(rows)
    n = len(rows) // 2
    a, b = rows[:n], rows[-n:]

    def ort(lst, k):
        v = [r[k] for r in lst if r.get(k) is not None]
        return sum(v) / len(v) if v else None

    prob = []
    pa, pb = ort(a, 'pss_kb'), ort(b, 'pss_kb')
    if pa and pb and pb > pa * 1.25 and pb - pa > 15000:
        prob.append('bellek artti %.0f -> %.0f MB' % (pa / 1024.0, pb / 1024.0))
    ca, cb = ort(a, 'cpu_yuzde'), ort(b, 'cpu_yuzde')
    if ca and cb and cb > ca * 1.5 and cb - ca > 1.0:
        prob.append('CPU artti %.1f -> %.1f' % (ca, cb))
    ta, tb = ort(a, 'tarama_sn'), ort(b, 'tarama_sn')
    if ta and tb and (tb > ta * 1.5 + 0.5):
        prob.append('tarama/sn artti %.2f -> %.2f' % (ta, tb))
    fl = [r for r in b if r.get('degisen_cift') and int(str(r['degisen_cift']).split('/')[0]) > 2]
    if fl:
        prob.append('son yarida titreme: %s' % [r['degisen_cift'] for r in fl])
    return 'SORUN: ' + '; '.join(prob) if prob else 'TAMAM (bellek, CPU, tarama hizi, titreme ilk yariya gore bozulmadi)'


# ------------------------------------------------------------------ S: baslatma

def simgeler_geldi(frame, base, mask, en_az=12):
    return nblobs(cellmap(frame, base, mask)) >= en_az


def radiag_log(n=40):
    out = adb('logcat', '-d', '-s', 'RADIAG:I', timeout=40)
    ls = [l for l in out.splitlines() if 'RADIAG' in l]
    log('  [RADIAG] %d satir; ilk 12 + son %d:' % (len(ls), n))
    for l in ls[:12]:
        log('     ' + l[-200:])
    for l in ls[-n:]:
        log('     ' + l[-200:])


def baslatma_denemesi(label, apk, base, disp, mask, tbox, ad, diag):
    r = {'servis': False, 'ilk_simge_sn': None}
    ok = cold_start2(label, apk, disp, lambda: sahne_resim(ad))
    r['servis'] = ok
    if not ok:
        stop_app()
        return r
    time.sleep(2)
    sahne_resim(ad)
    t0 = time.time()
    last = None
    while time.time() - t0 < 25:
        f = grab()
        if f is None:
            continue
        last = f
        if simgeler_geldi(f, base, mask):
            r['ilk_simge_sn'] = round(time.time() - t0, 1)
            break
    if r['ilk_simge_sn'] is None:
        log('  SIMGE GELMEDI (25 sn). tani:')
        x0, y0, x1, y1 = tbox
        if last is not None:
            for t in ocr_crops([last[y0:y1, x0:x1].copy()]):
                log('   olcum yazisi: %r' % t.strip().replace('\n', ' | '))
            emit_image('%s-gelmedi' % label, last)
        if diag:
            radiag_log()
        ad2 = ad.replace('oyun_1_', 'oyun_2_')
        sahne_resim(ad2)      # ekran degisince geliyor mu?
        t1 = time.time()
        r['ekran_degisince_geldi'] = False
        base2 = None
        while time.time() - t1 < 8:
            f = grab()
            if f is not None and nblobs(cellmap(f, base if base2 is None else base2, mask)) >= 12:
                r['ekran_degisince_geldi'] = round(time.time() - t1, 1)
                break
        stop_app()
    else:
        # gelen simge sayisi sabit mi (10 sn sonra)?
        time.sleep(6)
        f = grab()
        if f is not None:
            r['blob_10sn'] = nblobs(cellmap(f, base, mask))
    log('SONUC %s: %s' % (label, ' '.join('%s=%s' % kv for kv in r.items())))
    stop_app()
    return r


def faz_baslatma(w, h, dens):
    log('\n########## S: SOGUK BASLATMA (statik oyun benzeri sahne) ##########')
    disp = display_info()
    mask, tbox = hud_mask(disp), hud_boxes(disp)
    ad = asset_adi(1, w, h)
    sahne_resim(ad)
    time.sleep(3)
    B = grab()
    if B is None:
        log('sahne goruntusu alinamadi: S iptal')
        return {}
    emit_image('S-sahne', B)
    yeni_apk = APK_YENI_DIAG if os.path.exists(APK_YENI_DIAG) else APK_YENI
    diag = yeni_apk == APK_YENI_DIAG
    log('YENI icin kullanilan APK: %s (tani gunlugu %s)' % (yeni_apk, 'VAR' if diag else 'yok'))
    sonuc = {'YENI': [], 'ESKI': []}
    n_yeni, n_eski = STARTS_YENI, STARTS_ESKI
    plan = []
    # YENI ve ESKI karisik: sirayi dengele
    i = j = 0
    while i < n_yeni or j < n_eski:
        if i < n_yeni:
            plan.append(('YENI', i + 1))
            i += 1
        if j < n_eski and (i * n_eski >= j * n_yeni):
            plan.append(('ESKI', j + 1))
            j += 1
    for (name, k) in plan:
        if sure_doldu():
            log('SURE DOLDU: baslatma denemesi atlandi')
            break
        apk = yeni_apk if name == 'YENI' else APK_ESKI
        try:
            sonuc[name].append(baslatma_denemesi('%s-baslatma%d' % (name, k), apk, B, disp, mask, tbox, ad, diag and name == 'YENI'))
        except Exception:  # noqa
            log('HATA baslatma %s%d:\n%s' % (name, k, traceback.format_exc()))
            stop_app()
    log('\n=== S OZET ===')
    for name, lst in sonuc.items():
        if not lst:
            continue
        gel = [x['ilk_simge_sn'] for x in lst if x['ilk_simge_sn'] is not None]
        gelmeyen = sum(1 for x in lst if x['ilk_simge_sn'] is None)
        servis_yok = sum(1 for x in lst if not x['servis'])
        log('S %s: deneme=%d servis_baslamadi=%d simge_gelmedi=%d | gelme_suresi sn: en_az=%s medyan=%s en_cok=%s'
            % (name, len(lst), servis_yok, gelmeyen - servis_yok if gelmeyen >= servis_yok else gelmeyen,
               min(gel) if gel else None, round(statistics.median(gel), 1) if gel else None, max(gel) if gel else None))
        blobs = [x.get('blob_10sn') for x in lst if x.get('blob_10sn') is not None]
        if blobs:
            log('S %s: 10 sn sonra simge sayisi (blob): en_az=%s en_cok=%s' % (name, min(blobs), max(blobs)))
    for name, lst in sonuc.items():
        if not lst:
            continue
        gel_yok = sum(1 for x in lst if x['servis'] and x['ilk_simge_sn'] is None)
        log('BULGU S %s: %d denemede simge gelmedi: %d (%%%.0f)' % (name, len(lst), gel_yok, 100.0 * gel_yok / len(lst)))
    return sonuc


# ------------------------------------------------------------------ ana

def main():
    log('=== HATA AVI: faz=%s boyut=%s yogunluk=%d ===' % (','.join(FAZ), BOYUT, YOGUNLUK))
    w, h = (int(v) for v in BOYUT.split('x'))
    setup_env(w, h, YOGUNLUK)
    log(adb('install', '-r', SAHNE_APK, timeout=180))
    log('tesseract:', E.shutil.which('tesseract'))
    # isinma (sayilmaz): emulatorun acilis yavasligi ilk olculeni etkilemesin
    try:
        log('\n##### ISINMA (sayilmaz) #####')
        disp = display_info()
        if cold_start2('isinma', APK_YENI, disp, lambda: sahne_resim(asset_adi(1, w, h), noise=True)):
            time.sleep(2)
            sahne_resim(asset_adi(1, w, h), noise=True)
            time.sleep(15)
        stop_app()
    except Exception:  # noqa
        log('HATA isinma:\n' + traceback.format_exc())
    for faz in FAZ:
        if sure_doldu():
            log('SURE DOLDU: faz %s atlandi' % faz)
            continue
        try:
            if faz == 'F':
                faz_titreme(w, h, YOGUNLUK)
            elif faz == 'P':
                faz_konum(w, h, YOGUNLUK, APK_YENI)
            elif faz == 'L':
                faz_uzun(w, h, YOGUNLUK)
            elif faz == 'S':
                faz_baslatma(w, h, YOGUNLUK)
            else:
                log('bilinmeyen faz: %s' % faz)
        except Exception:  # noqa
            log('HATA faz %s:\n%s' % (faz, traceback.format_exc()))
            stop_app()
    log('BITTI (%.0f sn)' % (time.time() - E.T0))


# ------------------------------------------------------------------ selftest

def selftest():
    """Konum analizini yapay goruntulerle dene: bilinen kayma ve egim geri bulunmali, yanlis/eksik simge sayilmali."""
    import tempfile
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import make_scene
    W, H = 720, 1280
    gt = []
    img = np.asarray(make_scene.uret(1, W, H, gt)).copy()
    ogeler = gt
    assert len(ogeler) == 70, len(ogeler)
    vis = (0, 0, W, H)
    mask = hud_mask((W, H, 320))

    def simgeli(dx0, dy0, egim=0.0, atla=(), ekstra=()):
        f = img.copy()
        n = 0
        for o in ogeler:
            if o['k'] == 'top' or not o['tarama'] or not o['izole'] or not gorunen_mi(o, vis):
                continue
            if n in atla:
                n += 1
                continue
            n += 1
            cx = o['cx'] + dx0
            cy = o['cy'] + dy0 + egim * o['cy']
            r = int(0.35 * o['r'])
            x0, x1 = int(round(cx - r)), int(round(cx + r))
            y0, y1 = int(round(cy - r)), int(round(cy + r))
            f[max(0, y0):y1, max(0, x0):x1] = (255, 255, 255)
            f[max(0, y0 + 2):y1 - 2, max(0, x0 + 2):x1 - 2] = (0, 0, 0)
        for (ex, ey) in ekstra:
            f[ey - 8:ey + 8, ex - 8:ex + 8] = (255, 0, 255)
        return f

    # 1) kayma yok
    c = diff_components(simgeli(0, 0), img, mask)
    st = konum_istatistik(c, ogeler, vis, H)
    assert st['iso_oge'] >= 30 and st['eslesen'] == st['iso_oge'] and st['dogru_yerde'] == st['iso_oge'], st
    assert all(abs(v) <= 1.0 for ad in ('ust', 'orta', 'alt') for v in st['kayma_' + ad]), st
    assert st['yanlis_simge'] == 0 and st['eksik'] == [], st
    assert konum_karar(st) == 'TAMAM', konum_karar(st)
    # 2) sabit kayma (3 px saga, 6 px yukari)
    st2 = konum_istatistik(diff_components(simgeli(3, -6), img, mask), ogeler, vis, H)
    assert abs(st2['kayma_orta'][0] - 3) <= 1.2 and abs(st2['kayma_orta'][1] + 6) <= 1.2, st2
    assert konum_karar(st2).startswith('SORUN'), konum_karar(st2)
    # 3) asagi indikce yukari kayan simgeler (gezinme cubugu hatasi): dy = -0.04*y -> altta ~ -48 px
    st3 = konum_istatistik(diff_components(simgeli(0, 0, egim=-0.04), img, mask), ogeler, vis, H)
    assert abs(st3['ay'] - 0.96) < 0.006 and st3['kayma_alt'][1] < -40 and st3['kayma_ust'][1] > -22, st3
    assert 'kayma_alt' in konum_karar(st3), konum_karar(st3)
    assert st3['dogru_yerde'] < st3['iso_oge'], st3        # buyuk kaymada ogelerin cogu "dogru yerde" degil
    # 4) eksik + yanlis simge
    st4 = konum_istatistik(diff_components(simgeli(0, 0, atla=(1, 2, 3), ekstra=((60, 700), (660, 330))), img, mask), ogeler, vis, H)
    assert len(st4['eksik']) == 3 and st4['eslesen'] == st4['iso_oge'] - 3, st4
    assert st4['yanlis_simge'] == 2, st4
    # 5) pencere yalniz ust 1136 px (gezinme cubugu acik): alttaki ogeler sayilmaz, sistem cubugundaki parca "sistem" sayilir
    vis2 = (0, 48, W, 1184)
    f5 = simgeli(0, 0)
    f5[1200:1230, 100:300] = (255, 255, 255)
    st5 = konum_istatistik(diff_components(f5, img, mask), ogeler, vis2, H)
    assert st5['iso_oge'] < st['iso_oge'] and st5['sistem_cubugunda'] >= 1 and st5['yanlis_simge'] == 0, st5
    # 5b) hic simge yok -> olculemedi
    st6 = konum_istatistik([], ogeler, vis, H)
    assert st6['eslesen'] == 0 and konum_karar(st6).startswith('OLCULEMEDI'), st6
    # 6) yer satiri
    t = ('12-01 07:00:00.000 I/SAHNE( 1): resim yuklendi oyun_1_720x1280.png 720x1280\n'
         '12-01 07:00:01.000 I/SAHNE( 1): yer x=0 y=48 w=720 h=1136 ekran=720x1280 resim=720x1280\n')
    assert parse_yer(t) == (0, 48, 720, 1136, 720, 1280, 720, 1280), parse_yer(t)
    assert parse_yer('bos') is None
    # 7) uzun kosu karari
    iyi = [{'pss_kb': 100000, 'cpu_yuzde': 5.0, 'tarama_sn': 2.0, 'degisen_cift': '0/40'} for _ in range(8)]
    assert uzun_karar(iyi).startswith('TAMAM'), uzun_karar(iyi)
    kotu = [dict(r) for r in iyi]
    for r in kotu[4:]:
        r['pss_kb'] = 160000
        r['cpu_yuzde'] = 9.0
    uk = uzun_karar(kotu)
    assert uk.startswith('SORUN') and 'bellek' in uk and 'CPU' in uk, uk
    assert uzun_karar(iyi[:2]).startswith('YETERSIZ')
    log('HUNT SELFTEST TAMAM')


if __name__ == '__main__':
    if '--selftest' in sys.argv:
        selftest()
    else:
        try:
            main()
        except Exception:  # noqa
            log('ANA HATA:\n' + traceback.format_exc())
        sys.exit(0)
