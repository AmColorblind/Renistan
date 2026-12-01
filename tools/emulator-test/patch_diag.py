#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""YALNIZ emulator testinin derledigi kopyaya tani gunlugu ekler (depodaki urun koduna DOKUNMAZ).

Kullanim:  python3 patch_diag.py /yol/CaptureService.java
Eklenen: etiket RADIAG ile (logcat) her karenin 3x3 renk izgarasi (ilk 80 kare, sonra her 25.), her kararin nedeni
(ATLA/TARA, ekran degisim sayisi, onay bekleyen simge, bos tarama sayisi ...) ve sessizce yutulan istisnalar.
Ayrica "OLAY" satirlari: buyuk degisimde silme (TEMIZLE), yakalama kaybi (KAYIP), bos / cok az ham tespit (AZ-HAM),
simge listesi guncelleme (GUNCELLE), kapi acilmasi (KAPI-ACIK), tasarruf modu vazgecme / bekcisi (TASARRUF-VAZGEC, WATCHDOG).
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

# ---- olay gunlugu (etiket RADIAG, satir basi "OLAY"): simgelerin neden kayboldugunu zaman damgasiyla gormek icin ----
once('                clearAll(); // ekran bastan sona degisiyor: eski simgeler artik yanlis, sifirdan basla\n',
     '                android.util.Log.i("RADIAG", "OLAY TEMIZLE f" + diagN + " t=" + now + " nflag=" + nflag + " roiPx=" + roiPx\n'
     '                        + " esik=" + (int) (ChangeClock.CLEAR_FRAC * roiPx));\n'
     '                clearAll(); // ekran bastan sona degisiyor: eski simgeler artik yanlis, sifirdan basla\n')
once('                lost = true;\n',
     '                lost = true;\n'
     '                android.util.Log.i("RADIAG", "OLAY KAYIP zeroTicks=" + zeroTicks + " t=" + SystemClock.uptimeMillis());\n')
once('            lost = false;\n',
     '            lost = false;\n'
     '            android.util.Log.i("RADIAG", "OLAY KAYIP-BITTI t=" + SystemClock.uptimeMillis());\n')
once('            if (raw.isEmpty()) emptyStreak++; else emptyStreak = 0;\n',
     '            if (raw.isEmpty()) emptyStreak++; else emptyStreak = 0;\n'
     '            if (raw.isEmpty() || (!lastItems.isEmpty() && raw.size() * 2 < lastItems.size()))\n'
     '                android.util.Log.i("RADIAG", "OLAY AZ-HAM f" + diagN + " t=" + now + " ham=" + raw.size() + " onceki=" + lastItems.size()\n'
     '                        + " emptyStreak=" + emptyStreak + " kapi=" + gateOpen);\n')
once('                overlay.update(items, capW, capH, style, sf, bdg, plate);\n',
     '                android.util.Log.i("RADIAG", "OLAY GUNCELLE f" + diagN + " t=" + now + " oge=" + items.size() + " onceki=" + lastItems.size()\n'
     '                        + " kapi=" + gateOpen);\n'
     '                overlay.update(items, capW, capH, style, sf, bdg, plate);\n')
once('    private void giveUpSave() {\n',
     '    private void giveUpSave() {\n'
     '        android.util.Log.i("RADIAG", "OLAY TASARRUF-VAZGEC t=" + SystemClock.uptimeMillis());\n')
once('                    gateOpen = true;\n',
     '                    gateOpen = true;\n'
     '                    android.util.Log.i("RADIAG", "OLAY KAPI-ACIK t=" + now + " calm=" + gateCalm + " tries=" + gateTries + " timeout=" + timeout);\n')
once('        watchdogMiss++;\n',
     '        watchdogMiss++;\n'
     '        android.util.Log.i("RADIAG", "OLAY WATCHDOG miss=" + watchdogMiss + " fails=" + saveFails + " t=" + SystemClock.uptimeMillis());\n')

open(path, 'w', encoding='utf-8').write(src)
print('tani eklendi:', path)
