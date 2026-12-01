#!/usr/bin/env python3
"""Hareketli test kareleri uretir (StaticLoop3 frames= secenegi icin). Girdi: herhangi bir resim; cikti: 360 px genislikte PNG kareler.

  make_motion.py pan    GIRIS CIKIS_DIZINI KARE_SAYISI HIZ [GORUNUM_YUKSEKLIK=203]   # kamera kaydirma (yatay), HIZ = kare basina piksel (360 px genislikte)
  make_motion.py scroll GIRIS CIKIS_DIZINI KARE_SAYISI HIZ                           # dikey kaydirma (liste/sosyal medya gibi), resim alt alta tekrarlanir
  make_motion.py zoom   GIRIS CIKIS_DIZINI KARE_SAYISI HIZ [GORUNUM_YUKSEKLIK=203]   # yavas yaklasma (HIZ = kare basina %0.1 olcek artisi)

Kareler 30 fps varsayilir (StaticLoop3 fps=30). Gercek ekran goruntulerini depoya koyma: kareleri depo disinda uret.
Gereken: python3 + Pillow.
"""
import os
import sys

from PIL import Image

VW = 360


def load(path):
    return Image.open(path).convert("RGB")


def pan(img, out, n, speed, vh):
    # tuval: goruntunun 3 kati genislik; pencere ileri-geri gider (ping-pong), boylece her HIZ'da n kare uretilir
    cw = VW * 3
    ch = max(vh, round(img.height * cw / img.width))
    canvas = img.resize((cw, ch), Image.LANCZOS)
    y0 = max(0, (ch - vh) // 2)
    span = cw - VW
    x, dirn = 0.0, 1
    for i in range(n):
        frame = canvas.crop((int(x), y0, int(x) + VW, y0 + vh))
        frame.save(os.path.join(out, "f_%04d.png" % i))
        x += dirn * speed
        if x >= span:
            x, dirn = span, -1
        elif x <= 0:
            x, dirn = 0.0, 1


def scroll(img, out, n, speed):
    h = round(img.height * VW / img.width)
    base = img.resize((VW, h), Image.LANCZOS)
    tall = Image.new("RGB", (VW, h * 2))
    tall.paste(base, (0, 0))
    tall.paste(base, (0, h))
    y = 0.0
    for i in range(n):
        tall.crop((0, int(y), VW, int(y) + h)).save(os.path.join(out, "f_%04d.png" % i))
        y = (y + speed) % h


def zoom(img, out, n, speed, vh):
    base = img.resize((VW, vh), Image.LANCZOS)
    big = img.resize((VW * 3, vh * 3), Image.LANCZOS)
    for i in range(n):
        k = 1.0 + speed * 0.001 * i
        w, h = VW / k, vh / k
        x0, y0 = (VW * 3 - w * 3) / 2, (vh * 3 - h * 3) / 2
        big.crop((int(x0), int(y0), int(x0 + w * 3), int(y0 + h * 3))).resize((VW, vh), Image.LANCZOS).save(
            os.path.join(out, "f_%04d.png" % i))


def main():
    if len(sys.argv) < 6:
        print(__doc__)
        sys.exit(2)
    mode, src, out, n, speed = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), float(sys.argv[5])
    vh = int(sys.argv[6]) if len(sys.argv) > 6 else 203
    os.makedirs(out, exist_ok=True)
    img = load(src)
    if mode == "pan":
        pan(img, out, n, speed, vh)
    elif mode == "scroll":
        scroll(img, out, n, speed)
    elif mode == "zoom":
        zoom(img, out, n, speed, vh)
    else:
        print("bilinmeyen mod:", mode)
        sys.exit(2)
    print("%d kare -> %s" % (n, out))


if __name__ == "__main__":
    main()
