package com.renkayirt.oyun;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

/**
 * Desen gosterimi (8 Aralik 2026, Hasan: "SYH yerine hepsi kendine ozgu sekillerde tarali alanlar"). Etiket yerine her
 * renk alani kendi deseniyle taranir. Kendi tasarimimiz (telifsiz), ogrenmesi kolay iki kural:
 *  - DESENIN TURU = renk AILESI (ColorGroups): Kirmizilar "/" cizgi, Turuncular "\\" cizgi, Sarilar nokta,
 *    Yesiller dikey cizgi, Turkuazlar capraz kafes (X), Maviler yatay cizgi, Morlar arti kafes (+), Pembeler halka,
 *    Kahveler zikzak, Beyaz-gri-siyah kisa tire.
 *  - KALINLIK = ailedeki ACIKLIK sirasi: acik renk ince ve seyrek, koyu renk kalin ve sik.
 * Cizgiler siyah kenarli beyazdir: acik ve koyu her renkte gorunur, alttaki renk aralardan gorunmeye devam eder.
 */
final class Desen {
    private static final BitmapShader[] CACHE = new BitmapShader[64];
    private static float cachedDensity;

    private Desen() { }

    private static final String[] AD_TR = {"/ eğik çizgi", "\\ eğik çizgi", "nokta", "dikey çizgi", "çapraz kafes",
            "yatay çizgi", "artı kafes", "halka", "zikzak", "kısa tire"};
    private static final String[] AD_EN = {"/ lines", "\\ lines", "dots", "vertical lines", "cross-hatch",
            "horizontal lines", "grid", "rings", "zigzag", "dashes"};

    /** Ailenin deseninin adi (dile gore). */
    static String name(int family) {
        if (family < 0 || family >= AD_TR.length) return "";
        return Dil.en ? AD_EN[family] : AD_TR[family];
    }

    /** Sinifin ailesi (0..9) ve ailedeki koyuluk seviyesi (0 acik, 1 orta, 2 koyu). Bulunamazsa {-1, 0}. */
    static int[] familyLevel(int cls) {
        for (int f = 0; f < ColorGroups.MEMBERS.length; f++) {
            int[] m = ColorGroups.MEMBERS[f];
            for (int k = 0; k < m.length; k++) {
                if (m[k] == cls) {
                    int lvl = m.length <= 1 ? 1 : Math.round(2f * k / (m.length - 1));
                    return new int[]{f, lvl};
                }
            }
        }
        return new int[]{-1, 0};
    }

    /** Sinifin desen boyasi (onbellekli; desen ekrana sabitlenir, kaydirinca kaymaz). */
    static synchronized BitmapShader shader(int cls, float density) {
        if (density != cachedDensity) {
            java.util.Arrays.fill(CACHE, null);
            cachedDensity = density;
        }
        if (cls < 0 || cls >= CACHE.length) return null;
        if (CACHE[cls] == null) {
            Bitmap b = tile(cls, density);
            if (b == null) return null;
            CACHE[cls] = new BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        }
        return CACHE[cls];
    }

    /** Alani (yol, EVEN_ODD delikli olabilir) sinifin deseniyle doldurur. */
    static void fill(Canvas c, Path area, int cls, float density, Paint p) {
        BitmapShader sh = shader(cls, density);
        if (sh == null) return;
        p.setStyle(Paint.Style.FILL);
        p.setShader(sh);
        c.drawPath(area, p);
        p.setShader(null);
    }

