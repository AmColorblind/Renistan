package com.renkayirt.oyun;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Kamera modu: arka kameranin goruntusundeki renklere etiket (ya da desen) konur. Ekran yakalama ve erisilebilirlik
 * gerekmez; kare yalniz telefonda islenir, kaydedilmez. Goruntu, kendi etiket katmanimizi icermedigi icin desen burada
 * her zaman kullanilabilir. Ortadaki (ya da dokunulan) noktanin rengi alttaki yazida okunur. Dondur: goruntu ve
 * etiketler durur, nokta yine gezdirilebilir. Fener: varsa flas lambasi.
 * Algilama Karmasik modun algilayicisi (PhotoDetector) ile, kisa kenari 360 piksel kucultulmus karede, saniyede ~4 kez.
 * Kameranin otomatik beyaz dengesi ve isik renkleri kaydirabilir: etiket ekrandakinden daha az kesindir.
 */
public class KameraActivity extends Activity implements TextureView.SurfaceTextureListener {

    private static final int REQ_CAM = 41;
    private static final int SHORT = 360;      // tarama karesinin kisa kenari (ekrandaki gibi)
    private static final long GAP_MS = 230;    // iki tarama arasi en az

    private SharedPreferences prefs;
    private FrameLayout root;
    private FrameLayout stage;                 // goruntu + katmanlar (ayni boyut)
    private TextureView tv;
    private OverlayView ov;
    private ProbeView probe;
    private TextView readout;
    private Button freezeBtn;
    private Button torchBtn;
    private LinearLayout bar;

    private HandlerThread camThread;
    private Handler camH;
    private HandlerThread workThread;
    private Handler workH;

    private CameraDevice cam;
    private CameraCaptureSession session;
    private CaptureRequest.Builder req;
    private String camId;
    private Size size;
    private float aspect = 16f / 9f;           // goruntunun boy / en orani (dik tutulan telefonda)
    private boolean afContinuous;
    private int aeMin;                         // en karanlik pozlama dengelemesi (isik okuma)
    private volatile boolean lightMode;        // isik okuma: karanlik pozlama, lambanin rengi
    private volatile boolean sameMode;         // ayni rengi bul
    private volatile int sameCls;
    private Button lightBtn;
    private Button sameBtn;
    private boolean overlayCleared;
    private boolean hasFlash;
    private boolean torch;
    private volatile boolean frozen;
    private volatile boolean resumed;

    private volatile Bitmap bmp;               // ui: TextureView'dan kucuk kopya
    private volatile int capW, capH;
    private int[] px;                          // is parcacigi
    private volatile int[] lastPx;             // donmus karede nokta okumak icin
    private volatile KareEtiket pd;            // ortak etiketleyici (Karmasik algilayici + yumusatma)
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile float probeX = 0.5f, probeY = 0.5f; // goruntu icinde oran
    private Seslendir ses;                     // Ozellik.SESLI_SOYLE: dokunulan rengin adi sesli (null: kapali)

