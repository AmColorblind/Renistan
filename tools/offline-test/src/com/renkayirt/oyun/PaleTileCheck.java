package com.renkayirt.oyun;

import java.util.ArrayList;
import java.util.List;

/**
 * Soluk (acik pembe, acik mavi, beyaz...) parlak karolar: ustu acik, alti ayni tonun koyusu. Sinif esigi (v >= 0.9) karoyu
 * ortadan ikiye boluyordu: ust yarisi soluk sinif, alt yarisi sinifsiz ya da kardes sinif (pembe -> eflatun); iki parca da
 * "birim" olamayacak kadar kisa kalip kucuk toplara ("PEM PEM / EFL EFL") donusuyordu. Ekran hafif kararip acilinca (nefes)
 * sinirin yeri oynadigi icin etiket de titriyordu. Beklenen: her karo icin tam bir simge, sinifi karonun ust (parlak) rengi.
 * Kendi uretimimiz sentetik sahneler (gercek ekran goruntusu yok). Karanlik 0 / 4 / 8 (nefes dalgasi uclari) ile denenir.
 *
 * Kullanim: java -cp SINIF_DIZINI/classes com.renkayirt.oyun.PaleTileCheck   (cikis kodu 0 = gecti, 1 = kaldi)
 */
public class PaleTileCheck {
    static int rgb(int r, int g, int b) { return TileMergeCheck.rgb(r, g, b); }

    // {ust, alt (govde sonu), kenar satirlari...}: pembe, acik mavi, beyaz olculmus degerler; nane, lavanta, seftali benzetim
    static final int[][] PINK = {{rgb(255, 191, 254), rgb(207, 138, 198)}, {rgb(190, 128, 182), rgb(178, 118, 170), rgb(150, 100, 145)}};
    static final int[][] CYAN = {{rgb(146, 227, 255), rgb(95, 172, 207)}, {rgb(88, 160, 192), rgb(81, 148, 178), rgb(70, 128, 155)}};
    static final int[][] WHITE = {{rgb(255, 255, 255), rgb(206, 208, 211)}, {rgb(185, 187, 190), rgb(163, 165, 167), rgb(140, 142, 145)}};
    static final int[][] MINT = {{rgb(160, 250, 190), rgb(110, 200, 140)}, {rgb(98, 178, 126), rgb(88, 160, 114), rgb(74, 136, 96)}};
    static final int[][] LAV = {{rgb(200, 160, 255), rgb(150, 110, 205)}, {rgb(135, 98, 185), rgb(122, 88, 168), rgb(104, 74, 142)}};
    static final int[][] PEACH = {{rgb(255, 200, 150), rgb(225, 150, 100)}, {rgb(205, 135, 90), rgb(185, 122, 82), rgb(160, 105, 70)}};

    static int[] darken(int[] px, int al) {
        if (al <= 0) return px;
        int[] o = px.clone();
        for (int i = 0; i < o.length; i++) {
            int p = o[i], r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            r -= Math.round(r * al / 255f); g -= Math.round(g * al / 255f); b -= Math.round(b * al / 255f);
            o[i] = (r << 16) | (g << 8) | b;
        }
        return o;
    }

    /** Karo cizer; sinif = karonun ust renginin sinifi (karanlik 0'da). */
    static int draw(int[] px, int x0, int y0, int w, int h, int[][] c) {
        TileMergeCheck.tile(px, x0, y0, w, h, c[0][0], c[0][1], c[1]);
        return Detector.nameOf(c[0][0]);
    }

    static void check(String ad, int[][] colors, int w, int h, int cols) {
        for (int al : new int[]{0, 4, 8}) {
            int[] px = TileMergeCheck.scene();
            int[][] tiles = new int[cols][];
            for (int i = 0; i < cols; i++) {
                int x0 = 30 + i * (w + 8), y0 = 291;
                tiles[i] = new int[]{x0, y0, w, h, draw(px, x0, y0, w, h, colors)};
            }
            TileMergeCheck.expect(ad + " (karanlik " + al + ")", darken(px, al), tiles);
        }
    }

    public static void main(String[] a) {
        check("pembe 38x37", PINK, 38, 37, 3);
        check("acik mavi 38x37", CYAN, 38, 37, 3);
        check("beyaz 32x31", WHITE, 32, 31, 3);
        check("nane 38x37", MINT, 38, 37, 3);
        check("lavanta 38x37", LAV, 38, 37, 3);
        check("seftali 38x37", PEACH, 38, 37, 3);
        check("pembe genis 69x41", PINK, 69, 41, 2);
        check("acik mavi genis 69x41", CYAN, 69, 41, 2);

        // alt alta iki farkli soluk karo (aralik 6): birbirine katilmamali
        for (int al : new int[]{0, 8}) {
            int[] px = TileMergeCheck.scene();
            int c1 = draw(px, 30, 262, 38, 37, PINK);
            int c2 = draw(px, 30, 305, 38, 37, CYAN);
            TileMergeCheck.expect("pembe ustte, acik mavi altta (aralik 6, karanlik " + al + ")", darken(px, al),
                    new int[][]{{30, 262, 38, 37, c1}, {30, 305, 38, 37, c2}});
        }
        // yan yana pembe | acik mavi (aralik 8)
        int[] px = TileMergeCheck.scene();
        int c1 = draw(px, 30, 291, 38, 37, PINK);
        int c2 = draw(px, 76, 291, 38, 37, CYAN);
        TileMergeCheck.expect("pembe | acik mavi yan yana", px, new int[][]{{30, 291, 38, 37, c1}, {76, 291, 38, 37, c2}});

        System.out.println(TileMergeCheck.fail == 0 ? "soluk-karo: GECTI" : "soluk-karo: KALDI (" + TileMergeCheck.fail + " senaryo)");
        System.exit(TileMergeCheck.fail == 0 ? 0 : 1);
    }
}
