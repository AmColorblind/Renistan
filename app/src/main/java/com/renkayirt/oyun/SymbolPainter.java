package com.renkayirt.oyun;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Renk siniflari icin sekil, harf veya sayi cizer. Hem yuzey hem liste ekrani kullanir. */
final class SymbolPainter {

    static final String[] NAMES = {"", "Beyaz", "Sarı", "Turuncu", "Somon (açık kırmızı)", "Koyu kırmızı",
            "Pembe", "Mor", "Mavi", "Açık mavi", "Koyu yeşil", "Yeşil", "Açık yeşil (lime)",
            "Turkuaz", "Fuşya (magenta)", "Kahverengi",
            "Lacivert", "Lavanta (açık mor)", "Soluk mavi-mor", "Nane yeşili", "Krem", "Şeftali",
            "Gül (soluk kırmızı)", "Eflatun (soluk mor-pembe)", "Zeytin (koyu sarı-yeşil)", "Koyu mor",
            "Koyu turkuaz", "Koyu fuşya (erik)", "Bej"};
    static final String[] LETTERS = {"", "B", "S", "T", "O", "K", "P", "M", "V", "A", "D", "Y", "L", "Z", "F", "N",
            "C", "H", "R", "\u03A0", "J", "\u0398", "W", "X", "\u03A9", "\u03A3", "\u0394", "\u03A6", "\u03A8"};
    /** Renk adinin 3 harfli kisaltmasi (Turkce). Sira NAMES ile ayni. */
    static final String[] CODES = {"", "BEY", "SAR", "TUR", "SOM", "KIR", "PEM", "MOR", "MAV", "AMV",
            "KYE", "YE\u015E", "LIM", "TKZ", "FU\u015E", "KAH",
            "LAC", "LAV", "SMM", "NAN", "KRE", "\u015EEF", "G\u00DCL", "EFL", "ZEY", "KMO",
            "KTZ", "ERK", "BEJ"};
    static final String[] SHAPE_NAMES = {"", "halka", "yıldız", "baklava", "kalp", "çarpı", "aşağı üçgen",
            "artı", "dolu kare", "boş kare", "dolu daire", "yukarı üçgen", "iki çizgi",
            "altıgen", "hedef", "sağ üçgen",
            "beşgen", "yarım daire", "boş üçgen", "boş baklava", "yukarı ok", "hilal", "üç nokta",
            "L harfi şekli", "T harfi şekli", "dört köşeli yıldız", "zikzak", "kare ve nokta", "üç dikey çizgi"};

    private static final int FILL = 0xFFE6E6E6;
    private static final int EDGE = 0xFF000000;
    private static final Path PATH = new Path();
    private static final Path PATH_A = new Path();
    private static final Path PATH_B = new Path();
    private static final RectF OVAL = new RectF();

    private SymbolPainter() { }

    static void draw(Canvas c, int cls, int style, float cx, float cy, float r, Paint p) {
        float h = r * 0.16f;
        if (style >= 1 && style <= 3) {
            // 1 = harf, 2 = sayi, 3 = 3 harfli kisaltma
            text(c, style == 1 ? LETTERS[cls] : style == 2 ? String.valueOf(cls) : CODES[cls], cx, cy, r, h, p);
            return;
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
            default:
                text(c, String.valueOf(cls), cx, cy, r, h, p);
                break;
        }
    }

    private static void stroke(Canvas c, float w, float h, Paint p) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(EDGE);
        p.setStrokeWidth(w + 2 * h);
        c.drawPath(PATH, p);
        p.setColor(FILL);
        p.setStrokeWidth(w);
        c.drawPath(PATH, p);
    }

    private static void fill(Canvas c, float h, Paint p) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(EDGE);
        p.setStrokeWidth(h * 2);
        c.drawPath(PATH, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(FILL);
        c.drawPath(PATH, p);
    }

    private static void text(Canvas c, String s, float cx, float cy, float r, float h, Paint p) {
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        float edge;
        if (s.length() >= 3) {
            // 3 harfli kisaltma: yazinin genisligi diger simgelerle ayni (2 x r) olsun, kenar yaziyla orantili
            p.setTextSize(r);
            float wd = p.measureText(s);
            float size = wd > 0f ? Math.min(r * 1.45f, 2f * r * r / wd) : r;
            p.setTextSize(size);
            edge = size * 0.15f;
        } else {
            p.setTextSize(r * (s.length() > 1 ? 1.45f : 1.9f));
            edge = h * 2.2f;
        }
        float y = cy - (p.descent() + p.ascent()) / 2f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(edge);
        p.setColor(EDGE);
        c.drawText(s, cx, y, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(FILL);
        c.drawText(s, cx, y, p);
        p.setFakeBoldText(false);
    }
}
