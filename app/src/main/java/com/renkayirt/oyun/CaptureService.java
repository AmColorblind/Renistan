package com.renkayirt.oyun;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Collections;
import java.util.List;

/** Ekrani kucuk boyutta yakalar, renkleri bulur, ust katmana semboller cizer. */
public class CaptureService extends Service implements NisanView.Host {

    static final String ACTION_STOP = "com.renkayirt.oyun.STOP";
    /** Erisilebilirlik kaynagiyla basla (Play surumu): MediaProjection izni sorulmaz, kareyi ErisimKoprusu verir. */
    static final String ACTION_ERISIM = "com.renkayirt.oyun.ERISIM";
    /** Nisangahi ac (ayar ekranindaki dugme): suruklenebilir arti + buyutec; acikken etiketler gizlenir. */
    static final String ACTION_NISAN = "com.renkayirt.oyun.NISAN";
    /** Servis calisiyor mu (ayar ekrani nisangah dugmesi icin). */
    static volatile boolean running;
    /** Kamera modu ekrani acik: ekran etiketleri kamera goruntusunun ustune ikinci kez konmaz (KameraActivity). */
    static volatile boolean kameraAcik;
    private boolean kameraTemiz;
    /** Erisilebilirlik pencere goruntusu saniyede en fazla ~3 (Android 12+ sinir): iki istek arasi en az bu kadar. */
    private static final long ERISIM_MIN_GAP_MS = 340;
    private static final String CHANNEL = "renkayirt";
    private static final int CAP_W = 360;
    // Guc tasarrufu modu varsayilan olarak acik (calismayan telefonda kendini kapatir)
    static final boolean SAVE_DEFAULT = true;
    // Tarama araligi (ms). Basit: hep GAP_BASE_MS. Karmasik: Normal = GAP_BASE_MS, Asiri = GAP_EXTREME_MS (ayar "hizk" 0 / 1).
    static final long GAP_BASE_MS = 165;     // yaklasik 6 tarama/sn
    static final long GAP_EXTREME_MS = 83;   // yaklasik 12 tarama/sn (isinabilir)
    // Dugme penceresinin genisligi (dugme genisligi x bu sayi): sagdaki olcum yazisi icin
    static final float PANEL_W = 2.8f;
    // Yan kutu ("1 dk once" degerleri): olcum yazisi aciksa pencere PANEL_W + PANEL2_W genisliginde olur
    static final float PANEL2_W = 1.8f;
    static final float PANEL_TOTAL = PANEL_W + PANEL2_W;

    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader reader;
    private HandlerThread thread;
    private Handler bg;
    private WindowManager wm;
    private OverlayView overlay;
    private FloatButton button;
    private WindowManager.LayoutParams buttonParams;
    private Detector detector;
    private PhotoDetector photoDetector; // Fotograf / karmasik ekran modu
    private boolean lastPhoto;           // onceki taramanin modu (mod degisince eski simgeler silinir)
    private int pendTries;               // ekran sabitken onay bekleyen simgeler icin yapilan ek tarama sayisi
    private int lastBadge;
    private boolean lastMeasure;        // onceki taramada olcum gorunumu acik miydi
    private boolean lastPlate;           // onceki taramadaki simge zemini (cerceve / plaka)
    private SharedPreferences prefs;
    private int capW;
    private int capH;
    private int realW;
    private int realH;
    private int[] pixels;
    private int[] rowBuf;
    private ChangeClock clock;           // ekranin hangi yerinin ne zaman degistigi ("kanit yoksa degisiklik yok")
    private volatile boolean needRef;    // acma-kapama / yakalama donusu: ekran degisim saati sifirlansin (bg thread yapar)
    // Ekran oturma kapisi (bg thread): acilista ve buyuk ekran degisiminde (pencere solmasi, sayfa degisimi) simgeler
    // silinir, ekran oturunca sifirdan taranir. Eski simgelerin maskeleri yeni sahneyi bozup kalici hayalet ya da eksik
    // simge birakiyordu; simgesiz kareden tarama gecmise bagli olmayan tek dogru sonucu verir.
    private boolean gateOpen;
    private int gateCalm, gateTries;
    private long noClearUntil;           // bu ana kadar buyuk degisim simgeleri silmez (video / surekli hareket)
    private int bigSeen;                 // ust uste kac karede ekran buyuk degisti (tek bozuk / siyah kare tum simgeleri silmesin)
    private boolean settled = true;      // son simge degisiminden sonra yansima suresi dolunca bir "oturma taramasi" yapildi mi
    private long settleAt;               // oturma taramasinin zamani
    private int quietScans;              // ust uste kac taramada ne ekran ne simgeler degisti
    private float[] drawnPacked = ChangeClock.EMPTY; // simdi ekranda cizili simgeler (ChangeClock.pack)
    private volatile int emptyStreak;
    private PowerManager power;
    private long nextHeatCheck;
    private int heatMult = 1;
    private long lastCostMs;
    private volatile List<Detector.Item> lastItems = Collections.emptyList();
    private int lastStyle = -1;
    private float lastSf = -1f;
    private int lastAlpha = -1;
    private float lastEdge = -1f;
    private long lastProc;
    private boolean destroyed;
    private boolean erisim;          // kare kaynagi erisilebilirlik (MediaProjection yok)
    private boolean erisimBusy;      // istek yolda
    private long erisimLastReq;
    private long erisimKopuk;        // erisilebilirlik baglantisinin koptugu an (0: bagli)
    private Object erisimSonPv;      // son kullanilan baglanti (degisince yoldaki istek unutulur)
    /** Erisilebilirlik baglantisi kopunca bu kadar beklenir; sistem servisi yeniden baglarsa etiketler surer. Android 14
     *  emulatorunde baska bir uygulama ekran kaydina baslayinca sistem servisi ~1,3 sn birakip yeniden bagladi; RenkAyirt
     *  hemen durup bir daha acilmiyordu (zorlama 8.-9. tur, 12 Aralik). */
    private static final long ERISIM_KOPUK_BEKLE_MS = 6000;
    private int erisimFails;
    private boolean erisimClean;     // son erisilebilirlik karesinde bizim katman yok mu (Android 14+ pencere goruntusu)
    private String curPkg;           // erisilebilirlik: on plandaki uygulama (uygulamaya gore mod)
    private final UygulamaKapali kapali = new UygulamaKapali(); // Ozellik.UYGULAMAYA_GORE_KAPALI: "Kapali" secilen uygulama
    private float[] erisimBoxes;     // erisilebilirlik: dugme / kutu sinirlari (Basit mod, yakalama olceginde)
    private volatile long secureUntil; // erisilebilirlik: guvenli pencere (ekran goruntusune izin yok) uyarisi bu zamana kadar
    private volatile boolean symbolsOn = true;
    private volatile float[] discsA = new float[0];
    private volatile float[] discsB = new float[0];
    private final Stabilizer stabilizer = new Stabilizer();
    private volatile boolean resetStab;

    // Nisangah (ui is parcacigi pencereyi, bg is parcacigi okumayi yapar)
    private NisanView nisan;
    private WindowManager.LayoutParams nisanParams;
    private volatile boolean nisanOn;
    private volatile float nisanX = -1f, nisanY = -1f;  // artinin ekrandaki yeri (gercek px)
    private long lastNisan;
    private int lastNisanHash, lastNisanPx = -1, lastNisanPy = -1;
    // Ekran donunce (yatay / dikey) yakalama boyutu yeniden kurulur
    private DisplayManager.DisplayListener dispListener;
    private final Runnable rotateRun = new Runnable() {
        @Override
        public void run() {
            checkRotation();
        }
    };

    // Olcum yazisi (dugmenin yaninda): tarama suresi, okuma suresi, tarama/sn, kare/sn, bekleme
    private int btnSize;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean showStats = true;
    private volatile String[] statLines = new String[]{"tarama -", "- tarama/sn", "- kare/sn", "titreme/dk D0 T0", "son -"};
    // Titreme sayaclari toplamdir (hiz gostermez): son 60 saniyedeki D ve T sayisi icin saniye basina fark tutulur
    private final int[] flickRecD = new int[60], flickRecT = new int[60];
    private int flickRecPos, flickPrevD, flickPrevT;
    private volatile int btnScrX, btnScrY, btnScrW, btnScrH; // dugmenin ekrandaki yeri
    private int statFrames, statScans;
    private long statDetNs, statLastTick;
    private String lastDet = "-";
    private String battTempText = ""; // kare/sn satirinin yanindaki pil sicakligi, ornegin " 41.2°"
    private int tempTick;
    private String memText = "";      // kare/sn satirinin sonundaki uygulama bellegi (PSS), ornegin " 183MB"
    private TestRecorder recorder;    // test kaydi (ayarda "kayit" aciksa); yalniz bg thread'den kullanilir
    private int memTick;
    // "1 dk once" yan kutusu: son 61 saniyenin yazilari; dolunca en eski kayit tam 60 saniye onceki degerdir
    private final String[][] statHist = new String[61][];
    private int statHistPos, statHistN;
    private static final String[] PREV_EMPTY = new String[]{"tarama - ms", "- tarama/sn", "- kare/sn", "titreme/dk -", "(1 dk önce)"};
    private volatile String[] prevLines = PREV_EMPTY;
    // Yakalama durdu mu (baska bir ekran kaydi vb.): kare gelmiyor
    private volatile boolean lost;
    private int zeroTicks;
    private float appliedWf = 1f;        // dugme penceresinin uygulanan genisligi (dugme genisligi x bu sayi)
    private volatile boolean beat; // dugmede her saniye degisen minik nokta: ekran sakinken de kare uretir
    private final Runnable statsRun = new Runnable() {
        @Override
        public void run() {
            statsTick();
        }
    };

