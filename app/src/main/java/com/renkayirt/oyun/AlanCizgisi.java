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
}
