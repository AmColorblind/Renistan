package com.renkayirt.oyun;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Etiketin olctugu alanin YUMUSAK sinir cizgisi (kose kose kare izgara degil): alan haritasindan (kare basina alan no)
 * yuruyen kareler (marching squares, kare merkezleri arasinda) ile kapali cizgiler cikarilir, Chaikin ile yumusatilir.
 * Saf Java (cevrimdisi test edilir). Cikti: kucuk olcek (yakalama) koordinatlarinda kapali cizgiler {x0,y0,x1,y1,...}.
 */
final class AlanCizgisi {
    private AlanCizgisi() { }

    /** Verilen alanlarin (regions) sinirlari. lab: gw*gh kare basina alan no; y0/cell: izgaranin yeri. */
    static List<float[]> contours(int[] lab, int gw, int gh, int y0, int cell, int[] regions, int smooth) {
        List<float[]> out = new ArrayList<float[]>();
        if (lab == null || regions == null) return out;
        for (int r : regions) {
            if (r < 0) continue;
            // alanin kapsayan kutusu (1 kare pay)
            int i0 = gw, i1 = -1, j0 = gh, j1 = -1;
            for (int j = 0; j < gh; j++) {
                int o = j * gw;
                for (int i = 0; i < gw; i++) {
                    if (lab[o + i] == r) {
                        if (i < i0) i0 = i;
                        if (i > i1) i1 = i;
                        if (j < j0) j0 = j;
                        if (j > j1) j1 = j;
                    }
                }
            }
            if (i1 < 0) continue;
            for (float[] loop : loops(lab, gw, gh, r, i0 - 1, j0 - 1, i1 + 1, j1 + 1)) {
                if (tiny(loop)) continue; // alan icindeki minik delikler (yazi harfleri vb.): kalabalik yapmasin
                float[] p = loop;
                for (int k = 0; k < smooth; k++) p = chaikin(p);
                // izgara -> yakalama koordinati (kare merkezi)
                for (int k = 0; k < p.length; k += 2) {
                    p[k] = (p[k] + 0.5f) * cell;
                    p[k + 1] = y0 + (p[k + 1] + 0.5f) * cell;
                }
                out.add(p);
            }
        }
        return out;
    }

