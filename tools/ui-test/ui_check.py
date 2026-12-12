#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""RenkAyirt ayar ekrani arayuz denemesi (emulatorde, CI'da calisir). Urun APK'sina kod eklenmez.

Neden: MainActivity (ayar ekrani) cevrimdisi test edilemez; emulator-test.yml yalniz ekrani acar ve metin dokumu alir, hicbir seye dokunmaz.
Bu dosya ekrana gercekten dokunur:
  U1  Basit seciliyken yogunluk ve hiz menusu GORUNMEZ
  U2  "Karmasik"a dokun -> yogunluk + hiz menusu gorunur, ayar kaydedilir (mod = 1)
  U3  "Asiri"ya dokun -> ayar kaydedilir (hizk = 1), uygulama calisiyor
  U4  Giris yazisi: "daha fazla" -> acilir ("daha az"), tekrar dokun -> kapanir
  U5  "Basit"e don -> menuler yine gizli, mod = 0
  U6  Servisi Karmasik + Asiri ile baslat: cokme / ANR yok, tarama hizi (olcum yazisi) okunur, simge gelir mi
  U12 Otomatik mod, U13 Karistirdigim renkler, U14 Kamera modu (yeni_ozellik_denemesi)
  U15 Resim modu, U16 ilk acilis tanitimi, U17 koyu kartli ayar ekrani (resim_rehber_denemesi)
  U18 "Rengi sesli soyle" kutusu, U19 Hazir secim -> Mavi-sari (yenilikler_denemesi; docs/OZELLIKLER.md)
  U20 Play: "Bu uygulama" kartinda "Kapali" -> sahnede etiket yok (play_denemesi sonunda)
Sonda "UI-KONTROL: GECTI" ya da "UI-KONTROL: KALDI" yazar; KALDI ise cikis kodu 1.

Yerel deneme (adb olmadan, yalniz ayristirma kodu):  python3 ui_check.py --selftest
"""
import os
import re
import sys
import time
import traceback
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, '..', 'emulator-test'))

import emutest as E  # noqa: E402
import hunt as H  # noqa: E402

PKG = E.PKG
APK_YENI = os.environ.get('APK_YENI', '/tmp/apks/yeni.apk')
SAHNE_APK = os.environ.get('APK_SAHNE', '/tmp/apks/sahne.apk')
BOYUT = os.environ.get('BOYUT', '720x1560')
YOGUNLUK = int(os.environ.get('YOGUNLUK', '320'))

R = []   # (ad, gecti, ayrinti)


def check(ad, ok, ayrinti=''):
    R.append((ad, bool(ok), ayrinti))
    E.log('  %s %s %s' % ('GECTI' if ok else 'KALDI', ad, ayrinti))
    return bool(ok)


# ------------------------------------------------------------------ ayristirma (saf: adb gerekmez)

def parse(xml):
    """uiautomator dokumunu dugum listesine cevirir (E.parse_nodes + checked)."""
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
            'text': n.get('text', ''), 'cls': n.get('class', ''), 'pkg': n.get('package', ''),
            'checked': n.get('checked') == 'true', 'bounds': tuple(int(v) for v in b.groups()),
        })
    return out


def visible(n, h):
    """Dugum ekranin ortak bolgesinde mi (ust ve alt sistem cubuklarinin altinda kalmasin)."""
    x1, y1, x2, y2 = n['bounds']
    return y2 > y1 and y1 >= int(h * 0.06) and y2 <= int(h * 0.90)


def prefs_parse(text):
    """shared_prefs/ayar.xml icerigi -> {anahtar: deger metni}."""
    d = dict((m.group(1), m.group(2)) for m in re.finditer(r'<(?:int|boolean|long|float) name="([^"]+)" value="([^"]+)"', text))
    d.update((m.group(1), m.group(2)) for m in re.finditer(r'<string name="([^"]+)">([^<]*)</string>', text))
    return d


def secili_mi(nodes, ad):
    """Metni tam 'ad' olan radyo dugmesi isaretli mi (None: dugum yok)."""
    for n in nodes:
        if n['text'] == ad and n['cls'].endswith('RadioButton'):
            return n['checked']
    return None


# ------------------------------------------------------------------ cihaz islemleri

def app_nodes():
    return [n for n in parse(E.ui_dump()) if n['pkg'] == PKG]


def swipe(w, h, up):
    """YAVAS ve KISA kaydirma (0.22 ekran boyu, 0.9 sn). Ilk deneme hizli (0.45 boy, 0.25 sn) kaydirmaydi:
    parmak birakilinca sayfa firlayip bir ekrandan fazla atliyor, aradaki dugmeler (Karmasik) hic gorunmuyordu."""
    a, b = (0.62, 0.40) if up else (0.40, 0.62)
    E.sh('input swipe %d %d %d %d 900' % (w // 2, int(h * a), w // 2, int(h * b)))
    time.sleep(0.9)


def scroll_top(w, h):
    """En uste cik. Burada hizli firlatma iyi: sayfa basa varinca fazlasi zarar vermez."""
    for _ in range(5):
        E.sh('input swipe %d %d %d %d 120' % (w // 2, int(h * 0.20), w // 2, int(h * 0.85)))
        time.sleep(0.5)
    time.sleep(0.8)


def sig_of(ns):
    return tuple((n['text'], n['bounds']) for n in ns if n['text'])


def walk(w, h, on_nodes, max_steps=30):  # 12 Aralik: yeni dugmelerle sayfa uzadi, 18 adim gelistirici kartina yetmedi (U6 zip)
    """En uste cikar, yavas yavas asagi kaydirir; her adimda on_nodes(app_nodes) cagirir (True donerse durur ve True doner).
    Sayfa sona varinca (iki dokum ust uste ayni) biter, False doner."""
    scroll_top(w, h)
    last, same = None, 0
    for _ in range(max_steps):
        ns = app_nodes()
        if on_nodes(ns):
            return True
        s = sig_of(ns)
        if s == last:
            same += 1
            if same >= 2:
                break
        else:
            same = 0
        last = s
        swipe(w, h, True)
    return False


def sweep(w, h):
    """Ekrani en uste alir, asagi kaydirarak gorulen tum metinleri toplar: {metin: dugum}."""
    seen = {}

    def topla(ns):
        for n in ns:
            if n['text'] and visible(n, h):
                seen.setdefault(n['text'], n)
        return False

    walk(w, h, topla)
    return seen


def find_visible(w, h, pred):
    """Metni pred'i saglayan gorunur dugume kadar asagi kaydirir; bulunca dugumu dondurur (dokunmaz)."""
    bulunan = []

    def ara(ns):
        for n in ns:
            if n['text'] and pred(n['text']) and visible(n, h):
                bulunan.append(n)
                return True
        return False

    walk(w, h, ara)
    return bulunan[0] if bulunan else None


def tap_node(n):
    E.tap(*E.center(n))
    time.sleep(1.2)


def turkce_ayar(pkg):
    """Kurulumdan hemen sonra (ilk acilistan once): dil=1 (Turkce; emulator dili Ingilizce olabilir, denemeler Turkce
    metin arar), gelistirici bolumu acik (Test kaydi kutusu orada) ve olcum yazisi acik (8 Aralik'tan beri varsayilan
    kapali; denemeler tarama hizini o yazidan okur)."""
    import tempfile
    xml = ("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n"
           "    <int name=\"dil\" value=\"1\" />\n    <boolean name=\"gelistirici\" value=\"true\" />\n"
           "    <boolean name=\"olcum\" value=\"true\" />\n    <boolean name=\"rehber\" value=\"true\" />\n</map>\n")
    fd, yol = tempfile.mkstemp(suffix='.xml')
    with os.fdopen(fd, 'w') as f:
        f.write(xml)
    E.adb('push', yol, '/data/local/tmp/ayar_ilk.xml')
    E.sh('chmod 644 /data/local/tmp/ayar_ilk.xml')
    E.sh('run-as %s mkdir -p shared_prefs' % pkg)
    E.sh('run-as %s cp /data/local/tmp/ayar_ilk.xml shared_prefs/ayar.xml' % pkg)
    E.log('  [bilgi] %s ayar: %s' % (pkg, E.sh('run-as %s cat shared_prefs/ayar.xml' % pkg).strip().replace('\n', ' ')))


def prefs_now():
    time.sleep(1.0)
    return prefs_parse(E.sh('run-as %s cat shared_prefs/ayar.xml' % PKG))


def alive():
    return E.pid_of(PKG) is not None


