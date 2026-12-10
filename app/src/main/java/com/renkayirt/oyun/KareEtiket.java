package com.renkayirt.oyun;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.OutputStream;
import java.util.Collections;
import java.util.List;

/**
 * Kamera ve resim modunun ortak etiketleyicisi: kucuk kare (ARGB, w x h; kisa kenari ~360) -> etiketler, desen ve renge
 * ozgu alan cizgileri, OverlayView'a. Karmasik modun algilayicisi (PhotoDetector, tam kare). Ekran ayarlari
 * (stil, boyut, zemin, saydamlik, kenar, Renk avcisi, Karistirdigim renkler, etiket alani) burada da gecerli.
 * Kendi katmanimiz goruntude olmadigi icin desen ve alan cizgisi her zaman cizilebilir.
 */
final class KareEtiket {
    final int w, h;
    private final PhotoDetector pd;
    private final Stabilizer stab; // null: tek kare (resim): yumusatma yok, ilk taramada gosterilir
    /** "Ayni rengi bul": > 0 ise yalniz bu sinif gosterilir ve o renkteki her alanin siniri cizilir. */
    volatile int only;
    /** Son taramada "ayni renk" alani sayisi. */
    volatile int onlyCount;

    KareEtiket(int w, int h, boolean live) {
        this.w = w;
        this.h = h;
        pd = new PhotoDetector(w, h, true);
        pd.setHold(live);
        pd.setSymbolDiscs(new float[0], 0);
        pd.setBadgeOn(false); // kose rozeti yok: resmin her yeri okunur
        stab = live ? new Stabilizer() : null;
    }

    void reset() {
        if (stab != null) stab.reset();
        pd.reset();
    }

    /** Yalniz bu dikdortgen okunur (resmin disindaki bos zemin etiketlenmesin). x1 <= x0: sinir yok. */
    void setValid(int x0, int y0, int x1, int y1) {
        pd.setValidArea(x0, y0, x1, y1);
    }

    /** Is parcacigi: algila, yumusat, suz; sonucu katmana ver. */
    void run(int[] px, SharedPreferences prefs, OverlayView ov) {
        // Kamera ve resimde her renk alani etiket alir (ekrandaki "yogunluk" sinirlamasi burada yok: Orta, alanlarin yalniz
        // yarisini etiketler; resimde mavi ve mor karo etiketsiz kaliyordu, ui-test U15 10 Aralik)
        List<Detector.Item> raw = pd.detect(px, PhotoDetector.ALL);
        int badge = pd.badge();
        List<Detector.Item> items = stab != null ? stab.update(raw, true) : raw;
        int hunt = prefs.getInt("avci", -1);
        boolean huntOn = hunt >= 0 && hunt < ColorGroups.MEMBERS.length;
        long confused = ColorGroups.confusedMask(prefs);
        int one = only;
        if (one > 0) { // ayni rengi bul: diger suzgecler yerine yalniz bu renk
            huntOn = false;
            hunt = -1;
            confused = 1L << one;
        }
        if (huntOn || confused != 0L) {
            List<Detector.Item> keep = new java.util.ArrayList<Detector.Item>(items.size());
            for (Detector.Item it : items) {
                if (huntOn && !ColorGroups.inFamily(it.cls, hunt)) continue;
                if (confused != 0L && ((confused >> it.cls) & 1L) == 0L) continue;
                keep.add(it);
            }
            items = keep;
            if (badge > 0 && huntOn && !ColorGroups.inFamily(badge, hunt)) badge = 0;
            if (badge > 0 && confused != 0L && ((confused >> badge) & 1L) == 0L) badge = 0;
        }
        SymbolPainter.load(prefs, null);
        int style = SymbolPainter.normalizeStyle(prefs.getInt("stil", SymbolPainter.STYLE_CODE));
        boolean alan = prefs.getBoolean("alan", true);
        if (style == SymbolPainter.STYLE_PATTERN) {
            java.util.List<java.util.List<float[]>> regs = new java.util.ArrayList<java.util.List<float[]>>();
            java.util.List<Integer> cls = new java.util.ArrayList<Integer>();
            try {
                Desen.photoRegions(pd, huntOn ? hunt : -1, confused, badge, regs, cls);
            } catch (Throwable t) {
                regs.clear();
                cls.clear();
            }
            int[] ca = new int[cls.size()];
            for (int i = 0; i < ca.length; i++) ca[i] = cls.get(i);
            ov.setPatterns(regs, ca);
            if (alan) {
                java.util.List<float[]> flat = new java.util.ArrayList<float[]>();
                java.util.List<Integer> fc = new java.util.ArrayList<Integer>();
                for (int i = 0; i < regs.size(); i++) {
                    for (float[] l : regs.get(i)) {
                        flat.add(l);
                        fc.add(ca[i]);
                    }
                }
                ov.setAreas(flat, toArray(fc));
            } else {
                ov.setAreas(null);
            }
            items = Collections.<Detector.Item>emptyList(); // desen etiketin yerini alir
            style = SymbolPainter.STYLE_CODE;
        } else {
            ov.setPatterns(null, null);
            if (one > 0) {
                // ayni renk: etiket konmayan kucuk parcalar dahil o renkteki BUTUN alanlarin siniri
                java.util.List<Integer> lc = new java.util.ArrayList<Integer>();
                java.util.List<float[]> loops = new java.util.ArrayList<float[]>();
                int cnt = 0;
                try {
                    int[] geo = new int[4];
                    int[] lab = pd.regionMap(geo);
                    for (int r = 0; r < pd.regionCount(); r++) {
                        if (pd.regionClass(r) != one || pd.regionArea(r) < 3) continue;
                        java.util.List<float[]> ls = AlanCizgisi.contours(lab, geo[0], geo[1], geo[2], geo[3], new int[]{r}, 2);
                        if (ls.isEmpty()) continue;
                        cnt++;
                        for (float[] l : ls) {
                            loops.add(l);
                            lc.add(one);
                        }
                    }
                } catch (Throwable t) {
                    loops.clear();
                    lc.clear();
                }
                onlyCount = cnt;
                ov.setAreas(loops, toArray(lc));
            } else if (alan) {
                java.util.List<Integer> lc = new java.util.ArrayList<Integer>();
                java.util.List<float[]> loops = null;
                try {
                    int[] geo = new int[4];
                    int[] lab = pd.regionMap(geo);
                    loops = AlanCizgisi.regionAreas(lab, geo, items, lc);
                } catch (Throwable t) {
                    loops = null;
                }
                ov.setAreas(loops, loops == null ? null : toArray(lc));
            } else {
                ov.setAreas(null);
            }
        }
        boolean plate = prefs.getInt("zemin", 0) == 1;
        float sf = Detector.clampSize(prefs.getInt("boyut", 100)) / 100f;
        ov.update(items, w, h, style, sf, badge, plate);
    }

