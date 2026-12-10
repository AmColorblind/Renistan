package com.renkayirt.oyun;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

/**
 * Renk siniflari icin 3 harfli kisaltma (varsayilan) ya da sayi cizer. Hem yuzey hem liste ekrani kullanir.
 * Eskiden sekil ve tek harf stilleri de vardi; Hasan'in karariyla (1 Aralik 2026) kaldirildi.
 */
final class SymbolPainter {

    /** Renk adlari: parantez oncesi tek kelimelik ad ekranda ve listede gorunur, parantez ici kisa aciklamadir. */
    static final String[] NAMES = {"", "Beyaz", "Sarı", "Turuncu", "Somon (açık kırmızı)", "Kırmızı",
            "Pembe", "Mor", "Mavi", "Gök (açık mavi)", "Çam (koyu yeşil)", "Yeşil", "Limon (açık yeşil)",
            "Turkuaz", "Fuşya (magenta)", "Kahverengi",
            "Lacivert", "Lavanta (açık mor)", "Menekşe (soluk mavi-mor)", "Nane (soluk yeşil)", "Krem", "Şeftali",
            "Gül (soluk kırmızı)", "Eflatun (soluk mor-pembe)", "Zeytin (koyu sarı-yeşil)", "Patlıcan (koyu mor)",
            "Petrol (koyu turkuaz)", "Erik (koyu fuşya)", "Bej", "Siyah", "Gri"};
    /** Renk adinin 3 harfli kisaltmasi (Turkce). Sira NAMES ile ayni. */
    static final String[] CODES = {"", "BEY", "SAR", "TUR", "SOM", "KRM", "PEM", "MOR", "MAV", "GÖK",
            "ÇAM", "YEŞ", "LİM", "TKZ", "FUŞ", "KAH",
            "LCV", "LAV", "MEN", "NNE", "KRE", "ŞFT", "GÜL", "EFL", "ZYT", "PTL",
            "PET", "ERK", "BEJ", "SYH", "GRİ"};
    /** Ingilizce adlar ve 3 harfli kodlar (sira NAMES ile ayni). Ayar "dil" / telefon dili Ingilizceyse bunlar gorunur. */
    static final String[] NAMES_EN = {"", "White", "Yellow", "Orange", "Salmon (light red)", "Red",
            "Pink", "Purple", "Blue", "Sky (light blue)", "Forest (dark green)", "Green", "Lime (light green)",
            "Turquoise", "Magenta (fuchsia)", "Brown",
            "Navy", "Lavender (light purple)", "Periwinkle (pale blue-purple)", "Mint (pale green)", "Cream", "Peach",
            "Rose (pale red)", "Mauve (pale purple-pink)", "Olive (dark yellow-green)", "Eggplant (dark purple)",
            "Teal (dark turquoise)", "Plum (dark magenta)", "Beige", "Black", "Gray"};
    static final String[] CODES_EN = {"", "WHT", "YEL", "ORG", "SAL", "RED", "PNK", "PUR", "BLU", "SKY",
            "FOR", "GRN", "LIM", "TRQ", "MAG", "BRN",
            "NAV", "LAV", "PER", "MNT", "CRM", "PCH", "ROS", "MAU", "OLV", "EGP",
            "TEA", "PLM", "BEI", "BLK", "GRY"};

    /** Ekranda ve listede gorunen kod: kullanicinin kendi kisaltmasi (ayar "kod@sinif") varsa o, yoksa dile gore. */
    static String code(int cls) {
        if (cls < 1 || cls >= CODES.length) return "";
        String c = custom[cls];
        if (c != null) return c;
        return Dil.en ? CODES_EN[cls] : CODES[cls];
    }

    /** Uygulamanin kendi kodu (kullanici kisaltmasi olmadan, dile gore). */
    static String defaultCode(int cls) {
        if (cls < 1 || cls >= CODES.length) return "";
        return Dil.en ? CODES_EN[cls] : CODES[cls];
    }

