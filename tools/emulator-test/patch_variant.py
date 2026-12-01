#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""YALNIZ tani deneyi icin: SymbolPainter.java'nin gecici bir kopyasini degistirir (depodaki urun koduna DOKUNMAZ).

Kullanim:  python3 patch_variant.py sekil|yok /yol/SymbolPainter.java
  sekil : 3 harfli yazi yerine dolu daire + siyah halka cizer (yazi cizimi / yazi onbellegi bellegi etkiliyor mu?)
  yok   : hic simge cizmez (tespit ve izleme aynen calisir; cizimin etkisi olculur)
"""
import sys

variant, path = sys.argv[1], sys.argv[2]
src = open(path, encoding='utf-8').read()


def once(old, new):
    global src
    n = src.count(old)
    if n != 1:
        raise SystemExit('HATA: "%s" %d kez bulundu (1 bekleniyordu)' % (old.strip()[:60], n))
    src = src.replace(old, new)


if variant == 'yok':
    once('    static void draw(Canvas c, int cls, int style, float cx, float cy, float r, Paint p, boolean plate) {\n',
         '    static void draw(Canvas c, int cls, int style, float cx, float cy, float r, Paint p, boolean plate) {\n'
         '        if (cx > -1e9f) return; // TANI: hic cizme\n')
elif variant == 'sekil':
    once('        text(c, number ? String.valueOf(cls) : CODES[cls], cx, cy, r, r * 0.2f, p, plate);\n',
         '        p.setStyle(Paint.Style.FILL);\n'
         '        p.setColor(0xFFE6E6E6);\n'
         '        c.drawCircle(cx, cy, r, p);\n'
         '        p.setStyle(Paint.Style.STROKE);\n'
         '        p.setStrokeWidth(r * 0.2f);\n'
         '        p.setColor(0xFF000000);\n'
         '        c.drawCircle(cx, cy, r, p);\n')
else:
    raise SystemExit('bilinmeyen varyant: ' + variant)

open(path, 'w', encoding='utf-8').write(src)
print('varyant uygulandi:', variant, path)
