package com.renkayirt.oyun;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/**
 * DENEY (kalici ozellik degil). Soru: erisilebilirlik servisi, uygulamanin kendi penceresinin goruntusunu,
 * ustundeki katmanlar (bizim simge katmanimiz) OLMADAN alabiliyor mu? Alabilirse simgeler kendi kendini
 * gormez, geri besleme dongusu kalkar.
 *
 * Calisma: "Deneyi baslat" dugmesi restart() ile 3 dakikalik bir tur baslatir. Her 2 saniyede bir, ekran
 * aciksa, on plandaki uygulama penceresinin goruntusu istenir (Android 14: takeScreenshotOfWindow), 360 piksel
 * genislige kucultulur (detektorun gordugu boyut) ve sol ustte kucuk bir onizlemede gosterilir. Altinda sure,
 * boyut, pencere sahibi ve hata kodu yazar. Hicbir sey kaydedilmez, hicbir yere gonderilmez (uygulamada internet
 * izni yok). Onizlemeye dokunmak turu hemen bitirir.
 *
 * Android 14 altinda hicbir sey yapmaz. Android 14+ cagrilari Api34 sinifinda durur ki eski telefonlarda
 * bu sinif hic yuklenmesin.
 */
public class AccessProbeService extends AccessibilityService {

    private static final int THUMB_W = 360;           // detektorun gordugu genislik (CaptureService.CAP_W ile ayni)
    private static final long RUN_MS = 3 * 60 * 1000L; // bir tur: 3 dakika, sonra kendi durur (isinma olmasin)
    private static final long EVERY_MS = 2000L;       // iki goruntu arasi (varsayilan)
    // Olcum turu (adb yayini ekleri): aralik ms, sure ms, mod "pencere" (takeScreenshotOfWindow) ya da "ekran" (takeScreenshot)
    private long everyMs = EVERY_MS;
    private long runMs = RUN_MS;
    private boolean displayMode;
    private int statOk, statFail, statN;
    private long statSumMs, statMaxMs;
    private final java.util.TreeMap<Integer, Integer> statCodes = new java.util.TreeMap<Integer, Integer>();
    private long statT0;
    private static final long STUCK_MS = 4000L;       // bu kadar sure yanit gelmezse takildi sayilir

    private static AccessProbeService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private LinearLayout box;
    private ImageView thumb;
    private TextView caption;
    private boolean running;
    private boolean pending;
    private long pendingSince;
    private long endAt;
    private int okCount;
    private int failCount;