    /** Kendi kisaltmalar (10 Aralik 2026, Hasan): null = uygulamanin kodu. load() ile ayardan okunur. */
    private static volatile String[] custom = new String[31];

    /** Kendi kisaltmayi temizler: bosluksuz, buyuk harf (Turkce), en fazla 3 karakter; bossa null. */
    static String cleanCode(String s) {
        if (s == null) return null;
        s = s.replaceAll("\\s+", "").toUpperCase(new java.util.Locale("tr", "TR"));
        if (s.length() > 3) s = s.substring(0, 3);
        return s.isEmpty() ? null : s;
    }

    /** Renk adi (dile gore). */
    static String name(int cls) {
        if (cls < 1 || cls >= NAMES.length) return "";
        return Dil.en ? NAMES_EN[cls] : NAMES[cls];
    }

    /** Her sinifin tipik rengi (RGB): liste icin. PhotoDetector.classOf bu renkleri ayni sinifa koyar. */
    static final int[] REP_COLORS = {0x000000,
            0xFFFFFF, 0xFFDD00, 0xFF8C00, 0xFF786E, 0xE6191E, 0xFFA0FF, 0x8C28C8, 0x1E5AFF, 0x78E6FA,
            0x146E32, 0x28C83C, 0xB4E614, 0x00C896, 0xE614AA, 0x96552D,
            0x141E78, 0xBEA0FF, 0x8C96FF, 0x96EBAA, 0xFFF0A0, 0xFFC396,
            0xF08296, 0xC882C8, 0x828214, 0x501E6E,
            0x0A645A, 0x8C1464, 0xE1C8A0, 0x000000, 0x808080};

    /** Simge stilleri (ayarda "stil"): 2 = sayi, 3 = 3 harfli kisaltma, 4 = desen (tarali alan; yalniz erisilebilirlik,
     *  Android 14+ temiz karede; baska durumda 3 harf). Eski kayitli 0 (sekil) ve 1 (harf) artik 3 sayilir. */
    static final int STYLE_NUMBER = 2, STYLE_CODE = 3, STYLE_PATTERN = 4;

    /** Kayitli stil degerini gecerli bir stile cevirir (eski surumde 0 = sekil, 1 = harf secilmis olabilir). */
    static int normalizeStyle(int stored) {
        return stored == STYLE_NUMBER ? STYLE_NUMBER : stored == STYLE_PATTERN ? STYLE_PATTERN : STYLE_CODE;
    }

    private static final int FILL = 0xFFE6E6E6;       // cerceve: acik simge
    private static final int EDGE = 0xFF000000;       // cerceve: siyah kenarlik
    private static final int PLATE = 0xFFFFE600;      // sari plaka (opak): renk korlerinin en iyi sectigi renk
    private static final int PLATE_FG = 0xFF000000;   // plaka uzerindeki yazi: siyah (sari uzerinde en yuksek karsitlik)
    private static final int PLATE_RING = 0xFF000000; // plakanin siyah halkasi: sari / acik zeminde de plaka secilsin
    private static final RectF OVAL = new RectF();
    // Gecerli cizimin renkleri (sadece arayuz is parcacigindan cagrilir): plakada kenarlik yok, yazi siyah
    private static int sFill = FILL;
    private static int sEdge = EDGE;

    private SymbolPainter() { }

    /** Etiket saydamligi (0..255; ayar "saydam" %30..%100) ve harf kenari kalinlik carpani (ayar "kenar" %40..%180). */
    static volatile int alpha = 255;
    static volatile float edgeK = 1f;
    private static final RectF LAYER = new RectF();

