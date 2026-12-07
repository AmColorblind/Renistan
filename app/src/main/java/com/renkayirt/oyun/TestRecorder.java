package com.renkayirt.oyun;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.OutputStream;
import java.nio.IntBuffer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Test kaydi (yalniz ayarda acikken calisir): tarayicinin GERCEKTEN gordugu kareyi (yakalanan goruntu, kendi simgelerimiz dahil,
 * yakalama genisliginde PNG) ve o karede bulunan simge listesini saklar. Harici ekran kaydi yakalamamizi durdurdugu ve ekran
 * goruntusu renkleri farkli (ornegin Display-P3 kodlu) verdigi icin, sorunlari gercek veriyle incelemek icin.
 *
 * Ne zaman kare saklar: her PERIOD_MS'de bir ve olay olunca (titreme sayaci artti ya da ayni renkten iki ust uste etiket
 * = "cift etiket"); olayda olaydan onceki son kareler de (RING) saklanir. En fazla MAX_FILES kare tutulur; dolunca eski bolge
 * seyreltilir (RecordThin: ilk kare ve son KEEP_RECENT kare kalir, olay kareleri kayirilir). Ayar degisince durum.txt'ye satir eklenir.
 * Dosyalar: uygulamanin kendi klasoru (disaridan izin gerekmez); "zip" Indirilenler'e tek dosya yapar.
 * Hicbir hata servisi bozmaz: bir hata olursa kayit kendini kapatir.
 * Hepsi yakalama is parcacigindan (bg) cagrilir; dosya yazma kendi tek is parcacigindadir.
 */
final class TestRecorder {
    static final int RING = 3;
    static final long PERIOD_MS = 3000;
    static final long EVENT_GAP_MS = 2000;
    static final int MAX_FILES = 250;
    static final int KEEP_RECENT = 60; // dolunca en son bu kadar kare oldugu gibi kalir, eskiler seyreltilir
    static final int MAX_STRIDE = 64;
    private volatile int stride = 1;   // seyreltme sayisina gore saklama araligi carpani (1, 2, 4, ...)

    private final File dir;
    private String lastSettings = "";
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final int[][] ring = new int[RING][];
    private final String[] ringInfo = new String[RING];
    private int w, h, slot, filled, seq, lastDup;
    private long lastPeriodic, lastEvent;
    private boolean eventPending, grabbed;
    private volatile boolean dead;
    private final SimpleDateFormat clockFmt = new SimpleDateFormat("HH:mm:ss", Locale.US);

    TestRecorder(Context c, String header) {
        dir = dir(c);
        dir.mkdirs();
        File[] fs = dir.listFiles();
        if (fs != null) {
            for (File f : fs) {
                String n = f.getName();
                if (n.startsWith("k") && n.endsWith(".png") && n.length() >= 8) {
                    try {
                        seq = Math.max(seq, Integer.parseInt(n.substring(1, 7)) + 1);
                    } catch (NumberFormatException e) {
                        // yoksay
                    }
                }
            }
        }
        append("durum.txt", clockFmt.format(new Date()) + " " + header + "\n");
    }

    static File dir(Context c) {
        File base = c.getExternalFilesDir(null);
        if (base == null) base = c.getFilesDir();
        return new File(base, "kayit");
    }

    /** Titreme sayaci arttiysa cagrilir (ayrica ayni renkten iki ust uste etiket kendiliginden olay sayilir). */
    void event() {
        eventPending = true;
    }

    /** Bu taramanin nedenleri (nf=degisen piksel, S=sahne degisti, q=sakin tarama, pt=onay bekleme hakki, ch=liste degisti...); log satirinin sonuna yazilir. */
    private volatile String scanInfo = "";
    void scanInfo(String s) {
        scanInfo = s;
    }

    /** Bu karenin tamamini (ust satirlar dahil) kendi tamponuna kopyalar; ayni karenin taramasindan sonra commit cagrilir. */
    /** Erisilebilirlik kaynagi: hazir ARGB kareyi kopyalar. */
    void grabPixels(int[] src, int cw, int ch) {
        if (dead) return;
        try {
            if (w != cw || h != ch) {
                w = cw;
                h = ch;
                Arrays.fill(ring, null);
                filled = 0;
            }
            int[] a = ring[slot];
            if (a == null) {
                a = new int[cw * ch];
                ring[slot] = a;
            }
            System.arraycopy(src, 0, a, 0, cw * ch);
            grabbed = true;
        } catch (Throwable t) {
            dead = true;
        }
    }

