#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""ZORLAMA TESTI (emulatorde, CI'da). Urun APK'sina hicbir sey eklemez.

Amac: uygulamayi "dogru seyi gosteriyor mu" diye degil, "kirilir mi" diye denemek. Bir APK, bir Android surumu.
  Z1 ilk acilis (tanitim dahil, hazir ayar yazilmadan; gercek kullanici yolu)
  Z2 rastgele dokunus (Android'in kendi 'monkey' araci, iki tohum) ayar ekraninda, sonra Resim ekraninda
  Z3 servis calisirken iskence: yuzen dugmeye hizli dokunus, hizli sahne degisimi, dondurme, buyuk yazi, gece modu,
     bellek uyarisi, ekran kapat/ac, Doze, izin geri alma, servis/erisilebilirlik kapat-ac, zorla kapat + yeniden baslat
  Z4 buyuk yazi / buyuk ekran boyu: ekran goruntusu + dokunma alani (48 dp) ve ekrandan tasan yazi denetimi
  Z5 uzun kosu: servis + hareketli sahne; bellek (PSS), is parcacigi, dosya tanitici buyuyor mu
Sonda 'ZORLA-OZET' ve her bulgu icin 'ZORLA-BULGU' satirlari. Cokme yigin izleri 'ZORLA-YIGIN' bloklarinda.

Ortam: ZAPK (apk yolu), ZPKG (paket), ZAD (kisa ad: v10 | yeni | erisim), ZSURE (Z5 dakika), BOYUT, YOGUNLUK.
Yerel deneme (adb olmadan): python3 zorla.py --selftest
"""
import os
import re
import sys
import time
import traceback

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, '..', 'emulator-test'))
sys.path.insert(0, os.path.join(HERE, '..', 'ui-test'))

ZAPK = os.environ.get('ZAPK', '/tmp/apks/yeni.apk')
ZPKG = os.environ.get('ZPKG', 'com.renkayirt.oyun')
ZAD = os.environ.get('ZAD', 'yeni')
ZSURE = float(os.environ.get('ZSURE', '6'))
# Yalniz bazi fazlar (bos: hepsi), ornek "z6" ya da "z1,z6". matris.json "fazlar".
ZFAZ = [f.strip() for f in os.environ.get('ZFAZ', '').split(',') if f.strip()]
ZZ6A_TEKRAR = max(1, int(os.environ.get('ZZ6A_TEKRAR', '1') or 1))
APK_KAYDEDICI = os.environ.get('APK_KAYDEDICI', '/tmp/apks/kaydedici.apk')
BOYUT = os.environ.get('BOYUT', '720x1560')
YOGUNLUK = int(os.environ.get('YOGUNLUK', '320'))
SERVIS_SINIF = 'com.renkayirt.oyun.RenkErisimService'

R = []        # (ad, gecti, ayrinti)
YIGIN = {}    # imza -> yigin izi (tekil)


def _modules():
    import emutest as E  # noqa
    import hunt as H  # noqa
    import ui_check as U  # noqa
    E.PKG = ZPKG
    U.PKG = ZPKG
    E.DEADLINE = time.time() + 70 * 60
    return E, H, U


E = H = U = None
API = 0


def log(s):
    print(s, flush=True)


def check(ad, ok, ayrinti=''):
    R.append((ad, bool(ok), ayrinti))
    log('  %s %s %s' % ('GECTI' if ok else 'KALDI', ad, ayrinti))
    return bool(ok)


# ------------------------------------------------------------------ saf yardimcilar (selftest ile denenir)

def monkey_ozet(out):
    """monkey ciktisindan cokme / donma sayisi ve ilk cokme yiginini cikarir."""
    crash = len(re.findall(r'^// CRASH:', out, re.M))
    anr = len(re.findall(r'^// NOT RESPONDING:', out, re.M)) + len(re.findall(r'^ANR in ', out, re.M))
    yig = []
    yakala = False
    for l in out.splitlines():
        if l.startswith('// CRASH:'):
            yakala = True
        if yakala:
            if l.startswith('//'):
                yig.append(l[3:])
            elif yig:
                break
    m = re.search(r'Events injected: (\d+)', out)
    return {'crash': crash, 'anr': anr, 'olay': int(m.group(1)) if m else None, 'yigin': '\n'.join(yig[:40])}


def crash_bloklari(text, pkg):
    """logcat -b crash ciktisini 'FATAL EXCEPTION' bloklarina boler; yalniz bu paketinkiler."""
    bloklar, cur = [], []
    for l in text.splitlines():
        if 'FATAL EXCEPTION' in l or ('*** *** ***' in l):
            if cur:
                bloklar.append('\n'.join(cur))
            cur = [l]
        elif cur:
            cur.append(l)
    if cur:
        bloklar.append('\n'.join(cur))
    return [b for b in bloklar if pkg in b]


def imza(yigin):
    """Ayni hatayi bir kez yazmak icin: istisna turu + ilk 'at com.renkayirt' satiri."""
    tur = re.search(r'([\w.$]+(?:Exception|Error)[^\n]*)', yigin)
    yer = re.search(r'at (com\.renkayirt[\w.$]+)\(([^)]*)\)', yigin)
    return '%s @ %s' % ((tur.group(1)[:90] if tur else '?'), (yer.group(1) + ':' + yer.group(2) if yer else '?'))


def pss_kb(meminfo):
    m = re.search(r'TOTAL(?: PSS)?:?\s+(\d+)', meminfo)
    return int(m.group(1)) if m else None


def egim(xs, ys):
    """En kucuk kareler egimi (y birimi / x birimi)."""
    n = len(xs)
    if n < 3:
        return 0.0
    mx, my = sum(xs) / n, sum(ys) / n
    sxx = sum((x - mx) ** 2 for x in xs)
    return 0.0 if sxx == 0 else sum((x - mx) * (y - my) for x, y in zip(xs, ys)) / sxx


def bounds_of(s):
    m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', s or '')
    return tuple(int(v) for v in m.groups()) if m else None


def dokum_denetimi(xml, pkg, w, h, dens):
    """uiautomator dokumunden: (kucuk dokunma alanlari, ekrandan tasan yazilar). Google'in erisilebilirlik denetimi
    (Accessibility Scanner / ATF) ayni olcutu kullanir: dokunulabilir oge en az 48x48 dp."""
    import xml.etree.ElementTree as ET
    try:
        root = ET.fromstring(xml)
    except Exception:  # noqa
        return [], []
    esik = int(48 * dens / 160.0 * 0.95)
    kucuk, tasan = [], []
    for n in root.iter('node'):
        if n.get('package') != pkg:
            continue
        b = bounds_of(n.get('bounds'))
        if not b:
            continue
        x0, y0, x1, y1 = b
        ad = (n.get('text') or n.get('content-desc') or n.get('resource-id') or n.get('class', '')).strip()[:40]
        gorunur = y1 > 0 and y0 < h and x1 > x0 and y1 > y0
        if n.get('clickable') == 'true' and gorunur and y0 >= 0 and y1 <= h:
            if (x1 - x0) < esik or (y1 - y0) < esik:
                kucuk.append('%s %dx%d' % (ad, x1 - x0, y1 - y0))
        if n.get('text') and gorunur and (x1 > w + 2 or x0 < -2):
            tasan.append('%s [%d..%d]' % (ad, x0, x1))
    return kucuk, tasan


# Renk korlugu benzetimi (Machado, Oliveira, Fernandes 2009, siddet 1.0; dogrusal RGB uzerinde) ve WCAG karsitlik orani.
CVD = {
    'protan': ((0.152286, 1.052583, -0.204868), (0.114503, 0.786281, 0.099216), (-0.003882, -0.048116, 1.051998)),
    'deutan': ((0.367322, 0.860646, -0.227968), (0.280085, 0.672501, 0.047413), (-0.011820, 0.042940, 0.968881)),
    'tritan': ((1.255528, -0.076749, -0.178779), (-0.078411, 0.930809, 0.147602), (0.004733, 0.691367, 0.303900)),
}


def _lin(c):
    c = c / 255.0
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def goreli_parlaklik(rgb, cvd=None):
    r, g, b = (_lin(float(v)) for v in rgb)
    if cvd:
        m = CVD[cvd]
        r, g, b = (max(0.0, min(1.0, m[i][0] * r + m[i][1] * g + m[i][2] * b)) for i in range(3))
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def karsitlik(a, b, cvd=None):
    la, lb = goreli_parlaklik(a, cvd), goreli_parlaklik(b, cvd)
    hi, lo = max(la, lb), min(la, lb)
    return (hi + 0.05) / (lo + 0.05)


def on_arka(px):
    """Bir yazi kutusundaki piksellerden (N,3) arka plan (en sik renk) ve yazi rengi: parlaklikca arka plandan en uzak
    %8'lik piksellerin ortancasi (ince harfler az piksel tutar; kutuya taşan kart kenari yazi sanilmasin). Kaba ama
    Google'in TextContrastCheck'ine benzer."""
    import numpy as np
    q = (px // 16).astype(np.int32)
    key = q[:, 0] * 256 + q[:, 1] * 16 + q[:, 2]
    vals, cnt = np.unique(key, return_counts=True)
    if len(vals) == 0:
        return None, None
    bgk = vals[int(np.argmax(cnt))]
    bg = px[key == bgk].mean(axis=0)
    lum = px.astype(np.float32) @ np.array([0.2126, 0.7152, 0.0722], dtype=np.float32)
    lbg = float(np.array([0.2126, 0.7152, 0.0722]) @ bg)
    d = np.abs(lum - lbg)
    if d.max() < 25:
        return bg, None
    esik = np.percentile(d, 92)
    uzak = px[d >= max(esik, 25)]
    if len(uzak) < max(6, len(px) // 300):
        return bg, None
    return bg, np.median(uzak, axis=0)


# ------------------------------------------------------------------ adb yardimcilari

def sh(c, timeout=60):
    return E.sh(c, timeout=timeout)


def pid():
    return E.pid_of(ZPKG)


def erisim_mi():
    return ZAD == 'erisim'


def servis_var():
    out = sh('dumpsys activity services %s' % ZPKG)
    if 'CaptureService' in out and 'ServiceRecord' in out:
        return True
    return False


def erisim_bagli():
    return SERVIS_SINIF.split('.')[-1] in sh('dumpsys accessibility | grep -i "bound\\|enabled" | head -20')


def cokme_topla(etiket):
    """crash tamponunu okur, yeni yiginlari YIGIN'a ekler, tamponu temizler. Donus: (yeni cokme sayisi, anr sayisi)."""
    out = E.adb('logcat', '-d', '-b', 'crash')
    bl = crash_bloklari(out, ZPKG)
    lc = E.adb('logcat', '-d', '-t', '6000')
    anr = [l for l in lc.splitlines() if ('ANR in %s' % ZPKG) in l or ("isn't responding" in l and ZPKG in l)]
    yeni = 0
    for b in bl:
        k = imza(b)
        if k not in YIGIN:
            YIGIN[k] = '[%s] %s' % (etiket, b[:3500])
            yeni += 1
    if anr:
        k = 'ANR @ %s' % etiket
        if k not in YIGIN:
            i = lc.find('ANR in %s' % ZPKG)
            YIGIN[k] = '[%s] %s' % (etiket, lc[max(0, i - 200): i + 2500] if i >= 0 else '\n'.join(anr[:10]))
    E.adb('logcat', '-c', '-b', 'crash')
    E.adb('logcat', '-c')
    return len(bl), len(anr)


def temiz(etiket):
    c, a = cokme_topla(etiket)
    return check('%s: cokme/donma yok' % etiket, c == 0 and a == 0, 'cokme=%d donma=%d' % (c, a))


def kur():
    sh('am force-stop %s' % ZPKG)
    E.adb('uninstall', ZPKG)
    log(E.adb('install', '-r', '-g', ZAPK, timeout=240)[-300:])
    for izin in ('POST_NOTIFICATIONS', 'CAMERA'):
        sh('pm grant %s android.permission.%s' % (ZPKG, izin))
    sh('appops set %s SYSTEM_ALERT_WINDOW allow' % ZPKG)
    sh('appops set %s PROJECT_MEDIA allow' % ZPKG)


def ayar_yaz(ekstra=''):
    """Turkce arayuz + tanitim gosterilmis + olcum yazisi acik (dokunuslar Turkce metin arar)."""
    import tempfile
    xml = ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n"
           "    <int name=\"dil\" value=\"1\" />\n    <boolean name=\"olcum\" value=\"true\" />\n"
           "    <boolean name=\"rehber\" value=\"true\" />\n%s</map>\n" % ekstra)
    fd, yol = tempfile.mkstemp(suffix='.xml')
    with os.fdopen(fd, 'w') as f:
        f.write(xml)
    E.adb('push', yol, '/data/local/tmp/ayar_z.xml')
    sh('chmod 644 /data/local/tmp/ayar_z.xml')
    sh('run-as %s mkdir -p shared_prefs' % ZPKG)
    sh('run-as %s cp /data/local/tmp/ayar_z.xml shared_prefs/ayar.xml' % ZPKG)


