package com.renkayirt.oyun;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;

/**
 * Hazir secim (12 Aralik 2026): "Karistirdigim renkler" penceresindeki ucuncu dugme ("Hazir secim") kucuk bir liste
 * acar: Kirmizi-yesil (ColorGroups.RED_GREEN, eskisiyle ayni) ya da Mavi-sari (ColorGroups.BLUE_YELLOW).
 * AlertDialog'da en fazla 3 dugme var (Tamam, Temizle, ucuncu): iki hazir secim bu yuzden ayri listede.
 * Kapatmak: Ozellik.MAVI_SARI_HAZIR = false (ucuncu dugme yine dogrudan "Kirmizi-yesil" olur).
 */
final class HazirSecim {
    private HazirSecim() {
    }

    /** Secilen hazir listenin renk numaralari (1..30) ile cagrilir. */
    interface Sec {
        void sec(int[] renkler);
    }

    /** Karistirdigim renkler penceresindeki dugmenin yazisi. */
    static String dugme() {
        return Dil.t("Hazır seçim", "Presets");
    }

    /** Ayar ekranindaki "daha fazla" aciklamasi (kisa, uzun). */
    static String kisa() {
        return Dil.t("Hazır seçim: Kırmızı-yeşil ya da Mavi-sarı.", "Presets: Red-green or Blue-yellow.");
    }

    static String uzun() {
        return Dil.t("\"Hazır seçim\" düğmesinde iki liste var. \"Mavi-sarı\", seyrek görülen mavi-sarı renk körlüğünde "
                        + "sık karışan renkleri seçer: mavi, gök, turkuaz, petrol, yeşil, nane (mavi ile yeşil); sarı, krem, "
                        + "pembe, lavanta, gri (sarı ile pembe, mor ve açık gri); lacivert, siyah (koyu mavi ile siyah). "
                        + "Siyah ve gri yalnız Karmaşık modda etiket alır.",
                "The \"Presets\" button has two lists. \"Blue-yellow\" picks the colors often mixed up with the rare "
                        + "blue-yellow color blindness: blue, sky, turquoise, teal, green, mint (blue with green); yellow, "
                        + "cream, pink, lavender, gray (yellow with pink, purple and light gray); navy, black (dark blue with "
                        + "black). Black and gray get labels only in Complex mode.");
    }

    /** Hazir listeyi sorar; secilince sec.sec(...) cagrilir. Vazgecilirse hicbir sey degismez. */
    static void sor(Activity a, final Sec sec) {
        if (a == null || a.isFinishing()) return;
        String[] ad = {Dil.t("Kırmızı-yeşil", "Red-green"), Dil.t("Mavi-sarı", "Blue-yellow")};
        final int[][] renk = {ColorGroups.RED_GREEN, ColorGroups.BLUE_YELLOW};
        new AlertDialog.Builder(a)
                .setTitle(dugme())
                .setItems(ad, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which >= 0 && which < renk.length) sec.sec(renk[which]);
                    }
                })
                .setNegativeButton(Dil.t("Vazgeç", "Cancel"), null)
                .show();
    }
}