def crash_free(etiket):
    out = E.adb('logcat', '-d', '-b', 'crash', '-t', '80')
    out = '\n'.join(l for l in out.splitlines() if l.strip() and 'beginning of' not in l)
    if PKG not in out:
        # 12 Aralik: emulatorun kendi Bluetooth sureci coktu (libbluetooth_jni abort), bizi KALDI saydirdi. Yalniz bizim paket.
        if out:
            E.log('  [bilgi] %s: crash tamponunda baska surec (bizim degil): %s' % (etiket, out.splitlines()[0][:160]))
        out = ''
    lc = E.adb('logcat', '-d', '-t', '3000')
    anr = [l for l in lc.splitlines() if "isn't responding" in l and PKG in l]
    fatal = [l for l in lc.splitlines() if 'FATAL EXCEPTION' in l]
    if out:
        E.log(out[:2500])
    return check('%s: cokme/ANR yok' % etiket, not out and not anr and not fatal,
                 'crash=%d anr=%d fatal=%d' % (len(out.splitlines()), len(anr), len(fatal)))


# ------------------------------------------------------------------ denemeler

def ui_denemesi(w, h):
    E.log('\n########## U1-U5: AYAR EKRANI ##########')
    E.sh('am start -n %s/.MainActivity' % PKG)
    time.sleep(4)
    seen = sweep(w, h)
    E.log('  [ui] gorulen metin sayisi=%d; ilk 8: %s' % (len(seen), ' | '.join(list(seen)[:8])))
    check('U0 ekran acildi (Mod basligi)', 'Mod' in seen, 'metin=%d' % len(seen))
    ns = app_nodes()
    # U1
    check('U1 Basit seciliyken yogunluk menusu gizli', 'Simge yoğunluğu' not in seen)
    check('U1 Basit seciliyken hiz menusu gizli', 'Yenileme hızı' not in seen)
    node = find_visible(w, h, lambda t: t == 'Basit')
    check('U1 Basit isaretli', node is not None and secili_mi(app_nodes(), 'Basit') is True)
    p = prefs_now()
    check('U1 baslangic ayari mod=0 ya da yok', p.get('mod', '0') == '0', str(p))
    # U2
    node = find_visible(w, h, lambda t: t == 'Karmaşık')
    check('U2 Karmasik dugmesi bulundu', node is not None)
    if node is not None:
        tap_node(node)
    seen = sweep(w, h)
    for ad in ('Simge yoğunluğu', 'Yenileme hızı', 'Normal (6/sn)'):
        check('U2 Karmasik: %r gorunur' % ad, ad in seen)
    check('U2 Karmasik: Asiri secenegi gorunur', any(t.startswith('Aşırı (12/sn)') for t in seen))
    p = prefs_now()
    check('U2 mod=1 kaydedildi', p.get('mod') == '1', str(p))
    check('U2 uygulama calisiyor', alive())
    # U3
    node = find_visible(w, h, lambda t: t.startswith('Aşırı (12/sn)'))
    check('U3 Asiri dugmesi bulundu', node is not None)
    if node is not None:
        E.tap(*E.center(node))
        time.sleep(0.8)
        toast = [n['text'] for n in app_nodes() if n['text'].startswith('Aşırı hız:')]
        E.log('  [bilgi] uyari mesaji (Toast) dokumde: %s' % ('GORUNDU' if toast else 'gorunmedi (uiautomator toast gostermeyebilir)'))
        time.sleep(0.8)
    p = prefs_now()
    check('U3 hizk=1 kaydedildi', p.get('hizk') == '1', str(p))
    check('U3 uygulama calisiyor', alive())
    # U4: giris yazisi ac / kapa
    node = find_visible(w, h, lambda t: t.startswith('Ekrandaki renklerin üstüne 3 harfli kısaltma koyar'))
    check('U4 kisa giris yazisi bulundu', node is not None and node['text'].endswith('daha fazla'))
    if node is not None:
        tap_node(node)
        acik = find_visible(w, h, lambda t: t.startswith('Ekrandaki renklerin üstüne 3 harfli renk kısaltması (ya da sayı)'))
        check('U4 dokununca tamami acildi', acik is not None and acik['text'].endswith('daha az'))
        if acik is not None:
            tap_node(acik)
            kapali = find_visible(w, h, lambda t: t.startswith('Ekrandaki renklerin üstüne 3 harfli kısaltma koyar'))
            check('U4 tekrar dokununca kapandi', kapali is not None and kapali['text'].endswith('daha fazla'))
    # Karmasik aciklamasi: mod bilgisi Karmasik metnine gecti mi
    node = find_visible(w, h, lambda t: t.startswith('İç içe renkler'))
    check('U4 mod aciklamasi Karmasik metnine gecti', node is not None)
    check('U4 uygulama calisiyor', alive())
    # U5
    node = find_visible(w, h, lambda t: t == 'Basit')
    if node is not None:
        tap_node(node)
    seen = sweep(w, h)
    check('U5 Basit: yogunluk menusu yine gizli', 'Simge yoğunluğu' not in seen)
    check('U5 Basit: hiz menusu yine gizli', 'Yenileme hızı' not in seen)
    p = prefs_now()
    check('U5 mod=0 kaydedildi', p.get('mod') == '0', str(p))
    crash_free('U1-U5')


def servis_denemesi(w, h):
    """Karmasik + Asiri ile servis: cokme yok, olcum yazisindan tarama hizi, simge geliyor mu."""
    E.log('\n########## U6: SERVIS (Karmasik + Asiri) ##########')
    disp = E.display_info()
    mask, tbox = E.hud_mask(disp), E.hud_boxes(disp)
    # ayar: Karmasik + Asiri (arayuzden)
    node = find_visible(w, h, lambda t: t == 'Karmaşık')
    if node is not None:
        tap_node(node)
    node = find_visible(w, h, lambda t: t.startswith('Aşırı (12/sn)'))
    if node is not None:
        E.tap(*E.center(node))
        time.sleep(1.5)
    # test kaydi kutusunu ac (servis calisirken kare + log yazilsin)
    node = find_visible(w, h, lambda t: t.startswith('Test kaydı (kareleri sakla)'))
    if node is not None:
        tap_node(node)
    p = prefs_now()
    check('U6 ayar mod=1 hizk=1', p.get('mod') == '1' and p.get('hizk') == '1', str(p))
    check('U6 ayar kayit=true (Test kaydi kutusu)', p.get('kayit') == 'true', str(p))
    # Uygulamayi kapat (ayarlar diskte kalir) ve kanitli akisla ('cold_start2' ile ayni sira: sahne, sonra ana ekran) baslat:
    # ana ekran en ustte acilir, E.start_capture "2. Baslat" dugmesini hemen gorur.
    E.adb('shell', 'am', 'force-stop', PKG)
    time.sleep(1.5)
    p = prefs_now()
    check('U6 ayar kalici (uygulama kapaninca da duruyor)', p.get('mod') == '1' and p.get('hizk') == '1', str(p))
    ad = H.asset_adi(1, w, h)
    H.sahne_resim(ad)
    time.sleep(3)
    base = E.grab()
    check('U6 sahne goruntusu alindi', base is not None)
    if base is None:
        return
    E.adb('logcat', '-c')
    time.sleep(2.5)
    ok = E.start_capture(disp)
    check('U6 servis basladi', ok)
    if not ok:
        E.log('  [tani] on plandaki etkinlik: %s' % E.sh('dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity"').strip()[:400])
        return
    time.sleep(2)
    H.sahne_resim(ad)
    t0 = time.time()
    ilk = None
    last = None
    texts = []
    crops = []
    while time.time() - t0 < 30:
        f = E.grab()
        if f is None:
            continue
        last = f
        if ilk is None and E.nblobs(E.cellmap(f, base, mask)) >= 3:
            ilk = round(time.time() - t0, 1)
        if time.time() - t0 > 8 and len(crops) < 8:
            x0, y0, x1, y1 = tbox
            crops.append(f[y0:y1, x0:x1].copy())
        time.sleep(1.3)
    blobs = E.nblobs(E.cellmap(last, base, mask)) if last is not None else None
    E.log('  [bilgi] ilk simge: %s sn; 30 sn sonunda simge sayisi (blob): %s' % (ilk, blobs))
    try:
        texts = E.ocr_crops(crops)
        for t in texts[:4]:
            E.log('  [bilgi] olcum yazisi: %r' % t.strip().replace('\n', ' | '))
        E.log('  [bilgi] olcum ozeti: %s' % E.hud_summary(texts))
    except Exception:  # noqa
        E.log('  [bilgi] olcum yazisi okunamadi:\n' + traceback.format_exc())
    check('U6 servis hala calisiyor', E.service_up())
    check('U6 simge geldi', ilk is not None, 'ilk=%s blob=%s' % (ilk, blobs))
    crash_free('U6')
    # test kaydi: servis calisirken kare dosyalari + log yazildi mi
    kd = '/sdcard/Android/data/%s/files/kayit' % PKG
    out = E.sh('ls %s' % kd)
    pngs = [x for x in out.split() if x.startswith('k') and x.endswith('.png')]
    # Sabit sahnede tarama atlanir (kare kaydi taramadan sonra yapilir) -> yalniz ilk 1-2 kare saklanir; mesele dosyalarin olusmasi
    check('U6 test kaydi: kare dosyalari', len(pngs) >= 2, '%d png: %s' % (len(pngs), ' '.join(out.split())[:160]))
    check('U6 test kaydi: durum.txt log.txt olcum.csv', all(n in out for n in ('durum.txt', 'log.txt', 'olcum.csv')))
    E.log('  [bilgi] kayit durum: %s' % E.sh('head -c 400 %s/durum.txt' % kd).strip())
    E.log('  [bilgi] kayit log: %s' % E.sh('head -c 500 %s/log.txt' % kd).strip().replace('\n', ' || '))
    E.adb('shell', 'am', 'force-stop', PKG)
    # zip: uygulamayi ac, "Kaydi zip yap" dugmesine bas, Indirilenler'de zip olusmali
    E.adb('shell', 'am', 'start', '-n', PKG + '/.MainActivity')
    time.sleep(2.5)
    node = find_visible(w, h, lambda t: t.startswith('Kaydı zip yap'))
    check('U6 zip dugmesi bulundu', node is not None)
    if node is not None:
        tap_node(node)
        time.sleep(8)
        dl = E.sh('ls -l /sdcard/Download')
        check('U6 zip Indirilenler klasorunde', 'RenkAyirt-kayit-' in dl, ' '.join(dl.split())[-160:])
    E.adb('shell', 'am', 'force-stop', PKG)


