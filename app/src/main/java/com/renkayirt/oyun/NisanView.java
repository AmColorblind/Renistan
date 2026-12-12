package com.renkayirt.oyun;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * Nisangah (7 Aralik 2026, Hasan: "suruklenebilir olsun, yaninda kucuk bir buyutec; artinin nereye geldigini bilmek
 * icin, parmagin altinda kalir"). Tek pencere: ustte buyutec (artinin altindaki yer buyutulmus), altinda renk kodu ve
 * adi, en altta arti. Arti ekranin ust kenarina yakinsa duzen ters doner (arti ustte, buyutec altta).
 *
 * Ekran yakalamada bu pencere de yakalanan goruntuye girer: artinin ortasi bos birakilir (kollar GAP_DP'den baslar) ve
 * buyutec artidan uzaktadir; okunan nokta (3x3 yakalama pikseli) ve buyutulen bolge (ZR) temiz kalir.
 * Pencere yeri ve arti noktasi CaptureService'te; bu sinif yalniz cizer ve dokunusu iletir.
 */
final class NisanView extends View {
    /** Buyutulen bolgenin yaricapi (yakalama pikseli): (2*ZR+1) x (2*ZR+1) kare. */
    static final int ZR = 12;
    static final int ZN = 2 * ZR + 1;
    static final float W_DP = 176f, H_DP = 290f;
    private static final float LOUPE_R_DP = 64f;      // buyutec yaricapi
    private static final float CROSS_FROM_EDGE_DP = 58f; // arti merkezinin pencere kenarina uzakligi
    private static final float GAP_DP = 19f;          // arti ortasindaki bosluk (okunan nokta ve buyutulen bolge temiz kalsin)
    private static final float ARM_DP = 42f;          // arti kolunun bittigi yer (merkezden)

    interface Host {
        void nisanMove(float dx, float dy);
        void nisanClose();
    }

    private final Host host;
    private final float d;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pix = new Paint(); // filtresiz: buyutulen pikseller keskin kare
    private final Path clip = new Path();
    private final RectF rf = new RectF();
    private Bitmap zoomBmp;
    private volatile int[] zoom;      // ZN x ZN ARGB (null: henuz kare yok)
    private volatile int cls;         // 0: okunamadi
    private boolean flip;             // true: arti ustte, buyutec altta
    private float crossX = -1f;       // artinin pencere icindeki x'i (-1: orta). Kenarda pencere ekranda kalir, arti kayar.
    private float downX, downY, lastX, lastY;
    private boolean onClose;
    private long downAt;
    private final Seslendir ses; // Ozellik.SESLI_SOYLE: parmak kalkinca renk adi sesli (null: kapali)

    NisanView(Context c, Host h) {
        super(c);
        host = h;
        d = c.getResources().getDisplayMetrics().density;
        pix.setFilterBitmap(false);
        pix.setAntiAlias(false);
        ses = Ozellik.SESLI_SOYLE ? new Seslendir(c) : null;
    }

    @Override
    protected void onDetachedFromWindow() {
        if (Ozellik.SESLI_SOYLE && ses != null) ses.kapat(); // nisangah kapandi ya da servis durdu: konusma motorunu birak
        super.onDetachedFromWindow();
    }

    int widthPx() {
        return Math.round(W_DP * d);
    }

    int heightPx() {
        return Math.round(H_DP * d);
    }

    /** Arti merkezinin pencere icindeki yeri (px). Buyutec hep pencerenin ortasinda; ekran kenarinda pencere ekranda
     *  kalir, arti pencere icinde yana kayar (buyutec ekranin disina tasmasin). */
    float crossOffX() {
        return crossX >= 0f ? crossX : widthPx() / 2f;
    }

    void setCrossX(float x) {
        if (x != crossX) {
            crossX = x;
            invalidate();
        }
    }

    float crossOffY(boolean flipped) {
        return flipped ? CROSS_FROM_EDGE_DP * d : heightPx() - CROSS_FROM_EDGE_DP * d;
    }

    /** Ekranin ust kenarina yakinsa ters duzen (pencere ekranin ustune tasmasin). */
    static boolean wantFlip(float crossScrY, float density) {
        return crossScrY < (H_DP - CROSS_FROM_EDGE_DP + 8f) * density;
    }

    void setFlip(boolean f) {
        if (f != flip) {
            flip = f;
            invalidate();
        }
    }

    boolean flipped() {
        return flip;
    }

    /** Yeni okuma (her is parcacigindan): buyutulen bolge ve rengin sinifi. */
    void setData(int[] z, int c) {
        zoom = z;
        cls = c;
        postInvalidate();
        if (Ozellik.SESLI_SOYLE && ses != null) ses.okundu(c);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float cx = w / 2f;               // buyutec ve yazi ortada
        float ax = crossOffX();          // arti
        float cy = crossOffY(flip);
        float lr = LOUPE_R_DP * d;
        float ly = flip ? getHeight() - (lr + 6f * d) : lr + 6f * d;
        // metin kutusu: buyutec ile arti arasinda
        float ty0 = flip ? ly - lr - 44f * d : ly + lr + 6f * d;
        float ty1 = ty0 + 38f * d;

        // buyutec
        int[] z = zoom;
        c.save();
        clip.reset();
        clip.addCircle(cx, ly, lr, Path.Direction.CW);
        c.clipPath(clip);
        if (z != null && z.length == ZN * ZN) {
            if (zoomBmp == null) zoomBmp = Bitmap.createBitmap(ZN, ZN, Bitmap.Config.ARGB_8888);
            zoomBmp.setPixels(z, 0, ZN, 0, 0, ZN, ZN);
            rf.set(cx - lr, ly - lr, cx + lr, ly + lr);
            c.drawBitmap(zoomBmp, null, rf, pix);
        } else {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF303030);
            c.drawCircle(cx, ly, lr, p);
        }
        c.restore();
        // buyutecte okunan 3x3 noktanin cercevesi (siyah + beyaz: her renkte gorunsun)
        float cell = 2f * lr / ZN;
        rf.set(cx - 1.5f * cell, ly - 1.5f * cell, cx + 1.5f * cell, ly + 1.5f * cell);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3.2f * d);
        p.setColor(0xFF000000);
        c.drawRect(rf, p);
        p.setStrokeWidth(1.4f * d);
        p.setColor(0xFFFFFFFF);
        c.drawRect(rf, p);
        // buyutec kenari
        p.setStrokeWidth(4f * d);
        p.setColor(0xFF000000);
        c.drawCircle(cx, ly, lr, p);
        p.setStrokeWidth(2f * d);
        p.setColor(0xFFFFE600);
        c.drawCircle(cx, ly, lr, p);

        // kapat dugmesi (buyutecin sag ust kosesi)
        float xr = 13f * d, xx = cx + lr * 0.78f, xy = ly - lr * 0.78f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF202020);
        c.drawCircle(xx, xy, xr, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f * d);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(xx, xy, xr, p);
        float k = xr * 0.42f;
        c.drawLine(xx - k, xy - k, xx + k, xy + k, p);
        c.drawLine(xx - k, xy + k, xx + k, xy - k, p);

        // renk kodu + adi
        int k2 = cls;
        String code = k2 > 0 ? SymbolPainter.code(k2) : "…";
        String name = k2 > 0 ? SymbolPainter.name(k2) : Dil.t("okunuyor", "reading");
        int par = name.indexOf(" (");
        if (par > 0) name = name.substring(0, par); // parantezli aciklama kutuya sigmaz
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xE0202020);
        rf.set(4f * d, ty0, w - 4f * d, ty1);
        c.drawRoundRect(rf, 8f * d, 8f * d, p);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(0xFFFFE600);
        String s = code + "  " + name;
        float ts = 17f * d;
        p.setTextSize(ts);
        float maxW = w - 14f * d;
        float tw = p.measureText(s);
        if (tw > maxW) p.setTextSize(ts * maxW / tw);
        c.drawText(s, w / 2f, (ty0 + ty1) / 2f - (p.descent() + p.ascent()) / 2f, p);
        p.setTypeface(Typeface.DEFAULT);

        // arti: ortasi bos, kollar siyah kenarli beyaz
        float g = GAP_DP * d, a = ARM_DP * d;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int pass = 0; pass < 2; pass++) {
            p.setStrokeWidth(pass == 0 ? 6f * d : 2.6f * d);
            p.setColor(pass == 0 ? 0xFF000000 : 0xFFFFFFFF);
            c.drawLine(ax - a, cy, ax - g, cy, p);
            c.drawLine(ax + g, cy, ax + a, cy, p);
            c.drawLine(ax, cy - a, ax, cy - g, p);
            c.drawLine(ax, cy + g, ax, cy + a, p);
        }
        p.setStrokeCap(Paint.Cap.BUTT);
        // tutma halkasi: parmakla tutulacak yer (artinin cevresi)
        p.setStrokeWidth(1.5f * d);
        p.setColor(0x90FFFFFF);
        c.drawCircle(ax, cy, a + 6f * d, p);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float lr = LOUPE_R_DP * d;
        float ly = flip ? getHeight() - (lr + 6f * d) : lr + 6f * d;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float xx = getWidth() / 2f + lr * 0.78f, xy = ly - lr * 0.78f;
                onClose = Math.hypot(e.getX() - xx, e.getY() - xy) < 22f * d;
                downX = lastX = e.getRawX();
                downY = lastY = e.getRawY();
                downAt = SystemClock.uptimeMillis();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (onClose && Math.hypot(e.getRawX() - downX, e.getRawY() - downY) < 20f * d) return true;
                onClose = false;
                float dx = e.getRawX() - lastX, dy = e.getRawY() - lastY;
                lastX = e.getRawX();
                lastY = e.getRawY();
                host.nisanMove(dx, dy);
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (onClose && SystemClock.uptimeMillis() - downAt < 1500) host.nisanClose();
                else if (Ozellik.SESLI_SOYLE && ses != null) ses.parmakKalkti(); // artinin altindaki rengi soyle
                onClose = false;
                return true;
            default:
                return true;
        }
    }
}
