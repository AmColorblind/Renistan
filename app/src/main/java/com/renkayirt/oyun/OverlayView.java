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
    private volatile int style = 0;
    private volatile float sizeF = 1f;
    private volatile int badge = 0; // Fotograf modu: ekranin cogunu kaplayan rengin sinifi (0 = yok)
    private volatile boolean plate = false; // koyu plakali cizim (ayarlarda "Simge zemini")
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] rect = new float[4];

    OverlayView(Context context) {
        super(context);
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
        float sx = getWidth() / (float) capW;
        float sy = getHeight() / (float) capH;
        for (Detector.Item it : list) {
            float r = Detector.symbolRadius(it, sizeF) * sx;
            if (r < 6f) continue;
            SymbolPainter.draw(canvas, it.cls, style, it.x * sx, it.y * sy, r, paint, pl);
        }
        int b = badge;
        if (b > 0) {
            // Kose rozeti: koyu yuvarlak kose kutu icinde, ekranin cogunu kaplayan rengin simgesi
            PhotoDetector.badgeRect(capW, capH, rect);
            float l = rect[0] * sx, t = rect[1] * sy, rr = rect[2] * sx, bt = rect[3] * sy;
            float side = rr - l;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xD0101010);
            canvas.drawRoundRect(l, t, rr, bt, side * 0.18f, side * 0.18f, paint);
            SymbolPainter.draw(canvas, b, style, (l + rr) / 2f, (t + bt) / 2f, side * 0.3f, paint, pl);
        }
    }
}
