package com.renkayirt.sahne;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;

/**
 * Emulator testi icin sahne: duz renkli kareler, kucuk daireler, hareketli top.
 * Urun APK'sinin parcasi degildir. Sekiller ve renkler kendi uretimimizdir (telifsiz).
 * Intent ekleri: varyant (1 ya da 2: yerlesim), gurultu (arka plan hafifce nefes alir: canli ekran),
 * hareket (ustteki kucuk karelerin uzerinden, her kanala +30 ekleyen 20x20 piksellik nesne yavasca saga sola gider).
 */
public class SahneActivity extends Activity {
    private SahneView view;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new SahneView(this);
        setContentView(view);
        uygula(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        uygula(intent);
    }

    private void uygula(Intent i) {
        view.ayarla(i.getIntExtra("varyant", 1), i.getBooleanExtra("gurultu", false), i.getBooleanExtra("hareket", false));
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) {
            view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    static final class SahneView extends View {
        // Urun uygulamasinin sinif renklerine yakin 20 renk (RGB)
        private static final int[] RENK = {
                0xFFDD00, 0xFF8C00, 0xFF786E, 0xE6191E, 0xFFA0FF, 0x8C28C8, 0x1E5AFF, 0x78E6FA, 0x146E32, 0x28C83C,
                0xB4E614, 0x00C896, 0xE614AA, 0x96552D, 0x141E78, 0xBEA0FF, 0x8C96FF, 0x96EBAA, 0xFFF0A0, 0xFFC396};
        private final Paint p = new Paint();
        private final Paint add = new Paint();
        private int varyant = 1;
        private boolean gurultu;
        private boolean hareket;

        SahneView(Activity a) {
            super(a);
            add.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
            add.setColor(0xFF1E1E1E); // her kanala +30
        }

        void ayarla(int v, boolean g, boolean h) {
            varyant = v;
            gurultu = g;
            hareket = h;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth();
            int h = getHeight();
            long t = SystemClock.uptimeMillis();
            int g = 0x30;
            if (gurultu) g += Math.round(3f * (float) Math.sin(t * 2.0 * Math.PI / 3000.0)); // +-3 seviye: canli ekran
            c.drawColor(0xFF000000 | (g << 16) | (g << 8) | g);

            // 4 x 5 renkli kare (ekranin ust %29'u taranmaz; kareler altinda)
            float s = 0.17f * w;
            float gap = 0.03f * w;
            float x0 = (w - (4 * s + 3 * gap)) / 2f;
            float y0 = 0.31f * h;
            int kay = varyant == 2 ? 7 : 0;
            for (int r = 0; r < 5; r++) {
                for (int k = 0; k < 4; k++) {
                    int idx = (r * 4 + k + kay) % RENK.length;
                    float x = x0 + k * (s + gap) + (varyant == 2 ? 0.02f * w * (r % 2) : 0f);
                    float y = y0 + r * (s + gap);
                    p.setColor(0xFF000000 | RENK[idx]);
                    c.drawRect(x, y, x + s, y + s, p);
                    if ((r + k) % 3 == 0) { // bazi karolarda kosede kucuk ic daire
                        p.setColor(0xFF000000 | RENK[(idx + 9) % RENK.length]);
                        c.drawCircle(x + 0.75f * s, y + 0.25f * s, 0.2f * s, p);
                    }
                }
            }

            // altta iki sira kucuk kare: ustteki rahat boyda, alttaki taramanin alt sinirina yakin (kenara duyarli)
            float q = 0.07f * w;
            float q2 = 0.062f * w;
            for (int i = 0; i < 6; i++) {
                p.setColor(0xFF000000 | RENK[(i * 3 + kay) % RENK.length]);
                float x = w * (0.12f + 0.13f * i) + (varyant == 2 ? 0.02f * w : 0f);
                c.drawRect(x, 0.885f * h, x + q, 0.885f * h + q, p);
                p.setColor(0xFF000000 | RENK[(i * 3 + 5 + kay) % RENK.length]);
                float x2 = w * (0.15f + 0.13f * i) + (varyant == 2 ? 0.02f * w : 0f);
                c.drawRect(x2, 0.935f * h, x2 + q2, 0.935f * h + q2, p);
            }

            if (hareket) { // yavas giden kucuk parlak nesne (ucgen dalga, yaklasik 14 px/sn), ustteki kucuk karelerin hizasinda
                float ph = (float) ((t / 1000.0 / 43.0) % 2.0);
                if (ph > 1f) ph = 2f - ph;
                float bx = w * 0.08f + w * 0.84f * ph;
                float by = 0.885f * h + 0.008f * h;
                c.drawRect(bx, by, bx + 0.028f * w, by + 0.028f * w, add);
            }
            if (gurultu || hareket) postInvalidateOnAnimation();
        }
    }
}
