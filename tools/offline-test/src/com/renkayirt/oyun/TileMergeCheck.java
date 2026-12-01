package com.renkayirt.oyun;

import java.util.ArrayList;
import java.util.List;

/**
 * Yan yana karolarin birlesme kontrolu (kendi uretimimiz sentetik sahneler; gercek ekran goruntusu yok).
 *
 * Kusur: parlak bir karonun golgeli alt kenari (2-3 satir) "koyu" kardes sinifa dusup yandaki koyu karoya yapisiyor;
 * iki karo tek genis birim olunca parlak olan adsiz kaliyor, tek isim iki karenin arasina yaziliyor.
 * Her sahnede her karo icin tam bir simge ve dogru sinif beklenir.
 *
 * Kullanim: java -cp SINIF_DIZINI/classes com.renkayirt.oyun.TileMergeCheck   (cikis kodu 0 = gecti, 1 = kaldi)
 */
public class TileMergeCheck {
    static final int W = 360, H = 640;
    static final int BG = 0x34363C;

    static int rgb(int r, int g, int b) { return (r << 16) | (g << 8) | b; }

    static int lerp(int a, int b, float t) { return Math.round(a + (b - a) * t); }

    static int mix(int c0, int c1, float t) {
        return rgb(lerp((c0 >> 16) & 255, (c1 >> 16) & 255, t), lerp((c0 >> 8) & 255, (c1 >> 8) & 255, t), lerp(c0 & 255, c1 & 255, t));
    }

    /**
     * Dikey gradyanli karo: govde (top->bot), altinda koyulasan kenar (rim). Koseler yuvarlak. Gercek ekranda karonun
     * sol/sag kenarinda, rim'den 2 satir yukarida birer "golgeli" kenar pikseli de vardir (rim ile ayni koyu ton);
     * komsu karoya 3 piksellik bosluk atlamasiyla baglanip iki karoyu birlestiren kopru bunlardir.
     */
    static void tile(int[] px, int x0, int y0, int w, int h, int top, int bot, int[] rim) {
        int body = h - rim.length;
        for (int y = 0; y < h; y++) {
            int c = y < body ? mix(top, bot, body <= 1 ? 0f : y / (float) (body - 1)) : rim[y - body];
            for (int x = 0; x < w; x++) {
                int cx = Math.min(x, w - 1 - x), cy = Math.min(y, h - 1 - y);
                if (cx < 3 && cy < 3 && (3 - cx) + (3 - cy) > 3) continue; // yuvarlak kose
                px[(y0 + y) * W + x0 + x] = c;
            }
        }
        if (rim.length >= 3 && body >= 3) {
            px[(y0 + body - 1) * W + x0] = rim[0];
            px[(y0 + body - 1) * W + x0 + w - 1] = rim[0];
        }
    }

    static int[] scene() {
        int[] px = new int[W * H];
        java.util.Arrays.fill(px, BG);
        return px;
    }

    // parlak yesil: ustte v~0.88, altta 0.66; son 3 satir 0.60 / 0.53 / 0.47 (koyu yesil sinirinin 0.62 alti)
    static final int G_TOP = rgb(60, 225, 80), G_BOT = rgb(34, 169, 51);
    static final int[] G_RIM = {rgb(30, 154, 46), rgb(27, 136, 41), rgb(23, 119, 35)};
    // koyu yesil: ustte v~0.46, altta 0.36; son iki satir 0.33 altinda (adsiz)
    static final int D_TOP = rgb(22, 118, 52), D_BOT = rgb(17, 93, 42);
    static final int[] D_RIM = {rgb(14, 75, 34), rgb(12, 65, 29)};
    // acik kirmizi (SALMON) ve koyu kirmizi (DKRED)
    static final int R_TOP = rgb(240, 110, 110), R_BOT = rgb(205, 80, 80);
    static final int[] R_RIM = {rgb(185, 62, 62), rgb(160, 48, 48), rgb(135, 36, 36)};
    static final int K_TOP = rgb(150, 38, 38), K_BOT = rgb(125, 30, 30);
    static final int[] K_RIM = {rgb(95, 22, 22), rgb(80, 18, 18)};

    static int fail = 0;

    static void expect(String name, int[] px, int[][] tiles) {
        // tiles[i] = {x0, y0, w, h, beklenenSinif}
        Detector d = new Detector(W, H);
        d.setSymbolDiscs(new float[0], 0);
        List<Detector.Item> items = d.detect(px);
        List<String> why = new ArrayList<String>();
        for (int[] t : tiles) {
            int n = 0, wrong = 0;
            for (Detector.Item it : items) {
                if (it.x >= t[0] && it.x <= t[0] + t[2] && it.y >= t[1] && it.y <= t[1] + t[3]) {
                    n++;
                    if (it.cls != t[4]) wrong++;
                }
            }
            if (n != 1 || wrong != 0)
                why.add(String.format("karo(%d,%d) beklenen %s: simge=%d yanlis_sinif=%d", t[0], t[1], SymbolPainter.CODES[t[4]], n, wrong));
        }
        // karolarin disinda simge olmamali
        for (Detector.Item it : items) {
            boolean in = false;
            for (int[] t : tiles) if (it.x >= t[0] && it.x <= t[0] + t[2] && it.y >= t[1] && it.y <= t[1] + t[3]) in = true;
            if (!in) why.add(String.format("fazla simge %s (%.0f,%.0f) %.0fx%.0f", SymbolPainter.CODES[it.cls], it.x, it.y, it.w, it.h));
        }
        StringBuilder sb = new StringBuilder();
        for (Detector.Item it : items)
            sb.append(String.format(" %s(%.0f,%.0f %.0fx%.0f)", SymbolPainter.CODES[it.cls], it.x, it.y, it.w, it.h));
        if (why.isEmpty()) System.out.println("GECTI  " + name + " ->" + sb);
        else { fail++; System.out.println("KALDI  " + name + " ->" + sb + "   [" + why + "]"); }
    }

