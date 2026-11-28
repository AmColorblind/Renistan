package com.renkayirt.oyun;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/** Renk siniflari icin sekil, harf veya sayi cizer. Hem yuzey hem liste ekrani kullanir. */
final class SymbolPainter {

    static final String[] NAMES = {"", "Beyaz", "Sarı", "Turuncu", "Somon (açık kırmızı)", "Koyu kırmızı",
            "Pembe", "Mor", "Mavi", "Açık mavi", "Koyu yeşil", "Yeşil", "Açık yeşil (lime)",
            "Turkuaz", "Fuşya (magenta)", "Kahverengi"};
    static final String[] LETTERS = {"", "B", "S", "T", "O", "K", "P", "M", "V", "A", "D", "Y", "L", "Z", "F", "N"};
    static final String[] SHAPE_NAMES = {"", "halka", "yıldız", "baklava", "kalp", "çarpı", "aşağı üçgen",
            "artı", "dolu kare", "boş kare", "dolu daire", "yukarı üçgen", "iki çizgi",
            "altıgen", "hedef", "sağ üçgen"};

    private static final int FILL = 0xFFE6E6E6;
    private static final int EDGE = 0xFF000000;
    private static final Path PATH = new Path();

    private SymbolPainter() { }

    static void draw(Canvas c, int cls, int style, float cx, float cy, float r, Paint p) {
        float h = r * 0.16f;
        if (style == 1 || style == 2) {
            text(c, style == 1 ? LETTERS[cls] : String.valueOf(cls), cx, cy, r, h, p);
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
        p.setTextSize(r * (s.length() > 1 ? 1.45f : 1.9f));
        float y = cy - (p.descent() + p.ascent()) / 2f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(h * 2.2f);
        p.setColor(EDGE);
        c.drawText(s, cx, y, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(FILL);
        c.drawText(s, cx, y, p);
        p.setFakeBoldText(false);
    }
}