    /** Desen karesi: T x T piksel, tekrarlaninca kesintisiz. */
    static Bitmap tile(int cls, float d) {
        int[] fl = familyLevel(cls);
        int f = fl[0], lvl = fl[1];
        if (f < 0) return null;
        float sp = (15f - 2.5f * lvl) * d;                 // aralik: koyuda sik
        int t = Math.max(6, Math.round(sp));
        float w = (1.1f + 0.9f * lvl) * d;                 // cizgi kalinligi: koyuda kalin
        Bitmap b = Bitmap.createBitmap(t, t, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeCap(Paint.Cap.BUTT);
        for (int pass = 0; pass < 2; pass++) {
            boolean edge = pass == 0;
            p.setColor(edge ? 0xFF000000 : 0xFFFFFFFF);
            float sw = edge ? w + 1.6f * d : w;
            p.setStrokeWidth(sw);
            p.setStyle(Paint.Style.STROKE);
            switch (f) {
                case 0: // Kirmizilar: "/"
                    diag(c, t, p, true);
                    break;
                case 1: // Turuncular: "\"
                    diag(c, t, p, false);
                    break;
                case 2: { // Sarilar: nokta
                    float r = (1.6f + 0.9f * lvl) * d + (edge ? 0.8f * d : 0f);
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(t / 2f, t / 2f, r, p);
                    break;
                }
                case 3: // Yesiller: dikey
                    c.drawLine(t / 2f, -1, t / 2f, t + 1, p);
                    break;
                case 4: // Turkuazlar: capraz kafes
                    diag(c, t, p, true);
                    diag(c, t, p, false);
                    break;
                case 5: // Maviler: yatay
                    c.drawLine(-1, t / 2f, t + 1, t / 2f, p);
                    break;
                case 6: // Morlar: arti kafes
                    c.drawLine(t / 2f, -1, t / 2f, t + 1, p);
                    c.drawLine(-1, t / 2f, t + 1, t / 2f, p);
                    break;
                case 7: { // Pembeler: halka
                    float r = t * 0.26f;
                    c.drawCircle(t / 2f, t / 2f, r, p);
                    break;
                }
                case 8: { // Kahveler: zikzak
                    Path z = new Path();
                    z.moveTo(-1, t * 0.72f);
                    z.lineTo(t / 2f, t * 0.28f);
                    z.lineTo(t + 1, t * 0.72f);
                    p.setStrokeJoin(Paint.Join.MITER);
                    c.drawPath(z, p);
                    break;
                }
                default: // Beyaz, gri, siyah: kisa tire (tugla dizisi)
                    c.drawLine(t * 0.2f, t * 0.3f, t * 0.8f, t * 0.3f, p);
                    c.drawLine(-1, t * 0.8f, t * 0.3f, t * 0.8f, p);
                    c.drawLine(t * 0.7f, t * 0.8f, t + 1, t * 0.8f, p);
                    break;
            }
        }
        return b;
    }

    /** 45 derece cizgiler, karede kesintisiz: c = 0, t, 2t dogrulari. */
    private static void diag(Canvas c, int t, Paint p, boolean up) {
        for (int k = -1; k <= 1; k++) {
            float o = k * t;
            if (up) c.drawLine(o - 1, t + 1, o + t + 1, -1, p);      // "/"
            else c.drawLine(o - 1, -1, o + t + 1, t + 1, p);         // "\"
        }
    }

    /**
     * Karmasik modun desen alanlari: algilayicinin tum alanlari; en az 12 kare (~15 dp kare), karenin en fazla yarisi,
     * kose rozetindeki baskin renk haric; Renk avcisi (hunt >= 0) ve Karistirdigim renkler (confused != 0) suzgeci;
     * buyukten kucuge en fazla 60 alan. regs: her alanin halkalari (dis + delikler), cls: sinifi.
     */
    static void photoRegions(final PhotoDetector pd, int hunt, long confused, int badge,
                             java.util.List<java.util.List<float[]>> regs, java.util.List<Integer> cls) {
        int[] geo = new int[4];
        int[] lab = pd.regionMap(geo);
        if (lab == null) return;
        int n = pd.regionCount();
        int total = geo[0] * geo[1];
        Integer[] order = new Integer[n];
        int m = 0;
        for (int r = 0; r < n; r++) {
            int c = pd.regionClass(r);
            int a = pd.regionArea(r);
            if (c <= 0 || c == badge || a < 12 || a * 2 > total) continue;
            if (hunt >= 0 && hunt < ColorGroups.MEMBERS.length && !ColorGroups.inFamily(c, hunt)) continue;
            if (confused != 0L && ((confused >> c) & 1L) == 0L) continue;
            order[m++] = r;
        }
        java.util.Arrays.sort(order, 0, m, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer x, Integer y) {
                return pd.regionArea(y) - pd.regionArea(x);
            }
        });
        for (int i = 0; i < m && i < 60; i++) {
            int r = order[i];
            java.util.List<float[]> loops = AlanCizgisi.contours(lab, geo[0], geo[1], geo[2], geo[3], new int[]{r}, 2);
            if (loops.isEmpty()) continue;
            regs.add(loops);
            cls.add(pd.regionClass(r));
        }
    }
}