def _yatay(on):
    """Ekrani yataya (on=True) ya da dikeye cevirir; sahne uygulamasinin yon istegi yok sayilir (Android 12+)."""
    if on:
        E.sh('wm set-ignore-orientation-request true')
        E.sh('settings put system accelerometer_rotation 0')
        E.sh('settings put system user_rotation 1')
    else:
        E.sh('settings put system user_rotation 0')
        E.sh('wm set-ignore-orientation-request false')


def yatay_nisan_denemesi(w, h):
    """U9: nisangah (ayar ekranindaki dugmeyle acilir, suruklenir, X ile kapanir, cokme yok) ve yatay ekran (servis
    calisirken dondurulur: etiketler yatayda da gelir; servis durdurulunca etiketler kalkar -> fark = etiket)."""
    import numpy as np
    E.log('\n########## U9: NISANGAH + YATAY EKRAN ##########')
    disp = E.display_info()
    dw, dh, dpi = disp
    dp = dpi / 160.0
    ad = H.asset_adi(1, w, h)
    H.sahne_resim(ad)
    time.sleep(2.5)
    E.adb('logcat', '-c')
    ok = E.start_capture(disp)
    check('U9 servis basladi', ok)
    if not ok:
        return
    H.sahne_resim(ad)
    time.sleep(5)
    # --- nisangah: gercek kullanici yolu (ayar ekrani -> "Nisangah" dugmesi -> uygulama arkaya gider)
    f0 = E.grab()
    E.sh('am start -n %s/.MainActivity' % PKG)
    time.sleep(3)
    node = find_visible(w, h, lambda t: t.startswith('Nişangâh: küçük bir yerin rengini öğren'))
    check('U9 nisangah dugmesi bulundu', node is not None)
    if node is not None:
        tap_node(node)
    time.sleep(4)
    f1 = E.grab()
    E.emit_image('u9_nisan', f1, scale=2)
    if f0 is not None and f1 is not None and f0.shape == f1.shape:
        fark = float(np.mean(np.abs(f0.astype(int) - f1.astype(int)).max(axis=2) > 30))
        E.log('  [bilgi] nisangah acilinca ekran farki: %%%.1f' % (fark * 100))
        check('U9 nisangah acildi (ekran degisti)', fark > 0.01, '%%%.2f' % (fark * 100))
    cx, cy = dw / 2.0, dh * 0.55
    nx, ny = cx + 120 * dp, cy - 60 * dp
    E.sh('input swipe %d %d %d %d 700' % (cx, cy, nx, ny))
    time.sleep(3)
    f2 = E.grab()
    E.emit_image('u9_nisan_tasindi', f2, scale=2)
    check('U9 nisangah: servis calisiyor', E.service_up())
    # kapat: buyutecin sag ust kosesindeki X (arti altta duzeni): buyutec pencerenin ortasinda, pencere ekranda tutulur
    # (genislik 176 dp); X = buyutec merkezi + (50dp, -50dp), buyutec merkezi artinin 162 dp ustunde
    ww = 176 * dp
    wx = max(0.0, min(dw - ww, nx - ww / 2.0))
    E.tap(int(wx + ww / 2.0 + 50 * dp), int(ny - 212 * dp))
    time.sleep(3)
    f3 = E.grab()
    E.emit_image('u9_nisan_kapali', f3, scale=2)
    if f2 is not None and f3 is not None and f2.shape == f3.shape:
        fark = float(np.mean(np.abs(f2.astype(int) - f3.astype(int)).max(axis=2) > 30))
        E.log('  [bilgi] nisangah kapaninca ekran farki: %%%.1f' % (fark * 100))
        check('U9 nisangah kapandi (ekran degisti)', fark > 0.01, '%%%.2f' % (fark * 100))
    check('U9 nisangah kapandi: servis calisiyor', E.service_up())
    crash_free('U9 nisangah')
    # --- yatay: servis calisirken dondur; etiketli kare ile servis durunca kare arasindaki fark = etiketler
    _yatay(True)
    time.sleep(12)
    on = E.grab()
    E.emit_image('u9_yatay', on, scale=2)
    check('U9 yatay: servis calisiyor', E.service_up())
    crash_free('U9 yatay')
    E.adb('shell', 'am', 'force-stop', PKG)
    time.sleep(3)
    off = E.grab()
    yatay = on is not None and on.shape[1] > on.shape[0]
    check('U9 ekran yatay', yatay, str(None if on is None else on.shape))
    if on is not None and off is not None and on.shape == off.shape:
        nb = E.nblobs(E.cellmap(on, off, (0, 0, 0, 0)))
        E.log('  [bilgi] yatayda etiket (blob, dugme dahil): %d' % nb)
        check('U9 yatayda etiket var', nb >= 5, 'blob=%d' % nb)
    kd = '/sdcard/Android/data/%s/files/kayit' % PKG
    satir = [l for l in E.sh('cat %s/log.txt' % kd).splitlines() if re.match(r'k\d+\w\.png \d+x\d+', l)]
    E.log('  [bilgi] kayit son satir: %s' % (satir[-1][:200] if satir else '-'))
    _yatay(False)
    time.sleep(4)