    void grab(IntBuffer ib, int rowInts, int cw, int ch, int[] rowBuf) {
        if (dead) return;
        try {
            if (w != cw || h != ch) {
                w = cw;
                h = ch;
                Arrays.fill(ring, null);
                filled = 0;
            }
            int[] a = ring[slot];
            if (a == null) {
                a = new int[cw * ch];
                ring[slot] = a;
            }
            for (int y = 0; y < ch; y++) {
                ib.position(y * rowInts);
                ib.get(rowBuf, 0, cw);
                int o = y * cw;
                for (int x = 0; x < cw; x++) {
                    int v = rowBuf[x]; // bellekte R,G,B,A sirasi (CaptureService ile ayni donusum)
                    a[o + x] = 0xFF000000 | (v & 0xFF00) | ((v & 0xFF) << 16) | ((v >> 16) & 0xFF);
                }
            }
            grabbed = true;
        } catch (Throwable t) {
            dead = true;
        }
    }

    /** Taramanin sonucunu karenin yanina yazar; saklama zamani geldiyse kareyi (olayda son kareleri) dosyaya verir. */
    void commit(List<Detector.Item> items, String[] hud, long now) {
        if (dead || !grabbed) {
            grabbed = false;
            return;
        }
        grabbed = false;
        try {
            StringBuilder sb = new StringBuilder();
            int dup = 0;
            for (int i = 0; i < items.size(); i++) {
                Detector.Item a = items.get(i);
                sb.append(SymbolPainter.CODES[a.cls]).append(a.ball ? "*" : "").append('(')
                        .append(Math.round(a.x)).append(',').append(Math.round(a.y)).append(',')
                        .append(Math.round(a.w)).append('x').append(Math.round(a.h)).append(") ");
                for (int j = 0; j < i; j++) {
                    Detector.Item b = items.get(j);
                    if (a.cls == b.cls && Math.abs(a.x - b.x) < Math.max(a.w, b.w) && Math.abs(a.y - b.y) < Math.max(a.h, b.h)) dup++;
                }
            }
            StringBuilder hs = new StringBuilder();
            for (int i = 0; i < hud.length; i++) hs.append(i > 0 ? "|" : "").append(hud[i]);
            ringInfo[slot] = clockFmt.format(new Date()) + " cift=" + dup + " hud=" + hs + " ogeler=" + sb + " bilgi=" + scanInfo;
            int cur = slot;
            slot = (slot + 1) % RING;
            if (filled < RING) filled++;
            int st = stride; // her seyreltmede 2 kat: yeni kareler de seyrek gelir, kayit basindan sonuna esit yayilir
            boolean event = (eventPending || (dup > 0 && lastDup == 0)) && now - lastEvent >= EVENT_GAP_MS * st;
            lastDup = dup;
            if (event) {
                eventPending = false;
                lastEvent = now;
                lastPeriodic = now;
                for (int k = filled - 1; k >= 0; k--) save((cur - k + RING * 2) % RING, 'o'); // eskiden yeniye
            } else if (now - lastPeriodic >= PERIOD_MS * st) {
                lastPeriodic = now;
                save(cur, 'a');
            }
        } catch (Throwable t) {
            dead = true;
        }
    }

    /** Saniyelik olcum yazisini olcum.csv'ye ekler. */
    void stat(String[] hud) {
        if (dead) return;
        StringBuilder hs = new StringBuilder(clockFmt.format(new Date()));
        for (String s : hud) hs.append('|').append(s);
        final String line = hs.append('\n').toString();
        try {
            io.execute(new Runnable() {
                @Override
                public void run() {
                    append("olcum.csv", line);
                }
            });
        } catch (Throwable t) {
            dead = true; // durdurulmus kayit
        }
    }

    void stop() {
        dead = true;
        io.shutdown();
    }