    private static String t(String tr, String en) {
        return Dil.t(tr, en);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("ayar", Context.MODE_PRIVATE);
        Dil.load(prefs);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Ozellik.SESLI_SOYLE) ses = new Seslendir(this);
        pickCamera();
        buildUi();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAM);
        }
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    /** Arka kamera ve onizleme boyutu (16:9, en fazla 1920x1080; yoksa en buyuk uygun). Izin gerekmez. */
    private void pickCamera() {
        try {
            CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
            String first = null;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                Integer face = ch.get(CameraCharacteristics.LENS_FACING);
                if (first == null) first = id;
                if (face != null && face == CameraCharacteristics.LENS_FACING_BACK) {
                    camId = id;
                    break;
                }
            }
            if (camId == null) camId = first;
            if (camId == null) return;
            CameraCharacteristics ch = cm.getCameraCharacteristics(camId);
            StreamConfigurationMap map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size best = null, any = null;
            if (map != null) {
                for (Size s : map.getOutputSizes(SurfaceTexture.class)) {
                    int w = Math.max(s.getWidth(), s.getHeight()), h = Math.min(s.getWidth(), s.getHeight());
                    if (w > 1920 || h > 1080) continue;
                    if (any == null || (long) w * h > (long) any.getWidth() * any.getHeight()) any = s;
                    if (Math.abs(w / (float) h - 16f / 9f) < 0.02f
                            && (best == null || (long) w * h > (long) best.getWidth() * best.getHeight())) best = s;
                }
            }
            size = best != null ? best : any != null ? any : new Size(1280, 720);
            Integer so = ch.get(CameraCharacteristics.SENSOR_ORIENTATION);
            boolean sideways = so == null || so % 180 == 90; // cogu telefonda 90: tampon yatay, ekran dik
            aspect = sideways ? size.getWidth() / (float) size.getHeight() : size.getHeight() / (float) size.getWidth();
            Boolean fl = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            hasFlash = fl != null && fl;
            android.util.Range<Integer> ae = ch.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
            aeMin = ae != null ? ae.getLower() : 0;
            int[] af = ch.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            if (af != null) for (int m : af) if (m == CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) afContinuous = true;
        } catch (Exception e) {
            camId = null;
        }
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        stage = new FrameLayout(this);
        tv = new TextureView(this);
        tv.setSurfaceTextureListener(this);
        stage.addView(tv, new FrameLayout.LayoutParams(-1, -1));
        ov = new OverlayView(this);
        stage.addView(ov, new FrameLayout.LayoutParams(-1, -1));
        probe = new ProbeView(this);
        stage.addView(probe, new FrameLayout.LayoutParams(-1, -1));
        root.addView(stage, new FrameLayout.LayoutParams(1, 1, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(0xE0101010);
        int pad = (int) dp(10);
        bar.setPadding(pad, pad, pad, pad);
        readout = new TextView(this);
        readout.setTextColor(0xFFFFFFFF);
        readout.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        readout.setText(t("Kamera açılıyor…", "Opening camera…"));
        bar.addView(readout);
        TextView hint = new TextView(this);
        hint.setTextColor(0xFFBBBBBB);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setText(t("Rengini öğrenmek istediğin yere dokun. Aynı renk: o renkteki her yer işaretlenir. Işık: şarj, modem "
                        + "gibi lambaların rengi.",
                "Tap where you want to know the color. Same color: every place with that color is marked. Light: the color "
                        + "of lamps like a charger or router light."));
        bar.addView(hint);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        freezeBtn = rowButton(row, t("Dondur", "Freeze"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setFrozen(!frozen);
            }
        });
        torchBtn = rowButton(row, t("Fener", "Torch"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                torch = !torch;
                torchBtn.setText(torch ? t("Fener kapat", "Torch off") : t("Fener", "Torch"));
                repeat();
            }
        });
        if (!hasFlash) torchBtn.setVisibility(View.GONE);
        lightBtn = rowButton(row, t("Işık", "Light"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setLightMode(!lightMode);
            }
        });
        rowButton(row, t("Kapat", "Close"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(row);
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        sameBtn = rowButton(row2, t("Aynı renk", "Same color"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setSameMode(!sameMode);
            }
        });
        rowButton(row2, t("Kaydet", "Save"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveLabeled(false);
            }
        });
        rowButton(row2, t("Gönder", "Send"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveLabeled(true);
            }
        });
        bar.addView(row2);
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        MainActivity.fitSystemBars(root);
        setContentView(root);
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int tp, int r, int bt, int ol, int ot, int or, int ob) {
                if (r - l != or - ol || bt - tp != ob - ot) layoutStage();
            }
        });
        bar.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int tp, int r, int bt, int ol, int ot, int or, int ob) {
                if (bt - tp != ob - ot) layoutStage();
            }
        });
    }

    private Button rowButton(LinearLayout row, String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        row.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
        return b;
    }

    /** Goruntu alani: kullanilabilir genislik, oran korunur; alttaki cubuga tasarsa kucultulur. Tarama boyutu buna gore. */
    private void layoutStage() {
        int aw = root.getWidth() - root.getPaddingLeft() - root.getPaddingRight();
        int ah = root.getHeight() - root.getPaddingTop() - root.getPaddingBottom();
        if (aw <= 0 || ah <= 0) return;
        int w = aw, h = Math.round(aw * aspect);
        int free = ah - bar.getHeight();
        if (h > free && free > ah / 2) {
            h = free;
            w = Math.round(h / aspect);
        } else if (h > ah) {
            h = ah;
            w = Math.round(h / aspect);
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) stage.getLayoutParams();
        if (lp.width == w && lp.height == h && pd != null) return;
        lp.width = w;
        lp.height = h;
        stage.setLayoutParams(lp);
        final int cw = SHORT, ch = Math.max(SHORT, Math.round(SHORT * h / (float) w));
        // is parcacigi bir tarama yapiyorsa onun bitmesi beklenmez: yeni nesneler sonraki taramada kullanilir
        busy.set(true);
        if (workH != null) {
            workH.post(new Runnable() {
                @Override
                public void run() {
                    setupScan(cw, ch);
                }
            });
        } else {
            setupScan(cw, ch);
        }
    }

    private void setupScan(int cw, int ch) {
        capW = cw;
        capH = ch;
        px = new int[cw * ch];
        lastPx = null;
        pd = new KareEtiket(cw, ch, true);
        bmp = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
        busy.set(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        CaptureService.kameraAcik = true; // ekran etiketleri kamera ustune ikinci kez konmasin
        Dil.load(prefs);
        camThread = new HandlerThread("kamera");
        camThread.start();
        camH = new Handler(camThread.getLooper());
        workThread = new HandlerThread("kamera-tarama");
        workThread.start();
        workH = new Handler(workThread.getLooper());
        if (tv.isAvailable()) openCamera();
        tv.postDelayed(tick, GAP_MS);
        root.post(new Runnable() {
            @Override
            public void run() {
                if (pd == null) layoutStage();
            }
        });
    }

    @Override
    protected void onPause() {
        resumed = false;
        CaptureService.kameraAcik = false;
        tv.removeCallbacks(tick);
        closeCamera();
        if (camThread != null) camThread.quitSafely();
        if (workThread != null) workThread.quitSafely();
        camThread = null;
        workThread = null;
        camH = null;
        workH = null;
        busy.set(false);
        if (frozen) {
            frozen = false;
            freezeBtn.setText(t("Dondur", "Freeze"));
        }
        if (torch) {
            torch = false;
            torchBtn.setText(t("Fener", "Torch"));
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (Ozellik.SESLI_SOYLE && ses != null) ses.kapat(); // konusma motorunu birak
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code != REQ_CAM) return;
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
            if (resumed && tv.isAvailable()) openCamera();
        } else {
            readout.setText(t("Kamera izni verilmedi. Ayarlar > Uygulamalar > RenkAyırt > İzinler'den açabilirsin.",
                    "Camera permission was not given. You can turn it on in Settings > Apps > RenkAyırt > Permissions."));
        }
    }

    private void openCamera() {
        if (cam != null || camId == null || camH == null) {
            if (camId == null) readout.setText(t("Kamera bulunamadı.", "No camera found."));
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
            cm.openCamera(camId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice c) {
                    if (!resumed) {
                        c.close();
                        return;
                    }
                    cam = c;
                    startSession();
                }

                @Override
                public void onDisconnected(CameraDevice c) {
                    c.close();
                    if (cam == c) cam = null;
                }

                @Override
                public void onError(CameraDevice c, int error) {
                    c.close();
                    if (cam == c) cam = null;
                    showText(t("Kamera açılamadı (başka bir uygulama kullanıyor olabilir).",
                            "Could not open the camera (another app may be using it)."));
                }
            }, camH);
        } catch (CameraAccessException | SecurityException | IllegalArgumentException e) {
            readout.setText(t("Kamera açılamadı.", "Could not open the camera."));
        }
    }

    @SuppressWarnings("deprecation")
    private void startSession() {
        try {
            SurfaceTexture st = tv.getSurfaceTexture();
            if (st == null || cam == null) return;
            st.setDefaultBufferSize(size.getWidth(), size.getHeight());
            Surface s = new Surface(st);
            req = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            req.addTarget(s);
            req.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
            if (afContinuous) req.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            cam.createCaptureSession(Arrays.asList(s), new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession ss) {
                    if (cam == null) {
                        ss.close();
                        return;
                    }
                    session = ss;
                    repeat();
                    showText(t("Kamera açık. Bir renge doğrult.", "Camera is on. Point it at a color."));
                }

                @Override
                public void onConfigureFailed(CameraCaptureSession ss) {
                    showText(t("Kamera başlatılamadı.", "Could not start the camera."));
                }
            }, camH);
        } catch (CameraAccessException | IllegalStateException | IllegalArgumentException e) {
            showText(t("Kamera başlatılamadı.", "Could not start the camera."));
        }
    }

    /** Onizlemeyi (yeniden) baslatir; fener ayari burada uygulanir. Donukken calismaz. */
    private void repeat() {
        CameraCaptureSession ss = session;
        if (ss == null || req == null || frozen) return;
        try {
            req.set(CaptureRequest.FLASH_MODE, torch ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
            req.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, lightMode ? aeMin : 0);
            ss.setRepeatingRequest(req.build(), null, camH);
        } catch (CameraAccessException | IllegalStateException | IllegalArgumentException e) {
            // oturum kapanmis olabilir (arka plana gecis)
        }
    }

    private void setFrozen(boolean f) {
        frozen = f;
        freezeBtn.setText(f ? t("Devam", "Resume") : t("Dondur", "Freeze"));
        CameraCaptureSession ss = session;
        if (ss == null) return;
        if (f) {
            try {
                ss.stopRepeating();
            } catch (CameraAccessException | IllegalStateException e) {
                // ignore
            }
        } else {
            repeat();
        }
    }

    private void closeCamera() {
        try {
            if (session != null) session.close();
        } catch (Exception e) {
            // ignore
        }
        session = null;
        try {
            if (cam != null) cam.close();
        } catch (Exception e) {
            // ignore
        }
        cam = null;
    }

    private void showText(final String s) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                readout.setText(s);
            }
        });
    }

    /** Tarama dongusu (ui): onceki tarama bittiyse goruntunun kucuk kopyasini alip is parcacigina verir. */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            tv.postDelayed(this, GAP_MS);
            final Handler h = workH;
            if (frozen || session == null || pd == null || bmp == null || h == null || !tv.isAvailable()) return;
            if (!busy.compareAndSet(false, true)) return;
            try {
                tv.getBitmap(bmp);
            } catch (Exception e) {
                busy.set(false);
                return;
            }
            final Bitmap b = bmp;
            h.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        scan(b);
                    } catch (Throwable t) {
                        // tek kare hatasi donguyu durdurmasin
                    } finally {
                        busy.set(false);
                    }
                }
            });
        }
    };

    /** Is parcacigi: algila, yumusat, suz, ciz; noktanin rengini yaz. Isik okumada etiket yok, lambanin rengi. */
    private void scan(Bitmap b) {
        if (b != bmp || b.getWidth() != capW || b.getHeight() != capH) return; // boyut degisti
        int[] p = px;
        b.getPixels(p, 0, capW, 0, 0, capW, capH);
        if (lightMode) {
            if (!overlayCleared) {
                KareEtiket.clear(ov, capW, capH);
                overlayCleared = true;
            }
        } else {
            overlayCleared = false;
            pd.only = sameMode ? sameCls : 0;
            pd.run(p, prefs, ov);
        }
        lastPx = p.clone();
        readProbe(p);
    }

    private void readProbe(int[] p) {
        if (lightMode) {
            showText(t("Işık: ", "Light: ") + KareEtiket.lightName(KareEtiket.lightHue(p, capW, capH, probeX, probeY)));
        } else if (sameMode && sameCls > 0) {
            showText(t("Aynı renk: ", "Same color: ") + KareEtiket.nameCode(sameCls) + "  ·  " + pd.onlyCount
                    + t(" yer", pd.onlyCount == 1 ? " place" : " places"));
        } else {
            showText(t("Noktadaki renk: ", "Color at the dot: ") + KareEtiket.probeText(p, capW, capH, probeX, probeY));
        }
    }

    /** Isik okuma: karanlik pozlama (lamba doymasin), etiketler gizlenir, halkadaki lambanin rengi yazar. */
    private void setLightMode(boolean on) {
        lightMode = on;
        lightBtn.setText(on ? t("Işık ✓", "Light ✓") : t("Işık", "Light"));
        if (on) {
            if (sameMode) setSameMode(false);
            if (torch) {
                torch = false;
                torchBtn.setText(t("Fener", "Torch"));
            }
            if (frozen) setFrozen(false);
            Toast.makeText(this, t("Işık okuma: lambayı halkanın içine al", "Light reading: put the lamp inside the ring"),
                    Toast.LENGTH_SHORT).show();
        }
        if (pd != null) {
            final KareEtiket k = pd;
            Handler h = workH;
            if (h != null) {
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        k.reset();
                    }
                });
            }
        }
        repeat();
    }

    /** Ayni rengi bul: halkadaki renk secilir; goruntude o renkteki her yer cizgiyle isaretlenir. Dokununca renk degisir. */
    private void setSameMode(boolean on) {
        if (on) {
            if (lightMode) setLightMode(false);
            int c = KareEtiket.probeClass(lastPx, capW, capH, probeX, probeY);
            if (c <= 0) {
                Toast.makeText(this, t("Önce bir renge dokun", "Tap a color first"), Toast.LENGTH_SHORT).show();
                return;
            }
            sameCls = c;
        }
        sameMode = on;
        sameBtn.setText(on ? t("Aynı renk ✓", "Same color ✓") : t("Aynı renk", "Same color"));
        rescanFrozen();
    }

    /** Donmus karede (yeni kare gelmez) ayni renk / nokta degisince son kareyi yeniden isler. */
    private void rescanFrozen() {
        final Handler h = workH;
        final int[] p = lastPx;
        if (h == null || p == null) return;
        h.post(new Runnable() {
            @Override
            public void run() {
                if (frozen && !lightMode && pd != null && p.length == capW * capH) {
                    pd.only = sameMode ? sameCls : 0;
                    pd.run(p.clone(), prefs, ov);
                }
                readProbe(p);
            }
        });
    }

    /**
     * Etiketli goruntuyu kaydeder (send: sonra gonderir). Goruntu donmamissa once dondurulur ki etiketler resme otursun.
     * TextureView'in tam boy kopyasi + katman (nokta haric).
     */
    private void saveLabeled(final boolean send) {
        if (session == null || !tv.isAvailable()) return;
        if (!frozen) setFrozen(true);
        final Bitmap full;
        try {
            full = tv.getBitmap();
        } catch (Exception e) {
            return;
        }
        if (full == null) return;
        Canvas c = new Canvas(full);
        ov.draw(c);
        final Handler h = workH;
        Runnable job = new Runnable() {
            @Override
            public void run() {
                final android.net.Uri u = KareEtiket.save(KameraActivity.this, full);
                full.recycle();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (u == null) {
                            android.widget.Toast.makeText(KameraActivity.this, t("Kaydedilemedi", "Could not save"),
                                    android.widget.Toast.LENGTH_LONG).show();
                            return;
                        }
                        android.widget.Toast.makeText(KameraActivity.this, t("Galeriye kaydedildi (Resimler/RenkAyirt)",
                                "Saved to the gallery (Pictures/RenkAyirt)"), android.widget.Toast.LENGTH_SHORT).show();
                        if (send) KareEtiket.share(KameraActivity.this, u);
                    }
                });
            }
        };
        if (h != null) h.post(job);
        else new Thread(job).start();
    }

    // TextureView
    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
        if (resumed) openCamera();
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        closeCamera();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
    }

    /** Okuma noktasi: siyah-beyaz halka, dokunulan yere tasinir. Donukken de calisir (son kare okunur). */
    private final class ProbeView extends View {
        private final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);

        ProbeView(Context c) {
            super(c);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (Ozellik.SESLI_SOYLE && a == MotionEvent.ACTION_UP && ses != null) {
                ses.nokta(lastPx, capW, capH, probeX, probeY, lightMode); // parmak kalkinca noktadaki rengi soyle
            }
            if (a != MotionEvent.ACTION_DOWN && a != MotionEvent.ACTION_MOVE) return a == MotionEvent.ACTION_UP;
            if (getWidth() <= 0 || getHeight() <= 0) return true;
            probeX = Math.max(0f, Math.min(1f, e.getX() / getWidth()));
            probeY = Math.max(0f, Math.min(1f, e.getY() / getHeight()));
            invalidate();
            if (sameMode && a == MotionEvent.ACTION_DOWN) {
                int c = KareEtiket.probeClass(lastPx, capW, capH, probeX, probeY);
                if (c > 0) sameCls = c; // ayni renk: dokunulan renk aranir
            }
            if (frozen) rescanFrozen();
            return true;
        }

        @Override
        protected void onDraw(Canvas c) {
            float x = probeX * getWidth(), y = probeY * getHeight();
            float r = dp(14);
            pt.setStyle(Paint.Style.STROKE);
            pt.setColor(0xFF000000);
            pt.setStrokeWidth(dp(4));
            c.drawCircle(x, y, r, pt);
            c.drawLine(x - r * 1.6f, y, x - r * 0.5f, y, pt);
            c.drawLine(x + r * 0.5f, y, x + r * 1.6f, y, pt);
            c.drawLine(x, y - r * 1.6f, x, y - r * 0.5f, pt);
            c.drawLine(x, y + r * 0.5f, x, y + r * 1.6f, pt);
            pt.setColor(0xFFFFFFFF);
            pt.setStrokeWidth(dp(1.8f));
            c.drawCircle(x, y, r, pt);
            c.drawLine(x - r * 1.6f, y, x - r * 0.5f, y, pt);
            c.drawLine(x + r * 0.5f, y, x + r * 1.6f, y, pt);
            c.drawLine(x, y - r * 1.6f, x, y - r * 0.5f, pt);
            c.drawLine(x, y + r * 0.5f, x, y + r * 1.6f, pt);
        }
    }
}