def erisim_ac():
    for _ in range(4):
        sh('settings put secure enabled_accessibility_services %s/%s' % (ZPKG, SERVIS_SINIF))
        sh('settings put secure accessibility_enabled 1')
        time.sleep(4)
        if 'RenkErisimService' in sh('settings get secure enabled_accessibility_services'):
            return True
    return False


def servis_baslat(w, h):
    """normal/v10: MediaProjection yolu (E.start_capture). erisim: once erisilebilirlik dugmesi, yoksa normal yol."""
    disp = E.display_info()
    if erisim_mi():
        erisim_ac()
        sh('am start -n %s/com.renkayirt.oyun.MainActivity' % ZPKG)
        time.sleep(3)
        node = U.find_visible(w, h, lambda t: t.startswith('2. Başlat (erişilebilirlik)'))
        if node is not None:
            U.tap_node(node)
            time.sleep(3)
            if servis_var():
                return 'erisim'
        # Android 10 ve altinda erisilebilirlik dugmesi yok (12 Aralik): "Ya da: ekran yakalama ile baslat"
        node = U.find_visible(w, h, lambda t: t.startswith('Ya da: ekran yakalama'))
        if node is not None:
            U.tap_node(node)
            time.sleep(2)
            if izin_penceresi() and servis_var():
                return 'yansitma'
        gor = U.sweep(w, h)
        log('  [bilgi] erisim dugmesi yok/calismadi; ekrandaki yazilar: %s' % ' | '.join(list(gor)[:25]))
        return None
    ok = E.start_capture(disp)
    return 'yansitma' if ok else None


