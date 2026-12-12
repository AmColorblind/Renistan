package com.renkayirt.oyun;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.Collections;
import java.util.List;

/** Ekranin tamamini kaplayan, dokunmaya kapali, sadece sembol ciziyen katman. */
final class OverlayView extends View {

    private volatile List<Detector.Item> items = Collections.emptyList();
    private volatile int capW = 1;
    private volatile int capH = 1;
    private volatile int style = SymbolPainter.STYLE_CODE;
    private volatile float sizeF = 1f;
    private volatile int badge = 0; // Fotograf modu: ekranin cogunu kaplayan rengin sinifi (0 = yok)
    private volatile boolean plate = false; // sari plakali cizim (ayarlarda "Simge zemini")
    // Etiket alani (yalniz erisilebilirlik + temiz kare): etiketin olctugu alanin yumusak sinir cizgileri (yakalama koordinati)
    private volatile java.util.List<float[]> areas = null;
    private volatile int[] areaCls = null; // her cizginin renk sinifi (cizgi turu); null: duz
    // Desen gosterimi (yalniz erisilebilirlik + temiz kare): her alanin halkalari (dis + delikler) ve renk sinifi
    private volatile java.util.List<java.util.List<float[]>> patRegs = null;
    private volatile int[] patCls = null;
    private final Paint patPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path patPath = new android.graphics.Path();
    private final android.graphics.Path areaPath = new android.graphics.Path();
    private volatile boolean measure = false; // "Olcumu goster": her etikete olctugu alanin cercevesi + olculen rengin kutusu
    private volatile int[] measureRgb = null;  // items ile ayni sirada, 0 = olculemedi
    private volatile int scrW = 0; // gercek ekran boyutu (piksel): yakalamanin kapsadigi alan; 0 = bilinmiyor
    private volatile int scrH = 0;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] rect = new float[4];
    private final int[] loc = new int[2];

    OverlayView(Context context) {
        super(context);
    }

    /** Eski katmanin cizim durumunu devral (FdBekcisi katmani yeniden kurunca etiketler kaybolmasin). */
    void devral(OverlayView o) {
        if (o == null) return;
        scrW = o.scrW;
        scrH = o.scrH;
        areas = o.areas;
        areaCls = o.areaCls;
        patRegs = o.patRegs;
        patCls = o.patCls;
        measure = o.measure;
        measureRgb = o.measureRgb;
        update(o.items, o.capW, o.capH, o.style, o.sizeF, o.badge, o.plate);
    }

    /** Gercek ekran boyutu. Olcek bundan alinir; katman boyundan alinmaz (asagiya bak: onDraw). */
    void setScreen(int w, int h) {
        scrW = w;
        scrH = h;
    }

    void update(List<Detector.Item> list, int cw, int ch, int st, float sf) {
        update(list, cw, ch, st, sf, 0);
    }

    void update(List<Detector.Item> list, int cw, int ch, int st, float sf, int badgeCls) {
        update(list, cw, ch, st, sf, badgeCls, plate);
    }

    /** Olcum gorunumunu ac / kapat; rgb = her ogenin cevresinden olculen renk (items ile ayni sira), update'ten ONCE cagrilir. */
    /** Etiket alani cizgilerini ayarla (null: cizme) ve yeniden ciz. */
    void setAreas(java.util.List<float[]> a) {
        setAreas(a, null);
    }

    /** Etiket alani cizgileri ve her cizginin renk sinifi (aileye ozgu cizgi turu, RenkCizgisi). */
    void setAreas(java.util.List<float[]> a, int[] cls) {
        if (a == null && areas == null) return;
        areaCls = cls;
        areas = a;
        postInvalidate();
    }

    /** Desenli alanlar (null: desen yok). regs.get(i): i. alanin halkalari (yakalama koordinati), cls[i]: renk sinifi. */
    void setPatterns(java.util.List<java.util.List<float[]>> regs, int[] cls) {
        if (regs == null && patRegs == null) return;
        patCls = cls;
        patRegs = regs;
        postInvalidate();
    }

    void setMeasure(boolean on, int[] rgb) {
        measure = on;
        measureRgb = rgb;
    }

    void update(List<Detector.Item> list, int cw, int ch, int st, float sf, int badgeCls, boolean plateOn) {
        plate = plateOn;
        items = list;
        capW = cw;
        capH = ch;
        style = st;
        sizeF = sf;
        badge = badgeCls;
        postInvalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        List<Detector.Item> list = items;
        boolean pl = plate;
        // Katman her zaman ekranin tamamini kaplamaz: gezinme cubugu aciksa pencere ekrandan cubuk kadar (~48 dp) kisa
        // kalir. Olcegi katman boyundan almak simgeleri ekranin altina dogru gittikce daha fazla yukari kaydirirdi
        // (kalp etiketi bu yuzden kalbin ustunde duruyordu). Dogrusu: olcek GERCEK ekran boyundan, konum da
        // katmanin ekrandaki yerinden (sol-ust kose) duzeltilir. Ekran boyutu bilinmiyorsa eski hesap.
        boolean known = scrW > 0 && scrH > 0;
        float sx = (known ? scrW : getWidth()) / (float) capW;
        float sy = (known ? scrH : getHeight()) / (float) capH;
        float ox = 0f, oy = 0f;
        if (known) {
            getLocationOnScreen(loc);
            ox = loc[0];
            oy = loc[1];
        }
        java.util.List<java.util.List<float[]>> pr = patRegs;
        int[] pc = patCls;
        if (pr != null && pc != null) {
            float dd = getResources().getDisplayMetrics().density;
            for (int i = 0; i < pr.size() && i < pc.length; i++) {
                patPath.reset();
                patPath.setFillType(android.graphics.Path.FillType.EVEN_ODD);
                for (float[] l : pr.get(i)) {
                    if (l.length < 6) continue;
                    patPath.moveTo(l[0] * sx - ox, l[1] * sy - oy);
                    for (int k = 2; k < l.length; k += 2) patPath.lineTo(l[k] * sx - ox, l[k + 1] * sy - oy);
                    patPath.close();
                }
                Desen.fill(canvas, patPath, pc[i], dd, patPaint);
            }
        }
        java.util.List<float[]> ar = areas;
        int[] ac = areaCls;
        if (ar != null && !ar.isEmpty()) {
            // siyah kenarli sari, renk ailesine ozgu cizgi turu (RenkCizgisi); etiketlerin altinda kalir
            float d = getResources().getDisplayMetrics().density;
            for (int i = 0; i < ar.size(); i++) {
                float[] l = ar.get(i);
                if (l.length < 6) continue;
                areaPath.reset();
                areaPath.moveTo(l[0] * sx - ox, l[1] * sy - oy);
                for (int k = 2; k < l.length; k += 2) areaPath.lineTo(l[k] * sx - ox, l[k + 1] * sy - oy);
                areaPath.close();
                RenkCizgisi.draw(canvas, areaPath, ac != null && i < ac.length ? ac[i] : 0, d, paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }
        for (Detector.Item it : list) {
            float r = Detector.symbolRadius(it, sizeF) * sx;
            if (r < 6f) continue;
            SymbolPainter.draw(canvas, it.cls, style, it.x * sx - ox, it.y * sy - oy, r, paint, pl);
        }
        int[] mr = measureRgb;
        if (measure && mr != null) {
            // Olcum gorunumu (hata ayiklama): etiketin olctugu alan (kutu) ve olculen renk (kose kutusu). Bu cizim de yakalanir;
            // yalniz bakmak icindir, uzun sure acik birakilmaz.
            float d = getResources().getDisplayMetrics().density;
            for (int i = 0; i < list.size() && i < mr.length; i++) {
                Detector.Item it = list.get(i);
                float l = (it.x - it.w / 2f) * sx - ox, t = (it.y - it.h / 2f) * sy - oy;
                float rr = (it.x + it.w / 2f) * sx - ox, bt = (it.y + it.h / 2f) * sy - oy;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3f * d);
                paint.setColor(0xFF000000);
                canvas.drawRect(l, t, rr, bt, paint);
                paint.setStrokeWidth(1.2f * d);
                paint.setColor(0xFFFFFFFF);
                canvas.drawRect(l, t, rr, bt, paint);
                if (mr[i] != 0) {
                    float sw = 13f * d;
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xFF000000 | mr[i]);
                    canvas.drawRect(l, t, l + sw, t + sw, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.5f * d);
                    paint.setColor(0xFF000000);
                    canvas.drawRect(l, t, l + sw, t + sw, paint);
                }
            }
            paint.setStyle(Paint.Style.FILL);
        }
        int b = badge;
        if (b > 0) {
            // Kose rozeti: koyu yuvarlak kose kutu icinde, ekranin cogunu kaplayan rengin simgesi
            PhotoDetector.badgeRect(capW, capH, rect);
            float l = rect[0] * sx - ox, t = rect[1] * sy - oy, rr = rect[2] * sx - ox, bt = rect[3] * sy - oy;
            float side = rr - l;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xD0101010);
            canvas.drawRoundRect(l, t, rr, bt, side * 0.18f, side * 0.18f, paint);
            SymbolPainter.draw(canvas, b, style, (l + rr) / 2f, (t + bt) / 2f, side * 0.3f, paint, pl);
        }
    }
}