    /** Saydamlik ve kenar ayarini okur (ucuz). pkg != null: o uygulamaya ozel ayar varsa o ("saydam@paket"). */
    static void load(android.content.SharedPreferences p, String pkg) {
        if (p == null) return;
        int a = pkg != null && p.contains("saydam@" + pkg) ? p.getInt("saydam@" + pkg, 100) : p.getInt("saydam", 100);
        alpha = Math.round(255 * Math.max(30, Math.min(100, a)) / 100f);
        edgeK = Math.max(40, Math.min(180, p.getInt("kenar", 100))) / 100f;
        String[] c = new String[CODES.length];
        for (int i = 1; i < c.length; i++) c[i] = cleanCode(p.getString("kod@" + i, null));
        custom = c;
    }

    /**
     * plate = false: acik yazi, siyah kenarlik (cerceve).
     * plate = true: yazi sari bir plakanin (daire ya da hap) uzerine siyah cizilir; ne renk olursa olsun okunur.
     * Plaka en fazla 1.25 x r yaricapa sigar, yani Detector.fillRadius (1.3 x r) icinde kalir.
     * style: STYLE_NUMBER ya da STYLE_CODE (baska deger 3 harfli kisaltma sayilir).
     */
    static void draw(Canvas c, int cls, int style, float cx, float cy, float r, Paint p, boolean plate) {
        sFill = plate ? PLATE_FG : FILL;
        sEdge = plate ? 0 : EDGE;
        boolean number = style == STYLE_NUMBER || cls < 1 || cls >= CODES.length;
        int a = alpha;
        int save = -1;
        if (a < 255) {
            // saydam etiket: kenar ve yazi tek katmanda birlesip birlikte saydamlasir (ust uste binen yer koyulasmasin)
            LAYER.set(cx - 2.2f * r, cy - 1.6f * r, cx + 2.2f * r, cy + 1.6f * r);
            save = c.saveLayerAlpha(LAYER, a);
        }
        text(c, number ? String.valueOf(cls) : code(cls), cx, cy, r, r * 0.2f, p, plate);
        if (save >= 0) c.restoreToCount(save);
    }

    private static void plateCircle(Canvas c, float cx, float cy, float rad, Paint p) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(PLATE);
        c.drawCircle(cx, cy, rad, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(rad * 0.09f);
        p.setColor(PLATE_RING);
        c.drawCircle(cx, cy, rad, p);
    }

    private static void platePill(Canvas c, float cx, float cy, float hw, float hh, Paint p) {
        OVAL.set(cx - hw, cy - hh, cx + hw, cy + hh);
        float rr = Math.min(hw, hh);
        p.setStyle(Paint.Style.FILL);
        p.setColor(PLATE);
        c.drawRoundRect(OVAL, rr, rr, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(hh * 0.11f);
        p.setColor(PLATE_RING);
        c.drawRoundRect(OVAL, rr, rr, p);
    }

    private static void text(Canvas c, String s, float cx, float cy, float r, float h, Paint p, boolean plate) {
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD); // sistemin gercek kalin yazisi (sahte kalin degil)
        p.setFakeBoldText(false);
        float edge;
        if (s.length() >= 3) {
            // 3 harfli kisaltma: yazinin genisligi diger simgelerle ayni (2 x r) olsun, kenar yaziyla orantili
            p.setTextSize(r);
            float wd = p.measureText(s);
            float size = wd > 0f ? Math.min(r * 1.45f, 2f * r * r / wd) : r;
            p.setTextSize(size);
            edge = size * 0.21f * edgeK;
            if (plate) platePill(c, cx, cy, p.measureText(s) / 2f + r * 0.2f, size * 0.62f, p);
        } else {
            float size = plate ? r * (s.length() > 1 ? 1.25f : 1.5f) : r * (s.length() > 1 ? 1.45f : 1.9f);
            p.setTextSize(size);
            edge = h * 2.2f * edgeK;
            if (plate) plateCircle(c, cx, cy, r * 1.1f, p);
        }
        float y = cy - (p.descent() + p.ascent()) / 2f;
        if (!plate) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(edge);
            p.setColor(sEdge);
            c.drawText(s, cx, y, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(sFill);
        c.drawText(s, cx, y, p);
    }
}
