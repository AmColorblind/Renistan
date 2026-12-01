#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Emulator testi icin "oyun benzeri" sahne uretir (kendi cizimimiz, telifsiz).

Neden: gercek oyundaki titreme, kucuk parlak topların (golgeli, ust uste binen, soluk renkli) yigininda ve
sik dizilmis yuvarlak koseli bloklarda cikiyor. Duz renkli buyuk karelerle bu titreme uretilemiyordu
(eski surum emulatorde titremedi). Bu sahne o ozellikleri tasir: top yigini, top sirasi, golgeli bloklar.

Kullanim:
  python3 make_scene.py cikti.png [seed] [genislik] [yukseklik]          -> tek resim
  python3 make_scene.py --toplu RESIM_KLASORU GT_KLASORU [boyutlar] [seedler]
        boyutlar: "720x1280,720x1560" (varsayilan 720x1280), seedler: "1,2" (varsayilan 1,2)
        oyun_<seed>_<W>x<H>.png (sahne APK'sinin assets klasorune) + ayni adli .json (her ogenin gercek konumu)
Ayni seed her zaman ayni resmi verir. Sonuc yalniz uygulamadaki sahne APK'sinda ve cevrimdisi denemelerde kullanilir.
Ust %0-%17: taranmayan bolge (dugme/yazi benzeri). %20-%28: yuzen olcum dugmesi icin bos birakilir.
"""
import json
import random
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

# Urunun sinif renklerine yakin renkler (RGB): soluk olanlar (beyaz, acik mavi, pembe) bilerek var
PALET = {
    'sari': (255, 210, 30), 'turuncu': (240, 140, 20), 'kirmizi': (230, 25, 30), 'pembe': (240, 160, 230),
    'mor': (140, 40, 200), 'mavi': (30, 90, 255), 'acikmavi': (110, 200, 240), 'koyuyesil': (20, 110, 50),
    'yesil': (40, 200, 60), 'limon': (180, 230, 20), 'kahve': (150, 85, 45), 'beyaz': (240, 242, 245),
    'lacivert': (20, 30, 120), 'eflatun': (190, 160, 255), 'acikyesil': (150, 235, 170),
}
ISIMLER = list(PALET.keys())


def sprite_top(r, renk):
    """Parlak top: yan kenarda koyulasan renk, sol ustte parlak leke, ince koyu kenar. RGBA dizisi."""
    n = int(2 * r + 6)
    yy, xx = np.mgrid[0:n, 0:n].astype(np.float32)
    cx = cy = (n - 1) / 2.0
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / r
    base = np.array(renk, np.float32)
    # isik sol ustten: renk, merkezden kenara dogru %35 koyulasir
    lx, ly = cx - 0.35 * r, cy - 0.35 * r
    dl = np.sqrt((xx - lx) ** 2 + (yy - ly) ** 2) / r
    sh = np.clip(1.0 - 0.38 * dl, 0.45, 1.05)
    col = base[None, None, :] * sh[:, :, None]
    # parlak leke
    hl = np.clip(1.0 - np.sqrt((xx - (cx - 0.38 * r)) ** 2 + (yy - (cy - 0.42 * r)) ** 2) / (0.28 * r), 0, 1) ** 1.5
    col = col + (255 - col) * (0.75 * hl)[:, :, None]
    # ince koyu kenar
    edge = np.clip((d - 0.86) / 0.14, 0, 1)
    col = col * (1 - 0.45 * edge)[:, :, None]
    alpha = np.clip((1.0 - d) * r + 0.5, 0, 1)
    out = np.dstack([np.clip(col, 0, 255), alpha * 255]).astype(np.uint8)
    return Image.fromarray(out, 'RGBA')


def blok(w, h, renk, r):
    """Yuvarlak koseli blok: ustte acik seritli dikey degrade, altta koyu kenar. RGBA."""
    ss = 3
    m = Image.new('L', (w * ss, h * ss), 0)
    ImageDraw.Draw(m).rounded_rectangle((0, 0, w * ss - 1, h * ss - 1), radius=r * ss, fill=255)
    m = m.resize((w, h), Image.LANCZOS)
    yy = np.linspace(0, 1, h, dtype=np.float32)[:, None, None]
    base = np.array(renk, np.float32)[None, None, :]
    g = 1.12 - 0.30 * yy                       # ustte acik, altta koyu
    col = np.clip(base * g, 0, 255) * np.ones((1, w, 1), np.float32)
    # ust kenarda ince parlak serit
    top = np.clip(1 - yy / 0.10, 0, 1)
    col = col + (255 - col) * 0.35 * top
    # alt kenarda koyu serit
    bot = np.clip((yy - 0.90) / 0.10, 0, 1)
    col = col * (1 - 0.30 * bot)
    out = np.dstack([np.clip(col, 0, 255), np.asarray(m, np.float32)]).astype(np.uint8)
    return Image.fromarray(out, 'RGBA')


ROI_TOP = 0.29   # urunun taradigi ilk satir (Detector.ROI_TOP): bunun ustundeki ogeler taranmaz


def uret(seed=1, W=1080, H=2340, gt=None):
    """Sahneyi cizer. gt verilirse (liste) her ogenin gercek konumu eklenir:
    {'k': blok|top|sira, 'cx', 'cy', 'r' (yaricap ya da yari kisa kenar), 'renk', 'tarama': taranan bolgede mi,
     'izole': baska ogeyle ust uste/yapisik DEGIL (konum olcumu icin guvenilir)}"""
    rnd = random.Random(seed)
    img = Image.new('RGBA', (W, H), (62, 64, 70, 255))
    d = ImageDraw.Draw(img)
    s = W / 1080.0

    def S(v):
        return int(round(v * s))

    def kayit(k, cx, cy, r, renk, izole):
        if gt is not None:
            gt.append({'k': k, 'cx': round(float(cx), 1), 'cy': round(float(cy), 1), 'r': round(float(r), 1),
                       'renk': renk, 'tarama': bool(cy - r >= ROI_TOP * H), 'izole': bool(izole)})

    # ust bolum (taranmayan): duz arka plan uzerinde birkac duz dugme/yazi benzeri sekil
    for i in range(3):
        x = S(180 + i * 230)
        y = int(0.06 * H)
        d.rounded_rectangle((x, y, x + S(190), y + S(190)), radius=S(30), fill=(80, 190, 60, 255))

    # kap (huni): daha koyu govde
    kap_y0, kap_y1 = int(0.31 * H), int(0.99 * H)
    d.rounded_rectangle((S(40), kap_y0, W - S(40), kap_y1), radius=S(80), fill=(52, 54, 60, 255))

    # 1) ust blok izgarasi: 3 sutun x 3 satir, bazi hucreler bos
    cs = S(112)
    gap = S(14)
    gx0 = (W - (3 * cs + 2 * gap)) // 2
    gy0 = int(0.345 * H)
    renkler = ISIMLER[:]
    rnd.shuffle(renkler)
    k = 0
    for r in range(3):
        for c in range(3):
            x = gx0 + c * (cs + gap)
            y = gy0 + r * (cs + gap)
            if (r + c + seed) % 4 == 0:
                d.rounded_rectangle((x, y, x + cs, y + cs), radius=S(20), fill=(70, 72, 78, 255))
            else:
                ad = renkler[k % len(renkler)]
                img.alpha_composite(blok(cs, cs, PALET[ad], S(22)), (x, y))
                kayit('blok', x + cs / 2.0, y + cs / 2.0, cs / 2.0, ad, True)
                k += 1

    # 2) yan bloklar (sol-sag)
    yb = int(0.455 * H)
    for (x, y) in ((S(90), yb), (S(190), yb), (W - S(290), yb), (W - S(190), yb)):
        ad = renkler[k % len(renkler)]
        img.alpha_composite(blok(S(96), S(96), PALET[ad], S(20)), (x, y))
        kayit('blok', x + S(96) / 2.0, y + S(96) / 2.0, S(96) / 2.0, ad, True)
        k += 1

    # 3) top yigini: huni agzinda sik, ust uste binen parlak toplar (titremenin asil kaynagi)
    r_top = S(36)
    cx0, cy0 = W // 2, int(0.678 * H)
    yer = []
    deneme = 0
    while len(yer) < 46 and deneme < 4000:
        deneme += 1
        ax = rnd.uniform(-S(330), S(330))
        ay = rnd.uniform(-S(60), S(190)) + 0.0
        # huni: asagi indikce daralir
        lim = S(330) - 0.9 * max(0.0, ay)
        if abs(ax) > lim:
            continue
        x, y = cx0 + ax, cy0 + ay
        if any((x - px) ** 2 + (y - py) ** 2 < (1.55 * r_top) ** 2 for px, py in yer):
            continue
        yer.append((x, y))
    # renk: soluk renkler daha sik
    agirlik = ['beyaz', 'beyaz', 'acikmavi', 'acikmavi', 'pembe', 'pembe', 'sari', 'sari', 'turuncu', 'kahve',
               'koyuyesil', 'eflatun', 'limon', 'acikyesil']
    for (x, y) in sorted(yer, key=lambda p: p[1]):
        ad = rnd.choice(agirlik)
        t = sprite_top(r_top, PALET[ad])
        img.alpha_composite(t, (int(x - t.width / 2), int(y - t.height / 2)))
        kayit('top', x, y, r_top, ad, False)    # yigin: toplar birbirini kismen ortuyor

    # 4) top sirasi (bant): yan yana dizili toplar
    by = int(0.805 * H)
    d.rounded_rectangle((S(70), by - S(60), W - S(70), by + S(60)), radius=S(60), fill=(96, 98, 106, 255))
    n = 11
    for i in range(n):
        x = S(150) + i * S(78)
        ad = rnd.choice(agirlik)
        t = sprite_top(S(33), PALET[ad])
        img.alpha_composite(t, (x - t.width // 2, by - t.height // 2))
        kayit('sira', x, by, S(33), ad, True)

    # 5) alt sutunlar: ust uste yuvarlak koseli bloklar (alttaki uc blok 6 px ust uste biner: ayni renkse birlesir)
    bw, bh = S(210), S(128)
    for c in range(4):
        x = S(70) + c * (bw + S(24))
        onceki = None
        for r in range(3):
            y = int(0.865 * H) + r * (bh - S(6))
            ad = rnd.choice(ISIMLER)
            img.alpha_composite(blok(bw, bh, PALET[ad], S(26)), (x, y))
            kayit('blok', x + bw / 2.0, y + bh / 2.0, min(bw, bh) / 2.0, ad, onceki != ad)
            if onceki == ad and gt:
                gt[-2]['izole'] = False        # ayni renkli komsu: ikisi de birlesebilir
            onceki = ad

    return img.convert('RGB')


def toplu(resim_dir, gt_dir, boyutlar, seedler):
    import os
    os.makedirs(resim_dir, exist_ok=True)
    os.makedirs(gt_dir, exist_ok=True)
    for (w, h) in boyutlar:
        for sd in seedler:
            gt = []
            im = uret(sd, w, h, gt)
            ad = 'oyun_%d_%dx%d' % (sd, w, h)
            im.save(os.path.join(resim_dir, ad + '.png'))
            with open(os.path.join(gt_dir, ad + '.json'), 'w', encoding='utf-8') as f:
                json.dump({'w': w, 'h': h, 'seed': sd, 'ogeler': gt}, f)
            print('yazildi', ad, 'oge=%d taranan=%d' % (len(gt), sum(1 for g in gt if g['tarama'])))


if __name__ == '__main__':
    if len(sys.argv) > 1 and sys.argv[1] == '--toplu':
        rd, gd = sys.argv[2], sys.argv[3]
        bs = sys.argv[4] if len(sys.argv) > 4 else '720x1280'
        ss = sys.argv[5] if len(sys.argv) > 5 else '1,2'
        toplu(rd, gd, [tuple(int(v) for v in b.split('x')) for b in bs.split(',')], [int(v) for v in ss.split(',')])
    else:
        out = sys.argv[1] if len(sys.argv) > 1 else 'oyunbenzeri.png'
        seed = int(sys.argv[2]) if len(sys.argv) > 2 else 1
        w = int(sys.argv[3]) if len(sys.argv) > 3 else 1080
        h = int(sys.argv[4]) if len(sys.argv) > 4 else 2340
        uret(seed, w, h).save(out)
        print('yazildi', out, seed, w, h)
