package com.renkayirt.oyun;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** Renk siniflari icin sekil, harf veya sayi cizer. Hem yuzey hem liste ekrani kullanir. */
final class SymbolPainter {

    /** Renk adlari: parantez oncesi tek kelimelik ad ekranda ve listede gorunur, parantez ici kisa aciklamadir. */
    static final String[] NAMES = {"", "Beyaz", "Sarı", "Turuncu", "Somon (açık kırmızı)", "Kırmızı",
            "Pembe", "Mor", "Mavi", "Gök (açık mavi)", "Çam (koyu yeşil)", "Yeşil", "Limon (açık yeşil)",
            "Turkuaz", "Fuşya (magenta)", "Kahverengi",
            "Lacivert", "Lavanta (açık mor)", "Menekşe (soluk mavi-mor)", "Nane (soluk yeşil)", "Krem", "Şeftali",
            "Gül (soluk kırmızı)", "Eflatun (soluk mor-pembe)", "Zeytin (koyu sarı-yeşil)", "Patlıcan (koyu mor)",
            "Petrol (koyu turkuaz)", "Erik (koyu fuşya)", "Bej", "Siyah", "Gri"};
    static final String[] LETTERS = {"", "B", "S", "T", "O", "K", "P", "M", "V", "A", "D", "Y", "L", "Z", "F", "N",
            "C", "H", "R", "\u03A0", "J", "\u0398", "W", "X", "\u03A9", "\u03A3", "\u0394", "\u03A6", "\u03A8",
            "\u0130", "\u00DC"};
    /** Renk adinin 3 harfli kisaltmasi (Turkce). Sira NAMES ile ayni. */
    static final String[] CODES = {"", "BEY", "SAR", "TUR", "SOM", "KRM", "PEM", "MOR", "MAV", "G\u00D6K",
            "\u00C7AM", "YE\u015E", "L\u0130M", "TKZ", "FU\u015E", "KAH",
            "LCV", "LAV", "MEN", "NNE", "KRE", "\u015EFT", "G\u00DCL", "EFL", "ZYT", "PTL",
            "PET", "ERK", "BEJ", "SYH", "GR\u0130"};
    static final String[] SHAPE_NAMES = {"", "halka", "yıldız", "baklava", "kalp", "çarpı", "aşağı üçgen",
            "artı", "dolu kare", "boş kare", "dolu daire", "yukarı üçgen", "iki çizgi",
            "altıgen", "hedef", "sağ üçgen",
            "beşgen", "yarım daire", "boş üçgen", "boş baklava", "yukarı ok", "hilal", "üç nokta",
            "L harfi şekli", "T harfi şekli", "dört köşeli yıldız", "zikzak", "kare ve nokta", "üç dikey çizgi",
            "damla", "kum saati"};
    /** Her sinifin tipik rengi (RGB): liste ve onizleme icin. PhotoDetector.classOf bu renkleri ayni sinifa koyar. */
    static final int[] REP_COLORS = {0x000000,
            0xFFFFFF, 0xFFDD00, 0xFF8C00, 0xFF786E, 0xE6191E, 0xFFA0FF, 0x8C28C8, 0x1E5AFF, 0x78E6FA,
            0x146E32, 0x28C83C, 0xB4E614, 0x00C896, 0xE614AA, 0x96552D,
            0x141E78, 0xBEA0FF, 0x8C96FF, 0x96EBAA, 0xFFF0A0, 0xFFC396,
            0xF08296, 0xC882C8, 0x828214, 0x501E6E,
            0x0A645A, 0x8C1464, 0xE1C8A0, 0x000000, 0x808080};

    private static final int FILL = 0xFFE6E6E6;
    private static final int EDGE = 0xFF000000;
    private static final int PLATE = 0xEB121212;      // koyu plaka (alfa 235/255)
    private static final int PLATE_FG = 0xFFFFFFFF;   // plaka uzerindeki simge ve halka: beyaz
    private static final Path PATH = new Path();
    private static final Path PATH_A = new Path();
    private static final Path PATH_B = new Path();
    private static final RectF OVAL = new RectF();
    // Gecerli cizimin renkleri (sadece arayuz is parcacigindan cagrilir): plakada kenarlik yok, simge beyaz
    private static int sFill = FILL;
    private static int sEdge = EDGE;

    private SymbolPainter() { }

    /** Siyah kenarlikli (varsayilan) cizim. */
    static void draw(Canvas c, int cls, int style, float cx, float cy, float r, Paint p) {
        draw(c, cls, style, cx, cy, r, p, false);
    }