def perde_kapat():
    """Bildirim / hizli ayar perdesini kapatir. monkey ust kenardan kaydirip perdeyi acik birakabiliyor (12 Aralik ilk
    kosuda boyle oldu: sonraki adimlar uygulama yerine hizli ayarlari gordu)."""
    sh('cmd statusbar collapse')


def izin_penceresi(kosul=None):
    """Ekran yakalama izin penceresi: "Tek uygulama" seciliyse "Tum ekran"a cevir, sonra Baslat. True: kosul saglandi
    (varsayilan: bizim servis acildi)."""
    kosul = kosul or servis_var
    for _ in range(12):
        ns = E.parse_nodes(E.ui_dump())
        lab = {E.label_of(n): n for n in ns if E.label_of(n)}
        tek = [k for k in lab if k.lower() in ('a single app', 'tek uygulama')]
        tum = [k for k in lab if k.lower() in ('entire screen', 'tüm ekran')]
        if tum and tek:  # acilir liste acik: "Tum ekran"i sec
            E.tap(*E.center(lab[tum[0]]))
            time.sleep(1.5)
            continue
        if tek and not tum:
            E.tap(*E.center(lab[tek[0]]))  # acilir listeyi ac
            time.sleep(1.5)
            continue
        bas = [k for k in lab if k.lower() in ('start now', 'start', 'şimdi başlat', 'başlat')]
        if bas:
            E.tap(*E.center(lab[bas[0]]))
            time.sleep(3)
            if kosul():
                return True
        time.sleep(1)
        if kosul():
            return True
    return kosul()


def uygulama_on():
    perde_kapat()
    sh('am start -n %s/com.renkayirt.oyun.MainActivity' % ZPKG)
    time.sleep(3)


def monkey(etiket, tohum, olay, ekstra=''):
    cmd = ('monkey -p %s -s %d --throttle 70 --pct-syskeys 0 --pct-appswitch 2 --pct-anyevent 0 '
           '--ignore-crashes --ignore-timeouts --ignore-security-exceptions --monitor-native-crashes %s -v %d'
           % (ZPKG, tohum, ekstra, olay))
    t0 = time.time()
    # monkey surerken perde her 2 sn kapatilir (ust kenardan kaydirma perdeyi acar, monkey paketi disina cikamaz ama
    # perde sistem arayuzudur; acik kalirsa dokunuslar uygulamaya gitmez)
    # Android 10 emulatorunde monkey 900 sn'de bitmedi ve arka planda surmeye devam etti: ekran hic "bosta" olmadigi icin
    # uiautomator dokumu bos dondu, sonraki adimlar calismadi (12 Aralik 1. tur). Cihazda 'timeout' + sonunda oldurme.
    out = sh('(while true; do cmd statusbar collapse; sleep 2; done) & P=$!; timeout 420 %s; kill $P' % cmd, timeout=480)
    sh('pkill -f com.android.commands.monkey; killall com.android.commands.monkey')
    time.sleep(2)
    perde_kapat()
    o = monkey_ozet(out)
    log('  [bilgi] %s monkey tohum=%d: olay=%s cokme=%d donma=%d sure=%.0fsn'
        % (etiket, tohum, o['olay'], o['crash'], o['anr'], time.time() - t0))
    if o['yigin']:
        k = 'monkey ' + imza(o['yigin'])
        YIGIN.setdefault(k, '[%s] %s' % (etiket, o['yigin']))
    c, a = cokme_topla(etiket)
    return check('%s: rastgele %d dokunus, cokme/donma yok' % (etiket, olay),
                 o['crash'] == 0 and o['anr'] == 0 and c == 0 and a == 0,
                 'monkey cokme=%d donma=%d logcat cokme=%d donma=%d' % (o['crash'], o['anr'], c, a))


def karsitlik_denetimi(xml, frame, w, h):
    """Gorunur her yazi dugumu icin yazi/arka plan karsitligi; normal gorus ve 3 renk korlugu turunde. Donus:
    {metin: 'n/p/d/t'} yalniz en kotu oran < 4.5 olanlar."""
    import xml.etree.ElementTree as ET
    if frame is None or not xml:
        return {}
    out = {}
    root = ET.fromstring(xml)
    for n in root.iter('node'):
        if n.get('package') != ZPKG or not n.get('text'):
            continue
        b = bounds_of(n.get('bounds'))
        if not b:
            continue
        x0, y0, x1, y1 = max(0, b[0]), max(0, b[1]), min(frame.shape[1], b[2]), min(frame.shape[0], b[3])
        if x1 - x0 < 8 or y1 - y0 < 8:
            continue
        bg, fg = on_arka(frame[y0:y1, x0:x1].reshape(-1, 3))
        if bg is None or fg is None:
            continue
        oran = [karsitlik(fg, bg)] + [karsitlik(fg, bg, c) for c in ('protan', 'deutan', 'tritan')]
        if min(oran) < 4.5:
            out[n.get('text')[:30]] = '/'.join('%.1f' % o for o in oran)
    return out


def ekran_resmi(ad, scale=2):
    E.emit_image('%s_%s_%d' % (ad, ZAD, API), E.grab(), scale=scale)


# ------------------------------------------------------------------ fazlar

def z1_ilk_acilis(w, h):
    log('\n########## Z1: ILK ACILIS (tanitim dahil) ##########')
    E.adb('logcat', '-c')
    uygulama_on()
    time.sleep(2)
    ekran_resmi('z1_ilk')
    check('Z1 uygulama acildi', pid() is not None)
    temiz('Z1')


def z2_monkey(w, h):
    log('\n########## Z2: RASTGELE DOKUNUS ##########')
    uygulama_on()
    monkey('Z2a ayar ekrani', 11, 2500)
    sh('am force-stop %s' % ZPKG)
    ayar_yaz()
    uygulama_on()
    monkey('Z2b ayar ekrani (Turkce)', 23, 2500)
    sh('am force-stop %s' % ZPKG)
    # Resim ekrani: kendi cizdigimiz resimle (telifsiz) Paylas yolu
    yol = '/tmp/z_resim.png'
    try:
        U._test_resmi(yol)
        E.adb('push', yol, '/sdcard/Download/z_resim.png')
        sh('am start -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM '
           'file:///sdcard/Download/z_resim.png -n %s/com.renkayirt.oyun.ResimActivity' % ZPKG)
        time.sleep(4)
        top = sh('dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity"')
        if 'ResimActivity' in top:
            ekran_resmi('z2_resim')
            monkey('Z2c resim ekrani', 37, 1200, '--pct-touch 40 --pct-motion 40')
        else:
            log('  [bilgi] resim ekrani acilmadi (bu surumde yok olabilir): %s' % top.strip()[:160])
    except Exception:  # noqa
        log(traceback.format_exc())
    sh('am force-stop %s' % ZPKG)


