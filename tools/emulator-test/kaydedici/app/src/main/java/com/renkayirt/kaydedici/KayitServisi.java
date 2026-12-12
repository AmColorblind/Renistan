package com.renkayirt.kaydedici;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;

/** Ekran yakalama oturumu (kaydedici taklidi). 2 sn'de bir son kareyi files/kare.png'ye yazar. Gunluk etiketi "Kaydedici". */
public class KayitServisi extends Service {
    private MediaProjection mp;
    private VirtualDisplay vd;
    private ImageReader ir;
    private HandlerThread ht;
    private long son;
    private int kare;

    @Override
    public int onStartCommand(Intent i, int f, int id) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("k", "Kayit", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "k").setContentTitle("Kaydediliyor")
                .setSmallIcon(android.R.drawable.presence_video_online).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(1, n);
        MediaProjectionManager m = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        mp = m.getMediaProjection(i.getIntExtra("kod", 0), (Intent) i.getParcelableExtra("veri"));
        ht = new HandlerThread("kayit");
        ht.start();
        Handler h = new Handler(ht.getLooper());
        mp.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                Log.i("Kaydedici", "KAYIT DURDU (sistem/oturum bitti)");
                stopSelf();
            }
        }, h);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int w = dm.widthPixels / 2, hh = dm.heightPixels / 2;
        ir = ImageReader.newInstance(w, hh, PixelFormat.RGBA_8888, 2);
        ir.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
            @Override
            public void onImageAvailable(ImageReader r) {
                Image im = null;
                try {
                    im = r.acquireLatestImage();
                    if (im == null) return;
                    kare++;
                    long now = System.currentTimeMillis();
                    if (now - son < 2000) return;
                    son = now;
                    Image.Plane p = im.getPlanes()[0];
                    ByteBuffer buf = p.getBuffer();
                    int ps = p.getPixelStride(), rs = p.getRowStride();
                    Bitmap b = Bitmap.createBitmap(rs / ps, im.getHeight(), Bitmap.Config.ARGB_8888);
                    b.copyPixelsFromBuffer(buf);
                    Bitmap c = Bitmap.createBitmap(b, 0, 0, im.getWidth(), im.getHeight());
                    File o = new File(getFilesDir(), "kare.png");
                    FileOutputStream fo = new FileOutputStream(o);
                    c.compress(Bitmap.CompressFormat.PNG, 100, fo);
                    fo.close();
                    Log.i("Kaydedici", "KARE yazildi, toplam kare=" + kare);
                } catch (Exception e) {
                    Log.i("Kaydedici", "hata " + e);
                } finally {
                    if (im != null) im.close();
                }
            }
        }, h);
        vd = mp.createVirtualDisplay("Kaydedici", w, hh, dm.densityDpi / 2,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, ir.getSurface(), null, h);
        Log.i("Kaydedici", "KAYIT BASLADI " + w + "x" + hh);
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        try {
            if (vd != null) vd.release();
            if (mp != null) mp.stop();
            if (ht != null) ht.quitSafely();
        } catch (Exception ignored) {
        }
        Log.i("Kaydedici", "SERVIS BITTI kare=" + kare);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
