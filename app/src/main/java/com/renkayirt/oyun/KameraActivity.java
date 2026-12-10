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
    private boolean hasFlash;
    private boolean torch;
    private volatile boolean frozen;
    private volatile boolean resumed;

    private volatile Bitmap bmp;               // ui: TextureView'dan kucuk kopya
    private volatile int capW, capH;
    private int[] px;                          // is parcacigi
    private volatile int[] lastPx;             // donmus karede nokta okumak icin
    private volatile PhotoDetector pd;
    private final Stabilizer stab = new Stabilizer();
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile float probeX = 0.5f, probeY = 0.5f; // goruntu icinde oran

    private static String t(String tr, String en) {
        return Dil.t(tr, en);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("ayar", Context.MODE_PRIVATE);
        Dil.load(prefs);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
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
        hint.setText(t("Rengini öğrenmek istediğin yere dokun. Işık ve kamera renkleri biraz değiştirebilir.",
                "Tap where you want to know the color. Light and the camera can shift colors a little."));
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
        rowButton(row, t("Kapat", "Close"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(row);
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
        pd = new PhotoDetector(cw, ch, true);
        pd.setHold(true);
        pd.setSymbolDiscs(new float[0], 0);
        stab.reset();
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

    /** Is parcacigi: algila, yumusat, suz, ciz; ortadaki noktanin rengini yaz. */
    private void scan(Bitmap b) {
        if (b != bmp || b.getWidth() != capW || b.getHeight() != capH) return; // boyut degisti
        int[] p = px;
        b.getPixels(p, 0, capW, 0, 0, capW, capH);
        List<Detector.Item> raw = pd.detect(p, prefs.getInt("yogun", PhotoDetector.MID));
        int badge = pd.badge();
        List<Detector.Item> items = stab.update(raw, true);
        int hunt = prefs.getInt("avci", -1);
        long confused = ColorGroups.confusedMask(prefs);
        if ((hunt >= 0 && hunt < ColorGroups.MEMBERS.length) || confused != 0L) {
            List<Detector.Item> keep = new java.util.ArrayList<Detector.Item>(items.size());
            for (Detector.Item it : items) {
                if (hunt >= 0 && hunt < ColorGroups.MEMBERS.length && !ColorGroups.inFamily(it.cls, hunt)) continue;
                if (confused != 0L && ((confused >> it.cls) & 1L) == 0L) continue;
                keep.add(it);
            }
            items = keep;
            if (badge > 0 && hunt >= 0 && hunt < ColorGroups.MEMBERS.length && !ColorGroups.inFamily(badge, hunt)) badge = 0;
            if (badge > 0 && confused != 0L && ((confused >> badge) & 1L) == 0L) badge = 0;
        }
        int style = SymbolPainter.normalizeStyle(prefs.getInt("stil", SymbolPainter.STYLE_CODE));
        if (style == SymbolPainter.STYLE_PATTERN) {
            java.util.List<java.util.List<float[]>> regs = new java.util.ArrayList<java.util.List<float[]>>();
            java.util.List<Integer> cls = new java.util.ArrayList<Integer>();
            try {
                Desen.photoRegions(pd, hunt, confused, badge, regs, cls);
            } catch (Throwable t) {
                regs.clear();
                cls.clear();
            }
            int[] ca = new int[cls.size()];
            for (int i = 0; i < ca.length; i++) ca[i] = cls.get(i);
            ov.setPatterns(regs, ca);
            items = Collections.<Detector.Item>emptyList(); // desen etiketin yerini alir
            style = SymbolPainter.STYLE_CODE;
        } else {
            ov.setPatterns(null, null);
        }
        boolean plate = prefs.getInt("zemin", 0) == 1;
        float sf = Detector.clampSize(prefs.getInt("boyut", 100)) / 100f;
        ov.update(items, capW, capH, style, sf, badge, plate);
        lastPx = p.clone();
        readProbe(p);
    }

    /** Noktanin cevresindeki 5x5 pikselin ortalamasi -> renk adi ve kodu. */
    private void readProbe(int[] p) {
        if (p == null) return;
        int cx = Math.round(probeX * (capW - 1)), cy = Math.round(probeY * (capH - 1));
        long r = 0, g = 0, bl = 0;
        int n = 0;
        for (int y = cy - 2; y <= cy + 2; y++) {
            if (y < 0 || y >= capH) continue;
            for (int x = cx - 2; x <= cx + 2; x++) {
                if (x < 0 || x >= capW) continue;
                int v = p[y * capW + x];
                r += (v >> 16) & 255;
                g += (v >> 8) & 255;
                bl += v & 255;
                n++;
            }
        }
        if (n == 0) return;
        int rgb = (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (bl / n);
        int c = Detector.nameOf(0xFF000000 | rgb);
        String s;
        if (c > 0) {
            String nm = SymbolPainter.name(c);
            int par = nm.indexOf(" (");
            s = (par > 0 ? nm.substring(0, par) : nm) + "  " + SymbolPainter.code(c);
        } else {
            s = "?";
        }
        showText(t("Noktadaki renk: ", "Color at the dot: ") + s);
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
            if (a != MotionEvent.ACTION_DOWN && a != MotionEvent.ACTION_MOVE) return a == MotionEvent.ACTION_UP;
            if (getWidth() <= 0 || getHeight() <= 0) return true;
            probeX = Math.max(0f, Math.min(1f, e.getX() / getWidth()));
            probeY = Math.max(0f, Math.min(1f, e.getY() / getHeight()));
            invalidate();
            if (frozen) {
                final Handler h = workH;
                final int[] p = lastPx;
                if (h != null && p != null) {
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            readProbe(p);
                        }
                    });
                }
            }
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