def _test_resmi(yol):
    """Resim modu denemesi icin kendi cizdigimiz resim: renkli karolar, daireler ve kucuk noktalar."""
    from PIL import Image, ImageDraw
    im = Image.new('RGB', (720, 1000), (245, 245, 245))
    d = ImageDraw.Draw(im)
    renk = [(230, 25, 30), (40, 200, 60), (30, 90, 255), (255, 221, 0), (255, 140, 0), (140, 40, 200), (150, 85, 45),
            (120, 230, 250), (255, 160, 255)]
    for i, c in enumerate(renk):
        x, y = 40 + (i % 3) * 230, 40 + (i // 3) * 230
        d.rounded_rectangle([x, y, x + 190, y + 190], radius=28, fill=c)
    for i, c in enumerate(renk[:6]):
        d.ellipse([60 + i * 110, 760, 140 + i * 110, 840], fill=c)
        d.ellipse([90 + i * 110, 900, 106 + i * 110, 916], fill=c)
    im.save(yol)


def resim_rehber_denemesi(w, h):
    """U15 Resim modu (Paylas -> RenkAyirt), U16 ilk acilis tanitimi, U17 yeni ayar ekrani (koyu kartlar)."""
    import tempfile
    E.log('\n########## U15-U17: RESIM MODU, TANITIM, AYAR EKRANI ##########')
    disp = E.display_info()
    E.adb('shell', 'am', 'force-stop', PKG)
    time.sleep(1)
    # --- U15: resim, uygulamanin kendi klasorunden (izin gerekmez) Paylas ile
    fd, yerel = tempfile.mkstemp(suffix='.png')
    os.close(fd)
    _test_resmi(yerel)
    hedef = '/sdcard/Android/data/%s/files/test_resim.png' % PKG
    E.sh('mkdir -p /sdcard/Android/data/%s/files' % PKG)
    E.adb('push', yerel, hedef)
    E.adb('logcat', '-c')
    E.sh('am start -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM file://%s -n %s/.ResimActivity'
         % (hedef, PKG))
    time.sleep(7)
    top = E.sh('dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity"')
    check('U15 resim ekrani acildi (Paylas)', 'ResimActivity' in top, top.strip()[:200])
    yazi = [n['text'] for n in app_nodes() if n['text'].startswith(('Rengini', 'Resim', 'Noktadaki'))]
    E.log('  [bilgi] U15 yazi: %s' % yazi)
    check('U15 resim yuklendi', any(t.startswith('Rengini') for t in yazi), str(yazi))
    f = E.grab()
    E.emit_image('u15_resim', f, scale=2)
    E.tap(int(disp[0] * 0.2), int(disp[1] * 0.18))
    time.sleep(2.5)
    yazi = [n['text'] for n in app_nodes() if n['text'].startswith('Noktadaki')]
    E.log('  [bilgi] U15 nokta: %s' % yazi)
    check('U15 dokunulan noktanin rengi yazdi', bool(yazi), str(yazi))
    ar = [n for n in app_nodes() if n['text'] == 'Aynı renk']
    check('U15 Ayni renk dugmesi', bool(ar))
    if ar:
        tap_node(ar[0])
        time.sleep(3)
        yazi = [n['text'] for n in app_nodes() if n['text'].startswith(('Aynı renk:', 'Noktadaki'))]
        E.log('  [bilgi] U15 ayni renk: %s' % yazi)
        E.emit_image('u15_ayni_renk', E.grab(), scale=2)
        check('U15 ayni renk yazisi', any(t.startswith('Aynı renk:') for t in yazi), str(yazi))
        ar = [n for n in app_nodes() if n['text'].startswith('Aynı renk ✓')]
        if ar:
            tap_node(ar[0])
            time.sleep(2)
    k = [n for n in app_nodes() if n['text'] == 'Kaydet']
    check('U15 Kaydet dugmesi', bool(k))
    if k:
        once = E.sh('ls /sdcard/Pictures/RenkAyirt').split()
        tap_node(k[0])
        time.sleep(4)
        sonra = E.sh('ls /sdcard/Pictures/RenkAyirt').split()
        check('U15 etiketli resim kaydedildi', len(sonra) > len(once), '%d -> %d' % (len(once), len(sonra)))
    g = [n for n in app_nodes() if n['text'] == 'Gönder']
    if g:
        tap_node(g[0])
        time.sleep(3)
        top = E.sh('dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity"')
        E.log('  [bilgi] U15 gonder sonrasi: %s' % top.strip()[:200])
        check('U15 Gonder paylasim penceresini acti', 'ResimActivity' not in top or 'Chooser' in top or 'resolver' in top.lower())
        E.sh('input keyevent 4')
        time.sleep(2)
    check('U15 uygulama calisiyor', alive())
    crash_free('U15')
    E.sh('input keyevent 4')
    time.sleep(2)
    # --- U16: tanitim (ayarlardan yeniden ac, sayfalari gec, Basla ile kapat)
    E.adb('shell', 'am', 'force-stop', PKG)
    E.sh('am start -n %s/.MainActivity' % PKG)
    time.sleep(3)
    node = find_visible(w, h, lambda t: t == 'Tanıtımı yeniden göster')
    check('U16 "Tanitimi yeniden goster" dugmesi', node is not None)
    if node is not None:
        tap_node(node)
        time.sleep(2)
        ns = app_nodes()
        check('U16 tanitim acildi', any(n['text'] == "RenkAyırt'a hoş geldin" for n in ns),
              ' | '.join(n['text'] for n in ns if n['text'])[:200])
        E.emit_image('u16_rehber1', E.grab(), scale=2)
        for i in range(4):
            nx = [n for n in app_nodes() if n['text'] == 'İleri']
            if not nx:
                break
            tap_node(nx[0])
        E.emit_image('u16_rehber5', E.grab(), scale=2)
        bs = [n for n in app_nodes() if n['text'] == 'Başla']
        check('U16 son sayfada "Basla"', bool(bs))
        if bs:
            tap_node(bs[0])
            time.sleep(1.5)
        check('U16 tanitim kapandi', not any(n['text'] == 'Başla' for n in app_nodes()))
        check('U16 ayar rehber=true', prefs_now().get('rehber') == 'true')
    crash_free('U16')
    # --- U17: koyu kartli ayar ekrani: yeni ayarlar gorunuyor mu, ekran goruntuleri
    E.adb('shell', 'am', 'force-stop', PKG)
    E.sh('am start -n %s/.MainActivity' % PKG)
    time.sleep(3)
    E.emit_image('u17_ayar1', E.grab(), scale=2)
    seen = sweep(w, h)
    for t in ('Saydamlık (görünürlük): %100', 'Harf kenarı kalınlığı: %100', 'Etiket alanını göster (renge özel çizgi)',
              'Resim modu: galerideki resmi etiketle', 'Etiket görünüşü', 'Araçlar', 'Hakkında'):
        check('U17 ayar ekraninda "%s"' % t, t in seen)
    scroll_top(w, h)
    for i in range(3):
        swipe(w, h, True)
    time.sleep(1)
    E.emit_image('u17_ayar2', E.grab(), scale=2)
    crash_free('U17')
    # --- U18: kendi kisaltma (Kirmizi -> KIR), sonra hepsini sifirla
    node = find_visible(w, h, lambda t: t.startswith('Kendi kısaltmalarım ('))
    check('U18 "Kendi kisaltmalarim" dugmesi', node is not None)
    if node is not None:
        tap_node(node)
        time.sleep(1.5)
        kr = [n for n in app_nodes() if n['text'].startswith('Kırmızı:')]
        check('U18 listede Kirmizi', bool(kr))
        if kr:
            tap_node(kr[0])
            time.sleep(1.5)
            ed = [n for n in app_nodes() if n['cls'].endswith('EditText')]
            if ed:
                tap_node(ed[0])
            E.sh('input text KIR')
            time.sleep(1)
            ok = [n for n in app_nodes() if n['text'] in ('Tamam', 'TAMAM')]
            if ok:
                tap_node(ok[0])
            p = prefs_now()
            check('U18 kod@5=KIR kaydedildi', p.get('kod@5') == 'KIR', 'kod@5=%s' % p.get('kod@5'))
            seen = sweep(w, h)
            check('U18 dugme "1 degisti"', any(t.startswith('Kendi kısaltmalarım (1 değişti)') for t in seen))
            node = find_visible(w, h, lambda t: t.startswith('Kendi kısaltmalarım ('))
            if node is not None:
                tap_node(node)
                time.sleep(1.5)
                rs = [n for n in app_nodes() if n['text'] in ('Hepsini sıfırla', 'HEPSİNİ SIFIRLA')]
                if rs:
                    tap_node(rs[0])
            check('U18 sifirlandi', prefs_now().get('kod@5') is None)
    crash_free('U18')
    E.adb('shell', 'am', 'force-stop', PKG)


def _ozet_oto(kd):
    """Test kaydi log.txt'den son 'mod=' ve 'oto=' degerleri (Otomatik mod karari)."""
    satir = [l for l in E.sh('cat %s/log.txt' % kd).splitlines() if ' mod=' in l]
    mods = re.findall(r' mod=(\d)', '\n'.join(satir))
    otos = re.findall(r' oto=(\d+)', '\n'.join(satir))
    return mods, otos


def yeni_ozellik_denemesi(w, h):
    """U12 Otomatik mod (ayar + duz renkli sahnede Basit karari), U13 Karistirdigim renkler (Kirmizi-yesil hazir secimi),
    U14 Kamera modu (ayar dugmesiyle acilir, kamera karesi islenir, Dondur / Devam, cokme yok)."""
    import numpy as np
    E.log('\n########## U12-U14: OTOMATIK MOD, KARISTIRDIGIM RENKLER, KAMERA ##########')
    disp = E.display_info()
    mask = E.hud_mask(disp)
    E.adb('shell', 'am', 'force-stop', PKG)
    time.sleep(1.5)
    # --- U12: Otomatik
    E.sh('am start -n %s/.MainActivity' % PKG)
    time.sleep(3)
    node = find_visible(w, h, lambda t: t == 'Otomatik')
    check('U12 "Otomatik" secenegi', node is not None)
    if node is not None:
        tap_node(node)
    p = prefs_now()
    check('U12 ayar mod=2', p.get('mod') == '2', str(p))
    seen = sweep(w, h)
    check('U12 Otomatik seciliyken yogunluk menusu gorunur', 'Simge yoğunluğu' in seen)
    E.adb('shell', 'am', 'force-stop', PKG)
    time.sleep(1.5)
    kd = '/sdcard/Android/data/%s/files/kayit' % PKG
    ad = H.asset_adi(1, w, h)
    H.sahne_resim(ad)
    time.sleep(3)
    base = E.grab()
    E.adb('logcat', '-c')
    ok = E.start_capture(disp)
    check('U12 servis basladi (Otomatik)', ok)
    if ok:
        H.sahne_resim(ad)
        time.sleep(20)
        f = E.grab()
        E.emit_image('u12_oto', f, scale=2)
        nb = E.nblobs(E.cellmap(f, base, mask)) if (f is not None and base is not None and f.shape == base.shape) else None
        mods, otos = _ozet_oto(kd)
        E.log('  [bilgi] U12 blob=%s mod son 8: %s oto son 8: %s' % (nb, mods[-8:], otos[-8:]))
        check('U12 Otomatik: simge geldi', nb is not None and nb >= 3, 'blob=%s' % nb)
        check('U12 Otomatik: kayitta oto= olcumu var', len(otos) > 0, 'satir=%d' % len(otos))
        check('U12 Otomatik: duz renkli sahnede Basit (mod=0)', bool(mods) and mods[-1] == '0', 'son=%s' % mods[-3:])
        check('U12 servis calisiyor', E.service_up())
        crash_free('U12')
        # --- U13: Karistirdigim renkler (servis calisirken ayar degisir, etiketler azalir)
        E.sh('am start -n %s/.MainActivity' % PKG)
        time.sleep(3)
        node = find_visible(w, h, lambda t: t.startswith('Renkleri seç ('))
        check('U13 "Renkleri sec" dugmesi', node is not None)
        if node is not None:
            tap_node(node)
            time.sleep(1.5)
            rg = [n for n in app_nodes() if n['text'] == 'Kırmızı-yeşil']
            if not rg:
                # Ozellik.MAVI_SARI_HAZIR acik: ucuncu dugme "Hazir secim", Kirmizi-yesil onun listesinde
                hz = [n for n in app_nodes() if n['text'] == 'Hazır seçim']
                if hz:
                    tap_node(hz[0])
                    time.sleep(1.5)
                    rg = [n for n in app_nodes() if n['text'] == 'Kırmızı-yeşil']
            check('U13 pencerede "Kirmizi-yesil" dugmesi', bool(rg))
            if rg:
                tap_node(rg[0])
                time.sleep(2)
            p = prefs_now()
            beklenen = sum(1 << c for c in (3, 4, 5, 10, 11, 12, 15, 19, 22, 24))
            check('U13 ayar karisik_on=true ve kirmizi-yesil secimi', p.get('karisik_on') == 'true'
                  and p.get('karisik') == str(beklenen), 'karisik_on=%s karisik=%s' % (p.get('karisik_on'), p.get('karisik')))
        H.sahne_resim(ad)
        time.sleep(15)
        f2 = E.grab()
        E.emit_image('u13_karisik', f2, scale=2)
        nb2 = E.nblobs(E.cellmap(f2, base, mask)) if (f2 is not None and base is not None and f2.shape == base.shape) else None
        E.log('  [bilgi] U13 etiket (blob): tum renkler=%s, yalniz kirmizi-yesil=%s' % (nb, nb2))
        check('U13 secimle etiket sayisi azaldi', nb is not None and nb2 is not None and nb2 < nb, '%s -> %s' % (nb, nb2))
        check('U13 servis calisiyor', E.service_up())
        crash_free('U13')
        # geri al: kutuyu kapat (sonraki denemeler tum renkleri bekler)
        E.sh('am start -n %s/.MainActivity' % PKG)
        time.sleep(3)
        node = find_visible(w, h, lambda t: t.startswith('Yalnız seçtiğim renkleri göster'))
        if node is not None:
            tap_node(node)
        check('U13 kutu kapatildi', prefs_now().get('karisik_on') == 'false')
    # --- U14: Kamera (servis calisirken: ekran etiketleri kameranin ustune konmamali)
    E.sh('pm grant %s android.permission.CAMERA' % PKG)
    E.sh('am start -n %s/.MainActivity' % PKG)
    time.sleep(3)
    node = find_visible(w, h, lambda t: t.startswith('Kamera modu: etraftaki renkleri etiketle'))
    check('U14 kamera dugmesi', node is not None)
    if node is None:
        return
    E.adb('logcat', '-c')
    tap_node(node)
    time.sleep(10)
    top = E.sh('dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity"')
    check('U14 kamera ekrani acildi', 'KameraActivity' in top, top.strip()[:200])
    ns = app_nodes()
    yazi = [n['text'] for n in ns if n['text'].startswith(('Noktadaki renk', 'Kamera'))]
    E.log('  [bilgi] U14 ekrandaki yazi: %s' % yazi)
    f = E.grab()
    E.emit_image('u14_kamera', f, scale=2)
    check('U14 kamera karesi islendi (nokta rengi yazisi)', any(t.startswith('Noktadaki renk') for t in yazi), str(yazi))
    E.tap(int(disp[0] * 0.3), int(disp[1] * 0.3))
    time.sleep(2)
    d = [n for n in app_nodes() if n['text'] == 'Dondur']
    check('U14 Dondur dugmesi', bool(d))
    if d:
        tap_node(d[0])
        time.sleep(1.5)
        check('U14 donunca dugme "Devam" oldu', any(n['text'] == 'Devam' for n in app_nodes()))
        E.tap(int(disp[0] * 0.6), int(disp[1] * 0.25))
        time.sleep(2)
        dv = [n for n in app_nodes() if n['text'] == 'Devam']
        if dv:
            tap_node(dv[0])
            time.sleep(2)
    lb = [n for n in app_nodes() if n['text'] == 'Işık']
    check('U14 Isik dugmesi', bool(lb))
    if lb:
        tap_node(lb[0])
        time.sleep(4)
        yazi = [n['text'] for n in app_nodes() if n['text'].startswith(('Işık:', 'Noktadaki'))]
        E.log('  [bilgi] U14 isik okuma: %s' % yazi)
        E.emit_image('u14_isik', E.grab(), scale=2)
        check('U14 isik okuma yazisi', any(t.startswith('Işık:') for t in yazi), str(yazi))
        lb = [n for n in app_nodes() if n['text'].startswith('Işık ✓')]
        if lb:
            tap_node(lb[0])
            time.sleep(2)
    k = [n for n in app_nodes() if n['text'] == 'Kaydet']
    check('U14 Kaydet dugmesi', bool(k))
    if k:
        tap_node(k[0])
        time.sleep(4)
        ls = E.sh('ls /sdcard/Pictures/RenkAyirt')
        E.log('  [bilgi] U14 kayit: %s' % ' '.join(ls.split())[:200])
        check('U14 etiketli kamera resmi kaydedildi', 'RenkAyirt-' in ls)
    check('U14 uygulama calisiyor', alive())
    crash_free('U14')
    E.sh('input keyevent 4')
    time.sleep(3)
    check('U14 geri tusu kamerayi kapatti, servis calisiyor', E.service_up())
    E.adb('shell', 'am', 'force-stop', PKG)
    # ayar geri: Basit (sonraki denemeler Basit bekleyebilir)
    E.sh("run-as %s sed -i 's/<int name=\"mod\" value=\"2\" \\/>/<int name=\"mod\" value=\"0\" \\/>/' shared_prefs/ayar.xml" % PKG)
    E.log('  [bilgi] ayar mod: %s' % prefs_now().get('mod'))


# Ozellik.MAVI_SARI_HAZIR: ColorGroups.BLUE_YELLOW ile ayni olmali
MAVI_SARI = (2, 6, 8, 9, 11, 13, 16, 17, 19, 20, 26, 29, 30)


def yenilikler_denemesi(w, h):
    """U18 Rengi sesli soyle (Ozellik.SESLI_SOYLE): kutu var, varsayilan acik, dokununca ayar degisir.
    U19 Mavi-sari hazir secim (Ozellik.MAVI_SARI_HAZIR): Renkleri sec -> Hazir secim -> Mavi-sari -> ayar.
    Ozellik derlemede kapaliysa (dugme / kutu yok) madde atlanir, KALDI yazilmaz."""
    E.log('\n########## U18-U19: YENILIKLER (sesli soyle, mavi-sari) ##########')
    E.adb('shell', 'am', 'force-stop', PKG)
    time.sleep(1.5)
    E.sh('am start -n %s/.MainActivity' % PKG)
    time.sleep(3)
    # --- U18
    node = find_visible(w, h, lambda t: t == 'Rengi sesli söyle')
    if node is None:
        E.log('  [bilgi] U18 "Rengi sesli soyle" kutusu yok (Ozellik.SESLI_SOYLE kapali?), atlandi')
    else:
        check('U18 "Rengi sesli soyle" varsayilan acik', node['checked'], str(node['checked']))
        tap_node(node)
        v = prefs_now().get('sesli')
        check('U18 dokununca ayar sesli=false', v == 'false', str(v))
        tap_node(node)
        v = prefs_now().get('sesli')
        check('U18 tekrar dokununca sesli=true', v == 'true', str(v))
        crash_free('U18')
    # --- U19
    node = find_visible(w, h, lambda t: t.startswith('Renkleri seç ('))
    check('U19 "Renkleri sec" dugmesi', node is not None)
    if node is None:
        return
    tap_node(node)
    time.sleep(1.5)
    hz = [n for n in app_nodes() if n['text'] == 'Hazır seçim']
    if not hz:
        E.log('  [bilgi] U19 "Hazir secim" dugmesi yok (Ozellik.MAVI_SARI_HAZIR kapali?), atlandi')
        E.sh('input keyevent 4')
        time.sleep(1.5)
        return
    tap_node(hz[0])
    time.sleep(1.5)
    ns = app_nodes()
    check('U19 listede "Kirmizi-yesil" var', any(n['text'] == 'Kırmızı-yeşil' for n in ns))
    ms = [n for n in ns if n['text'] == 'Mavi-sarı']
    check('U19 listede "Mavi-sari" var', bool(ms))
    if ms:
        tap_node(ms[0])
        time.sleep(2)
        p = prefs_now()
        beklenen = sum(1 << c for c in MAVI_SARI)
        check('U19 ayar karisik_on=true ve mavi-sari secimi', p.get('karisik_on') == 'true'
              and p.get('karisik') == str(beklenen), 'karisik_on=%s karisik=%s' % (p.get('karisik_on'), p.get('karisik')))
        bt = find_visible(w, h, lambda t: t.startswith('Renkleri seç ('))
        check('U19 dugme "13 secili" yaziyor', bt is not None and bt['text'] == 'Renkleri seç (13 seçili)',
              None if bt is None else bt['text'])
    check('U19 uygulama calisiyor', alive())
    crash_free('U19')
    # geri al: kutuyu kapat (sonraki denemeler tum renkleri bekler)
    node = find_visible(w, h, lambda t: t.startswith('Yalnız seçtiğim renkleri göster'))
    if node is not None and node['checked']:
        tap_node(node)
    check('U19 kutu kapatildi', prefs_now().get('karisik_on') != 'true')


def _kapali_denemesi(w, h, ad, base, mask):
    """U20 (Play; 12 Aralik: ayar ekrani artik son uygulama degisince yeniden kurulur): "Bu uygulama" kartinda "Kapali" (Ozellik.UYGULAMAYA_GORE_KAPALI) secilince sahne uygulamasinda etiket
    gelmez; "Genel ayar"a donunce kapali@ anahtari silinir. Son uygulama sahne degilse ya da secenek yoksa atlanir."""
    E.log('\n########## U20: UYGULAMAYA GORE KAPALI (Play) ##########')
    H.sahne_resim(ad)
    time.sleep(5)  # servis sahneyi gorsun: son_uyg = sahne
    E.adb('shell', 'am', 'start', '-n', PKG + '/.MainActivity')
    time.sleep(3)
    son = prefs_now().get('son_uyg')
    if son != E.SAHNE:
        E.log('  [bilgi] U20 son uygulama sahne degil (%s), atlandi' % son)
        return
    node = find_visible(w, h, lambda t: t.startswith('Kapalı (bu uygulamada etiket yok)'))
    if node is None:
        E.log('  [bilgi] U20 "Kapali" secenegi yok (Ozellik.UYGULAMAYA_GORE_KAPALI kapali?), atlandi')
        return
    tap_node(node)
    check('U20 ayar kapali@sahne=true', prefs_now().get('kapali@' + son) == 'true')
    # find_visible (uiautomator) erisilebilirligi gecici durdurur: U10'daki gibi yeniden baslat
    node = find_visible(w, h, lambda t: t.startswith('2. Başlat (erişilebilirlik)'))
    time.sleep(2)
    if node is not None:
        tap_node(node)
        time.sleep(3)
    check('U20 servis calisiyor', E.service_up())
    H.sahne_resim(ad)
    time.sleep(10)
    f = E.grab()
    E.emit_image('u20_kapali', f, scale=2)
    nb = E.nblobs(E.cellmap(f, base, mask)) if (f is not None and base is not None and f.shape == base.shape) else None
    E.log('  [bilgi] U20 kapali uygulamada etiket (blob): %s (U8: >= 3 beklenir)' % nb)
    check('U20 kapali uygulamada etiket yok (blob <= 1)', nb is not None and nb <= 1, 'blob=%s' % nb)
    check('U20 servis hala calisiyor', E.service_up())
    crash_free('U20')
    # geri al: Genel ayar
    E.adb('shell', 'am', 'start', '-n', PKG + '/.MainActivity')
    time.sleep(3)
    node = find_visible(w, h, lambda t: t.startswith('Genel ayar (aşağıdaki Mod)'))
    if node is not None:
        tap_node(node)
    check('U20 Genel ayar secilince kapali@ silindi', ('kapali@' + son) not in prefs_now())


def _desen_kamera_resim(w, h):
    """U21 (Play): Desen secilince Resim ve Kamera modunda da taralı alan cizilir (KareEtiket, 12 Aralik Hasan: "resimde,
    kamerada ve oyun ekraninda"). Yalniz cokme yok + goruntu (gozle bakilir); desen icin sayisal olcut yok."""
    import tempfile
    E.log('\n########## U21: DESEN RESIM VE KAMERADA ##########')
    E.adb('shell', 'am', 'start', '-n', PKG + '/.MainActivity')
    time.sleep(3)
    node = find_visible(w, h, lambda t: t.startswith('Desen (taralı alan'))  # normalde "..., kamera ve resimde)"
    if node is None:
        check('U21 Desen secenegi var', False)
        return
    tap_node(node)
    check('U21 stil=4 (Desen)', prefs_now().get('stil') == '4')
    E.adb('shell', 'am', 'force-stop', PKG)
    fd, yerel = tempfile.mkstemp(suffix='.png')
    os.close(fd)
    _test_resmi(yerel)
    # Uygulamanin kendi ic klasorune (run-as): yeniden kurulumdan sonra /sdcard/Android/data/<paket> kabugun olusturdugu
    # klasor olur ve uygulama okuyamaz (12 Aralik Play kosusunda "Resim acilamadi"; uygulama hatasi degil)
    E.adb('push', yerel, '/data/local/tmp/test_resim.png')
    E.sh('chmod 644 /data/local/tmp/test_resim.png')
    E.sh('run-as %s mkdir -p files' % PKG)
    E.sh('run-as %s cp /data/local/tmp/test_resim.png files/test_resim.png' % PKG)
    hedef = '/data/data/%s/files/test_resim.png' % PKG
    E.adb('logcat', '-c')
    E.sh('am start -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM file://%s -n %s/.ResimActivity'
         % (hedef, PKG))
    time.sleep(8)
    top = E.sh('dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity"')
    check('U21 resim ekrani acildi (Desen)', 'ResimActivity' in top, top.strip()[:160])
    E.emit_image('u21_resim_desen', E.grab(), scale=2)
    crash_free('U21 resim')
    E.adb('shell', 'am', 'force-stop', PKG)
    E.sh('pm grant %s android.permission.CAMERA' % PKG)
    E.sh('am start -n %s/.MainActivity' % PKG)
    time.sleep(3)
    node = find_visible(w, h, lambda t: t.startswith('Kamera modu: etraftaki renkleri etiketle'))
    if node is None:
        check('U21 kamera dugmesi', False)
        return
    tap_node(node)  # KameraActivity disariya kapali (exported=false): dugmeyle acilir
    time.sleep(10)
    top = E.sh('dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity"')
    check('U21 kamera ekrani acildi (Desen)', 'KameraActivity' in top, top.strip()[:160])
    E.emit_image('u21_kamera_desen', E.grab(), scale=2)
    crash_free('U21 kamera')
    E.adb('shell', 'am', 'force-stop', PKG)


def desen_normal_denemesi(w, h):
    """U22: normal (erisimsiz) surumde Desen secenegi var; Resim ve Kamera'da taralı alan (Ozellik.DESEN_NORMAL_SURUMDE)."""
    E.log('\n########## U22: DESEN NORMAL SURUMDE (kamera ve resim) ##########')
    _desen_kamera_resim(w, h)
    E.adb('shell', 'am', 'start', '-n', PKG + '/.MainActivity')
    time.sleep(3)
    node = find_visible(w, h, lambda t: t.startswith('3 harf (renk kısaltması)'))
    if node is not None:
        tap_node(node)  # sonraki denemeler 3 harf bekler
    check('U22 stil geri 3 harf', prefs_now().get('stil') in (None, '3'))
    E.adb('shell', 'am', 'force-stop', PKG)


APK_DENEY = os.environ.get('APK_DENEY', '/tmp/apks/deney.apk')
DPKG = 'com.renkayirt.oyun.deney'


def _probe_png(dest):
    """Deney uygulamasinin son pencere goruntusunu (files/probe_last.png) ceker; numpy dizi ya da None."""
    import subprocess
    import numpy as np
    from PIL import Image
    for deneme in range(4):
        try:
            data = subprocess.run(['adb', 'exec-out', 'run-as', DPKG, 'cat', 'files/probe_last.png'],
                                  capture_output=True, timeout=30).stdout
            if data and data.startswith(b'\x89PNG'):
                open(dest, 'wb').write(data)
                return np.asarray(Image.open(dest).convert('RGB')).astype(int)
        except Exception:  # noqa
            E.log('  [bilgi] probe_last.png okunamadi (deneme %d): %s' % (deneme, traceback.format_exc()[-160:]))
        time.sleep(0.7)
    return None


def deney_denemesi(w, h):
    """BILGI (gecti/kaldi saymaz): erisilebilirlik ekran goruntusu bizim simgeleri iceriyor mu, ne kadar hizli?
    (1) pencere (takeScreenshotOfWindow) ve (2) ekran (takeScreenshot): simgeler acikken ve kapaliyken (ana uygulama
    durdurulunca) iki goruntu ayniysa TEMIZ. (3) hiz: farkli araliklarla saniyede kac goruntu, hata kodlari, sure."""
    import numpy as np
    E.log('\n########## U7: DENEY (erisilebilirlik ekran goruntusu; yalniz bilgi) ##########')
    if not os.path.exists(APK_DENEY):
        E.log('  [bilgi] deney APK yok, atlandi')
        return
    E.log(E.adb('install', '-r', APK_DENEY, timeout=180))
    turkce_ayar(DPKG)
    svc = DPKG + '/com.renkayirt.oyun.AccessProbeService'
    E.sh('settings put secure enabled_accessibility_services %s' % svc)
    E.sh('settings put secure accessibility_enabled 1')
    time.sleep(4)
    E.log('  [bilgi] erisilebilirlik: %s' % E.sh('settings get secure enabled_accessibility_services').strip())
    disp = E.display_info()
    ad = H.asset_adi(1, w, h)

    def fark(a, b):
        if a is None or b is None or a.shape != b.shape:
            return None
        d = np.abs(a.astype(int) - b.astype(int)).max(axis=2)
        return round(100.0 * (d > 40).mean(), 2)

    def karsilastir(mod):
        E.adb('shell', 'am', 'force-stop', PKG)
        H.sahne_resim(ad)
        time.sleep(3)
        ok = E.start_capture(disp)
        E.log('  [bilgi] (%s) ana servis basladi: %s' % (mod, ok))
        time.sleep(2)
        H.sahne_resim(ad)
        time.sleep(8)
        E.sh('am broadcast -a com.renkayirt.oyun.deney.PROBE -p %s --el aralik 2000 --el sure 30000 --es mod %s' % (DPKG, mod))
        time.sleep(7)
        on = _probe_png('/tmp/probe_on_%s.png' % mod)
        scr_on = E.grab()
        E.adb('shell', 'am', 'force-stop', PKG)  # simgeler kalkar
        time.sleep(5)
        off = _probe_png('/tmp/probe_off_%s.png' % mod)
        scr_off = E.grab()
        fp, fs = fark(on, off), fark(scr_on, scr_off)
        E.log('  [bilgi] (%s) boyut: %s / %s; simge acik-kapali farki: deney goruntusu %% %s, adb ekran %% %s'
              % (mod, None if on is None else on.shape, None if off is None else off.shape, fp, fs))
        if fp is None:
            sonuc = 'BELIRSIZ (goruntu alinamadi)'
        elif fs is not None and fs < 0.3:
            sonuc = 'BELIRSIZ (adb ekraninda da simge farki yok)'
        elif fp < 0.3:
            sonuc = 'TEMIZ (bizim simgeler YOK)'
        else:
            sonuc = 'KIRLI (bizim simgeler VAR)'
        E.log('DENEY-SONUC[%s]: %s' % (mod, sonuc))
        time.sleep(31)  # tur bitsin

    for mod in ('pencere', 'ekran'):
        try:
            karsilastir(mod)
        except Exception:  # noqa
            E.log('  [bilgi] karsilastirma hatasi (%s): %s' % (mod, traceback.format_exc()[-300:]))
    # hiz olcumu (sahne on planda, ana uygulama kapali)
    H.sahne_resim(ad)
    time.sleep(3)
    for mod, aralik in (('pencere', 50), ('pencere', 150), ('pencere', 340), ('ekran', 50), ('ekran', 340)):
        E.adb('logcat', '-c')
        E.sh('am broadcast -a com.renkayirt.oyun.deney.PROBE -p %s --el aralik %d --el sure 8000 --es mod %s' % (DPKG, aralik, mod))
        time.sleep(10)
        oz = [l for l in E.adb('logcat', '-d', '-s', 'RenkProbe').splitlines() if 'OZET' in l]
        E.log('DENEY-HIZ %s' % (oz[-1].split('OZET', 1)[1].strip() if oz else '(ozet yok) mod=%s aralik=%d' % (mod, aralik)))
    E.sh('settings put secure enabled_accessibility_services null')
    E.adb('uninstall', DPKG)


APK_PLAY = os.environ.get('APK_PLAY', '/tmp/apks/play.apk')


def play_denemesi(w, h):
    """U8: Play surumu (erisilebilirlik kaynagi): MediaProjection izni OLMADAN simge geliyor mu, cokme yok mu."""
    E.log('\n########## U8: PLAY (erisilebilirlik kaynagi) ##########')
    if not os.path.exists(APK_PLAY):
        E.log('  [bilgi] play APK yok, atlandi')
        return
    E.adb('shell', 'am', 'force-stop', PKG)
    E.adb('uninstall', PKG)
    E.log(E.adb('install', '-r', APK_PLAY, timeout=180))
    turkce_ayar(PKG)
    E.sh('pm grant %s android.permission.POST_NOTIFICATIONS' % PKG)
    E.sh('appops set %s SYSTEM_ALERT_WINDOW allow' % PKG)
    # Kurulumdan hemen sonra erisilebilirlik yoneticisi kendi (eski) listesini geri yazabiliyor: gorunene kadar yeniden yaz
    for _ in range(4):
        E.sh('settings put secure enabled_accessibility_services %s/com.renkayirt.oyun.RenkErisimService' % PKG)
        E.sh('settings put secure accessibility_enabled 1')
        time.sleep(5)
        if 'RenkErisimService' in E.sh('settings get secure enabled_accessibility_services'):
            break
    E.log('  [bilgi] erisilebilirlik: %s' % E.sh('settings get secure enabled_accessibility_services').strip())
    disp = E.display_info()
    mask = E.hud_mask(disp)
    ad = H.asset_adi(1, w, h)
    H.sahne_resim(ad)
    time.sleep(3)
    base = E.grab()
    E.adb('logcat', '-c')
    E.adb('shell', 'am', 'start', '-n', PKG + '/.MainActivity')
    time.sleep(3)
    node = find_visible(w, h, lambda t: t.startswith('2. Başlat (erişilebilirlik)'))
    check('U8 Play: "2. Baslat (erisilebilirlik)" dugmesi', node is not None)
    if node is None:
        node2 = find_visible(w, h, lambda t: t.startswith('2. Erişilebilirliği aç'))
        E.log('  [bilgi] servis bagli degil gibi (dugme: %s)' % (None if node2 is None else 'Erisilebilirligi ac'))
        return
    tap_node(node)
    time.sleep(3)
    check('U8 Play: servis basladi (izin penceresi olmadan)', E.service_up())
    H.sahne_resim(ad)
    t0 = time.time()
    ilk = None
    last = None
    while time.time() - t0 < 30:
        f = E.grab()
        if f is None:
            continue
        last = f
        if ilk is None and base is not None and E.nblobs(E.cellmap(f, base, mask)) >= 3:
            ilk = round(time.time() - t0, 1)
        time.sleep(1.3)
    blobs = E.nblobs(E.cellmap(last, base, mask)) if (last is not None and base is not None) else None
    E.log('  [bilgi] U8 ilk simge: %s sn; 30 sn sonunda simge (blob): %s' % (ilk, blobs))
    check('U8 Play: simge geldi (erisilebilirlik kaynagi)', ilk is not None, 'ilk=%s blob=%s' % (ilk, blobs))
    check('U8 Play: servis hala calisiyor', E.service_up())
    crash_free('U8')
    E.emit_image('u8_kod', last, scale=2)
    # U10: Desen (taralı alan) stili. Not: uiautomator dokumu (find_visible) baglanirken erisilebilirlik servislerini
    # gecici olarak devre disi birakir (UiAutomation) -> bizim servis durur. Bu yuzden: ayardan Desen'i sec, sonra U8'deki
    # gibi "2. Baslat (erisilebilirlik)" ile yeniden baslat (dokum bitince servis geri baglanir).
    E.adb('logcat', '-c')
    E.adb('shell', 'am', 'start', '-n', PKG + '/.MainActivity')
    time.sleep(3)
    node = find_visible(w, h, lambda t: t.startswith('Desen (taralı alan)'))
    check('U10 Desen secenegi (Play surumu)', node is not None)
    if node is not None:
        tap_node(node)
        p = prefs_now()
        check('U10 stil=4 kaydedildi', p.get('stil') == '4', str(p))
        time.sleep(3)
        node = find_visible(w, h, lambda t: t.startswith('2. Başlat (erişilebilirlik)'))
        time.sleep(2)
        if node is not None:
            tap_node(node)
            time.sleep(3)
        check('U10 servis yeniden basladi', E.service_up())
        H.sahne_resim(ad)
        time.sleep(10)
        f = E.grab()
        E.emit_image('u10_desen', f, scale=2)
        cm = E.cellmap(f, base, mask) if (f is not None and base is not None and f.shape == base.shape) else None
        nc = int(cm.sum()) if cm is not None else None
        E.log('  [bilgi] U10 desen: degisen hucre=%s blob=%s' % (nc, None if cm is None else E.nblobs(cm)))
        check('U10 desen cizildi (sahneden farkli hucre >= 40)', nc is not None and nc >= 40, 'hucre=%s' % nc)
        check('U10 servis calisiyor', E.service_up())
        crash_free('U10')
        # U11: ekran 90 sn kapali kalinca (uygulama arka planda bosta sayilabilir) servis yasiyor mu? Erisilebilirlik
        # yolunda on plan servisi (bildirim) yok; sistem bosta kalan arka plan servisini durdurabilir.
        E.sh('input keyevent 26')
        time.sleep(90)
        E.sh('input keyevent 224')
        time.sleep(2)
        E.sh('wm dismiss-keyguard')
        time.sleep(4)
        canli = E.service_up()
        E.log('  [bilgi] U11 ekran acildiktan sonra servis: %s' % canli)
        check('U11 ekran kapanip acilinca servis calisiyor', canli)
        f2 = E.grab()
        E.emit_image('u11_ekran_acildi', f2, scale=2)
    try:
        _kapali_denemesi(w, h, ad, base, mask)
        _desen_kamera_resim(w, h)
    except Exception:  # noqa
        check('U20 beklenmeyen hata', False, traceback.format_exc()[-600:])
    E.adb('shell', 'am', 'force-stop', PKG)
    E.sh('settings put secure enabled_accessibility_services null')


def main():
    w, h = (int(v) for v in BOYUT.split('x'))
    E.log('=== ARAYUZ DENEMESI: boyut=%s yogunluk=%d ===' % (BOYUT, YOGUNLUK))
    H.setup_env(w, h, YOGUNLUK)
    E.log(E.adb('install', '-r', SAHNE_APK, timeout=180))
    E.adb('uninstall', PKG)
    E.log(E.adb('install', '-r', APK_YENI, timeout=180))
    turkce_ayar(PKG)
    E.sh('pm grant %s android.permission.POST_NOTIFICATIONS' % PKG)
    E.sh('appops set %s SYSTEM_ALERT_WINDOW allow' % PKG)
    E.sh('appops set %s PROJECT_MEDIA allow' % PKG)
    E.adb('logcat', '-c')
    for adim in (ui_denemesi, servis_denemesi, yatay_nisan_denemesi, yeni_ozellik_denemesi, resim_rehber_denemesi,
                 yenilikler_denemesi, desen_normal_denemesi, deney_denemesi, play_denemesi):
        try:
            adim(w, h)
        except Exception:  # noqa
            check('%s beklenmeyen hata' % adim.__name__, False, traceback.format_exc()[-600:])
            E.log(traceback.format_exc())
    bad = [r for r in R if not r[1]]
    E.log('\n=== OZET: %d madde, %d kaldi ===' % (len(R), len(bad)))
    for ad, ok, ay in R:
        E.log('  %s %s %s' % ('GECTI' if ok else 'KALDI', ad, ay if not ok else ''))
    E.log('UI-KONTROL: %s (%d madde)' % ('GECTI' if not bad else 'KALDI', len(R)))
    return 0 if not bad else 1


# ------------------------------------------------------------------ selftest

SAMPLE = '''<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<hierarchy rotation="0">
 <node class="android.widget.FrameLayout" package="com.renkayirt.oyun" text="" bounds="[0,0][720,1560]">
  <node class="android.widget.TextView" package="com.renkayirt.oyun" text="Mod" bounds="[40,300][120,350]" />
  <node class="android.widget.RadioButton" package="com.renkayirt.oyun" text="Basit" checked="true" bounds="[40,360][300,430]" />
  <node class="android.widget.RadioButton" package="com.renkayirt.oyun" text="Karmaşık" checked="false" bounds="[40,440][300,510]" />
  <node class="android.widget.TextView" package="com.renkayirt.oyun" text="Net, düz renkler: bulmaca, düğme, sade ekran.  daha fazla" bounds="[40,520][680,580]" />
  <node class="android.widget.TextView" package="com.android.systemui" text="12:00" bounds="[0,0][100,40]" />
 </node>
</hierarchy>'''


class SahteSayfa:
    """Kaydirilan sahte sayfa (adb yok): 40 satir, 100 px aralikli; her 'yukari kaydir' adim px ilerler."""

    def __init__(self, h, adim, n=40):
        self.h, self.adim, self.n, self.off = h, adim, n, 0
        self.max_off = n * 100 - h + 400

    def nodes(self):
        out = []
        for i in range(self.n):
            y1 = 100 + i * 100 - self.off
            if y1 + 80 > 0 and y1 < self.h:
                out.append({'text': 'oge%d' % i, 'cls': 'android.widget.TextView', 'pkg': PKG,
                            'checked': False, 'bounds': (40, y1, 680, y1 + 80)})
        return out

    def kaydir(self, w, h, up):
        self.off = min(self.max_off, self.off + self.adim) if up else max(0, self.off - self.adim)

    def basa(self, w, h):
        self.off = 0


def sahte_tarama(h, adim):
    """sweep + find_visible'i adb yerine sahte sayfayla calistirir; (gorulen metinler, 'oge30' dugumu) dondurur."""
    global app_nodes, swipe, scroll_top
    sayfa = SahteSayfa(h, adim)
    eski = (app_nodes, swipe, scroll_top)
    app_nodes, swipe, scroll_top = sayfa.nodes, sayfa.kaydir, sayfa.basa
    try:
        seen = sweep(720, h)
        bulunan = find_visible(720, h, lambda t: t == 'oge30')
    finally:
        app_nodes, swipe, scroll_top = eski
    return seen, bulunan


def selftest():
    # kaydirma mantigi: yavas adim (~0.3 ekran) hicbir ogeyi atlamaz, sayfa sonunda durur
    seen, bulunan = sahte_tarama(1560, 500)
    eksik = ['oge%d' % i for i in range(40) if 'oge%d' % i not in seen]
    assert not eksik, eksik
    assert bulunan is not None and bulunan['text'] == 'oge30', bulunan
    ns = [n for n in parse(SAMPLE) if n['pkg'] == PKG and n['text']]
    assert [n['text'] for n in ns][:3] == ['Mod', 'Basit', 'Karmaşık'], ns
    assert secili_mi(ns, 'Basit') is True and secili_mi(ns, 'Karmaşık') is False and secili_mi(ns, 'Yok') is None
    assert all(visible(n, 1560) for n in ns), [n['bounds'] for n in ns]
    assert not visible({'bounds': (0, 1500, 10, 1550)}, 1560)      # alt cubuk bolgesi
    assert not visible({'bounds': (0, 10, 10, 40)}, 1560)          # durum cubugu bolgesi
    assert sig_of(ns) == sig_of(list(ns))
    p = prefs_parse('<map><int name="mod" value="1" /><boolean name="tasarruf" value="true" /><int name="hizk" value="1" /></map>')
    assert p == {'mod': '1', 'tasarruf': 'true', 'hizk': '1'}, p
    assert parse('') == [] and parse('<hierarchy') == []
    print('selftest TAMAM')


if __name__ == '__main__':
    if '--selftest' in sys.argv:
        selftest()
    else:
        sys.exit(main())