    /** Servis acik ve bagliysa turu bastan baslatir ve true doner; degilse false (kullanici once servisi acmali). */
    public static boolean restart() {
        AccessProbeService s = instance;
        if (s == null) return false;
        s.begin();
        return true;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        // Emulator testi (ui_check U7): adb ile "am broadcast -a com.renkayirt.oyun.deney.PROBE" deneyi baslatir
        try {
            IntentFilter f = new IntentFilter("com.renkayirt.oyun.deney.PROBE");
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(probeRx, f, Context.RECEIVER_EXPORTED);
            else registerReceiver(probeRx, f);
        } catch (Throwable ignored) {
            // alici kaydedilemezse dugmeyle yine baslar
        }
        Log.i("RenkProbe", "servis baglandi");
        try {
            Toast.makeText(this, "RenkAyırt deney servisi açık. Uygulamaya dönüp \"Deneyi başlat\"a bas.",
                    Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
            // bildirim gosterilemezse deney yine de calisir
        }
    }

    private final BroadcastReceiver probeRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            everyMs = Math.max(20L, i.getLongExtra("aralik", EVERY_MS));
            runMs = Math.max(1000L, i.getLongExtra("sure", RUN_MS));
            displayMode = "ekran".equals(i.getStringExtra("mod"));
            Log.i("RenkProbe", "yayin alindi: deney basliyor aralik=" + everyMs + " sure=" + runMs + " mod=" + (displayMode ? "ekran" : "pencere"));
            begin();
        }
    };

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Olay gerekmiyor; sadece pencere listesi ve ekran goruntusu kullanilir.
    }

    @Override
    public void onInterrupt() {
        // Geri bildirim servisi degiliz; tur sadece sure dolunca ya da onizlemeye dokununca biter.
    }

    @Override
    public boolean onUnbind(Intent intent) {
        end();
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        end();
        instance = null;
        super.onDestroy();
    }

    // ---- tur yonetimi ----

    private void begin() {
        try {
            handler.removeCallbacks(tick);
            okCount = 0;
            failCount = 0;
            pending = false;
            endAt = SystemClock.uptimeMillis() + runMs;
            statOk = 0;
            statFail = 0;
            statN = 0;
            statSumMs = 0;
            statMaxMs = 0;
            statCodes.clear();
            statT0 = SystemClock.uptimeMillis();
            running = true;
            showBox();
            setCaption("Deney başladı...");
            handler.post(tick);
        } catch (Throwable t) {
            running = false; // deney bozulursa uygulamanin geri kalani etkilenmesin
            try {
                Toast.makeText(this, "Deney açılamadı: " + t, Toast.LENGTH_LONG).show();
            } catch (Throwable ignored) {
                // bildirim de gosterilemedi
            }
        }
    }

    private void end() {
        if (running) {
            long dt = Math.max(1L, SystemClock.uptimeMillis() - statT0);
            Log.i("RenkProbe", "OZET mod=" + (displayMode ? "ekran" : "pencere") + " aralik=" + everyMs + " sure=" + dt
                    + " basarili=" + statOk + " hata=" + statFail + " kodlar=" + statCodes
                    + String.format(Locale.US, " saniyede=%.2f ort_ms=%.1f maks_ms=%d", statOk * 1000.0 / dt,
                    statN > 0 ? statSumMs / (double) statN : 0.0, statMaxMs));
        }
        running = false;
        pending = false;
        handler.removeCallbacks(tick);
        hideBox();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            try {
                long now = SystemClock.uptimeMillis();
                if (now >= endAt) {
                    end();
                    return;
                }
                if (pending && now - pendingSince > STUCK_MS) {
                    pending = false;
                    failCount++;
                    setCaption(header() + "\nyanıt gelmedi (" + (STUCK_MS / 1000) + " sn)\n" + counts());
                }
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                boolean screenOn = pm == null || pm.isInteractive();
                if (!pending && screenOn) shoot();
            } catch (Throwable t) {
                pending = false;
                failCount++;
                setCaption(header() + "\nhata: " + t + "\n" + counts());
            }
            handler.postDelayed(this, everyMs);
        }
    };

    private void shoot() {
        if (Build.VERSION.SDK_INT < 34) {
            setCaption("Bu deney Android 14 ve üstü ister.\nBu telefon: Android " + Build.VERSION.RELEASE);
            end();
            return;
        }
        pending = true;
        pendingSince = SystemClock.uptimeMillis();
        if (displayMode) Api34.shootDisplay(this);
        else Api34.shoot(this);
    }

    // ---- sonuc bildirimleri (hepsi ana is parcaciginda) ----

    /** Basarili goruntu: kucuk bitmap ekrana konur, altina olculer yazilir. */
    private void onFrame(Bitmap small, int fullW, int fullH, String pkg, long tShot, long tCopy, long tScale) {
        pending = false;
        statOk++;
        statN++;
        statSumMs += tShot;
        statMaxMs = Math.max(statMaxMs, tShot);
        if (!running || thumb == null) return;
        okCount++;
        int th = small.getHeight();
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) thumb.getLayoutParams();
        if (lp.height != th) {
            lp.height = th;
            thumb.setLayoutParams(lp);
        }
        thumb.setImageBitmap(small);
        int avg = averageBrightness(small);
        // son goruntu dosyaya (emulator testi karsilastirir: simgeler acikken / kapaliyken ayni mi); hiz olcumunde yazma
        if (everyMs >= 1000L) try {
            java.io.File tmp = new java.io.File(getFilesDir(), "probe_tmp.png");
            java.io.FileOutputStream fo = new java.io.FileOutputStream(tmp);
            try {
                small.compress(Bitmap.CompressFormat.PNG, 100, fo);
            } finally {
                fo.close();
            }
            // yarim dosya okunmasin: once gecici dosya, sonra tek adimda yeniden adlandir
            tmp.renameTo(new java.io.File(getFilesDir(), "probe_last.png"));
        } catch (Throwable ignored) {
            // dosya yazilamazsa onizleme yine gorunur
        }
        Log.i("RenkProbe", "goruntu " + pkg + " " + fullW + "x" + fullH + " parlaklik " + avg + " basarili " + (okCount));
        setCaption(header() + "\n" + pkg + "\n" + fullW + "x" + fullH + " → " + small.getWidth() + "x" + th
                + "\nal " + tShot + " ms · çevir " + tCopy + " ms · küçült " + tScale + " ms"
                + "\nparlaklık " + avg + (avg < 4 ? " (SİYAH: korumalı olabilir)" : "")
                + "\n" + counts());
    }

    /** Basarisiz: neden yazilir. */
    private void onFail(String why, String pkg, long ms) {
        pending = false;
        statFail++;
        int code = why.contains("(3)") ? 3 : why.contains("(6)") ? 6 : why.contains("(1)") ? 1 : why.contains("(4)") ? 4 : -1;
        Integer old = statCodes.get(code);
        statCodes.put(code, old == null ? 1 : old + 1);
        if (!running) return;
        failCount++;
        setCaption(header() + "\n" + pkg + "\nhata: " + why + " (" + ms + " ms)\n" + counts());
        Log.i("RenkProbe", "hata " + pkg + " " + why);
    }

    private String header() {
        long left = Math.max(0L, (endAt - SystemClock.uptimeMillis()) / 1000L);
        return String.format(Locale.US, "Pencere görüntüsü deneyi · kalan %d:%02d", left / 60, left % 60);
    }

    private String counts() {
        return "başarılı " + okCount + " · hata " + failCount;
    }

    private static int averageBrightness(Bitmap b) {
        long sum = 0;
        int n = 0;
        int stepX = Math.max(1, b.getWidth() / 24);
        int stepY = Math.max(1, b.getHeight() / 40);
        for (int y = 0; y < b.getHeight(); y += stepY) {
            for (int x = 0; x < b.getWidth(); x += stepX) {
                int p = b.getPixel(x, y);
                sum += (Color.red(p) + Color.green(p) + Color.blue(p)) / 3;
                n++;
            }
        }
        return n == 0 ? 0 : (int) (sum / n);
    }

    private static String errorText(int code) {
        switch (code) {
            case 1:
                return "iç hata (1)";
            case 3:
                return "çok sık istendi (3)";
            case 4:
                return "ekran geçersiz (4)";
            case 6:
                return "korumalı pencere (6): uygulama görüntü almayı yasaklıyor";
            default:
                return "hata kodu " + code;
        }
    }

    // ---- sol ustteki onizleme penceresi ----

    private void showBox() {
        if (box != null) return;
        float d = getResources().getDisplayMetrics().density;
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xCC000000);
        int pad = Math.round(4 * d);
        box.setPadding(pad, pad, pad, pad);
        thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.FIT_XY);
        box.addView(thumb, new LinearLayout.LayoutParams(THUMB_W, Math.round(120 * d)));
        caption = new TextView(this);
        caption.setTextColor(0xFFFFFFFF);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        caption.setMaxWidth(Math.round(230 * d));
        box.addView(caption);
        box.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                end(); // dokununca tur biter, onizleme kalkar
            }
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.y = Math.round(40 * d);
        try {
            wm.addView(box, lp);
        } catch (RuntimeException e) {
            box = null;
            thumb = null;
            caption = null;
            throw e;
        }
    }

    private void hideBox() {
        View b = box;
        box = null;
        thumb = null;
        caption = null;
        if (b == null || wm == null) return;
        try {
            wm.removeView(b);
        } catch (Throwable ignored) {
            // zaten kalkmis olabilir
        }
    }

    private void setCaption(String s) {
        if (caption != null) caption.setText(s);
    }

    // ---- Android 14 cagrilari ----

    private static final class Api34 {
        private Api34() { }

        /** On plandaki uygulama penceresini bulur, goruntusunu ister; sonucu servise bildirir. */
        static void shoot(final AccessProbeService s) {
            final long t0 = SystemClock.uptimeMillis();
            List<AccessibilityWindowInfo> windows = s.getWindows();
            AccessibilityWindowInfo target = null;
            long best = -1L;
            int total = windows == null ? 0 : windows.size();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                    Rect r = new Rect();
                    w.getBoundsInScreen(r);
                    long score = (long) r.width() * (long) r.height();
                    if (w.isActive()) score += 1L << 40;
                    if (w.isFocused()) score += 1L << 39;
                    if (score > best) {
                        best = score;
                        target = w;
                    }
                }
            }
            if (target == null) {
                s.onFail("uygulama penceresi bulunamadı (pencere sayısı " + total + ")", "-", 0L);
                return;
            }
            String owner = "?";
            AccessibilityNodeInfo root = target.getRoot();
            if (root != null && root.getPackageName() != null) owner = root.getPackageName().toString();
            final String pkg = owner;
            s.takeScreenshotOfWindow(target.getId(), s.getMainExecutor(),
                    new AccessibilityService.TakeScreenshotCallback() {
                        @Override
                        public void onSuccess(AccessibilityService.ScreenshotResult result) {
                            convert(s, result, pkg, t0);
                        }

                        @Override
                        public void onFailure(int errorCode) {
                            s.onFail(errorText(errorCode), pkg, SystemClock.uptimeMillis() - t0);
                        }
                    });
        }

        /** Tum ekranin goruntusu (takeScreenshot, Android 11+): bizim katman dahil mi diye karsilastirmak icin. */
        static void shootDisplay(final AccessProbeService s) {
            final long t0 = SystemClock.uptimeMillis();
            s.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, s.getMainExecutor(),
                    new AccessibilityService.TakeScreenshotCallback() {
                        @Override
                        public void onSuccess(AccessibilityService.ScreenshotResult result) {
                            convert(s, result, "EKRAN", t0);
                        }

                        @Override
                        public void onFailure(int errorCode) {
                            s.onFail(errorText(errorCode), "EKRAN", SystemClock.uptimeMillis() - t0);
                        }
                    });
        }

        /** Donanim tamponunu yazilim bitmap'ine cevirir, 360 piksele kucultur, sureleri olcer. */
        static void convert(AccessProbeService s, AccessibilityService.ScreenshotResult result, String pkg, long t0) {
            long t1 = SystemClock.uptimeMillis();
            HardwareBuffer hb = null;
            Bitmap hw = null;
            Bitmap full = null;
            try {
                hb = result.getHardwareBuffer();
                hw = Bitmap.wrapHardwareBuffer(hb, result.getColorSpace());
                if (hw == null) {
                    s.onFail("görüntü çevrilemedi", pkg, t1 - t0);
                    return;
                }
                int w = hw.getWidth();
                int h = hw.getHeight();
                full = hw.copy(Bitmap.Config.ARGB_8888, false);
                long t2 = SystemClock.uptimeMillis();
                int th = Math.max(1, Math.round(THUMB_W * (float) h / w));
                Bitmap small = Bitmap.createScaledBitmap(full, THUMB_W, th, true);
                long t3 = SystemClock.uptimeMillis();
                s.onFrame(small, w, h, pkg, t1 - t0, t2 - t1, t3 - t2);
            } catch (Throwable e) {
                s.onFail("çevirme hatası: " + e, pkg, SystemClock.uptimeMillis() - t0);
            } finally {
                if (full != null) full.recycle();
                if (hw != null) hw.recycle();
                if (hb != null) hb.close();
            }
        }
    }
}