Z3_TABAN = {}   # 'base': etiketsiz sahne goruntusu, 'mask': yuzen dugme bolgesi, 'ad': sahne adi


def etiket_sayisi():
    """Sahnenin etiketsiz goruntusune gore degisen bolge (etiket) sayisi; olculemezse None."""
    b = Z3_TABAN.get('base')
    if b is None:
        return None
    H.sahne_resim(Z3_TABAN['ad'])
    time.sleep(2.5)
    f = E.grab()
    if f is None or f.shape != b.shape:
        return None
    return E.nblobs(E.cellmap(f, b, Z3_TABAN['mask']))


def adim(etiket, komut_listesi, bekle=4.0, servis_beklenir=True):
    for c in komut_listesi:
        sh(c)
    time.sleep(bekle)
    canli = pid() is not None
    sv = servis_var()
    es = etiket_sayisi() if sv else None
    c, a = cokme_topla('Z3 ' + etiket)
    log('  [z3] %-34s surec=%s servis=%s etiket=%s cokme=%d donma=%d' % (etiket, canli, sv, es, c, a))
    check('Z3 %s: cokme/donma yok' % etiket, c == 0 and a == 0, 'cokme=%d donma=%d' % (c, a))
    return sv


def z3_iskence(w, h):
    log('\n########## Z3: SERVIS CALISIRKEN ISKENCE ##########')
    sh('am force-stop %s' % ZPKG)
    ayar_yaz()
    ad = H.asset_adi(1, w, h)
    H.sahne_resim(ad)
    time.sleep(3)
    Z3_TABAN.update(base=E.grab(), mask=E.hud_mask(E.display_info()), ad=ad)
    E.adb('logcat', '-c')
    yol = servis_baslat(w, h)
    check('Z3 servis basladi', yol is not None, str(yol))
    if yol is None:
        temiz('Z3 baslatma')
        return
    H.sahne_resim(ad)
    time.sleep(4)
    ekran_resmi('z3_basladi')
    disp = E.display_info()
    x0, y0, x1, y1 = E.hud_mask(disp)
    bx, by = x0 + 24 + round(26 * disp[2] / 160.0), y0 + 24 + round(26 * disp[2] / 160.0)
    # 1) yuzen dugmeye hizli dokunuslar (ac/kapa yarisi)
    adim('yuzen dugme 30 hizli dokunus', ['for i in $(seq 1 30); do input tap %d %d; sleep 0.15; done' % (bx, by)], 5)
    adim('yuzen dugme 2 dokunus (geri ac)', ['input tap %d %d; sleep 0.3; input tap %d %d' % (bx, by, bx, by)], 4)
    # 2) hizli sahne degisimi
    a2 = H.asset_adi(2, w, h)
    for i in range(20):
        H.sahne_resim(ad if i % 2 else a2)
        time.sleep(0.35)
    adim('20 hizli sahne degisimi', [], 4)
    # 3) dondurme
    adim('ekran yatay', ['settings put system accelerometer_rotation 0', 'settings put system user_rotation 1'], 5)
    ekran_resmi('z3_yatay')
    adim('ekran dikey', ['settings put system user_rotation 0'], 4)
    # 4) buyuk yazi ve gece modu (yapilandirma degisimi)
    adim('yazi boyu 2.0', ['settings put system font_scale 2.0'], 5)
    adim('yazi boyu 1.0', ['settings put system font_scale 1.0'], 4)
    adim('gece modu ac', ['cmd uimode night yes'], 5)
    adim('gece modu kapa', ['cmd uimode night no'], 4)
    adim('ekran yogunlugu buyuk', ['wm density %d' % int(YOGUNLUK * 1.3)], 5)
    adim('ekran yogunlugu normal', ['wm density %d' % YOGUNLUK], 5)
    # 5) bellek uyarilari
    adim('bellek: RUNNING_CRITICAL', ['am send-trim-memory %s RUNNING_CRITICAL' % ZPKG], 3)
    adim('bellek: COMPLETE (ana ekrana gec)', ['input keyevent 3', 'am send-trim-memory %s COMPLETE' % ZPKG], 4)
    H.sahne_resim(ad)
    # 6) ekran kapat/ac ve Doze
    adim('ekran kapali 20 sn', ['input keyevent 26', 'sleep 20', 'input keyevent 224', 'wm dismiss-keyguard'], 4)
    adim('Doze (derin uyku) zorla', ['dumpsys battery unplug', 'dumpsys deviceidle force-idle', 'sleep 15',
                                     'dumpsys deviceidle unforce', 'dumpsys battery reset'], 4)
    # 7) baska uygulama acip kapama (oyun gecisi gibi)
    adim('ayarlar uygulamasi ac/kapa', ['am start -a android.settings.SETTINGS', 'sleep 3', 'input keyevent 4'], 3)
    H.sahne_resim(ad)
    time.sleep(3)
    sv = servis_var()
    check('Z3 iskenceden sonra servis hala calisiyor', sv or erisim_bagli(), 'servis=%s' % sv)
    es = etiket_sayisi()
    check('Z3 iskenceden sonra etiketler ekranda (servis ON ise)', not sv or es is None or es >= 3, 'etiket=%s' % es)
    ekran_resmi('z3_iskence_sonu')
    # 7b) Android'in kendi "Renk duzeltme" (renk korleri cok kullanir) ve "Renkleri ters cevir" acikken etiketler
    # dogru mu? Ekran yakalama renk duzeltmesinden ONCEKI goruntuyu mu goruyor: goruntulere bakilir.
    a3 = H.asset_adi(2, w, h)
    for ad_, kom in (('renk_duzeltme_deutan', ['settings put secure accessibility_display_daltonizer 12',
                                               'settings put secure accessibility_display_daltonizer_enabled 1']),
                     ('ters_renk', ['settings put secure accessibility_display_daltonizer_enabled 0',
                                    'settings put secure accessibility_display_inversion_enabled 1'])):
        for c in kom:
            sh(c)
        H.sahne_resim(a3)
        time.sleep(2)
        H.sahne_resim(ad)
        time.sleep(8)
        ekran_resmi('z3_%s' % ad_)
        adim(ad_, [], 1)
    sh('settings put secure accessibility_display_inversion_enabled 0')
    sh('settings put secure accessibility_display_daltonizer_enabled 0')
    H.sahne_resim(a3)
    time.sleep(2)
    H.sahne_resim(ad)
    time.sleep(8)
    ekran_resmi('z3_renk_normal')
    # 8) erisilebilirlik kapat/ac (yalniz erisim surumu)
    if erisim_mi():
        adim('erisilebilirlik kapat', ['settings put secure enabled_accessibility_services null'], 5)
        adim('erisilebilirlik geri ac', ['settings put secure enabled_accessibility_services %s/%s' % (ZPKG, SERVIS_SINIF)], 6)
    # 9) bildirim izni geri al (Android 13+: sistem sureci oldurur) ve geri ver
    if API >= 33:
        adim('bildirim izni geri al', ['pm revoke %s android.permission.POST_NOTIFICATIONS' % ZPKG], 4)
        sh('pm grant %s android.permission.POST_NOTIFICATIONS' % ZPKG)
    # 10) sistem tarafindan oldurme ve zorla kapatma, sonra yeniden baslatma
    adim('arka planda oldur (am kill)', ['input keyevent 3', 'am kill %s' % ZPKG], 3)
    adim('zorla kapat', ['am force-stop %s' % ZPKG], 3)
    # 11) ekran yakalama izni yokken baslatma denemesi (normal yol): cokmemeli
    if not erisim_mi():
        sh('appops set %s PROJECT_MEDIA deny' % ZPKG)
        uygulama_on()
        mb = [n for n in U.app_nodes() if n['text'].startswith('2. Ba') or n['text'].startswith('2. Start')]
        if mb:
            E.tap(*E.center(mb[0]))
            time.sleep(3)
            ekran_resmi('z3_izin_yok')
            # sistem onay penceresi cikarsa "iptal" (Cancel)
            for n in E.parse_nodes(E.ui_dump()):
                if E.label_of(n).lower() in ('cancel', 'iptal', "don't allow"):
                    E.tap(*E.center(n))
                    time.sleep(2)
                    break
        adim('izinsiz baslatma denemesi', [], 3, servis_beklenir=False)
        sh('appops set %s PROJECT_MEDIA allow' % ZPKG)
        sh('am force-stop %s' % ZPKG)
    # 12) yeniden baslatilabiliyor mu
    H.sahne_resim(ad)
    time.sleep(2)
    yol2 = servis_baslat(w, h)
    check('Z3 zorla kapatmadan sonra yeniden baslatilabildi', yol2 is not None, str(yol2))
    temiz('Z3 son')


