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
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayDeque;
import java.util.Arrays;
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
        android.util.Log.i("RenkAyirt", "Erisilebilirlik servisi: baglandi");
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
        android.util.Log.i("RenkAyirt", "Erisilebilirlik servisi: baglanti birakildi (onUnbind)");
        clear();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        android.util.Log.i("RenkAyirt", "Erisilebilirlik servisi: kapandi (onDestroy)");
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
                    sink.onFrame(null, false, 0, 0, 0, 0, "hata: " + t, null);
                }
            }
        });
    }

    private void shoot(final int capW, final int capH, final int realW, final int realH, final ErisimKoprusu.Sink sink) {
        if (Ozellik.UYGULAMAYA_GORE_KAPALI && UygulamaKapali.yalnizPaket) {
            // "Kapali" uygulama (UygulamaKapali.java): ekran goruntusu alma, yalniz on plandaki uygulamanin adini ver
            AccessibilityWindowInfo w = topAppWindow();
            ErisimKoprusu.Extra ex = w != null ? extraOf(w, capW / (float) realW, capH / (float) realH)
                    : new ErisimKoprusu.Extra();
            sink.onFrame(null, false, 0, 0, 0, 0, "kapali uygulama", ex);
            return;
        }
        if (Build.VERSION.SDK_INT >= 34) {
            AccessibilityWindowInfo target = topAppWindow();
            if (target != null) {
                final Rect r = new Rect();
                target.getBoundsInScreen(r);
                final ErisimKoprusu.Extra ex = extraOf(target, capW / (float) realW, capH / (float) realH);
                takeScreenshotOfWindow(target.getId(), workExec, new TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(ScreenshotResult result) {
                        deliver(result, r, true, capW, capH, realW, realH, sink, ex);
                    }

                    @Override
                    public void onFailure(int code) {
                        ex.secure = code == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW;
                        ex.boxes = null;
                        sink.onFrame(null, false, 0, 0, 0, 0, "pencere hata " + code, ex);
                    }
                });
                return;
            }
        }
        if (Build.VERSION.SDK_INT >= 30) {
            final Rect all = new Rect(0, 0, realW, realH);
            AccessibilityWindowInfo target = topAppWindow();
            final ErisimKoprusu.Extra ex = target != null ? extraOf(target, capW / (float) realW, capH / (float) realH)
                    : new ErisimKoprusu.Extra();
            takeScreenshot(Display.DEFAULT_DISPLAY, workExec, new TakeScreenshotCallback() {
                @Override
                public void onSuccess(ScreenshotResult result) {
                    deliver(result, all, false, capW, capH, realW, realH, sink, ex);
                }

                @Override
                public void onFailure(int code) {
                    sink.onFrame(null, false, 0, 0, 0, 0, "ekran hata " + code, ex);
                }
            });
            return;
        }
        sink.onFrame(null, false, 0, 0, 0, 0, "Android 11 alti", null);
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

    /**
     * Pencerenin paketi, basligi ve (Basit modda) dugme / kutu sinirlari. Sinirlar: ekranda gorunen, dokunulabilir ya da
     * cocugu olmayan, en az ~20 dp ve ekranin en fazla dortte biri kadar dugumler; en fazla 400 dugum gezilir, 160 kutu.
     */
    private ErisimKoprusu.Extra extraOf(AccessibilityWindowInfo w, float sx, float sy) {
        ErisimKoprusu.Extra ex = new ErisimKoprusu.Extra();
        try {
            CharSequence t = w.getTitle();
            ex.title = t == null ? null : t.toString();
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null) return ex;
            CharSequence pk = root.getPackageName();
            ex.pkg = pk == null ? null : pk.toString();
            if (!ErisimKoprusu.wantBoxes) return ex;
            float minSide = 20f * getResources().getDisplayMetrics().density;
            Rect scr = new Rect();
            w.getBoundsInScreen(scr);
            long maxArea = (long) scr.width() * (long) scr.height() / 4L;
            float[] out = new float[4 * 160];
            int n = 0, visited = 0;
            ArrayDeque<AccessibilityNodeInfo> q = new ArrayDeque<AccessibilityNodeInfo>();
            q.add(root);
            Rect r = new Rect();
            while (!q.isEmpty() && visited < 400 && n < 160) {
                AccessibilityNodeInfo nd = q.poll();
                visited++;
                if (nd == null || !nd.isVisibleToUser()) continue;
                nd.getBoundsInScreen(r);
                int cc = nd.getChildCount();
                boolean leafish = cc == 0 || nd.isClickable() || nd.isCheckable();
                if (leafish && r.width() >= minSide && r.height() >= minSide && (long) r.width() * r.height() <= maxArea) {
                    out[n * 4] = r.left * sx;
                    out[n * 4 + 1] = r.top * sy;
                    out[n * 4 + 2] = r.right * sx;
                    out[n * 4 + 3] = r.bottom * sy;
                    n++;
                }
                for (int i = 0; i < cc && q.size() < 400; i++) {
                    AccessibilityNodeInfo ch = nd.getChild(i);
                    if (ch != null) q.add(ch);
                }
            }
            ex.boxes = Arrays.copyOf(out, n * 4);
        } catch (Throwable t) {
            // dugum bilgisi alinamadi: yalniz goruntuyle devam
        }
        return ex;
    }

    /** Donanim tamponunu tam ekran olceginde capW x capH tuvale yerlestirir (pencere disi siyah) ve gonderir. */
    private void deliver(ScreenshotResult res, Rect win, boolean clean, int capW, int capH, int realW, int realH,
                         ErisimKoprusu.Sink sink, ErisimKoprusu.Extra ex) {
        if (Build.VERSION.SDK_INT < 30) { // yalniz Android 11+ yollarindan cagrilir; Lint NewApi (12 Aralik) icin acik koruma
            sink.onFrame(null, false, 0, 0, 0, 0, "eski android", ex);
            return;
        }
        HardwareBuffer hb = null;
        Bitmap hw = null;
        Bitmap sw = null;
        try {
            hb = res.getHardwareBuffer();
            hw = Bitmap.wrapHardwareBuffer(hb, res.getColorSpace());
            if (hw == null) {
                sink.onFrame(null, false, 0, 0, 0, 0, "cevrilemedi", ex);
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
                    null, ex);
        } catch (Throwable t) {
            sink.onFrame(null, false, 0, 0, 0, 0, "hata: " + t, ex);
        } finally {
            if (sw != null) sw.recycle();
            if (hw != null) hw.recycle();
            if (hb != null) hb.close();
        }
    }
}
