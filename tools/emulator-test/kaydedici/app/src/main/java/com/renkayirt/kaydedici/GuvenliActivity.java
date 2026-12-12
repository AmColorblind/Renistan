package com.renkayirt.kaydedici;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;

/** FLAG_SECURE ekran (banka / film uygulamasi taklidi): kirmizi, yesil, mavi, sari dort buyuk karo. */
public class GuvenliActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(new View(this) {
            final Paint p = new Paint();

            @Override
            protected void onDraw(Canvas c) {
                int w = getWidth(), h = getHeight();
                int[] renk = {Color.rgb(220, 30, 30), Color.rgb(30, 170, 60), Color.rgb(40, 80, 220), Color.rgb(240, 210, 30)};
                for (int i = 0; i < 4; i++) {
                    p.setColor(renk[i]);
                    int x = (i % 2) * w / 2, y = (i / 2) * h / 2;
                    c.drawRect(x + 20, y + 20, x + w / 2 - 20, y + h / 2 - 20, p);
                }
            }
        });
    }
}