KAYDEDICI = 'com.renkayirt.kaydedici'


def kaydedici_calisiyor():
    return 'KayitServisi' in sh('dumpsys activity services %s' % KAYDEDICI)


def kaydedici_karesi(ad):
    """Kaydedicinin son yazdigi kare (bizim etiketler kayda girmis mi diye goruntu)."""
    import io
    from PIL import Image
    try:
        _, raw, _ = E.run(['adb', 'exec-out', 'run-as', KAYDEDICI, 'cat', 'files/kare.png'], 40, binary=True)
        if raw and raw[:4] == b'\x89PNG':
            E.emit_image('%s_%s_%d' % (ad, ZAD, API), Image.open(io.BytesIO(raw)).convert('RGB'), scale=1)
            return True
    except Exception:  # noqa
        log(traceback.format_exc()[-300:])
    log('  [bilgi] kaydedici karesi alinamadi')
    return False


def bildirim_var(metin):
    return metin in sh('dumpsys notification --noredact', timeout=60)


def z6a_kanit(p0):
    """Bizim servis neden durdu: surec oldu mu, sistem ne dedi (12 Aralik 7. tur: Erisim'de kaydedici baslayinca
    servis bildirimsiz durdu)."""
    p1 = pid()
    log('  [z6a-kanit] surec once=%s simdi=%s (%s) | erisilebilirlik bagli=%s' % (
        p0, p1, 'AYNI' if p0 and p0 == p1 else 'DEGISTI/YOK', erisim_bagli()))
    log('  [z6a-kanit] gorevler: %s' % ' | '.join(
        l.strip()[:120] for l in sh('dumpsys activity recents').splitlines() if 'Recent #' in l)[:700])
    out = E.adb('logcat', '-d', '-b', 'main,system,events', '-v', 'time')
    ad = ZPKG.split('.')[-1]
    desen = re.compile(r'(%s|CaptureService|RenkErisim|RenkAyirt|lowmemorykiller|am_kill|am_proc_died|am_stop_|'
                       r'Background start|stopForeground|MediaProjection|Kaydedici)' % re.escape(ZPKG), re.I)
    sat = [l for l in out.splitlines() if desen.search(l) and 'uiautomator' not in l]
    for l in sat[-45:]:
        log('  [z6a-kanit] ' + l[:230])
    log('  [z6a-kanit] (%d satir, paket kisa adi %s)' % (len(sat), ad))


def _z6a(w, h, yol):
    """Z6a: baska uygulama ekran kaydina baslar (kaydedici, MediaProjection)."""
    if not os.path.exists(APK_KAYDEDICI):
        return
    E.adb('logcat', '-c', '-b', 'main,system,events')
    p0 = pid()
    sh('appops set %s PROJECT_MEDIA allow' % KAYDEDICI)
    sh('pm grant %s android.permission.POST_NOTIFICATIONS' % KAYDEDICI)
    sh('am start -n %s/.KayitActivity' % KAYDEDICI)
    time.sleep(2)
    kb = izin_penceresi(kaydedici_calisiyor)
    time.sleep(8)
    sv = servis_var()
    if not sv:
        z6a_kanit(p0)
    es = etiket_sayisi() if sv else None
    bild = bildirim_var('Ekran yakalama durdu') or bildirim_var('Screen capture stopped')
    lc = E.adb('logcat', '-d', '-s', 'Kaydedici:I')
    log('  [z6a] kaydedici basladi=%s calisiyor=%s | bizim servis=%s etiket=%s | "durdu" bildirimi=%s'
        % (kb, kaydedici_calisiyor(), sv, es, bild))
    log('  [z6a] kaydedici gunlugu: %s' % ' | '.join(l[-60:] for l in lc.splitlines() if 'Kaydedici' in l)[:600])
    kaydedici_karesi('z6a_kayittaki_goruntu')
    ekran_resmi('z6a_ekran')
    R.append(('Z6a kayit basladi; bizim servis=%s etiket=%s bildirim=%s' % (sv, es, bild), True, ''))
    if yol == 'erisim':
        # Erisim yolunda ekran yansitma yok: baska uygulamanin kaydi bizi durdurmamali
        check('Z6a Erisim: baska uygulama kayda baslayinca servis surdu', sv)
        check('Z6a Erisim: kayit surerken etiketler geri geldi', es is not None and es >= 3, 'etiket=%s' % es)
    elif not sv:
        check('Z6a yakalama durunca "yeniden baslat" bildirimi cikti', bild)
    temiz('Z6a')
    # Kayit surerken RenkAyirt'i yeniden baslat: kayit durur mu?
    if not sv:
        E.adb('logcat', '-c')
        yol2 = servis_baslat(w, h)
        time.sleep(6)
        lc = E.adb('logcat', '-d', '-s', 'Kaydedici:I')
        durdu = 'KAYIT DURDU' in lc
        es2 = etiket_sayisi() if servis_var() else None
        log('  [z6a] kayit surerken RenkAyirt yeniden: yol=%s etiket=%s | kaydedici durdu=%s calisiyor=%s'
            % (yol2, es2, durdu, kaydedici_calisiyor()))
        R.append(('Z6a kayit surerken RenkAyirt baslatildi: kaydedici durdu=%s' % durdu, True, ''))
        temiz('Z6a yeniden')
    sh('am start -n %s/.KayitActivity --ez durdur true' % KAYDEDICI)
    time.sleep(3)
    sh('am force-stop %s' % KAYDEDICI)