    /** Kapsayan kutusu 3 kareden kucuk halka. */
    private static boolean tiny(float[] p) {
        float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y0 = Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int k = 0; k < p.length; k += 2) {
            x0 = Math.min(x0, p[k]);
            x1 = Math.max(x1, p[k]);
            y0 = Math.min(y0, p[k + 1]);
            y1 = Math.max(y1, p[k + 1]);
        }
        return x1 - x0 < 3f && y1 - y0 < 3f;
    }

    /** Basit mod: nesne kutusunun yuvarlatilmis cizgisi (kose kose degil). */
    static float[] roundedBox(float cx, float cy, float w, float h) {
        float[] p = {cx - w / 2f, cy - h / 2f, cx + w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f, cx - w / 2f, cy + h / 2f};
        for (int k = 0; k < 3; k++) p = chaikin(p);
        return p;
    }

    private static boolean in(int[] lab, int gw, int gh, int r, int i, int j) {
        return i >= 0 && j >= 0 && i < gw && j < gh && lab[j * gw + i] == r;
    }

    /** Yuruyen kareler: kare merkezleri izgara noktasi; kenar ortalari (yarim birim) cizgi noktasi. Kapali halkalar. */
    static List<float[]> loops(int[] lab, int gw, int gh, int r, int ia, int ja, int ib, int jb) {
        // bolum: iki uc nokta (yarim birim tam sayi: 2*x, 2*y)
        Map<Long, long[]> adj = new HashMap<Long, long[]>();
        for (int j = ja; j < jb; j++) {
            for (int i = ia; i < ib; i++) {
                int a = in(lab, gw, gh, r, i, j) ? 1 : 0;          // sol ust
                int b = in(lab, gw, gh, r, i + 1, j) ? 1 : 0;      // sag ust
                int c = in(lab, gw, gh, r, i + 1, j + 1) ? 1 : 0;  // sag alt
                int d = in(lab, gw, gh, r, i, j + 1) ? 1 : 0;      // sol alt
                int k = a << 3 | b << 2 | c << 1 | d;
                if (k == 0 || k == 15) continue;
                long T = key(2 * i + 1, 2 * j), R = key(2 * i + 2, 2 * j + 1), B = key(2 * i + 1, 2 * j + 2), L = key(2 * i, 2 * j + 1);
                switch (k) {
                    case 1: case 14: seg(adj, L, B); break;
                    case 2: case 13: seg(adj, B, R); break;
                    case 3: case 12: seg(adj, L, R); break;
                    case 4: case 11: seg(adj, T, R); break;
                    case 6: case 9: seg(adj, T, B); break;
                    case 7: case 8: seg(adj, L, T); break;
                    case 5: seg(adj, L, T); seg(adj, B, R); break;   // a=0 b=1 c=0 d=1: capraz; ayri tut
                    case 10: seg(adj, T, R); seg(adj, L, B); break;  // a=1 b=0 c=1 d=0
                    default: break;
                }
            }
        }
        List<float[]> res = new ArrayList<float[]>();
        while (!adj.isEmpty()) {
            long start = adj.keySet().iterator().next();
            List<Long> pts = new ArrayList<Long>();
            long prev = Long.MIN_VALUE, cur = start;
            while (true) {
                pts.add(cur);
                long[] nb = adj.remove(cur);
                if (nb == null) break;
                long next = nb[0] != prev && nb[0] != Long.MIN_VALUE ? nb[0] : nb[1];
                if (next == Long.MIN_VALUE || next == start) break;
                if (!adj.containsKey(next)) break;
                prev = cur;
                cur = next;
            }
            if (pts.size() < 3) continue;
            float[] p = new float[pts.size() * 2];
            for (int q = 0; q < pts.size(); q++) {
                long v = pts.get(q);
                p[2 * q] = ((int) (v >> 32)) / 2f;
                p[2 * q + 1] = ((int) v) / 2f;
            }
            res.add(p);
        }
        return res;
    }

    private static long key(int x2, int y2) {
        return ((long) x2 << 32) | (y2 & 0xFFFFFFFFL);
    }

    private static void seg(Map<Long, long[]> adj, long p, long q) {
        link(adj, p, q);
        link(adj, q, p);
    }

    private static void link(Map<Long, long[]> adj, long p, long q) {
        long[] n = adj.get(p);
        if (n == null) {
            n = new long[]{Long.MIN_VALUE, Long.MIN_VALUE};
            adj.put(p, n);
        }
        if (n[0] == Long.MIN_VALUE) n[0] = q;
        else if (n[1] == Long.MIN_VALUE) n[1] = q;
    }

    /** Chaikin kose kesme (kapali cizgi): her kenarin 1/4 ve 3/4 noktalari. */
    static float[] chaikin(float[] p) {
        int n = p.length / 2;
        if (n < 3) return p;
        float[] o = new float[n * 4];
        for (int k = 0; k < n; k++) {
            float x0 = p[2 * k], y0 = p[2 * k + 1];
            int m = (k + 1) % n;
            float x1 = p[2 * m], y1 = p[2 * m + 1];
            o[4 * k] = 0.75f * x0 + 0.25f * x1;
            o[4 * k + 1] = 0.75f * y0 + 0.25f * y1;
            o[4 * k + 2] = 0.25f * x0 + 0.75f * x1;
            o[4 * k + 3] = 0.25f * y0 + 0.75f * y1;
        }
        return o;
    }

    /**
     * Basit mod: her etiketin nesnesinin GERCEK sekli (yuvarlak kutu degil; Hasan 10 Aralik: "kare yuvarlak gibi keskin
     * kenar olmayacak"). Etiket kutusunun 3 kati pencerede 2x2 piksellik kareler. Ortadaki kareden baslayip komsu kareye
     * gecilir: komsu kare etiketle AYNI AILEDEN renkse ve iki karenin ortalama rengi birbirine yakinsa (yumusak golge
     * gecer, iki ayri karo arasindaki keskin sinir gecmez). Icteki bosluklar (parlama, yazi) doldurulur, yumusatilir.
     * Ayni nesneye dusen ikinci etiketin cizgisi tekrar cizilmez. Nesne bulunamazsa yuvarlak kutu.
     * clsOut: her cizginin renk sinifi (cizgi turu icin).
     */
    static List<float[]> shapes(int[] px, int w, int h, List<Detector.Item> items, List<Integer> clsOut) {
        final int C = 2;
        List<float[]> out = new ArrayList<float[]>();
        if (px == null || items == null) return out;
        List<float[]> boxes = new ArrayList<float[]>();
        for (Detector.Item it : items) {
            float[] loop = shapeOf(px, w, h, it, C);
            if (loop == null) loop = roundedBox(it.x, it.y, it.w, it.h);
            float[] bb = bbox(loop);
            boolean dup = false;
            for (float[] o : boxes) {
                if (overlap(o, bb) > 0.8f) {
                    dup = true;
                    break;
                }
            }
            if (dup) continue;
            boxes.add(bb);
            out.add(loop);
            if (clsOut != null) clsOut.add(it.cls);
        }
        return out;
    }

    private static float[] bbox(float[] l) {
        float x0 = 1e9f, y0 = 1e9f, x1 = -1e9f, y1 = -1e9f;
        for (int k = 0; k < l.length; k += 2) {
            x0 = Math.min(x0, l[k]);
            x1 = Math.max(x1, l[k]);
            y0 = Math.min(y0, l[k + 1]);
            y1 = Math.max(y1, l[k + 1]);
        }
        return new float[]{x0, y0, x1, y1};
    }

    /** Kesisim / kucuk kutunun alani: kucuk kutu buyugun icindeyse 1. */
    private static float overlap(float[] a, float[] b) {
        float ix = Math.max(0f, Math.min(a[2], b[2]) - Math.max(a[0], b[0]));
        float iy = Math.max(0f, Math.min(a[3], b[3]) - Math.max(a[1], b[1]));
        float m = Math.min((a[2] - a[0]) * (a[3] - a[1]), (b[2] - b[0]) * (b[3] - b[1]));
        return m <= 0f ? 0f : ix * iy / m;
    }

    private static final int STEP_MAX = 36; // komsu kare ortalama renk farki (R+G+B mutlak toplam) en fazla

    private static float[] shapeOf(int[] px, int w, int h, Detector.Item it, int C) {
        int fam = ColorGroups.familyOf(it.cls);
        float hw = Math.max(it.w * 1.5f + 4f, 40f), hh = Math.max(it.h * 1.5f + 4f, 40f);
        int x0 = Math.max(0, (int) (it.x - hw)), x1 = Math.min(w, (int) Math.ceil(it.x + hw));
        int y0 = Math.max(0, (int) (it.y - hh)), y1 = Math.min(h, (int) Math.ceil(it.y + hh));
        int gw = (x1 - x0) / C, gh = (y1 - y0) / C;
        if (gw < 3 || gh < 3 || gw * gh > 40000) return null;
        boolean[] ok = new boolean[gw * gh];
        int[] mean = new int[gw * gh];
        for (int j = 0; j < gh; j++) {
            for (int i = 0; i < gw; i++) {
                int n = 0, sr = 0, sg = 0, sb = 0;
                for (int dy = 0; dy < C; dy++) {
                    int o = (y0 + j * C + dy) * w + x0 + i * C;
                    for (int dx = 0; dx < C; dx++) {
                        int v = px[o + dx];
                        sr += (v >> 16) & 255;
                        sg += (v >> 8) & 255;
                        sb += v & 255;
                        int c = Detector.nameOf(v);
                        if (c > 0 && (c == it.cls || (fam >= 0 && ColorGroups.familyOf(c) == fam))) n++;
                    }
                }
                int k = C * C;
                ok[j * gw + i] = n * 2 >= k;
                mean[j * gw + i] = (sr / k) << 16 | (sg / k) << 8 | (sb / k);
            }
        }
        // tohum: ortaya en yakin uygun kare (en fazla 4 kare uzakta)
        int ci = Math.min(gw - 1, Math.max(0, (int) ((it.x - x0) / C))), cj = Math.min(gh - 1, Math.max(0, (int) ((it.y - y0) / C)));
        int seed = -1;
        for (int rr = 0; rr <= 4 && seed < 0; rr++) {
            for (int dj = -rr; dj <= rr && seed < 0; dj++) {
                for (int di = -rr; di <= rr; di++) {
                    int i = ci + di, j = cj + dj;
                    if (i < 0 || j < 0 || i >= gw || j >= gh || !ok[j * gw + i]) continue;
                    seed = j * gw + i;
                    break;
                }
            }
        }
        if (seed < 0) return null;
        int[] lab = new int[gw * gh];
        java.util.Arrays.fill(lab, -1);
        int[] q = new int[gw * gh];
        int qh = 0, qt = 0;
        lab[seed] = 0;
        q[qt++] = seed;
        int inside = 0;
        while (qh < qt) {
            int v = q[qh++];
            inside++;
            int i = v % gw, j = v / gw;
            int mv = mean[v];
            for (int k = 0; k < 4; k++) {
                int ni = i + (k == 0 ? 1 : k == 1 ? -1 : 0), nj = j + (k == 2 ? 1 : k == 3 ? -1 : 0);
                if (ni < 0 || nj < 0 || ni >= gw || nj >= gh) continue;
                int u = nj * gw + ni;
                if (lab[u] != -1 || !ok[u]) continue;
                int mu = mean[u];
                int dd = Math.abs(((mu >> 16) & 255) - ((mv >> 16) & 255)) + Math.abs(((mu >> 8) & 255) - ((mv >> 8) & 255))
                        + Math.abs((mu & 255) - (mv & 255));
                if (dd > STEP_MAX) continue; // keskin renk siniri: baska nesne
                lab[u] = 0;
                q[qt++] = u;
            }
        }
        if (inside * 5 < (int) (it.w * it.h / (C * C))) return null; // nesnenin %20'sinden az: guvenilmez
        // kapama (2 kare genislet, 2 kare daralt): kenara degen parlama centikleri kapanir
        close(lab, gw, gh, 2);
        // delik doldurma: kenardan disariya ulasan bos kareler "dis" (-2); kalan her sey ic
        qh = 0;
        qt = 0;
        for (int j = 0; j < gh; j++) {
            for (int i = 0; i < gw; i++) {
                if (i != 0 && j != 0 && i != gw - 1 && j != gh - 1) continue;
                int v = j * gw + i;
                if (lab[v] == -1) {
                    lab[v] = -2;
                    q[qt++] = v;
                }
            }
        }
        while (qh < qt) {
            int v = q[qh++];
            int i = v % gw, j = v / gw;
            for (int k = 0; k < 4; k++) {
                int ni = i + (k == 0 ? 1 : k == 1 ? -1 : 0), nj = j + (k == 2 ? 1 : k == 3 ? -1 : 0);
                if (ni < 0 || nj < 0 || ni >= gw || nj >= gh) continue;
                int u = nj * gw + ni;
                if (lab[u] != -1) continue;
                lab[u] = -2;
                q[qt++] = u;
            }
        }
        for (int v = 0; v < lab.length; v++) lab[v] = lab[v] == -2 ? -1 : 0;
        List<float[]> ls = contours(lab, gw, gh, 0, C, new int[]{0}, 2);
        float[] best = null;
        float bestSpan = -1f;
        for (float[] l : ls) {
            float[] bb = bbox(l);
            if (bb[2] - bb[0] > bestSpan) {
                bestSpan = bb[2] - bb[0];
                best = l;
            }
        }
        if (best == null) return null;
        for (int k = 0; k < best.length; k += 2) {
            best[k] += x0;
            best[k + 1] += y0;
        }
        return best;
    }

    /** Ikili kapama: ic (0) kareleri r kez genislet, sonra r kez daralt (4 komsu). -1 dis. */
    private static void close(int[] lab, int gw, int gh, int r) {
        int n = gw * gh;
        boolean[] a = new boolean[n], b = new boolean[n];
        for (int v = 0; v < n; v++) a[v] = lab[v] == 0;
        for (int it = 0; it < 2 * r; it++) {
            boolean grow = it < r;
            for (int j = 0; j < gh; j++) {
                for (int i = 0; i < gw; i++) {
                    int v = j * gw + i;
                    boolean x = a[v];
                    boolean l = i > 0 ? a[v - 1] : !grow, rr = i < gw - 1 ? a[v + 1] : !grow;
                    boolean u = j > 0 ? a[v - gw] : !grow, d = j < gh - 1 ? a[v + gw] : !grow;
                    b[v] = grow ? (x || l || rr || u || d) : (x && l && rr && u && d);
                }
            }
            boolean[] t = a;
            a = b;
            b = t;
        }
        for (int v = 0; v < n; v++) lab[v] = a[v] ? 0 : -1;
    }

    /**
     * Karmasik mod (ve kamera / resim): her etiketin altindaki alanin sinirlari. lab/geo: PhotoDetector.regionMap.
     * Ayni alana dusen ikinci etiket tekrar cizilmez. clsOut: her cizginin renk sinifi (etiketin sinifi).
     */
    static List<float[]> regionAreas(int[] lab, int[] geo, List<Detector.Item> items, List<Integer> clsOut) {
        List<float[]> out = new ArrayList<float[]>();
        if (lab == null || items == null) return out;
        java.util.HashSet<Integer> done = new java.util.HashSet<Integer>();
        for (Detector.Item it : items) {
            int ci = (int) (it.x / geo[3]), cj = (int) ((it.y - geo[2]) / geo[3]);
            if (ci < 0 || cj < 0 || ci >= geo[0] || cj >= geo[1]) continue;
            int r = lab[cj * geo[0] + ci];
            if (r < 0 || !done.add(r)) continue;
            for (float[] l : contours(lab, geo[0], geo[1], geo[2], geo[3], new int[]{r}, 2)) {
                out.add(l);
                if (clsOut != null) clsOut.add(it.cls);
            }
        }
        return out;
    }
}
