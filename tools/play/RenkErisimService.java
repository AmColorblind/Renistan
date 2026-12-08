package com.renkayirt.oyun;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;
import java.util.concurrent.Executor;

/**
 * Play surumu: ekran goruntusunu erisilebilirlik servisinden verir (ErisimKoprusu.Provider).
 * Android 14+: on plandaki uygulama penceresi (takeScreenshotOfWindow) — bizim simge katmani goruntude YOK.
 * Android 11-13: tum ekran (takeScreenshot) — simge katmani goruntude VAR (mevcut maskeleme devam eder).
 * Hicbir sey kaydedilmez ya da gonderilmez; goruntu yalniz renk etiketleri icin telefonda islenir.
 * Yalniz Play derlemesine eklenir (tools/play/hazirla.py); GitHub APK'si erisilebilirlik bildirmez.
 */
public class RenkErisimService extends AccessibilityService implements ErisimKoprusu.Provider {
    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread workThread;
    private Handler work;
    private Executor workExec;
    private Bitmap frame;          // capW x capH birlestirme tuvali
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        workThread = new HandlerThread("renkayirt-erisim");
        workThread.start();
        work = new Handler(workThread.getLooper());
        workExec = new Executor() {
            @Override
            public void execute(Runnable r) {
                work.post(r);
            }
        };
        ErisimKoprusu.provider = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // olay gerekmiyor: yalniz pencere listesi ve ekran goruntusu kullanilir
    }

    @Override
    public void onInterrupt() {
        // geri bildirim servisi degiliz
    }

    @Override
    public boolean onUnbind(Intent intent) {
        clear();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        clear();
        super.onDestroy();
    }

    private void clear() {
        if (ErisimKoprusu.provider == this) ErisimKoprusu.provider = null;
        if (workThread != null) {
            workThread.quitSafely();
            workThread = null;
        }
    }

    @Override
    public void request(final int capW, final int capH, final int realW, final int realH, final ErisimKoprusu.Sink sink) {
        main.post(new Runnable() {
            @Override
            public void run() {
                try {
                    shoot(capW, capH, realW, realH, sink);
                } catch (Throwable t) {
                    sink.onFrame(null, false, 0, 0, 0, 0, "hata: " + t);
                }
            }
        });
    }

    private void shoot(final int capW, final int capH, final int realW, final int realH, final ErisimKoprusu.Sink sink) {
        if (Build.VERSION.SDK_INT >= 34) {
            AccessibilityWindowInfo target = topAppWindow();
            if (target != null) {
                final Rect r = new Rect();
                target.getBoundsInScreen(r);
                takeScreenshotOfWindow(target.getId(), workExec, new TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(ScreenshotResult result) {
                        deliver(result, r, true, capW, capH, realW, realH, sink);
                    }

                    @Override
                    public void onFailure(int code) {
                        sink.onFrame(null, false, 0, 0, 0, 0, "pencere hata " + code);
                    }
                });
                return;
            }
        }
        if (Build.VERSION.SDK_INT >= 30) {
            final Rect all = new Rect(0, 0, realW, realH);
            takeScreenshot(Display.DEFAULT_DISPLAY, workExec, new TakeScreenshotCallback() {
                @Override
                public void onSuccess(ScreenshotResult result) {
                    deliver(result, all, false, capW, capH, realW, realH, sink);
                }

                @Override
                public void onFailure(int code) {
                    sink.onFrame(null, false, 0, 0, 0, 0, "ekran hata " + code);
                }
            });
            return;
        }
        sink.onFrame(null, false, 0, 0, 0, 0, "Android 11 alti");
    }

    /** On plandaki uygulama penceresi: etkin / odakli olan, yoksa en buyuk. */
    private AccessibilityWindowInfo topAppWindow() {
        List<AccessibilityWindowInfo> ws = getWindows();
        if (ws == null) return null;
        AccessibilityWindowInfo best = null;
        long bestScore = -1L;
        for (AccessibilityWindowInfo w : ws) {
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            Rect r = new Rect();
            w.getBoundsInScreen(r);
            long score = (long) r.width() * (long) r.height();
            if (w.isActive()) score += 1L << 40;
            if (w.isFocused()) score += 1L << 39;
            if (score > bestScore) {
                bestScore = score;
                best = w;
            }
        }
        return best;
    }

    /** Donanim tamponunu tam ekran olceginde capW x capH tuvale yerlestirir (pencere disi siyah) ve gonderir. */
    private void deliver(ScreenshotResult res, Rect win, boolean clean, int capW, int capH, int realW, int realH,
                         ErisimKoprusu.Sink sink) {
        HardwareBuffer hb = null;
        Bitmap hw = null;
        Bitmap sw = null;
        try {
            hb = res.getHardwareBuffer();
            hw = Bitmap.wrapHardwareBuffer(hb, res.getColorSpace());
            if (hw == null) {
                sink.onFrame(null, false, 0, 0, 0, 0, "cevrilemedi");
                return;
            }
            sw = hw.copy(Bitmap.Config.ARGB_8888, false);
            if (frame == null || frame.getWidth() != capW || frame.getHeight() != capH) {
                frame = Bitmap.createBitmap(capW, capH, Bitmap.Config.ARGB_8888);
            }
            float sx = capW / (float) realW, sy = capH / (float) realH;
            Canvas c = new Canvas(frame);
            c.drawColor(Color.BLACK);
            RectF dst = new RectF(win.left * sx, win.top * sy, win.right * sx, win.bottom * sy);
            c.drawBitmap(sw, null, dst, paint);
            int[] argb = new int[capW * capH];
            frame.getPixels(argb, 0, capW, 0, 0, capW, capH);
            sink.onFrame(argb, clean, Math.round(dst.left), Math.round(dst.top), Math.round(dst.right), Math.round(dst.bottom),
                    null);
        } catch (Throwable t) {
            sink.onFrame(null, false, 0, 0, 0, 0, "hata: " + t);
        } finally {
            if (sw != null) sw.recycle();
            if (hw != null) hw.recycle();
            if (hb != null) hb.close();
        }
    }
}