def z6_gercek_hayat(w, h):
    """Kullanici ayni anda baska bir sey yaparsa (12 Aralik, Hasan: "ekran kaydi yaparken nasil davraniyor"):
    Z6a baska uygulamanin ekran kaydi (kaydedici taklidi, MediaProjection), Z6b sistem ekran kaydi (screenrecord),
    Z6c ekran goruntusu tusu, Z6d bildirim perdesi acik, Z6e pil tasarrufu."""
    log('\n########## Z6: GERCEK HAYAT (ekran kaydi, ekran goruntusu, perde, pil tasarrufu) ##########')
    if not os.path.exists(APK_KAYDEDICI):
        log('  [bilgi] kaydedici APK yok, Z6a atlandi')
    sh('am force-stop %s' % ZPKG)
    ayar_yaz()
    ad = H.asset_adi(1, w, h)
    H.sahne_resim(ad)
    time.sleep(3)
    Z3_TABAN.update(base=E.grab(), mask=E.hud_mask(E.display_info()), ad=ad)
    yol = servis_baslat(w, h)
    check('Z6 servis basladi', yol is not None, str(yol))
    if yol is None:
        return
    es0 = etiket_sayisi()
    log('  [z6] baslangic etiket=%s yol=%s' % (es0, yol))
    for tur in range(ZZ6A_TEKRAR):
        if tur > 0:
            if not servis_var():
                servis_baslat(w, h)
                time.sleep(3)
            log('  [z6a] tekrar %d/%d' % (tur + 1, ZZ6A_TEKRAR))
        _z6a(w, h, yol)
    # sonraki adimlar icin bizim servis acik olsun
    if not servis_var():
        servis_baslat(w, h)
        time.sleep(3)
    # Z6b: sistem ekran kaydi (adb screenrecord; bazi telefonlarin kendi kaydedicisi gibi sistem duzeyinde)
    E.adb('logcat', '-c')
    sh('screenrecord --time-limit 12 /sdcard/z6b.mp4 > /dev/null 2>&1 &')
    time.sleep(5)
    es = etiket_sayisi() if servis_var() else None
    log('  [z6b] screenrecord surerken: servis=%s etiket=%s' % (servis_var(), es))
    time.sleep(9)
    check('Z6b sistem ekran kaydi sirasinda etiketler surdu', es is None or es >= 3, 'etiket=%s' % es)
    temiz('Z6b')
    # Z6c: ekran goruntusu tusu
    adim_z6 = lambda et, komutlar, bek, eb=True: _z6_adim(et, komutlar, bek, eb)  # noqa: E731
    adim_z6('Z6c ekran goruntusu tusu', ['input keyevent 120'], 5)
    # Z6d: bildirim perdesi acik
    adim_z6('Z6d bildirim perdesi acik', ['cmd statusbar expand-notifications'], 4)
    ekran_resmi('z6d_perde')
    perde_kapat()
    # Z6e: pil tasarrufu
    adim_z6('Z6e pil tasarrufu acik', ['dumpsys battery unplug', 'settings put global low_power 1'], 8)
    adim_z6('Z6e pil tasarrufu kapali', ['settings put global low_power 0', 'dumpsys battery reset'], 5)
    if os.path.exists(APK_KAYDEDICI):
        # Z6f: baska uygulamanin ust katmani (mavi isik filtresi gibi tum ekrani turuncuya boyar + sohbet balonu).
        # Ekran yakalama bu katmani da gorur: renkler kayar mi? Goruntuye bakilir; etiket sayisi yazilir.
        H.sahne_resim(ad)
        time.sleep(3)
        ekran_resmi('z6f_once')
        f0 = E.grab()
        sh('appops set %s SYSTEM_ALERT_WINDOW allow' % KAYDEDICI)
        adim_z6('Z6f baska uygulamanin turuncu filtresi + balon', ['am start -n %s/.FiltreActivity' % KAYDEDICI], 8, False)
        ekran_resmi('z6f_filtre')
        f1 = E.grab()
        try:
            fark = float(abs(f1.astype('int16') - f0.astype('int16')).mean()) if f0 is not None and f1 is not None \
                and f0.shape == f1.shape else -1.0
        except Exception:  # noqa
            fark = -1.0
        # filtre gorunmediyse Z6f gecersiz (7. turdaki gibi): testin kendisi bozuk demektir
        check('Z6f turuncu filtre ekranda gorundu (test gecerli)', fark > 8, 'ortalama fark=%.1f' % fark)
        adim_z6('Z6f filtre kaldirildi', ['am start -n %s/.FiltreActivity --ez kapat true' % KAYDEDICI], 6)
        # Z6g: guvenli ekran (FLAG_SECURE; banka / film uygulamasi gibi): yakalamada siyah. Yanlis etiket (SYH) koyar mi?
        sh('am start -n %s/.GuvenliActivity' % KAYDEDICI)
        time.sleep(8)
        sv = servis_var()
        ekran_resmi('z6g_guvenli_ekran')
        c, a = cokme_topla('Z6g')
        log('  [z6] Z6g guvenli ekran: servis=%s cokme=%d donma=%d (goruntuye bak: siyah alana etiket var mi)' % (sv, c, a))
        check('Z6g guvenli ekran: cokme/donma yok', c == 0 and a == 0)
        sh('input keyevent 4')
        time.sleep(2)
        sh('am force-stop %s' % KAYDEDICI)
    # Z6h: TalkBack (ekran okuyucu) ayni anda acik (telefonda kuruluysa)
    tb = [l.split(':', 1)[-1].strip() for l in sh('pm list packages talkback').splitlines() if 'talkback' in l]
    if tb:
        sv_list = sh('dumpsys package %s | grep -i "TalkBackService" | head -1' % tb[0])
        log('  [bilgi] Z6h TalkBack paketi: %s %s' % (tb[0], sv_list.strip()[:120]))
        eski = sh('settings get secure enabled_accessibility_services').strip()
        tbs = '%s/com.google.android.marvin.talkback.TalkBackService' % tb[0]
        yeni_deger = tbs if eski in ('', 'null') else eski + ':' + tbs
        adim_z6('Z6h TalkBack acik', ['settings put secure enabled_accessibility_services %s' % yeni_deger,
                                     'settings put secure accessibility_enabled 1'], 8)
        ekran_resmi('z6h_talkback')
        adim_z6('Z6h TalkBack kapali', ['settings put secure enabled_accessibility_services %s' % (eski if eski not in ('', 'null') else 'null')], 5)
    else:
        log('  [bilgi] Z6h TalkBack bu emulatorde kurulu degil, atlandi')
    sh('am force-stop %s' % ZPKG)


def _z6_adim(etiket, komutlar, bekle, etiket_bak=True):
    for c in komutlar:
        sh(c)
    time.sleep(bekle)
    sv = servis_var()
    es = etiket_sayisi() if sv else None
    c, a = cokme_topla(etiket)
    log('  [z6] %-30s servis=%s etiket=%s cokme=%d donma=%d' % (etiket, sv, es, c, a))
    check('%s: cokme/donma yok' % etiket, c == 0 and a == 0)
    if etiket_bak:
        check('%s: etiketler surdu' % etiket, sv and (es is None or es >= 3), 'servis=%s etiket=%s' % (sv, es))
    else:
        check('%s: servis surdu' % etiket, sv, 'etiket sayimi anlamsiz (tum ekran degisti)')


