#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""YALNIZ emulator testinin derledigi kopyaya: Detector.collect icinde alt bolgedeki (y >= 585) parcalarin olcusunu
(bw, bh, alan, doluluk, unit/slice karari) RADIAG etiketiyle logcat'e yazar. Birimler 12'de 1 orneklenir; birim OLMAYAN
parcalar hep yazilir. Depodaki urun koduna DOKUNMAZ.   Kullanim: python3 patch_diag_det.py /yol/Detector.java
"""
import sys

path = sys.argv[1]
src = open(path, encoding='utf-8').read()


def once(old, new):
    global src
    n = src.count(old)
    if n != 1:
        raise SystemExit('HATA: "%s" %d kez bulundu (1 bekleniyordu)' % (old.strip()[:50], n))
    src = src.replace(old, new)


once('            int mx0 = minX[r], my0 = minY[r];\n',
     '            int mx0 = minX[r], my0 = minY[r];\n'
     '            if (my0 + bh >= 585 && a >= 60) diagRegion(k0, bw, bh, a, fill, unit, slice, allowSplit, mx0, my0);\n')

once('    /** Etiketli parcalari gezer: blok (unit) ya da top adaylari toplar. Ertelenen beyaz parca sayisini dondurur. */\n',
     '''    private static int diagCnt;

    private void diagRegion(int k0, int bw, int bh, int a, float fill, boolean unit, boolean slice, boolean allowSplit, int mx0, int my0) {
        if (diagCnt > 8000) return;
        if (unit && (diagCnt++ % 12) != 0) return;
        diagCnt++;
        android.util.Log.i("RADIAG", "OLAY DET k=" + k0 + " x=" + mx0 + " y=" + my0 + " bw=" + bw + " bh=" + bh + " a=" + a
                + " fill=" + String.format("%.2f", fill) + " unit=" + unit + " slice=" + slice + " split=" + allowSplit);
    }

    /** Etiketli parcalari gezer: blok (unit) ya da top adaylari toplar. Ertelenen beyaz parca sayisini dondurur. */
''')

open(path, 'w', encoding='utf-8').write(src)
print('tani eklendi:', path)