    /** Katmandaki her seyi siler (yeniden taranana kadar). */
    static void clear(OverlayView ov, int w, int h) {
        ov.setPatterns(null, null);
        ov.setAreas(null);
        ov.update(Collections.<Detector.Item>emptyList(), w, h, SymbolPainter.STYLE_CODE, 1f, 0, false);
    }

    private static int[] toArray(java.util.List<Integer> l) {
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }

    /** Noktanin cevresindeki 5x5 pikselin ortalama renginin sinifi (0: adsiz / okunamadi). */
    static int probeClass(int[] p, int w, int h, float fx, float fy) {
        if (p == null || w <= 0 || h <= 0) return 0;
        int cx = Math.round(fx * (w - 1)), cy = Math.round(fy * (h - 1));
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int y = cy - 2; y <= cy + 2; y++) {
            if (y < 0 || y >= h) continue;
            for (int x = cx - 2; x <= cx + 2; x++) {
                if (x < 0 || x >= w) continue;
                int v = p[y * w + x];
                r += (v >> 16) & 255;
                g += (v >> 8) & 255;
                b += v & 255;
                n++;
            }
        }
        if (n == 0) return 0;
        return Detector.nameOf(0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n));
    }

    /** Renk adi (parantezsiz) ve kodu: "Kirmizi  KRM". */
    static String nameCode(int c) {
        if (c <= 0) return "?";
        String nm = SymbolPainter.name(c);
        int par = nm.indexOf(" (");
        return (par > 0 ? nm.substring(0, par) : nm) + "  " + SymbolPainter.code(c);
    }

    /**
     * Isik okuma (kamera, karanlik pozlama): noktanin cevresindeki en parlak yerin (lamba) rengi. Lambanin ortasi cogu
     * zaman beyaza doyar; rengi parlak cevredeki doygun piksellerden okunur. Donus: [ton (derece) ya da -1 beyaz, -2 yok].
     */
    static float lightHue(int[] p, int w, int h, float fx, float fy) {
        if (p == null || w <= 0 || h <= 0) return -2f;
        int cx = Math.round(fx * (w - 1)), cy = Math.round(fy * (h - 1)), R = Math.max(8, Math.round(w * 0.16f));
        int maxV = 0;
        for (int y = Math.max(0, cy - R); y < Math.min(h, cy + R); y++) {
            for (int x = Math.max(0, cx - R); x < Math.min(w, cx + R); x++) {
                int v = p[y * w + x];
                int m = Math.max((v >> 16) & 255, Math.max((v >> 8) & 255, v & 255));
                if (m > maxV) maxV = m;
            }
        }
        if (maxV < 110) return -2f;
        for (int pass = 0; pass < 2; pass++) {
            float lo = pass == 0 ? 0.6f * maxV : 0.3f * maxV, sMin = pass == 0 ? 0.25f : 0.3f;
            double sx = 0, sy = 0, wsum = 0;
            int cnt = 0, bright = 0;
            for (int y = Math.max(0, cy - R); y < Math.min(h, cy + R); y++) {
                for (int x = Math.max(0, cx - R); x < Math.min(w, cx + R); x++) {
                    int v = p[y * w + x];
                    int r = (v >> 16) & 255, g = (v >> 8) & 255, b = v & 255;
                    int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
                    if (mx < lo) continue;
                    bright++;
                    float s = (mx - mn) / (float) mx;
                    if (s < sMin) continue;
                    float d = mx - mn, hue;
                    if (mx == r) hue = 60f * ((g - b) / d);
                    else if (mx == g) hue = 60f * ((b - r) / d + 2f);
                    else hue = 60f * ((r - g) / d + 4f);
                    if (hue < 0) hue += 360f;
                    double wt = s * mx;
                    sx += wt * Math.cos(Math.toRadians(hue));
                    sy += wt * Math.sin(Math.toRadians(hue));
                    wsum += wt;
                    cnt++;
                }
            }
            if (cnt >= 3 && cnt * 8 >= bright / 4 + 3) {
                double hh = Math.toDegrees(Math.atan2(sy, sx));
                return (float) (hh < 0 ? hh + 360 : hh);
            }
        }
        return -1f; // parlak ama renksiz: beyaz isik
    }

    /** Isigin ton adini verir (dile gore). */
    static String lightName(float hue) {
        if (hue == -2f) return Dil.t("ışık bulunamadı: lambayı halkanın içine al", "no light found: put the lamp inside the ring");
        if (hue < 0f) return Dil.t("BEYAZ ışık", "WHITE light");
        String[][] n = {{"KIRMIZI", "RED"}, {"TURUNCU", "ORANGE"}, {"SARI", "YELLOW"}, {"YEŞİL", "GREEN"},
                {"TURKUAZ", "TURQUOISE"}, {"MAVİ", "BLUE"}, {"MOR", "PURPLE"}, {"PEMBE", "PINK"}};
        int k;
        if (hue < 15f || hue >= 340f) k = 0;
        else if (hue < 40f) k = 1;
        else if (hue < 70f) k = 2;
        else if (hue < 165f) k = 3;
        else if (hue < 195f) k = 4;
        else if (hue < 255f) k = 5;
        else if (hue < 295f) k = 6;
        else k = 7;
        return Dil.t(n[k][0] + " ışık", n[k][1] + " light");
    }

    /** Noktanin cevresindeki 5x5 pikselin ortalama renginin adi ve kodu ("Kirmizi  KRM"); okunamazsa "?". */
    static String probeText(int[] p, int w, int h, float fx, float fy) {
        if (p == null || w <= 0 || h <= 0) return "?";
        int cx = Math.round(fx * (w - 1)), cy = Math.round(fy * (h - 1));
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int y = cy - 2; y <= cy + 2; y++) {
            if (y < 0 || y >= h) continue;
            for (int x = cx - 2; x <= cx + 2; x++) {
                if (x < 0 || x >= w) continue;
                int v = p[y * w + x];
                r += (v >> 16) & 255;
                g += (v >> 8) & 255;
                b += v & 255;
                n++;
            }
        }
        if (n == 0) return "?";
        int rgb = (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
        int c = Detector.nameOf(0xFF000000 | rgb);
        if (c <= 0) return "?";
        String nm = SymbolPainter.name(c);
        int par = nm.indexOf(" (");
        return (par > 0 ? nm.substring(0, par) : nm) + "  " + SymbolPainter.code(c);
    }

    /** Etiketli resmi galeriye (Resimler/RenkAyirt) JPEG olarak kaydeder. Uri, olmazsa null. Android 10+. */
    static Uri save(Context ctx, Bitmap b) {
        if (Build.VERSION.SDK_INT < 29 || b == null) return null;
        String name = "RenkAyirt-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                .format(new java.util.Date()) + ".jpg";
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/RenkAyirt");
            Uri u = ctx.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (u == null) return null;
            OutputStream os = ctx.getContentResolver().openOutputStream(u);
            if (os == null) return null;
            try {
                b.compress(Bitmap.CompressFormat.JPEG, 92, os);
            } finally {
                os.close();
            }
            return u;
        } catch (Exception e) {
            return null;
        }
    }

    /** Kaydedilen resmi baska uygulamaya gonderir (paylasim penceresi). */
    static void share(Activity a, Uri u) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("image/jpeg");
        i.putExtra(Intent.EXTRA_STREAM, u);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        a.startActivity(Intent.createChooser(i, Dil.t("Etiketli resmi gönder", "Send the labeled picture")));
    }
}
