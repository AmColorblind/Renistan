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
    private volatile int scrW = 0; // gercek ekran boyutu (piksel): yakalamanin kapsadigi alan; 0 = bilinmiyor
    private volatile int scrH = 0;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] rect = new float[4];
    private final int[] loc = new int[2];

    OverlayView(Context context) {
        super(context);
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
        for (Detector.Item it : list) {
            float r = Detector.symbolRadius(it, sizeF) * sx;
            if (r < 6f) continue;
            SymbolPainter.draw(canvas, it.cls, style, it.x * sx - ox, it.y * sy - oy, r, paint, pl);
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
