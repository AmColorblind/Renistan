package com.renkayirt.oyun;

import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;

/**
 * Etiket alaninin sinir cizgisi, RENK AILESINE OZGU cizgi turuyla (10 Aralik 2026, Hasan: "SYH gibi her renge ozel
 * cizgiler olsun"). Kendi tasarimimiz (telifsiz). Her cizgi siyah kenarli sari: her zeminde gorunur.
 *   Kirmizilar: uzun kesik      Turuncular: kesik-nokta     Sarilar: nokta
 *   Yesiller: duz               Turkuazlar: kisa kesik      Maviler: cift cizgi
 *   Morlar: kesik-iki nokta     Pembeler: halka zinciri     Kahveler: zikzak
 *   Beyaz-gri-siyah: ince cizgi + dik centik (demiryolu)
 */
final class RenkCizgisi {
    private static final int Y = 0xFFFFE600, K = 0xFF000000;
    private static final String[] AD_TR = {"uzun kesik", "kesik-nokta", "nokta", "düz", "kısa kesik", "çift çizgi",
            "kesik-iki nokta", "halka zinciri", "zikzak", "çentikli"};
    private static final String[] AD_EN = {"long dashes", "dash-dot", "dots", "solid", "short dashes", "double line",
            "dash-dot-dot", "ring chain", "zigzag", "ticks"};
    private static final PathMeasure PM = new PathMeasure();
    private static final float[] POS = new float[2], TAN = new float[2];

    private RenkCizgisi() { }

    /** Ailenin cizgi turunun adi (dile gore). */
    static String name(int family) {
        if (family < 0 || family >= AD_TR.length) return "";
        return Dil.en ? AD_EN[family] : AD_TR[family];
    }

    /** Kapali yolu (ekran koordinati) sinifin ailesine ozgu cizgiyle cizer. cls <= 0: duz cizgi. */
    static void draw(Canvas c, Path path, int cls, float d, Paint p) {
        drawFamily(c, path, cls > 0 ? ColorGroups.familyOf(cls) : -1, d, p);
    }

    static synchronized void drawFamily(Canvas c, Path path, int f, float d, Paint p) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setShader(null);
        float wo = 3.6f * d, wi = 1.7f * d;
        switch (f) {
            case 0:
                dashed(c, path, p, wo, wi, new float[]{9f * d, 5f * d});
                break;
            case 1:
                dashed(c, path, p, wo, wi, new float[]{9f * d, 4f * d, 2f * d, 4f * d});
                break;
            case 2: { // nokta: yuvarlak uclu cok kisa kesik
                p.setStrokeCap(Paint.Cap.ROUND);
                float[] iv = {0.1f, 6f * d};
                p.setPathEffect(new DashPathEffect(iv, 0f));
                stroke(c, path, p, K, 4.8f * d);
                stroke(c, path, p, Y, 2.8f * d);
                p.setPathEffect(null);
                p.setStrokeCap(Paint.Cap.BUTT);
                break;
            }
            case 4:
                dashed(c, path, p, wo, wi, new float[]{3.5f * d, 3.5f * d});
                break;
            case 5: // cift cizgi: kalin sari ortasinda siyah ince
                stroke(c, path, p, K, 6f * d);
                stroke(c, path, p, Y, 4.2f * d);
                stroke(c, path, p, K, 1.3f * d);
                break;
            case 6:
                dashed(c, path, p, wo, wi, new float[]{9f * d, 3.5f * d, 2f * d, 3.5f * d, 2f * d, 3.5f * d});
                break;
            case 7:
                rings(c, path, p, d);
                break;
            case 8:
                zigzag(c, path, p, d);
                break;
            case 9:
                ticks(c, path, p, d);
                break;
            default: // 3 (yesiller) ve bilinmeyen: duz
                stroke(c, path, p, K, wo);
                stroke(c, path, p, Y, wi);
                break;
        }
        p.setPathEffect(null);
        p.setStyle(Paint.Style.FILL);
    }

    private static void stroke(Canvas c, Path path, Paint p, int col, float w) {
        p.setColor(col);
        p.setStrokeWidth(w);
        c.drawPath(path, p);
    }

    /** Kesik cizgi: siyah kesikler sari kesiklerden biraz uzun (ucu da kenarli gorunsun). */
    private static void dashed(Canvas c, Path path, Paint p, float wo, float wi, float[] iv) {
        float e = (wo - wi) / 2f;
        float[] ko = new float[iv.length];
        for (int k = 0; k < iv.length; k += 2) {
            ko[k] = iv[k] + 2f * e;
            ko[k + 1] = Math.max(0.1f, iv[k + 1] - 2f * e);
        }
        p.setPathEffect(new DashPathEffect(ko, e));
        stroke(c, path, p, K, wo);
        p.setPathEffect(new DashPathEffect(iv, 0f));
        stroke(c, path, p, Y, wi);
        p.setPathEffect(null);
    }

    private static void rings(Canvas c, Path path, Paint p, float d) {
        float step = 7.5f * d, r = 2.4f * d;
        PM.setPath(path, true);
        do {
            float len = PM.getLength();
            int n = Math.max(3, Math.round(len / step));
            float st = len / n;
            for (int k = 0; k < n; k++) {
                PM.getPosTan(k * st, POS, TAN);
                p.setColor(K);
                p.setStrokeWidth(3.2f * d);
                c.drawCircle(POS[0], POS[1], r, p);
                p.setColor(Y);
                p.setStrokeWidth(1.4f * d);
                c.drawCircle(POS[0], POS[1], r, p);
            }
        } while (PM.nextContour());
    }

    private static void zigzag(Canvas c, Path path, Paint p, float d) {
        float step = 3.2f * d, amp = 2.4f * d;
        Path z = new Path();
        PM.setPath(path, true);
        do {
            float len = PM.getLength();
            int n = Math.max(4, Math.round(len / step));
            if (n % 2 == 1) n++;
            float st = len / n;
            for (int k = 0; k <= n; k++) {
                PM.getPosTan((k % n) * st, POS, TAN);
                float o = (k % 2 == 0 ? amp : -amp);
                float x = POS[0] - TAN[1] * o, y = POS[1] + TAN[0] * o;
                if (k == 0) z.moveTo(x, y);
                else z.lineTo(x, y);
            }
            z.close();
        } while (PM.nextContour());
        p.setStrokeJoin(Paint.Join.MITER);
        stroke(c, z, p, K, 3f * d);
        stroke(c, z, p, Y, 1.4f * d);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    private static void ticks(Canvas c, Path path, Paint p, float d) {
        stroke(c, path, p, K, 2.8f * d);
        stroke(c, path, p, Y, 1.2f * d);
        float step = 6f * d, h = 2.8f * d;
        Path t = new Path();
        PM.setPath(path, true);
        do {
            float len = PM.getLength();
            int n = Math.max(3, Math.round(len / step));
            float st = len / n;
            for (int k = 0; k < n; k++) {
                PM.getPosTan(k * st, POS, TAN);
                t.moveTo(POS[0] - TAN[1] * h, POS[1] + TAN[0] * h);
                t.lineTo(POS[0] + TAN[1] * h, POS[1] - TAN[0] * h);
            }
        } while (PM.nextContour());
        stroke(c, t, p, K, 2.6f * d);
        stroke(c, t, p, Y, 1.1f * d);
    }
}