def z4_buyuk_yazi(w, h):
    log('\n########## Z4: BUYUK YAZI / BUYUK EKRAN BOYU ##########')
    sh('am force-stop %s' % ZPKG)
    ayar_yaz()
    for ad, fs, dens in (('yazi2', '2.0', YOGUNLUK), ('yazi13_boyut13', '1.3', int(YOGUNLUK * 1.3))):
        sh('settings put system font_scale %s' % fs)
        sh('wm density %d' % dens)
        time.sleep(2)
        E.adb('logcat', '-c')
        uygulama_on()
        U.scroll_top(w, h)
        kucuk_hepsi, tasan_hepsi = set(), set()
        dusuk = {}
        for i in range(6):
            xml = E.ui_dump()
            k, t = dokum_denetimi(xml, ZPKG, w, h, dens)
            kucuk_hepsi.update(k)
            tasan_hepsi.update(t)
            try:
                dusuk.update(karsitlik_denetimi(xml, E.grab(), w, h))
            except Exception:  # noqa
                log(traceback.format_exc()[-300:])
            if i in (0, 2, 4):
                ekran_resmi('z4_%s_%d' % (ad, i), scale=2)
            U.swipe(w, h, True)
            U.swipe(w, h, True)
        log('  [bilgi] Z4 %s kucuk dokunma alanlari (%d): %s' % (ad, len(kucuk_hepsi), ' ; '.join(sorted(kucuk_hepsi))[:900]))
        log('  [bilgi] Z4 %s ekrandan tasan yazilar (%d): %s' % (ad, len(tasan_hepsi), ' ; '.join(sorted(tasan_hepsi))[:600]))
        check('Z4 %s: ekrandan tasan yazi yok' % ad, not tasan_hepsi, '%d' % len(tasan_hepsi))
        log('  [bilgi] Z4 %s dusuk karsitlikli yazilar (%d; oran normal/protan/deutan/tritan, esik 4.5): %s'
            % (ad, len(dusuk), ' ; '.join('%s %s' % kv for kv in sorted(dusuk.items()))[:1500]))
        R.append(('Z4 %s: dusuk karsitlikli yazi sayisi' % ad, True, str(len(dusuk))))
        # kucuk dokunma alani bulgu olarak yazilir (KALDI saymaz: tasarim karari)
        R.append(('Z4 %s: kucuk dokunma alani sayisi' % ad, True, str(len(kucuk_hepsi))))
        temiz('Z4 %s' % ad)
        sh('am force-stop %s' % ZPKG)
    sh('settings put system font_scale 1.0')
    sh('wm density %d' % YOGUNLUK)
    time.sleep(2)


def fd_dokum(etiket):
    """Surecin acik dosya tanitici turleri (sayiya gore): sizinti varsa hangi tur oldugunu gosterir."""
    p = pid()
    if not p:
        return
    out = sh('run-as %s ls -l /proc/%s/fd' % (ZPKG, p), timeout=40)
    say = {}
    for l in out.splitlines():
        if '->' not in l:
            continue
        hedef = re.sub(r'\d+', '#', l.split('->', 1)[1].strip())[:60]
        say[hedef] = say.get(hedef, 0) + 1
    en = sorted(say.items(), key=lambda kv: -kv[1])[:8]
    log('  [bilgi] %s fd turleri (toplam %d): %s' % (etiket, sum(say.values()), ' ; '.join('%s=%d' % kv for kv in en)))


def bellek_ozet(etiket):
    out = sh('dumpsys meminfo %s' % ZPKG, timeout=40)
    i = out.find('App Summary')
    if i >= 0:
        log('  [bilgi] %s bellek ozeti: %s' % (etiket, ' | '.join(x.strip() for x in out[i:i + 900].splitlines()[2:10] if x.strip())))


def sahne_fd():
    p = E.pid_of('com.renkayirt.sahne')
    if not p:
        return None
    v = sh('run-as com.renkayirt.sahne ls /proc/%s/fd | wc -l' % p).strip()
    return int(v) if v.isdigit() else None


def z5_uzun_kosu(w, h, tasarruf=None, sure=None, etiket='Z5', simge_kapali=False, ekstra=''):
    sure = ZSURE if sure is None else sure
    log('\n########## %s: UZUN KOSU (%.0f dk, tasarruf=%s %s) ##########' % (etiket, sure, tasarruf, ekstra.strip()))
    sh('am force-stop %s' % ZPKG)
    ayar_yaz(ekstra + ('' if tasarruf is None else '    <boolean name="tasarruf" value="%s" />\n' % ('true' if tasarruf else 'false')))
    ad = H.asset_adi(1, w, h)
    H.sahne_resim(ad, move=True)
    time.sleep(3)
    yol = servis_baslat(w, h)
    check('%s servis basladi' % etiket, yol is not None, str(yol))
    if yol is None:
        return None
    H.sahne_resim(ad, move=True)
    time.sleep(5)
    if simge_kapali:
        # yuzen dugmeye bir kez dokun: simgeler KAPALI (yakalama surer, cizim yok) -> sizinti cizimden mi yakalamadan mi
        disp = E.display_info()
        x0, y0, _, _ = E.hud_mask(disp)
        r = round(26 * disp[2] / 160.0)
        sh('input tap %d %d' % (x0 + 24 + r, y0 + 24 + r))
        time.sleep(2)
    fd_dokum('%s basta' % etiket)
    bellek_ozet('%s basta' % etiket)
    t0 = time.time()
    xs, pss, thr, fds = [], [], [], []
    sonraki_sahne = t0 + 90
    while time.time() - t0 < sure * 60:
        p = pid()
        if p is None:
            log('  [z5] surec yok!')
            break
        mi = pss_kb(sh('dumpsys meminfo %s' % ZPKG, timeout=40))
        st = sh('cat /proc/%s/status' % p)
        m = re.search(r'Threads:\s+(\d+)', st)
        fd = sh('run-as %s ls /proc/%s/fd | wc -l' % (ZPKG, p)).strip()
        t = (time.time() - t0) / 60.0
        if mi:
            xs.append(t)
            pss.append(mi / 1024.0)
            thr.append(int(m.group(1)) if m else 0)
            fds.append(int(fd) if fd.isdigit() else 0)
            log('  [z5] t=%.1fdk pss=%.1fMB is=%s fd=%s sahne_fd=%s' % (t, pss[-1], thr[-1], fds[-1], sahne_fd()))
        if time.time() > sonraki_sahne:
            H.sahne_resim(H.asset_adi(2 if int(t) % 2 else 1, w, h), move=True)
            sonraki_sahne = time.time() + 90
        time.sleep(25)
    ekran_resmi('%s_son' % etiket.lower())
    fd_dokum('%s sonda' % etiket)
    bellek_ozet('%s sonda' % etiket)
    check('%s surec sonuna kadar yasadi' % etiket, pid() is not None)
    check('%s servis sonuna kadar calisti' % etiket, servis_var() or (erisim_mi() and erisim_bagli()))
    fd_artis = None
    if len(xs) >= 6:
        yari = len(xs) // 2
        e = egim(xs[yari:], pss[yari:])
        artis = pss[-1] - min(pss[:yari])
        log('  [bilgi] Z5 bellek: bas=%.1f son=%.1f MB, ikinci yari egim=%.2f MB/dk; is %d->%d; fd %d->%d'
            % (pss[0], pss[-1], e, thr[0], thr[-1], fds[0], fds[-1]))
        check('%s bellek sizintisi yok (ikinci yari egim < 1.5 MB/dk ve artis < 25 MB)' % etiket, e < 1.5 and artis < 25,
              'egim=%.2f artis=%.1f' % (e, artis))
        check('%s is parcacigi birikmiyor (artis < 15)' % etiket, thr[-1] - thr[yari] < 15, '%d->%d' % (thr[yari], thr[-1]))
        fd_artis = fds[-1] - fds[yari]
        check('%s dosya tanitici birikmiyor (artis < 30)' % etiket, fd_artis < 30, '%d->%d' % (fds[yari], fds[-1]))
    yen = [l for l in E.adb('logcat', '-d', '-s', 'RenkAyirt:I').splitlines() if 'FdBekcisi' in l]
    if yen or 'fd_esik' in ekstra:
        log('  [bilgi] %s FdBekcisi yenilemeleri (%d): %s' % (etiket, len(yen), ' | '.join(l[-60:] for l in yen[:10])))
    temiz(etiket)
    sh('am force-stop %s' % ZPKG)
    return fd_artis


