package com.renkayirt.oyun;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.MotionEvent;
import android.view.View;

import java.io.OutputStream;
import java.util.HashSet;
import java.util.Set;

/** Olcum goruntusunu cizer: soluk ekran + her etiketin olctugu alanin sinir cizgisi + etiketler. */
final class SnapshotView extends View {
    private final Snapshot s;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap frame;
    private int sel = -1;            // secili etiket (dokunulan); -1 = hepsi
    private float lastSc = 1f, lastOx = 0f, lastOy = 0f;

    SnapshotView(Context c, Snapshot s) {
        super(c);
        this.s = s;
    }

    @Override
    protected void onDraw(Canvas c) {
        float sc = Math.min(getWidth() / (float) s.w, getHeight() / (float) s.h);
        float ox = (getWidth() - s.w * sc) / 2f, oy = (getHeight() - s.h * sc) / 2f;
        lastSc = sc;
        lastOx = ox;
        lastOy = oy;
        render(c, sc, ox, oy);
    }

    /** Bir etikete dokununca yalniz onun olctugu alan boyanir; bos yere dokununca hepsi. */
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) return true;
        if (e.getAction() != MotionEvent.ACTION_UP) return true;
        float x = (e.getX() - lastOx) / lastSc, y = (e.getY() - lastOy) / lastSc;
        int best = -1;
        float bd = Float.MAX_VALUE;
        for (int i = 0; i < s.items.size(); i++) {
            Detector.Item it = s.items.get(i);
            float d = (float) Math.hypot(it.x - x, it.y - y);
            float lim = Math.max(Detector.symbolRadius(it, s.sf) * 1.6f, 14f);
            if (d < lim && d < bd) { bd = d; best = i; }
        }
        sel = best == sel ? -1 : best;
        invalidate();
        return true;
    }

    /** Ayni cizimi verilen olcekte yapar (ekran ve PNG icin). */
    void render(Canvas c, float sc, float ox, float oy) {
        if (frame == null) frame = Bitmap.createBitmap(s.px, s.w, s.h, Bitmap.Config.ARGB_8888);
        c.save();
        c.translate(ox, oy);
        c.scale(sc, sc);
        paint.setFilterBitmap(false);
        c.drawBitmap(frame, 0f, 0f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x80000000); // soluk: cizgiler ve etiketler one ciksin
        c.drawRect(0f, 0f, s.w, s.h, paint);
        c.restore();

        if (s.photo) {
            // etiketi olan alanlar (secim varsa yalniz secili)
            Set<Integer> tagged = new HashSet<Integer>();
            for (int i = 0; i < s.items.size(); i++) {
                if (sel >= 0 && i != sel) continue;
                Detector.Item it = s.items.get(i);
                int r = s.regionAt(it.x, it.y);
                if (r >= 0) tagged.add(r);
            }
            Set<Integer> others = new HashSet<Integer>();
            for (int v : s.lab) if (v >= 0 && !tagged.contains(v)) others.add(v);
            // yumusak sinir cizgileri (kose kose degil; algilanan alanin bicimi)
            java.util.List<float[]> tl = AlanCizgisi.contours(s.lab, s.gw, s.gh, s.y0, s.cell, toArray(tagged), 2);
            java.util.List<float[]> ol = AlanCizgisi.contours(s.lab, s.gw, s.gh, s.y0, s.cell, toArray(others), 1);
            android.graphics.Path tp = path(tl, sc, ox, oy), op = path(ol, sc, ox, oy);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeCap(Paint.Cap.ROUND);
            if (sel >= 0) {
                // secili etiketin alani: yari saydam beyaz (delikler bos kalir)
                tp.setFillType(android.graphics.Path.FillType.EVEN_ODD);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0x80FFFFFF);
                c.drawPath(tp, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0x70FFFFFF);
            paint.setStrokeWidth(Math.max(1f, sc * 0.4f));
            c.drawPath(op, paint);
            paint.setColor(0xFF000000);
            paint.setStrokeWidth(Math.max(3f, sc * 1.6f));
            c.drawPath(tp, paint);
            paint.setColor(0xFFFFE600);
            paint.setStrokeWidth(Math.max(1.5f, sc * 0.8f));
            c.drawPath(tp, paint);
        } else {
            // Basit mod: alan haritasi yok; etiketin olctugu nesnenin kutusu
            for (int pass = 0; pass < 2; pass++) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(pass == 0 ? 0xFF000000 : 0xFFFFE600);
                paint.setStrokeWidth(pass == 0 ? Math.max(3f, sc * 1.6f) : Math.max(1.5f, sc * 0.8f));
                java.util.List<float[]> bl = new java.util.ArrayList<float[]>();
                for (int i = 0; i < s.items.size(); i++) {
                    if (sel >= 0 && i != sel) continue;
                    Detector.Item it = s.items.get(i);
                    bl.add(AlanCizgisi.roundedBox(it.x, it.y, it.w, it.h));
                }
                paint.setStrokeJoin(Paint.Join.ROUND);
                c.drawPath(path(bl, sc, ox, oy), paint);
            }
        }
        paint.setStyle(Paint.Style.FILL);
        for (Detector.Item it : s.items) {
            float r = Detector.symbolRadius(it, s.sf) * sc;
            SymbolPainter.draw(c, it.cls, s.style, ox + it.x * sc, oy + it.y * sc, r, paint, true);
        }
    }

    private static int[] toArray(Set<Integer> set) {
        int[] a = new int[set.size()];
        int k = 0;
        for (int v : set) a[k++] = v;
        return a;
    }

    private static android.graphics.Path path(java.util.List<float[]> loops, float sc, float ox, float oy) {
        android.graphics.Path p = new android.graphics.Path();
        for (float[] l : loops) {
            if (l.length < 6) continue;
            p.moveTo(ox + l[0] * sc, oy + l[1] * sc);
            for (int k = 2; k < l.length; k += 2) p.lineTo(ox + l[k] * sc, oy + l[k + 1] * sc);
            p.close();
        }
        return p;
    }

    /** PNG olarak Indirilenler'e kaydeder (Android 10+). Dosya adini, olmazsa null dondurur. Arka plan is parcaciginda cagrilir. */
    String savePng() {
        if (Build.VERSION.SDK_INT < 29) return null;
        float sc = 3f;
        Bitmap b = Bitmap.createBitmap(Math.round(s.w * sc), Math.round(s.h * sc), Bitmap.Config.ARGB_8888);
        render(new Canvas(b), sc, 0f, 0f);
        String name = "RenkAyirt-olcum-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                .format(new java.util.Date(s.time)) + ".png";
        return PngYaz.yaz(getContext().getApplicationContext(), b, name);
    }

    /** Yazma isi ayri (View olmayan) sinifta: Lint bunu arayuz is parcacigi saymaz; MainActivity ayri is parcaciginda cagirir. */
    static final class PngYaz {
        private PngYaz() {
        }

        static String yaz(android.content.Context c, Bitmap b, String name) {
            if (Build.VERSION.SDK_INT < 29) return null;
            try {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, "image/png");
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download");
                Uri u = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (u == null) return null;
                OutputStream os = c.getContentResolver().openOutputStream(u);
                if (os == null) return null;
                try {
                    b.compress(Bitmap.CompressFormat.PNG, 100, os);
                } finally {
                    os.close();
                }
                return name;
            } catch (Exception e) {
                return null;
            } finally {
                b.recycle();
            }
        }
    }
}