    private void save(int idx, char tag) {
        final int[] copy = Arrays.copyOf(ring[idx], w * h);
        final int cw = w, ch = h;
        final String info = ringInfo[idx];
        final String name = String.format(Locale.US, "k%06d%c.png", seq++, tag);
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    Bitmap bm = Bitmap.createBitmap(copy, cw, ch, Bitmap.Config.ARGB_8888);
                    FileOutputStream fo = new FileOutputStream(new File(dir, name));
                    bm.compress(Bitmap.CompressFormat.PNG, 100, fo);
                    fo.close();
                    bm.recycle();
                    append("log.txt", name + " " + cw + "x" + ch + " " + info + "\n");
                    prune();
                } catch (Throwable t) {
                    dead = true;
                }
            }
        });
    }

    private void append(String file, String text) {
        try {
            FileWriter fw = new FileWriter(new File(dir, file), true);
            fw.write(text);
            fw.close();
        } catch (Throwable t) {
            // yazilamadiysa o satir kaybolur
        }
    }

    private void prune() {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        List<File> pngs = new ArrayList<File>();
        for (File f : fs) {
            if (f.getName().startsWith("k") && f.getName().endsWith(".png")) pngs.add(f);
        }
        if (pngs.size() <= MAX_FILES) return;
        File[] arr = pngs.toArray(new File[0]);
        Arrays.sort(arr);
        // dolunca en eskiyi silmek yerine eski bolgeyi seyrelt (RecordThin): kaydin basi kaybolmaz
        List<File> del = RecordThin.toDelete(arr, MAX_FILES, KEEP_RECENT);
        for (File f : del) f.delete();
        if (!del.isEmpty() && stride < MAX_STRIDE) stride *= 2;
    }

    /** Ayar (mod, hiz, yogunluk...) degisince durum.txt'ye saatli bir satir ekler; ayni ayar tekrar yazilmaz. */
    void settings(String s) {
        if (dead || s.equals(lastSettings)) return;
        lastSettings = s;
        final String line = clockFmt.format(new Date()) + " ayar " + s + "\n";
        try {
            io.execute(new Runnable() {
                @Override
                public void run() {
                    append("durum.txt", line);
                }
            });
        } catch (Throwable t) {
            dead = true;
        }
    }

    /** Klasordeki her seyi tek zip yapip Indirilenler'e yazar (arka is parcacigindan cagir). Sonuc metni doner. */
    static String zip(Context c) {
        try {
            File[] fs = dir(c).listFiles();
            if (fs == null || fs.length == 0) return "Kayıt yok";
            Arrays.sort(fs);
            String name = "RenkAyirt-kayit-" + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date()) + ".zip";
            OutputStream os;
            String where;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, "application/zip");
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download");
                Uri u = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (u == null) return "Zip açılamadı";
                os = c.getContentResolver().openOutputStream(u);
                where = "İndirilenler";
            } else {
                File out = new File(dir(c).getParentFile(), name);
                os = new FileOutputStream(out);
                where = out.getAbsolutePath();
            }
            if (os == null) return "Zip açılamadı";
            ZipOutputStream zo = new ZipOutputStream(new BufferedOutputStream(os));
            zo.setLevel(1); // PNG zaten sikisik
            byte[] buf = new byte[65536];
            int n = 0;
            for (File f : fs) {
                if (!f.isFile()) continue;
                zo.putNextEntry(new ZipEntry(f.getName()));
                FileInputStream in = new FileInputStream(f);
                int r;
                while ((r = in.read(buf)) > 0) zo.write(buf, 0, r);
                in.close();
                zo.closeEntry();
                n++;
            }
            zo.close();
            return name + " yazıldı: " + where + " (" + n + " dosya)";
        } catch (Throwable t) {
            return "Zip hatası: " + t;
        }
    }

    /** Kayit klasorunu temizler; silinen dosya sayisini dondurur. */
    static int clear(Context c) {
        File[] fs = dir(c).listFiles();
        int n = 0;
        if (fs != null) {
            for (File f : fs) {
                if (f.isFile() && f.delete()) n++;
            }
        }
        return n;
    }
}
