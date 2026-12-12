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

    static final String[] TITLES_EN = {
            "Reds", "Oranges", "Yellows", "Greens", "Turquoises",
            "Blues", "Purples", "Pinks", "Browns", "White, gray, black"};
    static final String[] SHORT_EN = {"RED", "ORG", "YEL", "GRN", "TRQ", "BLU", "PUR", "PNK", "BRN", "WGB"};

    /** Aile adi (dile gore). */
    static String family(int f) {
        return Dil.en ? TITLES_EN[f] : TITLES[f];
    }

    /** Yuzen dugmedeki kisa aile adi (dile gore). */
    static String shortName(int f) {
        return Dil.en ? SHORT_EN[f] : SHORT[f];
    }

    /** Kirmizi-yesil renk korlugunde sik karisan renkler (hazir secim): Turuncu, Somon, Kirmizi, Cam, Yesil, Limon,
     *  Kahverengi, Nane, Gul, Zeytin. */
    static final int[] RED_GREEN = {3, 4, 5, 10, 11, 12, 15, 19, 22, 24};

    /** Mavi-sari (tritan) renk korlugunde sik karisan renkler (hazir secim, Ozellik.MAVI_SARI_HAZIR, HazirSecim.java):
     *  mavi ile yesil / turkuaz: Mavi 8, Gok 9, Yesil 11, Turkuaz 13, Nane 19, Petrol 26;
     *  sari ile pembe / mor / acik gri: Sari 2, Pembe 6, Lavanta 17, Krem 20, Gri 30;
     *  koyu mavi ile siyah: Lacivert 16, Siyah 29.
     *  Kontrol (12 Aralik): REP_COLORS'a tritan benzetimi (Machado 2009) uygulandi; Yesil-Turkuaz, Gok-Turkuaz, Gok-Nane,
     *  Sari-Krem benzetimde de karisti. Benzetimin listede OLMAYAN ek onerileri (karar Hasan'in): Cam-Petrol,
     *  Sari-Bej / Seftali, Turuncu-Somon / Gul, Zeytin-Gri. */
    static final int[] BLUE_YELLOW = {2, 6, 8, 9, 11, 13, 16, 17, 19, 20, 26, 29, 30};

    /** "Karistirdigim renkler" acik ve secim bos degilse secilen renklerin bit maskesi (bit = renk numarasi), yoksa 0. */
    static long confusedMask(android.content.SharedPreferences p) {
        if (p == null || !p.getBoolean("karisik_on", false)) return 0L;
        return p.getLong("karisik", 0L);
    }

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

    /** Rengin ailesi (0..9); bulunamazsa -1. */
    static int familyOf(int cls) {
        for (int f = 0; f < MEMBERS.length; f++) for (int k : MEMBERS[f]) if (k == cls) return f;
        return -1;
    }

    /** Renk numarasi (1..30) bu ailede mi? Aile numarasi gecersizse true (filtre yok). */
    static boolean inFamily(int cls, int family) {
        if (family < 0 || family >= MEMBERS.length) return true;
        for (int k : MEMBERS[family]) if (k == cls) return true;
        return false;
    }

    /** Baslik satirinin (negatif deger) yazisi. */
    static String title(int row) {
        return family(-1 - row);
    }
}
