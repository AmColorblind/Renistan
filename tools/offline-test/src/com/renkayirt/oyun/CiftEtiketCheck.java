package com.renkayirt.oyun;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Cift etiket kontrolu (Basit mod; kendi cizdigimiz sentetik sahneler, gercek ekran goruntusu yok).
 *
 * Kusur: ayni karoya ayni renkten 2-4 kucuk etiket ("PEM PEM", "EFL EFL", iki "GOK"). Sebep: karonun dikey parlaklik
 * gecisi bir sinif sinirini asinca karo yatay seritlere bolunur; 22 pikselden ince serit "birim" sayilmaz, top (ball)
 * yoluna duser ve uzaklik donusumunun duz sirti boyunca her 1.5 x yaricapta bir "top" cikar.
 *
 * Iki tur sahne:
 *  - tek nesne: her karo / top TEK nesnedir; bir nesnede ayni siniftan en fazla 1 etiket olmali (ayni-sinif fazlasi 0).
 *  - ayri ikizler: ayni renkten yan yana duran AYRI karolar / toplar; her biri kendi etiketini almali (eksik 0).
 * Her sahne urun akisiyla (StaticLoop3, mod=prod, gurultu, yansima gecikmesi 0 ve 2 kare) ve tek kare ham tespitle olculur.
 *
 * Kullanim: java -cp SINIF_DIZINI/classes com.renkayirt.oyun.CiftEtiketCheck [v]   (cikis kodu 0 = gecti, 1 = kaldi)
 * Son satir: "cift-etiket: GECTI ..." ya da "cift-etiket: KALDI ...".
 */
public class CiftEtiketCheck {
    static final int W = 360, H = 640;
    static final int BG = rgb(62, 64, 70);

    static int rgb(int r, int g, int b) { return (r << 16) | (g << 8) | b; }

    static int clamp(double v) { return (int) Math.max(0, Math.min(255, Math.round(v))); }

    // make_scene.py PALET ile ayni renkler
    static final String[] AD = {"sari", "turuncu", "kirmizi", "pembe", "mor", "mavi", "acikmavi", "koyuyesil", "yesil",
            "limon", "kahve", "beyaz", "lacivert", "eflatun", "acikyesil"};
    static final int[] RENK = {rgb(255, 210, 30), rgb(240, 140, 20), rgb(230, 25, 30), rgb(240, 160, 230), rgb(140, 40, 200),
            rgb(30, 90, 255), rgb(110, 200, 240), rgb(20, 110, 50), rgb(40, 200, 60), rgb(180, 230, 20), rgb(150, 85, 45),
            rgb(240, 242, 245), rgb(20, 30, 120), rgb(190, 160, 255), rgb(150, 235, 170)};

    static int[] scene() {
        int[] px = new int[W * H];
        java.util.Arrays.fill(px, 0xFF000000 | BG);
        return px;
    }