    public static void main(String[] a) {
        int GR = Detector.GREEN, DG = Detector.DKGREEN, SA = Detector.SALMON, DR = Detector.DKRED;

        int[] px = scene();
        tile(px, 30, 291, 32, 32, G_TOP, G_BOT, G_RIM);
        tile(px, 64, 292, 31, 31, D_TOP, D_BOT, D_RIM);
        expect("parlak yesil | koyu yesil (gercek yerlesim, aralik 2)", px, new int[][]{{30, 291, 32, 32, GR}, {64, 292, 31, 31, DG}});

        px = scene();
        tile(px, 30, 292, 31, 31, D_TOP, D_BOT, D_RIM);
        tile(px, 64, 291, 32, 32, G_TOP, G_BOT, G_RIM);
        expect("koyu yesil | parlak yesil (ters sira)", px, new int[][]{{30, 292, 31, 31, DG}, {64, 291, 32, 32, GR}});

        px = scene();
        tile(px, 30, 291, 32, 32, G_TOP, G_BOT, G_RIM);
        tile(px, 63, 292, 31, 31, D_TOP, D_BOT, D_RIM);
        expect("parlak yesil | koyu yesil (aralik 1)", px, new int[][]{{30, 291, 32, 32, GR}, {63, 292, 31, 31, DG}});

        px = scene();
        tile(px, 30, 260, 32, 32, G_TOP, G_BOT, G_RIM);
        tile(px, 30, 295, 31, 31, D_TOP, D_BOT, D_RIM);
        expect("parlak yesil ustte, koyu yesil altta", px, new int[][]{{30, 260, 32, 32, GR}, {30, 295, 31, 31, DG}});

        px = scene();
        tile(px, 30, 291, 32, 32, G_TOP, G_BOT, G_RIM);
        expect("tek parlak yesil karo", px, new int[][]{{30, 291, 32, 32, GR}});

        px = scene();
        tile(px, 30, 292, 31, 31, D_TOP, D_BOT, D_RIM);
        expect("tek koyu yesil karo", px, new int[][]{{30, 292, 31, 31, DG}});

        px = scene();
        tile(px, 30, 291, 32, 32, R_TOP, R_BOT, R_RIM);
        tile(px, 64, 292, 31, 31, K_TOP, K_BOT, K_RIM);
        expect("acik kirmizi | koyu kirmizi", px, new int[][]{{30, 291, 32, 32, SA}, {64, 292, 31, 31, DR}});

        px = scene();
        tile(px, 30, 291, 32, 32, G_TOP, G_BOT, G_RIM);
        tile(px, 64, 292, 31, 31, D_TOP, D_BOT, D_RIM);
        tile(px, 97, 291, 32, 32, G_TOP, G_BOT, G_RIM);
        expect("parlak | koyu | parlak yesil (uc karo)", px, new int[][]{{30, 291, 32, 32, GR}, {64, 292, 31, 31, DG}, {97, 291, 32, 32, GR}});

        px = scene();
        tile(px, 30, 292, 31, 31, D_TOP, D_BOT, D_RIM);
        tile(px, 63, 291, 32, 32, G_TOP, G_BOT, G_RIM);
        tile(px, 97, 292, 31, 31, D_TOP, D_BOT, D_RIM);
        expect("koyu | parlak | koyu yesil (uc karo)", px, new int[][]{{30, 292, 31, 31, DG}, {63, 291, 32, 32, GR}, {97, 292, 31, 31, DG}});

        px = scene();
        tile(px, 30, 291, 32, 32, G_TOP, G_BOT, G_RIM);
        tile(px, 64, 292, 31, 31, D_TOP, D_BOT, D_RIM);
        tile(px, 97, 291, 32, 32, G_TOP, G_BOT, G_RIM);
        tile(px, 131, 292, 31, 31, D_TOP, D_BOT, D_RIM);
        expect("parlak | koyu | parlak | koyu (dort karo)", px, new int[][]{{30, 291, 32, 32, GR}, {64, 292, 31, 31, DG}, {97, 291, 32, 32, GR}, {131, 292, 31, 31, DG}});

        // iki ayri satirda, birbirinden uzak: etkilenmemeli
        px = scene();
        tile(px, 30, 291, 32, 32, G_TOP, G_BOT, G_RIM);
        tile(px, 64, 292, 31, 31, D_TOP, D_BOT, D_RIM);
        tile(px, 30, 400, 32, 32, G_TOP, G_BOT, G_RIM);
        tile(px, 150, 401, 31, 31, D_TOP, D_BOT, D_RIM);
        expect("iki satir: yan yana cift + uzak cift", px, new int[][]{{30, 291, 32, 32, GR}, {64, 292, 31, 31, DG}, {30, 400, 32, 32, GR}, {150, 401, 31, 31, DG}});

        System.out.println(fail == 0 ? "karo-birlesme: GECTI" : "karo-birlesme: KALDI (" + fail + " senaryo)");
        System.exit(fail == 0 ? 0 : 1);
    }
}