    // Deneysel guc tasarrufu: kareler arasinda ekran yakalamayi durdurur (hepsi bg thread'inde)
    private static final long WATCHDOG_MS = 1500;
    private Surface readerSurface;
    private boolean saveMode;
    private boolean saveBroken;
    private boolean saveWorked;
    private boolean paused;
    private boolean resumePending;
    private int watchdogMiss;
    private int saveFails;
    private long curGap = 165;
    private final Runnable resumeRun = new Runnable() {
        @Override
        public void run() {
            doResume();
        }
    };
    private final Runnable watchdogRun = new Runnable() {
        @Override
        public void run() {
            watchdogCheck();
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    /** Servisi durdurur ve nedenini gunluge yazar (telefonda "adb logcat -s RenkAyirt" ile gorulur; zorlama 8. tur). */
    private void dur(String neden) {
        Log.i("RenkAyirt", "Servis duruyor: " + neden);
        stopSelf();
    }

    /** Uygulama son uygulamalar listesinden kaydirilip kapatilinca servisi, katmani ve yuzen dugmeyi de kapat. */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        dur("gorev kaldirildi (son uygulamalar)");
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            dur("durdur istegi");
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_NISAN.equals(intent.getAction())) {
            if (wm != null && (projection != null || erisim)) openNisan();
            return START_NOT_STICKY;
        }
        if (intent == null || projection != null || erisim) return START_NOT_STICKY;
        if (ACTION_ERISIM.equals(intent.getAction())) {
            startErisim();
            return START_NOT_STICKY;
        }
        try {
            startForegroundNow();
            int code = intent.getIntExtra("code", 0);
            Intent data = readData(intent);
            if (data == null) {
                dur("izin verisi yok");
                return START_NOT_STICKY;
            }
            prefs = getSharedPreferences("ayar", Context.MODE_PRIVATE);
            Dil.load(prefs);
            thread = new HandlerThread("renkayirt-yakala", Process.THREAD_PRIORITY_BACKGROUND);
            thread.start();
            bg = new Handler(thread.getLooper());

            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projection = mpm.getMediaProjection(code, data);
            if (projection == null) {
                dur("yansitma alinamadi");
                return START_NOT_STICKY;
            }
            projection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    if (!destroyed) {
                        // biz kapatmadik: sistem durdurdu (Android 15 QPR1+ / 16: ekran kilitlenince). KilitBildirimi.java
                        if (Ozellik.KILITTE_YENIDEN_BASLAT) KilitBildirimi.goster(CaptureService.this);
                        dur("sistem yansitmayi durdurdu");
                    }
                }
            }, bg);
            if (Ozellik.KILITTE_YENIDEN_BASLAT) KilitBildirimi.kaldir(this);

            wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            power = (PowerManager) getSystemService(Context.POWER_SERVICE);
            DisplayMetrics dm = new DisplayMetrics();
            getRealMetrics(dm);
            setupSize(dm);

            addOverlay();
            addButton();
            statLastTick = SystemClock.uptimeMillis();
            bg.postDelayed(statsRun, 1000);

            reader = newReader();
            readerSurface = reader.getSurface();
            virtualDisplay = projection.createVirtualDisplay("RenkAyirt", capW, capH, dm.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, readerSurface, null, bg);
            watchRotation();
            running = true;
        } catch (Exception e) {
            Toast.makeText(this, Dil.t("Başlatılamadı: ", "Could not start: ") + e.getClass().getSimpleName(),
                    Toast.LENGTH_LONG).show();
            dur("baslatma hatasi");
        }
        return START_NOT_STICKY;
    }

    /** Erisilebilirlik kaynagi: MediaProjection yok; kareler ErisimKoprusu'ndan, en fazla ~3/sn. */
    private void startErisim() {
        try {
            if (ErisimKoprusu.provider == null) {
                Toast.makeText(this, Dil.t("Erişilebilirlik servisi açık değil", "The accessibility service is off"),
                        Toast.LENGTH_LONG).show();
                dur("erisilebilirlik kapali (baslarken)");
                return;
            }
            erisim = true;
            prefs = getSharedPreferences("ayar", Context.MODE_PRIVATE);
            Dil.load(prefs);
            thread = new HandlerThread("renkayirt-yakala", Process.THREAD_PRIORITY_BACKGROUND);
            thread.start();
            bg = new Handler(thread.getLooper());
            wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            power = (PowerManager) getSystemService(Context.POWER_SERVICE);
            DisplayMetrics dm = new DisplayMetrics();
            getRealMetrics(dm);
            setupSize(dm);
            addOverlay();
            addButton();
            statLastTick = SystemClock.uptimeMillis();
            bg.postDelayed(statsRun, 1000);
            bg.post(erisimRun);
            watchRotation();
            running = true;
        } catch (Exception e) {
            Toast.makeText(this, Dil.t("Başlatılamadı: ", "Could not start: ") + e.getClass().getSimpleName(),
                    Toast.LENGTH_LONG).show();
            dur("erisim baslatma hatasi");
        }
    }

    /** Erisilebilirlik dongusu (bg): tarama araligi gelince bir kare ister; kare gelince ortak isleme gider. */
    private final Runnable erisimRun = new Runnable() {
        @Override
        public void run() {
            if (destroyed || !erisim) return;
            long now = SystemClock.uptimeMillis();
            long wait = Math.max(ERISIM_MIN_GAP_MS, curGap > 0 ? curGap : ERISIM_MIN_GAP_MS);
            if (!symbolsOn && !nisanOn) wait = 500;
            ErisimKoprusu.Provider pv = ErisimKoprusu.provider;
            if (pv == null) {
                // baglanti koptu: kullanici kapattiysa geri gelmez -> dur; sistem yeniden baglarsa (ERISIM_KOPUK_BEKLE_MS
                // icinde) devam. Beklerken eski etiketler silinir (ekran o arada degismis olabilir).
                if (erisimKopuk == 0L) {
                    erisimKopuk = now;
                    clearAll();
                    Log.i("RenkAyirt", "Erisilebilirlik baglantisi koptu, bekleniyor");
                }
                if (now - erisimKopuk >= ERISIM_KOPUK_BEKLE_MS) {
                    dur("erisilebilirlik baglantisi koptu");
                    return;
                }
                Handler hk = bg;
                if (hk != null) hk.postDelayed(this, 200);
                return;
            }
            if (erisimKopuk != 0L) {
                Log.i("RenkAyirt", "Erisilebilirlik baglantisi geri geldi (" + (now - erisimKopuk) + " ms)");
                erisimKopuk = 0L;
                gateOpen = false; // etiketler ekran oturunca sifirdan
                gateCalm = 0;
                gateTries = 0;
                needRef = true;
            }
            if (pv != erisimSonPv) {
                erisimSonPv = pv;
                erisimBusy = false; // eski baglantiya giden istegin yaniti gelmeyecek
            }
            if (Ozellik.UYGULAMAYA_GORE_KAPALI) { // UygulamaKapali.java: "Kapali" uygulamada etiket ve tarama yok
                int k = kapali.guncelle(prefs, curPkg, nisanOn);
                if (k > 0) {
                    clearAll();
                    ErisimKoprusu.wantBoxes = false;
                } else if (k < 0) {
                    gateOpen = false; // etiketler ekran oturunca sifirdan
                    gateCalm = 0;
                    gateTries = 0;
                    needRef = true;
                }
                if (kapali.simdi()) wait = Math.max(wait, UygulamaKapali.BEKLE_MS); // yalniz uygulama adi sorulur
            }
            if (!erisimBusy && now - erisimLastReq >= wait && (symbolsOn || nisanOn) && (power == null || power.isInteractive())) {
                erisimBusy = true;
                erisimLastReq = now;
                try {
                    pv.request(capW, capH, realW, realH, new ErisimKoprusu.Sink() {
                        @Override
                        public void onFrame(final int[] argb, final boolean clean, final int vx0, final int vy0, final int vx1,
                                            final int vy1, String why, final ErisimKoprusu.Extra extra) {
                            Handler h = bg;
                            if (h == null) return;
                            h.post(new Runnable() {
                                @Override
                                public void run() {
                                    erisimBusy = false;
                                    if (destroyed) return;
                                    if (extra != null) erisimExtra(extra);
                                    if (argb == null) {
                                        erisimFails++;
                                        return;
                                    }
                                    erisimFails = 0;
                                    secureUntil = 0L;
                                    erisimClean = clean;
                                    photoDetector.setValidArea(vx0, vy0, vx1, vy1);
                                    processCommon(null, argb);
                                }
                            });
                        }
                    });
                } catch (Throwable t) {
                    erisimBusy = false;
                }
            }
            if (erisimBusy && now - erisimLastReq > 4000) erisimBusy = false; // yanit gelmedi: yeniden dene
            Handler h = bg;
            if (h != null) h.postDelayed(this, 60);
        }
    };

    /** Yakalama boyutu: kisa kenar CAP_W piksel (dikeyde genislik 360, yatayda yukseklik 360); detektorler yeniden kurulur. */
    private void setupSize(DisplayMetrics dm) {
        realW = dm.widthPixels;
        realH = dm.heightPixels;
        float sc = CAP_W / (float) Math.max(1, Math.min(realW, realH));
        capW = Math.max(100, Math.round(realW * sc));
        capH = Math.max(100, Math.round(realH * sc));
        pixels = new int[capW * capH];
        rowBuf = new int[capW];
        detector = new Detector(capW, capH);
        photoDetector = new PhotoDetector(capW, capH);
        clock = new ChangeClock(capW, capH);
        stabilizer.reset();
        stabilizer.setProbe(clock);
    }

    /** Oyuna gore gorunus: erisilebilirlikte on plandaki uygulamaya ozel ayar ("stil@paket", "boyut@paket") varsa o. */
    private int appInt(String key, int def) {
        String pk = erisim ? curPkg : null;
        if (pk != null && prefs.contains(key + "@" + pk)) return prefs.getInt(key + "@" + pk, def);
        return prefs.getInt(key, def);
    }

    private static int[] toArray(java.util.List<Integer> l) {
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }

    /** Bu uygulama icin mod: 0 Basit, 1 Karmasik. Erisilebilirlikte uygulamaya ozel ayar ("mod@paket") varsa o. */
    private int curMode() {
        int m = rawMode();
        return m == 2 ? (autoPhoto ? 1 : 0) : m;
    }

    /** Ayardaki mod: 0 Basit, 1 Karmasik, 2 Otomatik (erisilebilirlikte uygulamaya ozel ayar "mod@paket" varsa o). */
    private int rawMode() {
        String pk = erisim ? curPkg : null;
        int m = pk != null && prefs.contains("mod@" + pk) ? prefs.getInt("mod@" + pk, 0) : prefs.getInt("mod", 0);
        return m == 1 || m == 2 ? m : 0;
    }

    // Otomatik mod: ekranin ne kadari duz renk (bloklar), gecikmeli karar
    private boolean autoPhoto;
    private int autoVotes;
    static final float AUTO_TO_PHOTO = 0.50f, AUTO_TO_SIMPLE = 0.70f;
    private static final int AUTO_VOTES = 3;

    /**
     * Otomatik mod (bg, taramadan once): pikseller 6x6 bloklara bolunur; bloktaki en acik ve en koyu pikselin farki her
     * renkte 20'den azsa blok "duz" sayilir. Duz oran < %50: fotograf / video gibi -> Karmasik; > %70: duz renkli ekran
     * (bulmaca, dugme) -> Basit; arada eski karar kalir. Yeni karar ust uste 3 taramada tutarsa gecilir (oynamasin).
     */
    private void autoDecide(int fromRow) {
        int w = capW, h = capH;
        int blocks = 0, flat = 0;
        int[] p = pixels;
        for (int by = Math.max(fromRow, 0); by + 6 <= h; by += 6) {
            for (int bx = 0; bx + 6 <= w; bx += 6) {
                int rMin = 255, rMax = 0, gMin = 255, gMax = 0, bMin = 255, bMax = 0;
                for (int y = by; y < by + 6; y += 2) {
                    int o = y * w;
                    for (int x = bx; x < bx + 6; x += 2) {
                        int v = p[o + x];
                        int r = (v >> 16) & 255, g = (v >> 8) & 255, b = v & 255;
                        if (r < rMin) rMin = r;
                        if (r > rMax) rMax = r;
                        if (g < gMin) gMin = g;
                        if (g > gMax) gMax = g;
                        if (b < bMin) bMin = b;
                        if (b > bMax) bMax = b;
                    }
                }
                blocks++;
                if (rMax - rMin < 20 && gMax - gMin < 20 && bMax - bMin < 20) flat++;
            }
        }
        if (blocks == 0) return;
        float f = flat / (float) blocks;
        lastFlat = f;
        boolean want = f < AUTO_TO_PHOTO ? true : f > AUTO_TO_SIMPLE ? false : autoPhoto;
        if (want == autoPhoto) {
            autoVotes = 0;
            return;
        }
        if (++autoVotes >= AUTO_VOTES) {
            autoPhoto = want;
            autoVotes = 0;
            resetStab = true; // yeni algilayiciyla bastan
        }
    }

    private volatile float lastFlat = -1f; // son olculen duz oran (kayit icin)

    /**
     * Erisilebilirlik karesinin ek bilgisi (bg): guvenli pencere uyarisi, uygulama degisimi (etiketler silinir, ekran
     * oturunca yeni uygulamanin moduyla taranir; son uygulama ayar ekraninda gosterilir), dugme / kutu sinirlari.
     */
    private void erisimExtra(ErisimKoprusu.Extra ex) {
        erisimBoxes = ex.boxes;
        if (ex.secure) {
            if (secureUntil == 0L) clearAll();
            secureUntil = SystemClock.uptimeMillis() + 2500;
            return;
        }
        String pk = ex.pkg;
        if (pk != null && !pk.equals(curPkg) && !pk.equals(getPackageName())) {
            boolean first = curPkg == null;
            curPkg = pk;
            prefs.edit().putString("son_uyg", pk).putString("son_uyg_ad", ex.title != null ? ex.title : pk).apply();
            if (!first) {
                clearAll(); // baska uygulamaya gecildi: eski etiketler yanlis
                gateOpen = false;
                gateCalm = 0;
                gateTries = 0;
                needRef = true;
            }
        }
    }

    /** Guvenli pencere uyarisi suruyor mu (yuzen dugmedeki kutu). */
    boolean secureNow() {
        return secureUntil != 0L && SystemClock.uptimeMillis() < secureUntil;
    }

    /**
     * Desen gosterimi icin alanlar (bg). Karmasik: algilayicinin tum alanlari; en az 12 kare (~15 dp kare), ekranin en fazla
     * yarisi, kose rozetindeki baskin renk haric; Renk avcisi aciksa yalniz o aile; buyukten kucuge en fazla 60 alan.
     * Basit: etiketlerin nesne kutulari (yuvarlatilmis). regs: her alanin halkalari (dis + delikler), cls: sinifi.
     */
    private void patternRegions(boolean photo, List<Detector.Item> items, int hunt, long confused, int badge,
                                java.util.List<java.util.List<float[]>> regs, java.util.List<Integer> cls) {
        if (!photo) {
            for (Detector.Item it : items) {
                java.util.List<float[]> one = new java.util.ArrayList<float[]>();
                one.add(AlanCizgisi.roundedBox(it.x, it.y, it.w, it.h));
                regs.add(one);
                cls.add(it.cls);
            }
            return;
        }
        Desen.photoRegions(photoDetector, hunt, confused, badge, regs, cls);
    }

    /**
     * Basit mod + erisilebilirlik: sistemden gelen dugme / kutu sinirlari. Kutunun ic kismi (kenarlardan %18 iceride)
     * 5x5 noktada okunur; noktalarin en az %70'i ayni renkse (beyaz, gri, siyah haric) ve orada zaten etiket yoksa kutunun
     * ortasina etiket eklenir. Oyunlarda dugum yoktur (tek yuzey): orada degisen bir sey olmaz.
     */
    private List<Detector.Item> addBoxItems(List<Detector.Item> raw, float[] boxes) {
        if (boxes == null || boxes.length < 4) return raw;
        List<Detector.Item> out = new java.util.ArrayList<Detector.Item>(raw);
        int[] votes = new int[32];
        for (int b = 0; b + 3 < boxes.length; b += 4) {
            float x0 = boxes[b], y0 = boxes[b + 1], x1 = boxes[b + 2], y1 = boxes[b + 3];
            float bw = x1 - x0, bh = y1 - y0;
            if (bw < 8f || bh < 8f) continue;
            float cx = (x0 + x1) / 2f, cy = (y0 + y1) / 2f;
            boolean taken = false;
            for (Detector.Item it : out) {
                if (Math.abs(it.x - cx) < Math.max(it.w, bw) / 2f && Math.abs(it.y - cy) < Math.max(it.h, bh) / 2f) {
                    taken = true;
                    break;
                }
            }
            if (taken) continue;
            java.util.Arrays.fill(votes, 0);
            int n = 0;
            for (int j = 0; j < 5; j++) {
                int y = (int) (y0 + bh * (0.18f + 0.64f * j / 4f));
                if (y < 0 || y >= capH) continue;
                for (int i = 0; i < 5; i++) {
                    int x = (int) (x0 + bw * (0.18f + 0.64f * i / 4f));
                    if (x < 0 || x >= capW) continue;
                    int c = Detector.nameOf(pixels[y * capW + x]);
                    if (c > 0 && c < votes.length) votes[c]++;
                    n++;
                }
            }
            if (n < 15) continue;
            int best = 0;
            for (int c = 1; c < votes.length; c++) if (votes[c] > votes[best]) best = c;
            if (best == 0 || best == 1 || best == 29 || best == 30 || votes[best] * 10 < n * 7) continue;
            out.add(new Detector.Item(cx, cy, bw, bh, best, false));
        }
        return out;
    }

    private ImageReader newReader() {
        ImageReader r = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2);
        r.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
            @Override
            public void onImageAvailable(ImageReader ir) {
                if (ir == reader) onFrame(ir);
            }
        }, bg);
        return r;
    }

    /** Ekran donunce haber al (bg). Yedek olarak statsTick de saniyede bir bakar. */
    private void watchRotation() {
        try {
            DisplayManager dmg = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
            dispListener = new DisplayManager.DisplayListener() {
                @Override
                public void onDisplayAdded(int id) { }

                @Override
                public void onDisplayRemoved(int id) { }

                @Override
                public void onDisplayChanged(int id) {
                    Handler h = bg;
                    if (id == Display.DEFAULT_DISPLAY && h != null) {
                        h.removeCallbacks(rotateRun);
                        h.postDelayed(rotateRun, 150);
                    }
                }
            };
            dmg.registerDisplayListener(dispListener, bg);
        } catch (Exception e) {
            dispListener = null;
        }
    }

    /**
     * Yatay / dikey (bg): ekran boyutu degistiyse yakalamayi yeni boyutta yeniden kurar. Etiketler silinir, ekran oturunca
     * yeniden taranir. MediaProjection: ayni sanal ekran resize + yeni ImageReader (Android 14+ ikinci createVirtualDisplay
     * yasak). Erisilebilirlik: sonraki istek yeni boyutla gider.
     */
    private void checkRotation() {
        if (destroyed || wm == null || overlay == null) return;
        DisplayMetrics dm = new DisplayMetrics();
        try {
            getRealMetrics(dm);
        } catch (Exception e) {
            return;
        }
        if (dm.widthPixels <= 0 || dm.heightPixels <= 0 || (dm.widthPixels == realW && dm.heightPixels == realH)) return;
        setupSize(dm);
        clearAll();
        gateOpen = false;
        gateCalm = 0;
        gateTries = 0;
        needRef = true;
        lastNisanHash = 0;
        lastNisanPx = -1;
        overlay.setScreen(realW, realH);
        overlay.setAreas(null);
        if (virtualDisplay != null) {
            ImageReader old = reader;
            try {
                reader = newReader();
                readerSurface = reader.getSurface();
                virtualDisplay.resize(capW, capH, dm.densityDpi);
                if (!paused) virtualDisplay.setSurface(readerSurface);
            } catch (Exception e) {
                // yoksay: sonraki saniye yeniden denenmez (boyut guncellendi); kareler boyut kontrolunden gecmez
            }
            if (old != null && old != reader) {
                try {
                    old.setOnImageAvailableListener(null, null);
                    old.close();
                } catch (Exception e) {
                    // yoksay
                }
            }
        }
        ui.post(new Runnable() {
            @Override
            public void run() {
                clampWindows();
            }
        });
    }

    /** Dondurmeden sonra dugme ve nisangah ekranin disinda kalmasin (ui). */
    private void clampWindows() {
        if (destroyed || wm == null) return;
        if (button != null && buttonParams != null) {
            buttonParams.x = Math.max(0, Math.min(buttonParams.x, realW - btnSize));
            buttonParams.y = Math.max(0, Math.min(buttonParams.y, realH - btnSize));
            try {
                wm.updateViewLayout(button, buttonParams);
            } catch (Exception e) {
                // yoksay
            }
        }
        if (nisan != null) placeNisan(nisanX, nisanY);
    }

    // ---- Nisangah ----

    /** Nisangahi ac (ui): ekranin ortasinda; etiketler gizlenir, tarama durur, yalniz arti noktasi okunur. */
    private void openNisan() {
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (destroyed || wm == null) return;
                if (nisan == null) {
                    nisan = new NisanView(CaptureService.this, CaptureService.this);
                    nisanParams = new WindowManager.LayoutParams(nisan.widthPx(), nisan.heightPx(),
                            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                            PixelFormat.TRANSLUCENT);
                    nisanParams.gravity = Gravity.TOP | Gravity.START;
                    if (Build.VERSION.SDK_INT >= 28) {
                        nisanParams.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                    }
                    nisanX = realW / 2f;
                    nisanY = realH * 0.55f;
                    boolean f = NisanView.wantFlip(nisanY, getResources().getDisplayMetrics().density);
                    nisan.setFlip(f);
                    int ww = nisan.widthPx();
                    int wx = Math.max(0, Math.min(Math.max(0, realW - ww), Math.round(nisanX - ww / 2f)));
                    nisan.setCrossX(nisanX - wx);
                    nisanParams.x = wx;
                    nisanParams.y = Math.round(nisanY - nisan.crossOffY(f));
                    try {
                        wm.addView(nisan, nisanParams);
                    } catch (Exception e) {
                        nisan = null;
                        return;
                    }
                }
                nisanOn = true;
                final Handler h = bg;
                if (h != null) {
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            // etiketleri gizle (pencere ve etiketler okunan goruntuye girmesin)
                            clearAll();
                            overlay.setAreas(null);
                            lastNisanHash = 0;
                            lastNisanPx = -1;
                            if (paused) doResume();
                        }
                    });
                }
            }
        });
    }

    @Override
    public void nisanMove(float dx, float dy) {
        placeNisan(nisanX + dx, nisanY + dy);
    }

    /** Artiyi ekrandaki (x, y) noktasina koyar (ui); pencere buna gore yerlesir, ust kenarda duzen ters doner. */
    private void placeNisan(float x, float y) {
        if (nisan == null || nisanParams == null || wm == null) return;
        x = Math.max(0f, Math.min(realW - 1f, x));
        y = Math.max(0f, Math.min(realH - 1f, y));
        nisanX = x;
        nisanY = y;
        boolean f = NisanView.wantFlip(y, getResources().getDisplayMetrics().density);
        nisan.setFlip(f);
        int ww = nisan.widthPx();
        int wx = Math.round(x - ww / 2f);
        wx = Math.max(0, Math.min(Math.max(0, realW - ww), wx)); // pencere (buyutec) ekranda kalsin
        nisan.setCrossX(x - wx);
        nisanParams.x = wx;
        nisanParams.y = Math.round(y - nisan.crossOffY(f));
        try {
            wm.updateViewLayout(nisan, nisanParams);
        } catch (Exception e) {
            // yoksay
        }
    }

    @Override
    public void nisanClose() {
        nisanOn = false;
        if (nisan != null && wm != null) {
            try {
                wm.removeView(nisan);
            } catch (Exception e) {
                // yoksay
            }
        }
        nisan = null;
        needRef = true;
        Handler h = bg;
        if (h != null) {
            h.post(new Runnable() {
                @Override
                public void run() {
                    gateOpen = false; // etiketler ekran oturunca sifirdan
                    gateCalm = 0;
                    gateTries = 0;
                }
            });
        }
    }

    /**
     * Nisangah karesi (bg): arti noktasinin cevresini (ZN x ZN yakalama pikseli) buyutece, ortadaki 3x3'un ortalama
     * rengini ada cevirir. Bolge ve nokta degismediyse cizim yenilenmez (kendi cizimimiz yeni kare uretip donguye girmesin).
     */
    private void nisanFrame(Image img, int[] argb) {
        NisanView nv = nisan;
        if (nv == null) return;
        int cw = capW, ch = capH;
        int px = Math.round(nisanX * (float) cw / realW), py = Math.round(nisanY * (float) ch / realH);
        int[] z = new int[NisanView.ZN * NisanView.ZN];
        IntBuffer ib = null;
        int rowInts = cw;
        if (img != null) {
            Image.Plane plane = img.getPlanes()[0];
            ByteBuffer buf = plane.getBuffer();
            buf.order(ByteOrder.nativeOrder());
            ib = buf.asIntBuffer();
            rowInts = plane.getRowStride() / 4;
        }
        int sr = 0, sg = 0, sb = 0, sn = 0, hash = 17;
        for (int j = -NisanView.ZR; j <= NisanView.ZR; j++) {
            int y = py + j;
            for (int i = -NisanView.ZR; i <= NisanView.ZR; i++) {
                int x = px + i;
                int v = 0xFF000000;
                if (x >= 0 && y >= 0 && x < cw && y < ch) {
                    if (ib != null) {
                        int raw = ib.get(y * rowInts + x); // bellekte R,G,B,A: int olarak A B G R
                        v = 0xFF000000 | (raw & 0xFF00) | ((raw & 0xFF) << 16) | ((raw >> 16) & 0xFF);
                    } else {
                        v = argb[y * cw + x] | 0xFF000000;
                    }
                    if (i >= -1 && i <= 1 && j >= -1 && j <= 1) {
                        sr += (v >> 16) & 255;
                        sg += (v >> 8) & 255;
                        sb += v & 255;
                        sn++;
                    }
                }
                z[(j + NisanView.ZR) * NisanView.ZN + (i + NisanView.ZR)] = v;
                hash = hash * 31 + v;
            }
        }
        if (hash == lastNisanHash && px == lastNisanPx && py == lastNisanPy) return;
        lastNisanHash = hash;
        lastNisanPx = px;
        lastNisanPy = py;
        int cls = 0;
        if (sn > 0) cls = PhotoDetector.classOf(((sr / sn) << 16) | ((sg / sn) << 8) | (sb / sn));
        nv.setData(z, cls);
    }

    @SuppressWarnings("deprecation")
    private static Intent readData(Intent intent) {
        return intent.getParcelableExtra("data");
    }

    @SuppressWarnings("deprecation")
    private void getRealMetrics(DisplayMetrics dm) {
        wm.getDefaultDisplay().getRealMetrics(dm);
    }

    private void startForegroundNow() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "RenkAyırt", NotificationManager.IMPORTANCE_LOW));
        Intent stop = new Intent(this, CaptureService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent pi = PendingIntent.getService(this, 0, stop, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setContentTitle(Dil.t("RenkAyırt çalışıyor", "RenkAyırt is running"))
                .setContentText(Dil.t("Durdurmak için bu bildirime dokun", "Tap this notification to stop"))
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentIntent(pi)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(1, n);
        }
    }

    private void addOverlay() {
        overlay = new OverlayView(this);
        overlay.setScreen(realW, realH); // olcek gercek ekran boyundan (gezinme cubugu aciksa pencere kisa kalir)
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.alpha = 0.8f;
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        wm.addView(overlay, lp);
    }

    private void addButton() {
        int size = Math.round(52 * getResources().getDisplayMetrics().density);
        btnSize = size;
        showStats = prefs.getBoolean("olcum", false);
        appliedWf = showStats ? PANEL_TOTAL : 1f;
        buttonParams = new WindowManager.LayoutParams(Math.round(size * appliedWf), size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        buttonParams.gravity = Gravity.TOP | Gravity.START;
        buttonParams.x = Math.round(realW * 0.02f);
        buttonParams.y = Math.round(realH * 0.20f);
        button = new FloatButton(this);
        wm.addView(button, buttonParams);
    }

    /** Olcum yazisi acik/kapali olunca dugme penceresinin genisligini ayarlar (ana is parcacigi). */
    private void applyButtonSize() {
        if (button == null || wm == null || buttonParams == null) return;
        buttonParams.width = Math.round(btnSize * appliedWf);
        buttonParams.height = btnSize;
        try {
            wm.updateViewLayout(button, buttonParams);
        } catch (Exception e) {
            // yoksay
        }
    }

    /**
     * Saniyede bir (bg thread): hic kare gelmiyorsa yakalama durmustur (ornegin baska bir ekran kaydi basladi).
     * Donmus simgeleri sil, uyar, ara sira yakalamayi yeniden baglamayi dene. Kare gelince kendiliginden duzelir.
     */
    private void checkLost() {
        beat = !beat;
        boolean expect = symbolsOn && !prefs.getBoolean("tasarruf", SAVE_DEFAULT)
                && (power == null || power.isInteractive()); // ekran kapaliyken kare gelmemesi normal
        if (expect && statFrames == 0) zeroTicks++; else zeroTicks = 0;
        boolean nowLost = expect && zeroTicks >= 3;
        if (nowLost) {
            if (!lost) {
                lost = true;
                lastItems = Collections.emptyList();
                discsA = new float[0];
                discsB = new float[0];
                drawnPacked = ChangeClock.EMPTY;
                needRef = true;
                stabilizer.reset();
                overlay.update(Collections.<Detector.Item>emptyList(), capW, capH, 0, 1f);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(CaptureService.this, Dil.t(
                                "Ekran yakalama durdu (başka bir ekran kaydı olabilir). Uygulamayı açıp 2. adımla yeniden başlat.",
                                "Screen capture stopped (maybe another screen recording). Open the app and start again with step 2."),
                                Toast.LENGTH_LONG).show();
                    }
                });
            }
            if (zeroTicks % 4 == 3) {
                try {
                    if (virtualDisplay != null && readerSurface != null) {
                        virtualDisplay.setSurface(null);
                        virtualDisplay.setSurface(readerSurface);
                    }
                } catch (Exception e) {
                    // yoksay
                }
            }
        } else if (lost) {
            lost = false;
            needRef = true; // simgeler hemen geri gelsin
        }
    }

    /** Simge katmani ekrandan kisaysa (gezinme cubugu acik) kac px kisa oldugunu olcum yazisina ekler: " k138". */
    private String shortText() {
        OverlayView ov = overlay;
        if (ov == null || ov.getHeight() <= 0) return "";
        int dh = realH - ov.getHeight();
        return dh > 2 ? " k" + dh : "";
    }

    /** Saniyede bir (bg thread): sayaclari yazilara cevirir, dugmeyi yeniler. */
    private void statsTick() {
        if (destroyed || bg == null) return;
        long now = SystemClock.uptimeMillis();
        long el = Math.max(1, now - statLastTick);
        statLastTick = now;
        boolean wasEn = Dil.en;
        Dil.load(prefs);
        if (wasEn != Dil.en) {
            // dil degisti: cizili etiketler ve nisangah yeni dilde yeniden cizilsin (ekran sabitse tarama yok)
            OverlayView ov = overlay;
            if (ov != null) ov.postInvalidate();
            NisanView nv = nisan;
            if (nv != null) nv.postInvalidate();
        }
        checkRotation(); // dondurme dinleyicisi kacirirsa yedek
        checkLost();
        if (statScans > 0) lastDet = String.format(java.util.Locale.US, "%.1f", statDetNs / 1e6f / statScans);
        String last = "-";
        int lr = stabilizer.lastReason;
        int lc = stabilizer.lastCls;
        if (lr >= 0 && lc > 0 && lc < SymbolPainter.CODES.length) {
            last = SymbolPainter.CODES[lc] + " " + Math.round(stabilizer.lastX) + "," + Math.round(stabilizer.lastY)
                    + " " + (lr == 0 ? "D" : "T") + stabilizer.lastGone;
        }
        if (tempTick++ % 3 == 0) battTempText = readBatteryTempText(); // sicaklik yavas degisir: 3 saniyede bir oku
        if (memTick++ % 5 == 0) memText = readMemText(); // bellek de yavas degisir: 5 saniyede bir oku
        int fd = stabilizer.flickD, ft = stabilizer.flickT;
        flickRecD[flickRecPos] = fd >= flickPrevD ? fd - flickPrevD : fd; // sayac sifirlandiysa yeni deger farktir
        flickRecT[flickRecPos] = ft >= flickPrevT ? ft - flickPrevT : ft;
        boolean flickNow = flickRecD[flickRecPos] > 0 || flickRecT[flickRecPos] > 0; // bu saniye titreme sayaci artti mi
        flickPrevD = fd;
        flickPrevT = ft;
        flickRecPos = (flickRecPos + 1) % flickRecD.length;
        int minD = 0, minT = 0;
        for (int i = 0; i < flickRecD.length; i++) {
            minD += flickRecD[i];
            minT += flickRecT[i];
        }
        statLines = new String[]{
                "tarama " + lastDet + " ms",
                String.format(java.util.Locale.US, "%.1f", statScans * 1000f / el) + " tarama/sn",
                Math.round(statFrames * 1000f / el) + " kare/sn" + battTempText + memText,
                "titreme/dk D" + minD + " T" + minT + shortText(),
                "son " + last};
        // "1 dk once" yan kutusu: 60 saniye once yazilan ilk dort satir (son satir kutunun etiketi)
        statHist[statHistPos] = statLines;
        statHistPos = (statHistPos + 1) % statHist.length;
        if (statHistN < statHist.length) statHistN++;
        if (statHistN >= statHist.length) {
            String[] old = statHist[statHistPos]; // en eski kayit
            prevLines = new String[]{old[0], old[1], old[2], old[3], PREV_EMPTY[4]};
        }
        // test kaydi: ayar acik/kapali olunca baslar/durur; saniyelik olcum satiri ve titreme olayi iletilir
        boolean wantRec = prefs.getBoolean("kayit", false);
        if (wantRec && recorder == null) {
            recorder = new TestRecorder(this, recHeader());
        } else if (!wantRec && recorder != null) {
            recorder.stop();
            recorder = null;
        }
        if (recorder != null) {
            recorder.stat(statLines);
            recorder.settings(recSettings());
            if (flickNow) recorder.event();
        }
        statFrames = 0;
        statScans = 0;
        statDetNs = 0;
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (destroyed || button == null) return;
                showStats = prefs.getBoolean("olcum", false);
                // olcum acik: iki kutu; yalniz uyari: tek kutu; ikisi de yok: sadece dugme
                float wf = showStats ? PANEL_TOTAL : (lost || secureNow() ? PANEL_W : 1f);
                if (wf != appliedWf) {
                    appliedWf = wf;
                    applyButtonSize();
                }
                int[] loc = new int[2];
                button.getLocationOnScreen(loc);
                btnScrX = loc[0];
                btnScrY = loc[1];
                btnScrW = button.getWidth();
                btnScrH = button.getHeight();
                button.invalidate(); // minik nokta da her saniye degisir
            }
        });
        bg.postDelayed(statsRun, 1000);
    }

    void toggle() {
        symbolsOn = !symbolsOn;
        needRef = true;
        emptyStreak = 0;
        lastItems = Collections.emptyList();
        lastStyle = -1;
        if (!symbolsOn) {
            discsA = new float[0];
            discsB = new float[0];
            resetStab = true;
            overlay.update(Collections.<Detector.Item>emptyList(), capW, capH, 0, 1f);
            overlay.setPatterns(null, null);
            overlay.setAreas(null);
        } else if (bg != null) {
            bg.post(resumeRun); // tasarruf modunda durmus olabilir, hemen uyandir
        }
        button.invalidate();
    }

    // ---- Deneysel guc tasarrufu (bg thread) ----

    private void doResume() {
        if (destroyed || virtualDisplay == null || !paused) return;
        bg.removeCallbacks(resumeRun);
        try {
            virtualDisplay.setSurface(readerSurface);
        } catch (Exception e) {
            giveUpSave();
            return;
        }
        paused = false;
        resumePending = true;
        watchdogMiss = 0;
        bg.removeCallbacks(watchdogRun);
        bg.postDelayed(watchdogRun, WATCHDOG_MS);
    }

    /**
     * Yeniden baglandi ama kare gelmedi: ekran duruyor olabilir. Ekrani kendimiz bir kez
     * yeniden cizdirerek (dugme) kare zorlariz. Zorlamaya ragmen kare gelmezse mod calismiyordur.
     */
    private void watchdogCheck() {
        if (destroyed || virtualDisplay == null || !resumePending) return;
        watchdogMiss++;
        if (watchdogMiss >= 2 && !saveWorked) {
            saveFails++;
            if (saveFails >= 3) {
                giveUpSave();
                return;
            }
        }
        try {
            virtualDisplay.setSurface(null);
            virtualDisplay.setSurface(readerSurface);
        } catch (Exception e) {
            giveUpSave();
            return;
        }
        FloatButton b = button;
        if (b != null) b.postInvalidate(); // ekran ici degisiklik: yeni kare uretir
        bg.postDelayed(watchdogRun, WATCHDOG_MS);
    }

    /** Modu kapatir, yakalamayi kalici olarak acik birakir. */
    private void giveUpSave() {
        saveBroken = true;
        bg.removeCallbacks(resumeRun);
        bg.removeCallbacks(watchdogRun);
        resumePending = false;
        try {
            if (virtualDisplay != null && readerSurface != null) virtualDisplay.setSurface(readerSurface);
        } catch (Exception e) {
            // yoksay
        }
        paused = false;
        prefs.edit().putBoolean("tasarruf", false).apply();
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(CaptureService.this, Dil.t("Güç tasarrufu modu bu telefonda çalışmadı, kapattım",
                        "Power saving mode did not work on this phone, turned it off"), Toast.LENGTH_LONG).show();
            }
        });
    }

    /** Kare islendikten sonra: tasarruf modundaysa yakalamayi bir sure durdur. */
    private void afterFrame() {
        if (resumePending) {
            resumePending = false;
            saveWorked = true;
            saveFails = 0;
            bg.removeCallbacks(watchdogRun);
        }
        if (!saveMode || saveBroken || destroyed || virtualDisplay == null || paused) return;
        long delay;
        if (!symbolsOn && !nisanOn) {
            delay = 500;
        } else {
            delay = Math.max(40, curGap - (SystemClock.uptimeMillis() - lastProc));
        }
        try {
            virtualDisplay.setSurface(null);
        } catch (Exception e) {
            giveUpSave();
            return;
        }
        paused = true;
        bg.removeCallbacks(resumeRun);
        bg.postDelayed(resumeRun, delay);
    }

    void openSettings() {
        Handler h = bg;
        boolean kapaliUyg = Ozellik.UYGULAMAYA_GORE_KAPALI && kapali.simdi(); // olcum goruntusu eski uygulamadan olurdu
        if (h != null && symbolsOn && !kapaliUyg) {
            // once son taramanin dondurulmus kopyasi (olcum goruntusu), sonra ayar ekrani; ayni is parcaciginda (tarama ile yarismaz)
            h.post(new Runnable() {
                @Override
                public void run() {
                    takeSnapshot();
                    startSettings();
                }
            });
        } else {
            startSettings();
        }
    }

    private void startSettings() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    /** Olcum goruntusu: son yakalanan kare + alan haritasi + gosterilen etiketler (bg is parcacigi). */
    private void takeSnapshot() {
        try {
            int[] p = pixels;
            if (p == null || capW <= 0 || capH <= 0) return;
            boolean photo = curMode() == 1;
            int[] geo = new int[4];
            int[] lab = photo && photoDetector != null ? photoDetector.regionMap(geo) : null;
            Snapshot.last = new Snapshot(capW, capH, p.clone(), photo, geo, lab,
                    new java.util.ArrayList<Detector.Item>(lastItems),
                    SymbolPainter.normalizeStyle(prefs.getInt("stil", SymbolPainter.STYLE_CODE)), prefs.getInt("zemin", 0) == 1,
                    Detector.clampSize(prefs.getInt("boyut", 100)) / 100f, System.currentTimeMillis());
        } catch (Throwable t) {
            // olcum goruntusu yalniz yardimci; hata taramayi durdurmasin
        }
    }

    /** Pil sicakligini olcum yazisi icin metne cevirir, ornegin " 41.2°". Okunamazsa bos metin dondurur. */
    private String readBatteryTempText() {
        try {
            Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int t = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1); // 0.1 derece
                if (t > 0) return String.format(java.util.Locale.US, " %.1f°", t / 10f);
            }
        } catch (Exception e) {
            // okunamazsa sicaklik yazilmaz
        }
        return "";
    }

    /** Test kaydinin baslik satiri: cihaz, ekran ve ayarlar (durum.txt). */
    /** Kayit sirasinda degisebilen ayarlar (degisince durum.txt'ye yeni satir yazilir). */
    private String recSettings() {
        return "mod=" + prefs.getInt("mod", 0) + " hizk=" + prefs.getInt("hizk", 0)
                + " yogun=" + prefs.getInt("yogun", PhotoDetector.MID) + " stil=" + prefs.getInt("stil", SymbolPainter.STYLE_CODE)
                + " boyut=" + prefs.getInt("boyut", 100) + " zemin=" + prefs.getInt("zemin", 0)
                + " sabit=" + (prefs.getBoolean("sabit", true) ? 1 : 0)
                + " tasarruf=" + (prefs.getBoolean("tasarruf", SAVE_DEFAULT) ? 1 : 0)
                + " olcum=" + (prefs.getBoolean("olcum", false) ? 1 : 0)
                + " avci=" + prefs.getInt("avci", -1);
    }

    private String recHeader() {
        StringBuilder b = new StringBuilder();
        try {
            String ver = "?";
            try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
            b.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append(" sdk=").append(Build.VERSION.SDK_INT)
                    .append(" surum=").append(ver)
                    .append(" yakalama=").append(capW).append('x').append(capH).append(" ekran=").append(realW).append('x').append(realH)
                    .append(" yogunluk=").append(getResources().getDisplayMetrics().density)
                    .append(" genisRenk=").append(getResources().getConfiguration().isScreenWideColorGamut())
                    .append(" mod=").append(prefs.getInt("mod", 0)).append(" hizk=").append(prefs.getInt("hizk", 0))
                    .append(" yogun=").append(prefs.getInt("yogun", PhotoDetector.MID)).append(" stil=").append(prefs.getInt("stil", SymbolPainter.STYLE_CODE))
                    .append(" boyut=").append(prefs.getInt("boyut", 100)).append(" zemin=").append(prefs.getInt("zemin", 0));
        } catch (Exception e) {
            b.append("(baslik okunamadi)");
        }
        return b.toString();
    }

    /** Uygulamanin kullandigi bellegi (PSS) olcum yazisi icin metne cevirir, ornegin " 183MB". Okunamazsa bos metin dondurur. */
    private String readMemText() {
        try {
            long kb = android.os.Debug.getPss(); // KB
            if (kb > 0) return " " + Math.round(kb / 1024f) + "MB";
        } catch (Exception e) {
            // okunamazsa bellek yazilmaz
        }
        return "";
    }

    /** Telefon sicaksa veya pil azsa taramayi seyreklestirir (1 = normal). */
    private int readHeatMult() {
        int m = 1;
        try {
            if (Build.VERSION.SDK_INT >= 29 && power != null) {
                int t = power.getCurrentThermalStatus();
                if (t >= 3) m = 4; else if (t >= 2) m = 2;
            }
            Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0); // 0.1 derece
                if (temp >= 450) m = Math.max(m, 4); else if (temp >= 420) m = Math.max(m, 2);
                int lvl = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                boolean charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
                if (!charging && lvl >= 0 && scale > 0 && lvl * 100 / scale < 20) m = Math.max(m, 2);
            }
        } catch (Exception e) {
            // okunamazsa normal hizda devam
        }
        return m;
    }

    private static boolean sameItems(List<Detector.Item> a, List<Detector.Item> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            Detector.Item p = a.get(i);
            Detector.Item q = b.get(i);
            if (p.cls != q.cls || Math.abs(p.x - q.x) > 1f || Math.abs(p.y - q.y) > 1f) return false;
        }
        return true;
    }

    /** Tum simgeleri, izleri ve ekran degisim saatini sil (bg thread). */
    private void clearAll() {
        clock.reset(ChangeClock.EMPTY, SystemClock.uptimeMillis());
        bigSeen = 0;
        settled = true;
        drawnPacked = ChangeClock.EMPTY;
        quietScans = 0;
        emptyStreak = 0;
        pendTries = 0;
        lastBadge = 0;
        lastStyle = -1;
        lastItems = Collections.emptyList();
        discsA = new float[0];
        discsB = new float[0];
        stabilizer.reset();
        overlay.update(Collections.<Detector.Item>emptyList(), capW, capH, 0, 1f);
        overlay.setPatterns(null, null);
        overlay.setAreas(null);
    }

    private void onFrame(ImageReader r) {
        if (processFrame(r)) afterFrame();
    }

    /** Dondurur: kare alindi mi (alindiysa tasarruf modu durdurma karari verir). */
    private boolean processFrame(ImageReader r) {
        Image img = null;
        try {
            img = r.acquireLatestImage();
            if (img == null) return false;
            processCommon(img, null);
            return true;
        } catch (Exception e) {
            return true;
        } finally {
            if (img != null) img.close();
        }
    }

    /** Ortak tarama: kare ya MediaProjection'dan (img) ya erisilebilirlikten (argb, capW x capH ARGB) gelir. */
    private void processCommon(Image img, int[] argb) {
        try {
            statFrames++;
            // ekran dondu: eski boyuttaki kare (yolda kalmis) atlanir
            if (img != null && (img.getWidth() != capW || img.getHeight() != capH)) return;
            if (argb != null && argb.length != capW * capH) return;
            if (kameraAcik) {
                if (!kameraTemiz) {
                    clearAll();
                    kameraTemiz = true;
                }
                return;
            }
            kameraTemiz = false;
            if (nisanOn) {
                long nt = SystemClock.uptimeMillis();
                if (nt - lastNisan >= 70) {
                    lastNisan = nt;
                    nisanFrame(img, argb);
                }
                return;
            }
            // "Kapali" uygulama (UygulamaKapali.java): yolda kalmis kare de islenmez
            if (Ozellik.UYGULAMAYA_GORE_KAPALI && erisim && UygulamaKapali.kapali(prefs, curPkg)) return;
            saveMode = prefs.getBoolean("tasarruf", SAVE_DEFAULT);
            boolean photo = curMode() == 1;
            ErisimKoprusu.wantBoxes = erisim && !photo;
            PhotoDetector.sticky = prefs.getBoolean("sabit", true); // deneme: sinirdaki renkte eski etiketi tut
            // Basit: hep ayni hiz. Karmasik: Normal ya da Asiri (video gibi hizli degisen ekranlar icin). Ekran degismiyorsa
            // zaten tarama yapilmaz (atlama), bu yuzden hiz yalnizca degisen ekranda isi/pili etkiler.
            boolean extreme = photo && prefs.getInt("hizk", 0) == 1;
            long gap = extreme ? GAP_EXTREME_MS : GAP_BASE_MS;
            int capMul = extreme ? 3 : 4; // islemci payi: Normal / Basit en fazla yaklasik %25, Asiri yaklasik %33
            long now = SystemClock.uptimeMillis();
            if (now >= nextHeatCheck) {
                nextHeatCheck = now + 5000;
                heatMult = readHeatMult();
            }
            // Cizilen simgenin yakalanan karede gorunmesi birkac kare surebilir: tarama araligi uzayinca (isinma, pil, yavas islemci)
            // "belirsiz" pencere de uzamali. Aralik x 6, en az 1 sn, en cok 4 sn (bos ekran carpani haric).
            ChangeClock.WINDOW_MS = Math.max(1000L, Math.min(4000L, Math.max(gap * heatMult, lastCostMs * capMul) * 6));
            if (emptyStreak > 4) gap *= 3; // renkli bir sey yoksa seyrek tara
            gap *= heatMult; // telefon isindiysa ya da pil azsa yavasla
            gap = Math.max(gap, lastCostMs * capMul); // islemci en fazla yaklasik %25 (Asiri: %33) mesgul olsun
            curGap = gap;
            if (now - lastProc < gap) return;
            lastProc = now;
            if (!symbolsOn) return;
            if (photo != lastPhoto) {
                // mod degisti: eski simgeleri, izleri ve ekran ozetini sil
                lastPhoto = photo;
                clock.reset(ChangeClock.EMPTY, now);
                drawnPacked = ChangeClock.EMPTY;
                quietScans = 0;
                emptyStreak = 0;
                pendTries = 0;
                lastBadge = 0;
                lastStyle = -1;
                lastItems = Collections.emptyList();
                discsA = new float[0];
                discsB = new float[0];
                stabilizer.reset();
                overlay.update(Collections.<Detector.Item>emptyList(), capW, capH, 0, 1f);
                gateOpen = false; // eski modun simgeleri ekranda kalmis olabilir: ekran oturunca sifirdan tara
                gateCalm = 0;
                gateTries = 0;
            }
            if (needRef) {
                // simgeler acildi / yakalama geri geldi: ekran degisim saati bastan baslasin
                needRef = false;
                clock.reset(ChangeClock.EMPTY, now);
                drawnPacked = ChangeClock.EMPTY;
                quietScans = 0;
                pendTries = 0;
            }
            long t0 = now;

            IntBuffer ib = null;
            int rowInts = capW;
            if (img != null) {
                Image.Plane plane = img.getPlanes()[0];
                ByteBuffer buf = plane.getBuffer();
                buf.order(ByteOrder.nativeOrder());
                ib = buf.asIntBuffer();
                rowInts = plane.getRowStride() / 4;
            }
            // Olcum yazisi her saniye degisir; dugme bolgesi "ekran degisti mi" kontrolune girmesin
            int bx0 = 0, bx1 = 0, by0 = 0, by1 = 0;
            // Temiz kare (erisilebilirlik, Android 14+ pencere goruntusu): bizim dugme, etiketler, cizgiler goruntude YOK.
            // Kendi cizimlerimizi maskelemek / hesaptan dusmek gereksiz; maskeler etiketin altindaki rengi okumayi engelliyordu.
            boolean clean = erisim && erisimClean;
            if (btnScrW > 0 && !clean) {
                bx0 = Math.max(0, (int) (btnScrX * (float) capW / realW) - 1);
                bx1 = Math.min(capW, (int) Math.ceil((btnScrX + btnScrW) * (float) capW / realW) + 1);
                by0 = Math.max(0, (int) (btnScrY * (float) capH / realH) - 1);
                by1 = Math.min(capH, (int) Math.ceil((btnScrY + btnScrH) * (float) capH / realH) + 1);
            }
            int firstRow = photo ? photoDetector.firstRow() : detector.firstRow();
            if (ib != null) {
                for (int y = firstRow; y < capH; y++) {
                    ib.position(y * rowInts);
                    ib.get(rowBuf, 0, capW);
                    int o = y * capW;
                    for (int x = 0; x < capW; x++) {
                        int v = rowBuf[x]; // bellekte R,G,B,A sirasi: int olarak A B G R
                        int px = 0xFF000000 | (v & 0xFF00) | ((v & 0xFF) << 16) | ((v >> 16) & 0xFF);
                        pixels[o + x] = px;
                    }
                }
            } else {
                int from = firstRow * capW;
                System.arraycopy(argb, from, pixels, from, capW * capH - from);
            }
            TestRecorder rec = recorder;
            boolean recGrab = false;
            if (rec != null) { // test kaydi: bu karenin tamami (tarama sonucuyla birlikte commit edilir)
                if (ib != null) rec.grab(ib, rowInts, capW, capH, rowBuf);
                else rec.grabPixels(argb, capW, capH);
                recGrab = true;
            }
            if (rawMode() == 2) autoDecide(photoDetector != null ? Math.max(firstRow, photoDetector.firstRow()) : firstRow);
            // Ekran degisti mi: son bilinen kareyle karsilastir (kendi simgelerimizin degisen yerleri ve dugme bolgesi haric)
            int nflag = clock.diff(pixels, firstRow, bx0, by0, bx1, by1, now);
            int roiPx = (capH - firstRow) * capW;
            if (gateOpen && !photo && clock.hasRef() && now >= noClearUntil
                    && nflag > (int) (ChangeClock.CLEAR_FRAC * roiPx)) {
                // Tek bozuk / siyah kare (ornegin yakalama yeniden baglanirken) tum simgeleri silmesin: gercek ekran degisimi
                // birkac kare surer. Ust uste 2 karede (siyah kareyse 4) buyuk degisim varsa sil; ilk karede referansa dokunmadan bekle.
                bigSeen++;
                if (bigSeen < (clock.blank(pixels) ? 4 : 2)) return;
                bigSeen = 0;
                clearAll(); // ekran bastan sona degisiyor: eski simgeler artik yanlis, sifirdan basla
                gateOpen = false;
                gateCalm = 0;
                gateTries = 0;
            } else {
                bigSeen = 0;
            }
            if (!gateOpen) {
                // Ekran ust uste GATE_CALM karede neredeyse hic degismemis olmali (ilk kare referanstir, sayilmaz)
                boolean calm = clock.hasRef() && nflag <= (int) (ChangeClock.GATE_FRAC * roiPx);
                gateCalm = calm ? gateCalm + 1 : 0;
                boolean timeout = ++gateTries > ChangeClock.GATE_TRIES;
                if (gateCalm >= ChangeClock.GATE_CALM || timeout) {
                    gateOpen = true;
                    if (timeout) noClearUntil = now + 10000; // ekran hic oturmadi: bir sure silme
                } else {
                    clock.commit(stabilizer.scanNo() + 1, pixels);
                    return;
                }
            }
            boolean sceneChanged = nflag > ChangeClock.SCENE_THR;
            // Ekran degismedi + simgelerimiz oturdu (son 2 taramada degismedi) -> bos yere tarama yapma.
            // Tek istisna: onay bekleyen simge varsa (yeni simge 2 taramada onaylanir) en cok 6 kez daha tara
            // Simgeler degisti ve yansima suresi doldu ama o zamandan beri taranmadi: bir kez daha tara. Simge kalkarken eski simge
            // goruntude birkac kare daha kalir; son tarama o karelerden birine denk gelmis olabilir, oturma taramasi temiz ekrani gorur.
            boolean settleDue = !settled && now >= settleAt;
            boolean skip = !sceneChanged && quietScans >= 2 && !settleDue;
            if (skip && stabilizer.hasPending() && pendTries < 6) {
                skip = false;
                pendTries++;
            } else if (!skip && sceneChanged) {
                pendTries = 0;
            }
            if (skip) return;
            if (settleDue) settled = true;
            clock.commit(stabilizer.scanNo() + 1, pixels);

            // Etiket diskleri temiz karede de verilir: algilayici disk icini cevresindeki renkle doldurur; bu, nesnenin
            // icindeki parlak / golgeli lekeleri de kapatip ayni nesneye iki etiket konmasini onluyor (8 Aralik ui-test U8:
            // disksiz Basit'te ayni karoda iki GOK, PEM/EFL kumeleri goruldu).
            float[] a = discsA;
            float[] b = discsB;
            float[] all = new float[a.length + b.length];
            System.arraycopy(a, 0, all, 0, a.length);
            System.arraycopy(b, 0, all, a.length, b.length);
            if (resetStab) {
                resetStab = false;
                stabilizer.reset();
                if (photoDetector != null) photoDetector.reset();
            }
            long td0 = System.nanoTime();
            List<Detector.Item> raw;
            int bdg = 0;
            if (photo) {
                photoDetector.setSymbolDiscs(all, all.length / Detector.DISC);
                photoDetector.setIgnoreRect(bx0, by0, bx1, by1); // kendi yuzen dugmemiz (koyu) siyah diye etiketlenmesin
                // Sabit etiket her taramada acik: duran ekranda da surekli taranirsa (telefonda oluyor) yakalama gurultusu sinirdaki
                // kareleri oynatip etiketleri dalgalandiriyordu (6 Aralik, cevrimdisi noskip+gurultu: degisim 31 -> 0). Yeni sahnede
                // eski etiketi PhotoDetector kendisi birakir (karelerin %10'undan fazlasi cok oynarsa tutma yok; stickyMax sinir).
                photoDetector.setHold(true);
                raw = photoDetector.detect(pixels, prefs.getInt("yogun", PhotoDetector.MID));
                bdg = photoDetector.badge();
            } else {
                detector.setSymbolDiscs(all, all.length / Detector.DISC);
                raw = detector.detect(pixels);
                if (erisim && erisimBoxes != null) raw = addBoxItems(raw, erisimBoxes);
            }
            if (raw.isEmpty()) emptyStreak++; else emptyStreak = 0;
            // taramadan taramaya titremeyi yumusat; fotograf modunda nesnesi kayan etiket hemen yeni yere tasinir
            List<Detector.Item> items = photo ? stabilizer.update(raw, true) : stabilizer.update(raw);
            // Renk avcisi: yalniz secilen renk ailesine simge konur (izler ve algilama etkilenmez, yalniz gosterim)
            int hunt = prefs.getInt("avci", -1);
            if (hunt >= 0 && hunt < ColorGroups.MEMBERS.length && !items.isEmpty()) {
                List<Detector.Item> keep = new java.util.ArrayList<Detector.Item>(items.size());
                for (Detector.Item it : items) if (ColorGroups.inFamily(it.cls, hunt)) keep.add(it);
                items = keep;
            }
            // Karistirdigim renkler: yalniz secilen renkler gosterilir (Renk avcisiyla birlikte: ikisine de uyan)
            long confused = ColorGroups.confusedMask(prefs);
            if (confused != 0L && !items.isEmpty()) {
                List<Detector.Item> keep = new java.util.ArrayList<Detector.Item>(items.size());
                for (Detector.Item it : items) if (((confused >> it.cls) & 1L) != 0L) keep.add(it);
                items = keep;
            }
            statDetNs += System.nanoTime() - td0;
            // Desen (stil 4) yalniz temiz karede: taramalar desenleri gormez. Baska durumda 3 harf.
            SymbolPainter.load(prefs, erisim ? curPkg : null);
            int styleNow = SymbolPainter.normalizeStyle(appInt("stil", SymbolPainter.STYLE_CODE));
            boolean pattern = styleNow == SymbolPainter.STYLE_PATTERN && erisim && erisimClean;
            // Etiket alani: yalniz temiz karede (erisilebilirlik, Android 14+): cizgiler goruntuye girmez, olcumu bozmaz.
            // Ekran yakalamada (MediaProjection) cizgiler yakalanip algilamaya karisirdi: orada cizilmez (yerine Snapshot).
            OverlayView ovA = overlay;
            if (ovA != null) {
                boolean alanOn = erisim && erisimClean && prefs.getBoolean("alan", true);
                if (pattern) {
                    java.util.List<java.util.List<float[]>> regs = new java.util.ArrayList<java.util.List<float[]>>();
                    java.util.List<Integer> pcls = new java.util.ArrayList<Integer>();
                    try {
                        patternRegions(photo, items, hunt, confused, bdg, regs, pcls);
                    } catch (Throwable t) {
                        regs.clear();
                        pcls.clear();
                    }
                    int[] ca = new int[pcls.size()];
                    for (int i = 0; i < ca.length; i++) ca[i] = pcls.get(i);
                    ovA.setPatterns(regs, ca);
                    if (alanOn) {
                        java.util.List<float[]> flat = new java.util.ArrayList<float[]>();
                        java.util.List<Integer> fc = new java.util.ArrayList<Integer>();
                        for (int i = 0; i < regs.size(); i++) {
                            for (float[] l : regs.get(i)) {
                                flat.add(l);
                                fc.add(pcls.get(i));
                            }
                        }
                        ovA.setAreas(flat, toArray(fc));
                    } else {
                        ovA.setAreas(null);
                    }
                } else {
                    ovA.setPatterns(null, null);
                    if (alanOn) {
                        java.util.List<float[]> loops = null;
                        java.util.List<Integer> lc = new java.util.ArrayList<Integer>();
                        try {
                            if (photo) {
                                int[] geo = new int[4];
                                int[] lab = photoDetector.regionMap(geo);
                                loops = AlanCizgisi.regionAreas(lab, geo, items, lc);
                            } else {
                                // Basit: nesnenin gercek sekli (temiz karede etiketlerimiz goruntude yok)
                                loops = AlanCizgisi.shapes(pixels, capW, capH, items, lc);
                            }
                        } catch (Throwable t) {
                            loops = null;
                        }
                        ovA.setAreas(loops, loops == null ? null : toArray(lc));
                    } else {
                        ovA.setAreas(null);
                    }
                }
            }
            if (pattern) items = java.util.Collections.<Detector.Item>emptyList(); // desen etiketin yerini alir
            statScans++;
            clock.endScan(all, now);
            if (saveMode && raw.isEmpty() && !lastItems.isEmpty() && emptyStreak < 2) {
                // tasarruf modunda tek bos kare (yeniden baglanma sonrasi) simgeleri silmesin
                clock.advance(drawnPacked, now);
                quietScans = 0;
                lastCostMs = SystemClock.uptimeMillis() - t0;
                return;
            }
            int style = styleNow == SymbolPainter.STYLE_PATTERN && !pattern ? SymbolPainter.STYLE_CODE : styleNow;
            boolean plate = prefs.getInt("zemin", 0) == 1;
            float sf = Detector.clampSize(appInt("boyut", 100)) / 100f;
            float[] nd = new float[items.size() * Detector.DISC];
            for (int i = 0; i < items.size(); i++) {
                Detector.Item it = items.get(i);
                int o = i * Detector.DISC;
                nd[o] = it.x;
                nd[o + 1] = it.y;
                nd[o + 2] = Detector.symbolRadius(it, sf);
                nd[o + 3] = Detector.fillRadius(it, sf);
                nd[o + 4] = Detector.innerRadius(it);
                nd[o + 5] = it.cls;
            }
            discsB = discsA;
            discsA = nd;
            boolean measureOn = false;
            boolean lookChanged = style != lastStyle || sf != lastSf || bdg != lastBadge || plate != lastPlate || measureOn != lastMeasure
                    || SymbolPainter.alpha != lastAlpha || SymbolPainter.edgeK != lastEdge;
            boolean changed = lookChanged || !sameItems(items, lastItems);
            if (symbolsOn && changed) {
                overlay.setMeasure(false, null); // canli olcum cizimi kaldirildi (kendi cizimini olcuyordu); yerine Snapshot
                overlay.update(items, capW, capH, style, sf, bdg, plate);
                // temiz karede cizili etiket goruntuye girmez: degisim saatinden dusulecek yer yok, yansima beklenmez
                drawnPacked = clean ? ChangeClock.EMPTY : ChangeClock.pack(items, sf);
                if (!clean) {
                    settled = false;
                    settleAt = now + ChangeClock.WINDOW_MS + 60;
                }
            }
            if (lookChanged) clock.reset(drawnPacked, now); // tum simgelerin gorunumu degisti: ekran degisim saati bastan
            else clock.advance(drawnPacked, now);
            if (changed || sceneChanged) quietScans = 0;
            else quietScans++;
            if (changed) pendTries = 0; // simgeler degisti: yeni durum icin ek tarama hakki yenilenir
            lastBadge = bdg;
            lastPlate = plate;
            lastMeasure = measureOn;
            lastStyle = style;
            lastSf = sf;
            lastAlpha = SymbolPainter.alpha;
            lastEdge = SymbolPainter.edgeK;
            lastItems = items;
            if (recGrab) {
                rec.scanInfo("nf=" + nflag + " S=" + (sceneChanged ? 1 : 0) + " q=" + quietScans + " pt=" + pendTries
                        + " bek=" + (stabilizer.hasPending() ? 1 : 0) + " ch=" + (changed ? 1 : 0) + " oturma=" + (settleDue ? 1 : 0)
                        + " ham=" + raw.size() + " acik=" + (gateOpen ? 1 : 0)
                        + " mod=" + (photo ? 1 : 0) + (rawMode() == 2 ? " oto=" + Math.round(lastFlat * 100) : ""));
                rec.commit(items, statLines, now);
            }
            lastCostMs = SystemClock.uptimeMillis() - t0;
        } catch (Exception e) {
            // tek kare hatasi onemsiz, sonraki kare denenir
        }
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        running = false;
        nisanOn = false;
        if (Ozellik.UYGULAMAYA_GORE_KAPALI) kapali.bitir();
        try {
            if (dispListener != null) {
                ((DisplayManager) getSystemService(Context.DISPLAY_SERVICE)).unregisterDisplayListener(dispListener);
            }
        } catch (Exception e) {
            // yoksay
        }
        TestRecorder rec = recorder;
        recorder = null;
        if (rec != null) rec.stop();
        super.onDestroy();
        if (bg != null) {
            try {
                bg.removeCallbacksAndMessages(null);
            } catch (Exception e) {
                // yoksay
            }
        }
        try {
            if (reader != null) reader.setOnImageAvailableListener(null, null);
        } catch (Exception e) {
            // yoksay
        }
        if (virtualDisplay != null) {
            virtualDisplay.release();
            virtualDisplay = null;
        }
        if (reader != null) {
            // Kapatma tarama ipliginde (bg): o an bir kare okunuyorsa once o biter. Ana iplikte kapatinca kare bellegi
            // okunurken serbest kaliyordu -> yerel cokme (SIGSEGV memcpy, Android 14 emulator, baska uygulama ekran
            // kaydini baslatinca; zorlama 7. tur Z6a, 12 Aralik).
            final ImageReader rd = reader;
            reader = null;
            Runnable kapat = new Runnable() {
                @Override
                public void run() {
                    try {
                        rd.close();
                    } catch (Exception e) {
                        // yoksay
                    }
                }
            };
            boolean sirada = false;
            try {
                if (bg != null && thread != null && thread.isAlive()) sirada = bg.post(kapat);
            } catch (Exception e) {
                sirada = false;
            }
            if (!sirada) kapat.run();
        }
        if (projection != null) {
            try {
                projection.stop();
            } catch (Exception e) {
                // yoksay
            }
            projection = null;
        }
        if (wm != null) {
            try {
                if (overlay != null) wm.removeView(overlay);
            } catch (Exception e) {
                // yoksay
            }
            try {
                if (button != null) wm.removeView(button);
            } catch (Exception e) {
                // yoksay
            }
            try {
                if (nisan != null) wm.removeView(nisan);
            } catch (Exception e) {
                // yoksay
            }
        }
        if (thread != null) {
            thread.quitSafely();
            thread = null;
        }
    }

    /** Surukulebilen kucuk ac/kapa dugmesi. Dokun: ac/kapa. Uzun bas: ayarlar. */
    static final class FloatButton extends View {
        private final CaptureService svc;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float downX;
        private float downY;
        private int startX;
        private int startY;
        private long downTime;
        private boolean dragging;

        FloatButton(CaptureService s) {
            super(s);
            svc = s;
            // Ekran okuyucu (TalkBack) / Anahtar erisimi: dugme dokunusla degil "tikla" ile calisir (Lint
            // ClickableViewAccessibility, 12 Aralik). Iki kez dokun = ac/kapa, iki kez dokunup tut = ayarlar.
            setClickable(true);
            setLongClickable(true);
            setContentDescription(Dil.t("RenkAyırt etiketleri: aç / kapat. Uzun basınca ayarlar.",
                    "RenkAyirt labels: on / off. Long press for settings."));
        }

        @Override
        public boolean performClick() {
            super.performClick();
            svc.toggle();
            return true;
        }

        @Override
        public boolean performLongClick() {
            super.performLongClick();
            svc.openSettings();
            return true;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = svc.btnSize > 0 ? svc.btnSize : getWidth();
            float cx = w / 2f;
            float r = w / 2f - 3f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF202020);
            c.drawCircle(cx, cx, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0xFFFFFFFF);
            p.setStrokeWidth(svc.symbolsOn ? w * 0.12f : w * 0.04f);
            c.drawCircle(cx, cx, r - w * 0.06f, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setFakeBoldText(true);
            // Renk avcisi aciksa "ON" yerine ailenin kisa adi (filtre acik kalip unutulmasin)
            int hunt = svc.prefs != null ? svc.prefs.getInt("avci", -1) : -1;
            String txt = !svc.symbolsOn ? "OFF" : (hunt >= 0 && hunt < ColorGroups.SHORT.length ? ColorGroups.shortName(hunt) : "ON");
            p.setTextSize(w * (txt.length() >= 3 ? 0.25f : 0.3f));
            c.drawText(txt, cx, cx - (p.descent() + p.ascent()) / 2f, p);
            // her saniye renk degistiren minik nokta: ekran sakin olsa da kare uretir (yakalama canli mi anlasilsin)
            p.setStyle(Paint.Style.FILL);
            p.setColor(svc.beat ? 0xFF2E2E2E : 0xFF242424);
            c.drawCircle(cx, cx + w * 0.27f, w * 0.03f, p);
            boolean secure = svc.secureNow();
            boolean warn = svc.lost || secure;
            if ((svc.showStats || warn) && getWidth() > w * 1.5f) {
                // olcum yazisi (ya da uyari): dugmenin sag yaninda
                float x1 = Math.min((float) getWidth(), w * PANEL_W) - 1f; // ilk kutunun sag kenari
                drawBox(c, w + 2f, x1, w, secure
                        ? (Dil.en ? new String[]{"This app does", "not allow", "screen images"}
                        : new String[]{"Bu uygulama", "ekran görüntüsüne", "izin vermiyor"})
                        : warn
                        ? (Dil.en ? new String[]{"Capture stopped", "open the app,", "start again"}
                        : new String[]{"Yakalama durdu", "uygulamayı aç,", "yeniden başlat"})
                        : svc.statLines, warn);
                // yan kutu: 1 dakika onceki degerler (uyari varken cizilmez)
                if (svc.showStats && !warn && getWidth() > w * PANEL_W + 2f) {
                    drawBox(c, w * PANEL_W + 3f, getWidth() - 1f, w, svc.prevLines, false);
                }
            }
        }

        /** Olcum kutusu: arka plan + satirlar; yazi kutunun disina tasmaz. */
        private void drawBox(Canvas c, float x0, float x1, float w, String[] ls, boolean warn) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xB0202020);
            c.drawRoundRect(x0, 2f, x1, w - 2f, w * 0.1f, w * 0.1f, p);
            p.setTextAlign(Paint.Align.LEFT);
            p.setFakeBoldText(warn);
            p.setColor(warn ? 0xFFFF9A9A : 0xFFB8B8B8);
            p.setTextSize(w * 0.165f);
            float lineH = w * 0.2f;
            float y0 = (w - ls.length * lineH) / 2f - p.ascent();
            c.save();
            c.clipRect(x0, 0f, x1, w);
            for (int i = 0; i < ls.length; i++) {
                c.drawText(ls[i], x0 - 2f + w * 0.1f, y0 + i * lineH, p);
            }
            c.restore();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = svc.buttonParams.x;
                    startY = svc.buttonParams.y;
                    downTime = SystemClock.uptimeMillis();
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downX;
                    float dy = e.getRawY() - downY;
                    if (!dragging && Math.hypot(dx, dy) > 20) dragging = true;
                    if (dragging) {
                        svc.buttonParams.x = startX + Math.round(dx);
                        svc.buttonParams.y = startY + Math.round(dy);
                        svc.wm.updateViewLayout(this, svc.buttonParams);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (!dragging) {
                        if (SystemClock.uptimeMillis() - downTime > 700) performLongClick();
                        else performClick();
                    }
                    return true;
                default:
                    return true;
            }
        }
    }
}