    /**
     * plate = true: simge koyu bir plakanin (daire ya da hap) uzerine beyaz cizilir; ne renk olursa olsun okunur.
     * Plaka en fazla 1.24 x r yaricapa sigar, yani Detector.fillRadius (1.3 x r) icinde kalir.
     */
    static void draw(Canvas c, int cls, int style, float cx, float cy, float r, Paint p, boolean plate) {
        sFill = plate ? PLATE_FG : FILL;
        sEdge = plate ? 0 : EDGE;
        float h = r * 0.2f; // kenarlik kalinligi
        if (style >= 1 && style <= 3) {
            // 1 = harf, 2 = sayi, 3 = 3 harfli kisaltma
            text(c, style == 1 ? LETTERS[cls] : style == 2 ? String.valueOf(cls) : CODES[cls], cx, cy, r, h, p, plate);
            return;
        }
        if (plate) {
            plateCircle(c, cx, cy, r * 1.1f, p);
            r *= 0.8f;
            h = 0f;
        }
        PATH.reset();
        switch (cls) {
            case 1:
                PATH.addCircle(cx, cy, r * 0.72f, Path.Direction.CW);
                stroke(c, r * 0.32f, h, p);
                break;
            case 2:
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2 + i * Math.PI / 5;
                    float rad = (i % 2 == 0) ? r : r * 0.45f;
                    float x = cx + (float) Math.cos(a) * rad;
                    float y = cy + (float) Math.sin(a) * rad;
                    if (i == 0) PATH.moveTo(x, y); else PATH.lineTo(x, y);
                }
                PATH.close();
                fill(c, h, p);
                break;
            case 3:
                PATH.moveTo(cx, cy - r);
                PATH.lineTo(cx + r * 0.8f, cy);
                PATH.lineTo(cx, cy + r);
                PATH.lineTo(cx - r * 0.8f, cy);
                PATH.close();
                fill(c, h, p);
                break;
            case 4:
                PATH.moveTo(cx, cy + r * 0.95f);
                PATH.cubicTo(cx - r * 1.3f, cy + r * 0.05f, cx - r * 0.95f, cy - r * 0.95f, cx, cy - r * 0.35f);
                PATH.cubicTo(cx + r * 0.95f, cy - r * 0.95f, cx + r * 1.3f, cy + r * 0.05f, cx, cy + r * 0.95f);
                PATH.close();
                fill(c, h, p);
                break;
            case 5:
                PATH.moveTo(cx - r * 0.62f, cy - r * 0.62f);
                PATH.lineTo(cx + r * 0.62f, cy + r * 0.62f);
                PATH.moveTo(cx + r * 0.62f, cy - r * 0.62f);
                PATH.lineTo(cx - r * 0.62f, cy + r * 0.62f);
                stroke(c, r * 0.36f, h, p);
                break;
            case 6:
                PATH.moveTo(cx - r * 0.85f, cy - r * 0.72f);
                PATH.lineTo(cx + r * 0.85f, cy - r * 0.72f);
                PATH.lineTo(cx, cy + r * 0.85f);
                PATH.close();
                fill(c, h, p);
                break;
            case 7:
                PATH.moveTo(cx - r * 0.8f, cy);
                PATH.lineTo(cx + r * 0.8f, cy);
                PATH.moveTo(cx, cy - r * 0.8f);
                PATH.lineTo(cx, cy + r * 0.8f);
                stroke(c, r * 0.36f, h, p);
                break;
            case 8:
                PATH.addRect(cx - r * 0.72f, cy - r * 0.72f, cx + r * 0.72f, cy + r * 0.72f, Path.Direction.CW);
                fill(c, h, p);
                break;
            case 9:
                PATH.addRect(cx - r * 0.66f, cy - r * 0.66f, cx + r * 0.66f, cy + r * 0.66f, Path.Direction.CW);
                stroke(c, r * 0.3f, h, p);
                break;
            case 10:
                PATH.addCircle(cx, cy, r * 0.82f, Path.Direction.CW);
                fill(c, h, p);
                break;
            case 11:
                PATH.moveTo(cx, cy - r * 0.85f);
                PATH.lineTo(cx + r * 0.85f, cy + r * 0.72f);
                PATH.lineTo(cx - r * 0.85f, cy + r * 0.72f);
                PATH.close();
                fill(c, h, p);
                break;
            case 12:
                PATH.moveTo(cx - r * 0.8f, cy - r * 0.38f);
                PATH.lineTo(cx + r * 0.8f, cy - r * 0.38f);
                PATH.moveTo(cx - r * 0.8f, cy + r * 0.38f);
                PATH.lineTo(cx + r * 0.8f, cy + r * 0.38f);
                stroke(c, r * 0.4f, h, p);
                break;
            case 13:
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.PI / 3;
                    float x = cx + (float) Math.cos(a) * r * 0.95f;
                    float y = cy + (float) Math.sin(a) * r * 0.95f;
                    if (i == 0) PATH.moveTo(x, y); else PATH.lineTo(x, y);
                }
                PATH.close();
                fill(c, h, p);
                break;
            case 14:
                PATH.addCircle(cx, cy, r * 0.78f, Path.Direction.CW);
                stroke(c, r * 0.26f, h, p);
                PATH.reset();
                PATH.addCircle(cx, cy, r * 0.3f, Path.Direction.CW);
                fill(c, h, p);
                break;
            case 15:
                PATH.moveTo(cx - r * 0.7f, cy - r * 0.85f);
                PATH.lineTo(cx + r * 0.9f, cy);
                PATH.lineTo(cx - r * 0.7f, cy + r * 0.85f);
                PATH.close();
                fill(c, h, p);
                break;
            case 16:
                for (int i = 0; i < 5; i++) {
                    double a = -Math.PI / 2 + i * 2 * Math.PI / 5;
                    float x = cx + (float) Math.cos(a) * r * 0.95f;
                    float y = cy + (float) Math.sin(a) * r * 0.95f;
                    if (i == 0) PATH.moveTo(x, y); else PATH.lineTo(x, y);
                }
                PATH.close();
                fill(c, h, p);
                break;
            case 17:
                OVAL.set(cx - r * 0.9f, cy + r * 0.45f - r * 0.9f, cx + r * 0.9f, cy + r * 0.45f + r * 0.9f);
                PATH.moveTo(cx - r * 0.9f, cy + r * 0.45f);
                PATH.arcTo(OVAL, 180f, 180f);
                PATH.close();
                fill(c, h, p);
                break;
            case 18:
                PATH.moveTo(cx, cy - r * 0.8f);
                PATH.lineTo(cx + r * 0.8f, cy + r * 0.65f);
                PATH.lineTo(cx - r * 0.8f, cy + r * 0.65f);
                PATH.close();
                stroke(c, r * 0.3f, h, p);
                break;
            case 19:
                PATH.moveTo(cx, cy - r * 0.85f);
                PATH.lineTo(cx + r * 0.7f, cy);
                PATH.lineTo(cx, cy + r * 0.85f);
                PATH.lineTo(cx - r * 0.7f, cy);
                PATH.close();
                stroke(c, r * 0.3f, h, p);
                break;
            case 20:
                PATH.moveTo(cx, cy - r * 0.95f);
                PATH.lineTo(cx + r * 0.85f, cy);
                PATH.lineTo(cx + r * 0.32f, cy);
                PATH.lineTo(cx + r * 0.32f, cy + r * 0.9f);
                PATH.lineTo(cx - r * 0.32f, cy + r * 0.9f);
                PATH.lineTo(cx - r * 0.32f, cy);
                PATH.lineTo(cx - r * 0.85f, cy);
                PATH.close();
                fill(c, h, p);
                break;
            case 21:
                PATH_A.reset();
                PATH_A.addCircle(cx, cy, r * 0.88f, Path.Direction.CW);
                PATH_B.reset();
                PATH_B.addCircle(cx + r * 0.5f, cy - r * 0.12f, r * 0.72f, Path.Direction.CW);
                PATH.op(PATH_A, PATH_B, Path.Op.DIFFERENCE);
                fill(c, h, p);
                break;
            case 22:
                PATH.addCircle(cx - r * 0.66f, cy, r * 0.27f, Path.Direction.CW);
                PATH.addCircle(cx, cy, r * 0.27f, Path.Direction.CW);
                PATH.addCircle(cx + r * 0.66f, cy, r * 0.27f, Path.Direction.CW);
                fill(c, h, p);
                break;
            case 23:
                PATH.moveTo(cx - r * 0.7f, cy - r * 0.85f);
                PATH.lineTo(cx - r * 0.12f, cy - r * 0.85f);
                PATH.lineTo(cx - r * 0.12f, cy + r * 0.28f);
                PATH.lineTo(cx + r * 0.85f, cy + r * 0.28f);
                PATH.lineTo(cx + r * 0.85f, cy + r * 0.85f);
                PATH.lineTo(cx - r * 0.7f, cy + r * 0.85f);
                PATH.close();
                fill(c, h, p);
                break;
            case 24:
                PATH.moveTo(cx - r * 0.85f, cy - r * 0.8f);
                PATH.lineTo(cx + r * 0.85f, cy - r * 0.8f);
                PATH.lineTo(cx + r * 0.85f, cy - r * 0.22f);
                PATH.lineTo(cx + r * 0.28f, cy - r * 0.22f);
                PATH.lineTo(cx + r * 0.28f, cy + r * 0.85f);
                PATH.lineTo(cx - r * 0.28f, cy + r * 0.85f);
                PATH.lineTo(cx - r * 0.28f, cy - r * 0.22f);
                PATH.lineTo(cx - r * 0.85f, cy - r * 0.22f);
                PATH.close();
                fill(c, h, p);
                break;
            case 25:
                for (int i = 0; i < 8; i++) {
                    double a = -Math.PI / 2 + i * Math.PI / 4;
                    float rad = (i % 2 == 0) ? r : r * 0.3f;
                    float x = cx + (float) Math.cos(a) * rad;
                    float y = cy + (float) Math.sin(a) * rad;
                    if (i == 0) PATH.moveTo(x, y); else PATH.lineTo(x, y);
                }
                PATH.close();
                fill(c, h, p);
                break;
            case 26:
                PATH.moveTo(cx - r * 0.85f, cy + r * 0.5f);
                PATH.lineTo(cx - r * 0.28f, cy - r * 0.5f);
                PATH.lineTo(cx + r * 0.28f, cy + r * 0.5f);
                PATH.lineTo(cx + r * 0.85f, cy - r * 0.5f);
                stroke(c, r * 0.3f, h, p);
                break;
            case 27:
                PATH.addRect(cx - r * 0.7f, cy - r * 0.7f, cx + r * 0.7f, cy + r * 0.7f, Path.Direction.CW);
                stroke(c, r * 0.26f, h, p);
                PATH.reset();
                PATH.addCircle(cx, cy, r * 0.22f, Path.Direction.CW);
                fill(c, h, p);
                break;
            case 28:
                PATH.moveTo(cx - r * 0.58f, cy - r * 0.78f);
                PATH.lineTo(cx - r * 0.58f, cy + r * 0.78f);
                PATH.moveTo(cx, cy - r * 0.78f);
                PATH.lineTo(cx, cy + r * 0.78f);
                PATH.moveTo(cx + r * 0.58f, cy - r * 0.78f);
                PATH.lineTo(cx + r * 0.58f, cy + r * 0.78f);
                stroke(c, r * 0.28f, h, p);
                break;
            case 29: {
                // damla: ustte sivri uc, altta yuvarlak govde (sivri uc daireye teget cizilir)
                PATH.addCircle(cx, cy + r * 0.28f, r * 0.64f, Path.Direction.CW);
                PATH.moveTo(cx, cy - r * 0.98f);
                PATH.lineTo(cx + r * 0.551f, cy - r * 0.045f);
                PATH.lineTo(cx - r * 0.551f, cy - r * 0.045f);
                PATH.close();
                fill(c, h, p);
                break;
            }
            case 30:
                // kum saati: ust ve alt kenari duz iki ucgen, ortada birlesir
                PATH.moveTo(cx - r * 0.75f, cy - r * 0.85f);
                PATH.lineTo(cx + r * 0.75f, cy - r * 0.85f);
                PATH.lineTo(cx - r * 0.75f, cy + r * 0.85f);
                PATH.lineTo(cx + r * 0.75f, cy + r * 0.85f);
                PATH.close();
                fill(c, h, p);
                break;
            default:
                text(c, String.valueOf(cls), cx, cy, r, h, p, false);
                break;
        }
    }

    private static void plateCircle(Canvas c, float cx, float cy, float rad, Paint p) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(PLATE);
        c.drawCircle(cx, cy, rad, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(rad * 0.075f);
        p.setColor(PLATE_FG);
        c.drawCircle(cx, cy, rad, p);
    }

    private static void platePill(Canvas c, float cx, float cy, float hw, float hh, Paint p) {
        OVAL.set(cx - hw, cy - hh, cx + hw, cy + hh);
        float rr = Math.min(hw, hh);
        p.setStyle(Paint.Style.FILL);
        p.setColor(PLATE);
        c.drawRoundRect(OVAL, rr, rr, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(hh * 0.09f);
        p.setColor(PLATE_FG);
        c.drawRoundRect(OVAL, rr, rr, p);
    }

    private static void stroke(Canvas c, float w, float h, Paint p) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(sEdge);
        p.setStrokeWidth(w + 2 * h);
        c.drawPath(PATH, p);
        p.setColor(sFill);
        p.setStrokeWidth(w);
        c.drawPath(PATH, p);
    }

    private static void fill(Canvas c, float h, Paint p) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(sEdge);
        p.setStrokeWidth(h * 2);
        c.drawPath(PATH, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(sFill);
        c.drawPath(PATH, p);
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
            edge = size * 0.21f;
            if (plate) platePill(c, cx, cy, p.measureText(s) / 2f + r * 0.2f, size * 0.62f, p);
        } else {
            float size = plate ? r * (s.length() > 1 ? 1.25f : 1.5f) : r * (s.length() > 1 ? 1.45f : 1.9f);
            p.setTextSize(size);
            edge = h * 2.2f;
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
