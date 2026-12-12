package com.renkayirt.kaydedici;

import android.app.Service;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.os.IBinder;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/** Baska bir uygulamanin ust katmani: tum ekrana %30 turuncu (mavi isik filtresi uygulamalari boyle yapar) ve sag ustte
 *  yuvarlak bir sohbet balonu. "kapat" ekstrasi ile kaldirilir. Dokunmalari gecirir. */
public class FiltreServisi extends Service {
    private View filtre, balon;

    @Override
    public int onStartCommand(Intent i, int f, int id) {
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (i != null && i.getBooleanExtra("kapat", false)) {
            kaldir(wm);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (filtre == null) {
            filtre = new View(this);
            filtre.setBackgroundColor(Color.argb(77, 255, 140, 0));
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
            wm.addView(filtre, lp);
            balon = new View(this) {
                final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

                @Override
                protected void onDraw(Canvas c) {
                    p.setColor(Color.rgb(30, 120, 255));
                    c.drawCircle(getWidth() / 2f, getHeight() / 2f, getWidth() / 2f, p);
                }
            };
            int d = (int) (64 * getResources().getDisplayMetrics().density);
            WindowManager.LayoutParams bp = new WindowManager.LayoutParams(d, d,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
            bp.gravity = Gravity.TOP | Gravity.END;
            bp.y = d * 3;
            wm.addView(balon, bp);
        }
        return START_NOT_STICKY;
    }

    private void kaldir(WindowManager wm) {
        try {
            if (filtre != null) wm.removeView(filtre);
            if (balon != null) wm.removeView(balon);
        } catch (Exception ignored) {
        }
        filtre = balon = null;
    }

    @Override
    public void onDestroy() {
        kaldir((WindowManager) getSystemService(WINDOW_SERVICE));
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