def z5_hepsi(w, h):
    fa = z5_uzun_kosu(w, h)
    # Dosya tanitici birikiyorsa: guc tasarrufu (her karede sanal ekrani ayir/bagla) mi sebep? Kapali ve acik karsilastir.
    if fa is not None and fa >= 30 and not erisim_mi():
        z5_uzun_kosu(w, h, sure=3, etiket='Z5c', simge_kapali=True)


def main():
    global E, H, U, API
    E, H, U = _modules()
    w, h = (int(v) for v in BOYUT.split('x'))
    H.setup_env(w, h, YOGUNLUK)
    API = int(re.sub(r'\D', '', sh('getprop ro.build.version.sdk')) or 0)
    log('=== ZORLAMA: apk=%s paket=%s api=%d ===' % (ZAD, ZPKG, API))
    log(E.adb('install', '-r', os.environ.get('APK_SAHNE', '/tmp/apks/sahne.apk'), timeout=180)[-200:])
    if os.path.exists(APK_KAYDEDICI):
        log(E.adb('install', '-r', APK_KAYDEDICI, timeout=180)[-200:])
    kur()
    E.adb('logcat', '-c', '-b', 'crash')
    for faz in (z1_ilk_acilis, z2_monkey, z3_iskence, z6_gercek_hayat, z4_buyuk_yazi, z5_hepsi):
        if ZFAZ and not any(faz.__name__.startswith(f) for f in ZFAZ):
            log('  [bilgi] %s atlandi (ZFAZ=%s)' % (faz.__name__, ','.join(ZFAZ)))
            continue
        try:
            faz(w, h)
        except Exception:  # noqa
            check('%s beklenmeyen test hatasi' % faz.__name__, False, traceback.format_exc()[-500:])
            log(traceback.format_exc())
        sh('settings put system font_scale 1.0')
        sh('wm density %d' % YOGUNLUK)
        sh('settings put system user_rotation 0')
        sh('cmd uimode night no')
        perde_kapat()
    try:
        cokme_topla('son')
    except Exception:  # noqa
        pass
    bad = [r for r in R if not r[1]]
    log('\n=== ZORLA-OZET apk=%s api=%d madde=%d kaldi=%d farkli_cokme=%d ===' % (ZAD, API, len(R), len(bad), len(YIGIN)))
    for ad, ok, ay in R:
        if not ok:
            log('ZORLA-BULGU apk=%s api=%d %s | %s' % (ZAD, API, ad, ay))
    for k, v in YIGIN.items():
        log('ZORLA-YIGIN-BASLA %s' % k)
        log(v)
        log('ZORLA-YIGIN-BITTI')
    log('ZORLA-SONUC apk=%s api=%d %s' % (ZAD, API, 'GECTI' if not bad and not YIGIN else 'KALDI'))
    return 0


# ------------------------------------------------------------------ selftest

def selftest():
    mk = ('// CRASH: com.renkayirt.oyun (pid 123)\n// Short Msg: java.lang.NullPointerException\n'
          '// java.lang.NullPointerException: x\n// \tat com.renkayirt.oyun.OverlayView.draw(OverlayView.java:12)\n'
          ':Sending Touch\nEvents injected: 2500\n')
    o = monkey_ozet(mk)
    assert o['crash'] == 1 and o['olay'] == 2500 and 'OverlayView' in o['yigin'], o
    lc = ('--------- beginning of crash\nE AndroidRuntime: FATAL EXCEPTION: main\nE AndroidRuntime: Process: com.renkayirt.oyun, PID: 1\n'
          'E AndroidRuntime: java.lang.IllegalStateException: boom\nE AndroidRuntime: \tat com.renkayirt.oyun.A.b(A.java:5)\n'
          'E AndroidRuntime: FATAL EXCEPTION: main\nE AndroidRuntime: Process: com.baska, PID: 2\n')
    b = crash_bloklari(lc, 'com.renkayirt.oyun')
    assert len(b) == 1 and 'boom' in b[0], b
    assert imza(b[0]).startswith('java.lang.IllegalStateException') and 'A.b:A.java:5' in imza(b[0]), imza(b[0])
    assert pss_kb('  TOTAL PSS:    51234   TOTAL RSS: 1') == 51234
    assert pss_kb('        TOTAL    40000    30000') == 40000
    assert abs(egim([0, 1, 2, 3], [1, 3, 5, 7]) - 2.0) < 1e-9
    xml = ('<hierarchy><node package="com.renkayirt.oyun" clickable="true" text="A" bounds="[0,0][40,40]"/>'
           '<node package="com.renkayirt.oyun" clickable="false" text="Uzun yazi" bounds="[10,100][900,140]"/>'
           '<node package="x" clickable="true" text="B" bounds="[0,0][10,10]"/></hierarchy>')
    k, t = dokum_denetimi(xml, 'com.renkayirt.oyun', 720, 1560, 320)
    assert len(k) == 1 and k[0].startswith('A') and len(t) == 1, (k, t)
    assert abs(karsitlik((0, 0, 0), (255, 255, 255)) - 21.0) < 0.01
    assert karsitlik((255, 0, 0), (0, 128, 0), 'deutan') < karsitlik((255, 255, 0), (0, 0, 0), 'deutan')
    import numpy as np
    px = np.array([[20, 20, 20]] * 900 + [[250, 250, 250]] * 100, dtype=np.uint8)
    bg, fg = on_arka(px)
    assert bg[0] < 40 and fg is not None and fg[0] > 200, (bg, fg)
    print('selftest TAMAM')


if __name__ == '__main__':
    if '--selftest' in sys.argv:
        selftest()
    else:
        sys.exit(main())
