package com.renkayirt.oyun;

/**
 * Ayar ekranindaki renk listesinin sirasi: renk ailelerine gore basliklı gruplar, her ailede acıktan koyuya.
 * Aileler gokkusagi sirasindadir; kahveler ve beyaz/gri/siyah sonda. Renk numaralari SymbolPainter sirasidir (1..30).
 * Aile, rengin tipik tonuna (SymbolPainter.REP_COLORS) bakilarak secildi: ornegin Eflatun ile Pembe ayni tonda,
 * Menekse ile Mavi ayni tonda, Zeytin ile Sari ayni tonda.
 */
final class ColorGroups {
    static final String[] TITLES = {
            "Kırmızılar", "Turuncular", "Sarılar", "Yeşiller", "Turkuazlar",
            "Maviler", "Morlar", "Pembeler", "Kahveler", "Beyaz, gri, siyah"};

    /** Yuzen dugmede gosterilen kisa ad (Renk avcisi aciksa "ON" yerine). */
    static final String[] SHORT = {"KRM", "TUR", "SAR", "YEŞ", "TKZ", "MAV", "MOR", "PEM", "KAH", "BGS"};

    /** Her ailenin renk numaralari, acıktan koyuya. */
    static final int[][] MEMBERS = {
            {22, 4, 5},        // Gul, Somon, Kirmizi
            {21, 3},           // Seftali, Turuncu
            {20, 2, 24},       // Krem, Sari, Zeytin
            {19, 12, 11, 10},  // Nane, Limon, Yesil, Cam
            {13, 26},          // Turkuaz, Petrol
            {9, 18, 8, 16},    // Gok, Menekse, Mavi, Lacivert
            {17, 7, 25},       // Lavanta, Mor, Patlican
            {6, 23, 14, 27},   // Pembe, Eflatun, Fusya, Erik
            {28, 15},          // Bej, Kahverengi
            {1, 30, 29}};      // Beyaz, Gri, Siyah

    private ColorGroups() { }

    /** Liste satirlari sirayla: negatif = aile basligi (-1 - aile no), pozitif = renk numarasi. */
    static int[] rows() {
        int n = TITLES.length;
        for (int[] m : MEMBERS) n += m.length;
        int[] out = new int[n];
        int i = 0;
        for (int f = 0; f < TITLES.length; f++) {
            out[i++] = -1 - f;
            for (int k : MEMBERS[f]) out[i++] = k;
        }
        return out;
    }

    /** Renk numarasi (1..30) bu ailede mi? Aile numarasi gecersizse true (filtre yok). */
    static boolean inFamily(int cls, int family) {
        if (family < 0 || family >= MEMBERS.length) return true;
        for (int k : MEMBERS[family]) if (k == cls) return true;
        return false;
    }

    /** Baslik satirinin (negatif deger) yazisi. */
    static String title(int row) {
        return TITLES[-1 - row];
    }
}
