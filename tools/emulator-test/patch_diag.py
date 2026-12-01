#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""YALNIZ emulator testinin derledigi kopyaya tani gunlugu ekler (depodaki urun koduna DOKUNMAZ).

Kullanim:  python3 patch_diag.py /yol/CaptureService.java
Eklenen: etiket RADIAG ile (logcat) her karenin 3x3 renk izgarasi (ilk 80 kare, sonra her 25.), her kararin nedeni
(ATLA/TARA, ekran degisim sayisi, onay bekleyen simge, bos tarama sayisi ...) ve sessizce yutulan istisnalar.
Neden: "baslatinca simge gelmiyor" gibi durumlarda karelerin gercekten gelip gelmedigi, ekranin dogru olup olmadigi
ve urunun neden tarama yapmadigi gorulsun.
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


once('            statFrames++;\n', '            statFrames++;\n            diagFrame(img);\n')

once('            if (skip) return true;\n',
     '            if (skip) {\n                diagKarar("ATLA", nflag);\n                return true;\n            }\n')

once('            statScans++;\n',
     '            statScans++;\n'
     '            android.util.Log.i("RADIAG", "f" + diagN + " TARA ham=" + raw.size() + " oge=" + items.size()\n'
     '                    + " emptyStreak=" + emptyStreak + " nflag=" + nflag + " bekleyen=" + stabilizer.hasPending());\n')

once('            // tek kare hatasi onemsiz, sonraki kare denenir\n',
     '            android.util.Log.i("RADIAG", "ISTISNA " + e);\n            // tek kare hatasi onemsiz, sonraki kare denenir\n')

once('    private void onFrame(ImageReader r) {\n',
     '''    // ---- TEST ICIN GECICI TANI (yalniz emulator testinin derledigi kopya; depoya girmez) ----
    private int diagN;

    private void diagFrame(Image img) {
        try {
            diagN++;
            if (diagN > 80 && diagN % 25 != 0) return;
            Image.Plane pl = img.getPlanes()[0];
            ByteBuffer bb = pl.getBuffer();
            int rs = pl.getRowStride();
            StringBuilder sb = new StringBuilder();
            for (int gy = 0; gy < 3; gy++) {
                for (int gx = 0; gx < 3; gx++) {
                    int x = (2 * gx + 1) * capW / 6;
                    int y = (2 * gy + 1) * capH / 6;
                    int o = y * rs + x * 4;
                    sb.append(String.format("%02x%02x%02x ", bb.get(o) & 0xFF, bb.get(o + 1) & 0xFF, bb.get(o + 2) & 0xFF));
                }
            }
            android.util.Log.i("RADIAG", "f" + diagN + " t=" + SystemClock.uptimeMillis() + " izgara " + sb);
        } catch (Exception e) {
            android.util.Log.i("RADIAG", "diagFrame hata " + e);
        }
    }

    private void diagKarar(String ne, int nflag) {
        android.util.Log.i("RADIAG", "f" + diagN + " " + ne + " nflag=" + nflag + " quiet=" + quietScans + " pend=" + pendTries
                + " bekleyen=" + stabilizer.hasPending() + " emptyStreak=" + emptyStreak + " gap=" + curGap
                + " maliyet=" + lastCostMs);
    }

    private void onFrame(ImageReader r) {
''')

open(path, 'w', encoding='utf-8').write(src)
print('tani eklendi:', path)