    static void put(int[] px, int x, int y, double cr, double cg, double cb, double a) {
        if (x < 0 || y < 0 || x >= W || y >= H || a <= 0) return;
        int o = px[y * W + x];
        double r = ((o >> 16) & 255) * (1 - a) + cr * a, g = ((o >> 8) & 255) * (1 - a) + cg * a, b = (o & 255) * (1 - a) + cb * a;
        px[y * W + x] = 0xFF000000 | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    /** Yuvarlak kose kapsami (3x3 alt ornek): 0..1. */
    static double cover(int x, int y, int w, int h, double rad) {
        int in = 0;
        for (int sy = 0; sy < 3; sy++)
            for (int sx = 0; sx < 3; sx++) {
                double fx = x + (sx + 0.5) / 3.0, fy = y + (sy + 0.5) / 3.0;
                double cx = Math.min(fx, w - fx), cy = Math.min(fy, h - fy);
                if (cx < rad && cy < rad && Math.hypot(rad - cx, rad - cy) > rad) continue;
                in++;
            }
        return in / 9.0;
    }

    /**
     * make_scene.py "blok" ile ayni: yuvarlak koseli, ustte acik seritli dikey degrade (ust 1.12 x renk, alt 0.82 x renk),
     * altta koyu kenar. grad = false: duz renk (degrade yok).
     */
    static void blok(int[] px, int x0, int y0, int w, int h, int c, double rad, boolean grad) {
        for (int y = 0; y < h; y++) {
            double yy = h <= 1 ? 0 : y / (double) (h - 1);
            double g = grad ? 1.12 - 0.30 * yy : 1.0;
            double top = grad ? Math.max(0, Math.min(1, 1 - yy / 0.10)) : 0;
            double bot = grad ? Math.max(0, Math.min(1, (yy - 0.90) / 0.10)) : 0;
            double[] col = new double[3];
            for (int k = 0; k < 3; k++) {
                double v = Math.min(255, ((c >> (16 - 8 * k)) & 255) * g);
                v = v + (255 - v) * 0.35 * top;
                v = v * (1 - 0.30 * bot);
                col[k] = v;
            }
            for (int x = 0; x < w; x++) put(px, x0 + x, y0 + y, col[0], col[1], col[2], cover(x, y, w, h, rad));
        }
    }

    /** make_scene.py "sprite_top" ile ayni parlak top: sol ustten isik, parlak leke, ince koyu kenar. */
    static void top(int[] px, double cx, double cy, double r, int c) {
        int x0 = (int) Math.floor(cx - r - 2), x1 = (int) Math.ceil(cx + r + 2);
        int y0 = (int) Math.floor(cy - r - 2), y1 = (int) Math.ceil(cy + r + 2);
        double lx = cx - 0.35 * r, ly = cy - 0.35 * r;
        for (int y = y0; y <= y1; y++)
            for (int x = x0; x <= x1; x++) {
                double xx = x + 0.5, yy = y + 0.5;
                double d = Math.hypot(xx - cx, yy - cy) / r;
                double a = Math.max(0, Math.min(1, (1.0 - d) * r + 0.5));
                if (a <= 0) continue;
                double dl = Math.hypot(xx - lx, yy - ly) / r;
                double sh = Math.max(0.45, Math.min(1.05, 1.0 - 0.38 * dl));
                double hl = Math.pow(Math.max(0, Math.min(1, 1.0 - Math.hypot(xx - (cx - 0.38 * r), yy - (cy - 0.42 * r)) / (0.28 * r))), 1.5);
                double edge = Math.max(0, Math.min(1, (d - 0.86) / 0.14));
                double[] col = new double[3];
                for (int k = 0; k < 3; k++) {
                    double v = ((c >> (16 - 8 * k)) & 255) * sh;
                    v = v + (255 - v) * 0.75 * hl;
                    v = v * (1 - 0.45 * edge);
                    col[k] = v;
                }
                put(px, x, y, col[0], col[1], col[2], a);
            }
    }

    // ---- sahneler: {x0, y0, w, h} nesne kutulari ----
    static final class Sahne {
        final String ad;
        final int[] px = scene();
        final List<int[]> obj = new ArrayList<int[]>();
        final boolean ikiz; // true: ayri ikizler (eksik olmamali); false: tek nesneler (ayni-sinif fazlasi olmamali)
        Sahne(String ad, boolean ikiz) { this.ad = ad; this.ikiz = ikiz; }
        void blok(int x0, int y0, int w, int h, int c, boolean grad) {
            CiftEtiketCheck.blok(px, x0, y0, w, h, c, Math.max(3, Math.min(w, h) * 0.2), grad);
            obj.add(new int[]{x0, y0, w, h});
        }
        void top(double cx, double cy, double r, int c) {
            CiftEtiketCheck.top(px, cx, cy, r, c);
            obj.add(new int[]{(int) Math.floor(cx - r), (int) Math.floor(cy - r), (int) Math.ceil(2 * r), (int) Math.ceil(2 * r)});
        }
        /** Duz renkli disk (golgesiz top). */
        void disk(double cx, double cy, double r, int c) {
            for (int y = (int) Math.floor(cy - r - 1); y <= (int) Math.ceil(cy + r + 1); y++)
                for (int x = (int) Math.floor(cx - r - 1); x <= (int) Math.ceil(cx + r + 1); x++) {
                    int in = 0;
                    for (int sy = 0; sy < 3; sy++)
                        for (int sx = 0; sx < 3; sx++)
                            if (Math.hypot(x + (sx + 0.5) / 3.0 - cx, y + (sy + 0.5) / 3.0 - cy) <= r) in++;
                    put(px, x, y, (c >> 16) & 255, (c >> 8) & 255, c & 255, in / 9.0);
                }
            obj.add(new int[]{(int) Math.floor(cx - r), (int) Math.floor(cy - r), (int) Math.ceil(2 * r), (int) Math.ceil(2 * r)});
        }
    }

    /**
     * Ayni renkten AYRI duz diskler: bosluklu, degen ve ust uste binen (merkezler arasi 1.8 r / 1.6 r). Ust uste binenler
     * tek parca olur, aralarinda bel (eyer) vardir: sirt kurali bunlari birlestirmemeli. Ayrica tek nesne olarak ince duz
     * seritler (her biri tek etiket almali) ayni sahnede degil, "seritler" sahnesinde.
     */
    static Sahne diskler() {
        Sahne s = new Sahne("ayri diskler (ayni renk, ust uste)", true);
        int[] cs = {RENK[0], RENK[1], RENK[2], RENK[5], RENK[3], RENK[4], RENK[8], RENK[6]};
        int y = 200;
        double[][] rows = {{10, 2.2}, {10, 2.0}, {10, 1.8}, {10, 1.6}, {8, 1.8}, {8, 1.6}, {7, 1.7}};
        for (int ri = 0; ri < rows.length; ri++) {
            double r = rows[ri][0], d = rows[ri][1] * r;
            double x = 6 + r;
            for (int k = 0; x + d + r < W - 4; k++) {
                int c = cs[(ri + k) % cs.length];
                s.disk(x, y + r, r, c);
                s.disk(x + d, y + r, r, c);
                x += d + 2 * r + 10;
            }
            y += (int) (2 * r) + 14;
        }
        return s;
    }

    /**
     * Genis duz karolar (telefon kaydindaki SAR 62x27 / MOR 61x28 gibi): kendi etiketimiz karonun ortasini kapatinca sol / sag
     * artiklar ayri karo sanilir mi (varsayim)? Her karo tek nesne; yansima gecikmesi, plaka ve %130 boyutla da olculur.
     */
    static Sahne genisDuz() {
        Sahne s = new Sahne("genis duz karo 62x27 / 61x28 / 70x30", false);
        int[][] sz = {{62, 27}, {61, 28}, {70, 30}};
        int y = 200, ci = 0;
        for (int[] z : sz) {
            for (int row = 0; row < 2; row++) {
                int x = 8;
                while (x + z[0] < W - 4) {
                    s.blok(x, y, z[0], z[1], RENK[ci++ % RENK.length], false);
                    x += z[0] + 10;
                }
                y += z[1] + 10;
            }
        }
        return s;
    }

    /** Ince duz seritler (cubuk): her biri TEK nesne, tek etiket almali. */
    static Sahne seritler() {
        Sahne s = new Sahne("ince seritler (tek nesne)", false);
        int y = 200, ci = 0;
        int[][] sz = {{60, 14}, {90, 16}, {45, 12}, {120, 18}, {30, 14}};
        for (int[] z : sz) {
            int x = 8;
            while (x + z[0] < W - 4) {
                s.blok(x, y, z[0], z[1], RENK[ci++ % RENK.length], false);
                x += z[0] + 12;
            }
            y += z[1] + 14;
        }
        return s;
    }

    /** Tum renklerde, verilen boyutta degradeli karolar (aralarinda bosluk: her biri tek nesne). */
    static Sahne gradyan(int w, int h, int gap) {
        Sahne s = new Sahne("degradeli karo " + w + "x" + h, false);
        int x = 8, y = 200;
        for (int c : RENK) {
            if (x + w > W - 4) { x = 8; y += h + gap; }
            s.blok(x, y, w, h, c, true);
            x += w + gap;
        }
        return s;
    }

    /** Ayni renkten yan yana AYRI karolar / toplar (aralik 2-4 piksel): her biri kendi etiketini almali. */
    static Sahne ikizler() {
        Sahne s = new Sahne("ayri ikizler (ayni renk, yan yana)", true);
        int[] cs = {RENK[0], RENK[3], RENK[6], RENK[11], RENK[13], RENK[2], RENK[4], RENK[8]};
        int y = 200;
        // 28x28 karolar, aralik 2 / 3 / 4
        for (int gi = 0; gi < 3; gi++) {
            int g = 2 + gi, x = 8;
            for (int k = 0; k < 4; k++) {
                int c = cs[(gi * 4 + k) % cs.length];
                s.blok(x, y, 28, 28, c, true);
                s.blok(x + 28 + g, y, 28, 28, c, true);
                x += 2 * 28 + g + 14;
            }
            y += 28 + 14;
        }
        // kucuk karolar 16x16 ve 18x18 (top yoluna duser), aralik 2 / 3
        for (int gi = 0; gi < 2; gi++) {
            int g = 2 + gi, x = 8, sz = 16 + 2 * gi;
            for (int k = 0; k < 6; k++) {
                int c = cs[(gi * 6 + k) % cs.length];
                s.blok(x, y, sz, sz, c, false);
                s.blok(x + sz + g, y, sz, sz, c, false);
                x += 2 * sz + g + 18;
            }
            y += sz + 16;
        }
        // toplar: ayni renk, merkezler arasi 2r + 1 (degiyor), 1.8 r ve 1.6 r (ust uste). Bu golgeli top cizimi kucuk
        // yaricapta bircok renkte zaten bulunamiyor (golge sinifi boluyor; bu testin konusu degil): bulunan renkler secildi.
        int[] tc = {RENK[0], RENK[1], RENK[2], RENK[5], RENK[3], RENK[10]};
        for (int gi = 0; gi < 3; gi++) {
            double r = 12, d = gi == 0 ? 2 * r + 1 : gi == 1 ? 1.8 * r : 1.6 * r;
            double x = 22;
            for (int k = 0; k < 6; k++) {
                int c = tc[(gi + k) % tc.length];
                s.top(x, y + r, r, c);
                s.top(x + d, y + r, r, c);
                x += d + 2 * r + 9;
            }
            y += (int) (2 * r) + 14;
        }
        // ayni renkten genis karo yaninda kucuk karo (aralik 3): ikisi de etiket almali
        int x = 8;
        for (int k = 0; k < 3; k++) {
            int c = cs[k + 1];
            s.blok(x, y, 62, 27, c, true);
            s.blok(x + 62 + 3, y, 26, 27, c, true);
            x += 62 + 3 + 26 + 14;
        }
        return s;
    }

    static String show(Detector.Item it) {
        return String.format("%s%s(%.0f,%.0f %.0fx%.0f)", SymbolPainter.CODES[it.cls], it.ball ? "*" : "", it.x, it.y, it.w, it.h);
    }

    /** {ayni-sinif fazlasi, farkli-sinif fazlasi, eksik nesne, nesne disi etiket}; v: ayrinti yaz. */
    static int[] score(Sahne s, List<Detector.Item> items, boolean v, String tag) {
        int same = 0, other = 0, miss = 0, stray = 0;
        boolean[] in = new boolean[items.size()];
        for (int[] o : s.obj) {
            int[] perCls = new int[64];
            int n = 0, distinct = 0;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < items.size(); i++) {
                Detector.Item it = items.get(i);
                if (it.x < o[0] - 1 || it.x > o[0] + o[2] + 1 || it.y < o[1] - 1 || it.y > o[1] + o[3] + 1) continue;
                in[i] = true;
                n++;
                if (perCls[it.cls]++ == 0) distinct++;
                else same++;
                sb.append(' ').append(show(it));
            }
            if (n == 0) miss++;
            if (distinct > 1) other += distinct - 1;
            if (v && (n != 1)) System.out.println(String.format("     %s nesne(%d,%d %dx%d): %d etiket%s", tag, o[0], o[1], o[2], o[3], n, sb));
        }
        for (int i = 0; i < items.size(); i++) {
            if (in[i]) continue;
            stray++;
            if (v) System.out.println("     " + tag + " nesne disi: " + show(items.get(i)));
        }
        return new int[]{same, other, miss, stray};
    }

    /** Urun akisi (StaticLoop3, 120 tarama). opts: "sf=1.3" simge boyutu, gerisi StaticLoop3 secenegi (fl=, plaka...). */
    static List<Detector.Item> loop(Sahne s, String... opts) throws Exception {
        String key = "bellek:" + s.ad;
        StaticLoop3.CACHE.put(key, s.px);
        StaticLoop3.CACHE_H.put(key, H);
        String sf = "1.0";
        List<String> rest = new ArrayList<String>();
        for (String o : opts) if (o.startsWith("sf=")) sf = o.substring(3); else rest.add(o);
        List<String> ar = new ArrayList<String>(java.util.Arrays.asList(key, "simple", "0", "3", sf, "0.8", "120", "noise", "mod=prod"));
        ar.addAll(rest);
        PrintStream old = System.out;
        System.setOut(new PrintStream(new ByteArrayOutputStream(), true, "UTF-8"));
        try {
            StaticLoop3.main(ar.toArray(new String[0]));
        } finally {
            System.setOut(old);
        }
        return new ArrayList<Detector.Item>(StaticLoop3.lastShown);
    }

    public static void main(String[] a) throws Exception {
        boolean v = a.length > 0 && a[0].equals("v");
        List<Sahne> ss = new ArrayList<Sahne>();
        ss.add(gradyan(37, 37, 8));
        ss.add(gradyan(32, 32, 10));
        ss.add(gradyan(70, 42, 12));
        ss.add(gradyan(62, 27, 10));
        ss.add(genisDuz());
        ss.add(seritler());
        ss.add(ikizler());
        ss.add(diskler());
        String[][] runs = {{}, {"fl=0"}, {"fl=2"}, {"fl=2", "plaka"}, {"fl=4", "sf=1.3"}};
        String[] runName = {"ham", "fl=0", "fl=2", "fl=2+plaka", "fl=4+%130"};
        int sameTot = 0, missTot = 0, otherTot = 0, strayTot = 0;
        for (Sahne s : ss) {
            StringBuilder line = new StringBuilder(String.format("%-36s nesne=%2d |", s.ad, s.obj.size()));
            for (int ri = 0; ri < runs.length; ri++) {
                List<Detector.Item> items;
                if (ri == 0) {
                    Detector d = new Detector(W, H);
                    d.setSymbolDiscs(new float[0], 0);
                    items = d.detect(s.px);
                } else {
                    items = loop(s, runs[ri]);
                }
                int[] sc = score(s, items, v, runName[ri]);
                line.append(String.format(" %s: etiket=%d ayni=%d farkli=%d eksik=%d disarida=%d |", runName[ri], items.size(), sc[0], sc[1], sc[2], sc[3]));
                sameTot += sc[0];
                otherTot += sc[1];
                strayTot += sc[3];
                if (s.ikiz) missTot += sc[2];
            }
            System.out.println(line);
        }
        boolean ok = sameTot == 0 && missTot == 0;
        System.out.println((ok ? "cift-etiket: GECTI" : "cift-etiket: KALDI") + String.format(" (ayni-sinif fazlasi=%d, ayri ikizlerde eksik=%d; bilgi: farkli-sinif fazlasi=%d, nesne disi=%d)",
                sameTot, missTot, otherTot, strayTot));
        System.exit(ok ? 0 : 1);
    }
}
