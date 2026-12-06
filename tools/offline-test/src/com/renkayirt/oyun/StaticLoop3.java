package com.renkayirt.oyun;

import android.graphics.Canvas;
import android.graphics.Paint;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Cevrimdisi tarama benzetimi: telefondaki CaptureService.processFrame akisinin kopyasi, GERCEK Detector / PhotoDetector /
 * Stabilizer / ChangeClock siniflariyla. Bir ekran goruntusunu "ekran" sayar, bulunan simgeleri gercek alfa ile ustune cizer
 * (telefondaki gibi kendi simgemiz yakalanan goruntuye girer) ve N tarama boyunca tekrar tarar.
 *
 * Kullanim: StaticLoop3 resim simple|photo yogunluk stil boyut alfa tarama [secenekler]
 *   resim      : png/jpg ekran goruntusu (360 piksel genislige kucultulur)
 *   simple     : oyun modu (Detector); photo : fotograf modu (PhotoDetector, yogunluk 0|1|2)
 *   stil       : 3 = 3 harfli kod; boyut: 1.0 = %100; alfa: simge saydamligi (0.8)
 *   tarama     : kac kare islenecek (atlananlar dahil)
 * Secenekler:
 *   noise      : sag alt kosede 1-2 degerlik sabit gurultu (ekran "canli ama degismiyor")
 *   anim       : alt kisimda hareket eden kucuk parlak kare
 *   lag=0|1    : simgelerin yakalanan goruntuye yansimasi 1 kare gecikmeli mi
 *   fl=N       : N KARE gecikme (atlanan kareler dahil; gercek cihaza daha yakin). Verilirse lag= yok sayilir
 *   fms=N      : yapay saatte kare basi ms (varsayilan 165 = Basit ve Karmasik-Normal tarama araligi; Karmasik-Asiri = 83); win=N: simge belirme penceresi (ms; verilmezse urundeki gibi tarama araligi x 6, en az 1000 en cok 4000)
 *   at=N + (scene2=resim | erase=x0,y0,x1,y1 | fill=x0,y0,x1,y1,RRGGBB | swap=x0,y0,x1,y1 | shift=dy) : N. karede ekran degisir
 *   gl=S:L[:P] : yakalamadan gelen bozuk (siyah) kareler: S. karede baslar, L kare surer, her P karede tekrarlanir (yoksa bir kez)
 *   fade=K     : degisim K karede yavas solarak olur
 *   mod=prod   : urundeki akis (varsayilan); mod=base: eski akis (tam ozet esitligi)
 *   gate=0 / clear=0 (ya da NOGATE / NOCLEAR ortam degiskeni): ekran oturma kapisini / buyuk degisimde silmeyi kapat
 *   plaka      : koyu plaka stili; extras: eksik/fazla ogelerin listesi; v: her tarama; sum: ozet; watch=x,y,r: bir bolgeyi izle
 *   dump=onek  : sahne/kare PNG'lerini yaz
 *   frames=DIZIN fps=N : hareketli icerik (video / kaydirma): DIZINdeki 360 px genisligindeki kareler ada gore sirali; yapay saatte s. islenen kare
 *                kaynakta round(s*fms*fps/1000). Kaynak kare sayisi >= tarama*fms*fps/1000 olmali (yetmezse son kare tekrarlanir = sahte "durgun" sonuc).
 *                Cikti "HAREKET ..." satiri: renk-uyumu (simge altindaki renk simgenin adiyla ayni mi; yalniz foto), tavan, gorunen simge sayisi, vb.
 *   valid      : (frames= ile, foto) altindaki rengi uymayan simgeler gizli sayilir (karelik dogrulama prototipi)
 *   vid=DIZIN  : (frames= ile) simgeli kareleri f0000.png ... olarak yaz (ffmpeg ile videoya cevrilir)
 * Cikti: son satir ozet: ilk/son/temiz = ilk gosterilen, son gosterilen, simgesiz ekranin dogru sayisi; fazla/eksik = temizden fark;
 *   tarama/atlanan; degisim = onaydan sonra gosterilen listenin kac kez degistigi; titreyen a/b; D/T = sinif degisimi / iz kaybi sayaci.
 * Gercek oyun ekran goruntuleri depoya KONMAZ (telif): yalniz kendi uretilmis sahneler (tools/emulator-test/make_scene.py).
 */
public class StaticLoop3 {
    static final int W = 360, SS = 4, TH = 14, LOCAL_THR = 2, SCENE_THR = 6, DISC = Detector.DISC;
    static List<Detector.Item> lastShown, lastCleanB;
    static int H, STYLE;
    static float SF, ALPHA;
    static boolean PLATE;

    static final java.util.HashMap<String, int[]> CACHE = new java.util.HashMap<String, int[]>();
    static final java.util.HashMap<String, Integer> CACHE_H = new java.util.HashMap<String, Integer>();

    static int[] load(String path) throws Exception {
        int[] c = CACHE.get(path);
        if (c != null) { H = CACHE_H.get(path); return c; }
        int[] r = load0(path);
        CACHE.put(path, r); CACHE_H.put(path, H);
        return r;
    }

    static int[] load0(String path) throws Exception {
        BufferedImage src = ImageIO.read(new File(path));
        H = Math.round(src.getHeight() * 360f / src.getWidth());
        Image sc = src.getScaledInstance(W, H, Image.SCALE_AREA_AVERAGING);
        BufferedImage small = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g0 = small.createGraphics();
        g0.drawImage(sc, 0, 0, null);
        g0.dispose();
        return small.getRGB(0, 0, W, H, null, 0, W);
    }

    static int[] overlayOn(int[] frame, List<Detector.Item> items) {
        if (items.isEmpty()) return frame.clone();
        BufferedImage layer = new BufferedImage(W * SS, H * SS, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = layer.createGraphics();
        g.scale(SS, SS);
        Canvas canvas = new Canvas(g);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (Detector.Item it : items) {
            float r = Detector.symbolRadius(it, SF);
            SymbolPainter.draw(canvas, it.cls, STYLE, it.x, it.y, r, paint, PLATE);
        }
        g.dispose();
        int[] lp = layer.getRGB(0, 0, W * SS, H * SS, null, 0, W * SS);
        int[] out = frame.clone();
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            long a = 0, rr = 0, gg = 0, bb = 0;
            for (int sy = 0; sy < SS; sy++) for (int sx = 0; sx < SS; sx++) {
                int p = lp[(y * SS + sy) * W * SS + x * SS + sx];
                int al = p >>> 24;
                a += al; rr += ((p >> 16) & 255) * al; gg += ((p >> 8) & 255) * al; bb += (p & 255) * al;
            }
            if (a == 0) continue;
            float cov = ALPHA * a / (255f * SS * SS);
            float cr = rr / (float) a, cg = gg / (float) a, cb = bb / (float) a;
            int b0 = frame[y * W + x];
            int nr = Math.round(((b0 >> 16) & 255) * (1 - cov) + cr * cov);
            int ng = Math.round(((b0 >> 8) & 255) * (1 - cov) + cg * cov);
            int nb = Math.round((b0 & 255) * (1 - cov) + cb * cov);
            out[y * W + x] = 0xFF000000 | (nr << 16) | (ng << 8) | nb;
        }
        return out;
    }

    static void savePng(String f, int[] px) throws Exception {
        BufferedImage bi = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        bi.setRGB(0, 0, W, H, px, 0, W);
        ImageIO.write(bi, "png", new File(f));
    }

    // uygulamadaki sameItems ile ayni olcut
    static boolean same(List<Detector.Item> a, List<Detector.Item> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            Detector.Item p = a.get(i), q = b.get(i);
            if (p.cls != q.cls || Math.abs(p.x - q.x) > 1f || Math.abs(p.y - q.y) > 1f) return false;
        }
        return true;
    }

    static boolean sameSym(Detector.Item p, Detector.Item q) {
        // cizim birebir ayni mi: sinif, konum ve yaricap (alt piksel farki bile yeniden cizimde kenar piksellerini degistirir)
        return p.cls == q.cls && Math.abs(p.x - q.x) < 1e-3f && Math.abs(p.y - q.y) < 1e-3f
                && Math.abs(Detector.symbolRadius(p, SF) - Detector.symbolRadius(q, SF)) < 1e-3f;
    }

    /** Iki simge listesi arasinda farkli olan simgelerin dairelerini "belirsiz" isaretler (orada piksel farki bizden kaynaklanir). */
    static void markUnc(boolean[] unc, List<Detector.Item> a, List<Detector.Item> b) {
        for (int pass = 0; pass < 2; pass++) {
            List<Detector.Item> x = pass == 0 ? a : b, y = pass == 0 ? b : a;
            for (Detector.Item p : x) {
                boolean found = false;
                for (Detector.Item q : y) if (sameSym(p, q)) { found = true; break; }
                if (found) continue;
                float r = Detector.fillRadius(p, SF) + 3f;
                int x0 = Math.max(0, (int) Math.floor(p.x - r)), x1 = Math.min(W - 1, (int) Math.ceil(p.x + r));
                int y0 = Math.max(0, (int) Math.floor(p.y - r)), y1 = Math.min(H - 1, (int) Math.ceil(p.y + r));
                for (int yy = y0; yy <= y1; yy++) for (int xx = x0; xx <= x1; xx++)
                    if (Math.hypot(xx - p.x, yy - p.y) <= r) unc[yy * W + xx] = true;
            }
        }
    }

    static String show(List<Detector.Item> l) {
        StringBuilder sb = new StringBuilder();
        for (Detector.Item it : l) sb.append(String.format("%s(%.0f,%.0f) ", SymbolPainter.CODES[it.cls], it.x, it.y));
        return sb.length() == 0 ? "-" : sb.toString().trim();
    }

    /** Simgenin altindaki 3x3 karenin (4 px'lik) kacinin rengi simgenin sinifiyla ayni (yalniz PhotoDetector.vote, yansima ile). */
    static int onColour(java.lang.reflect.Method vm, PhotoDetector p, int[] sc, float x, float y, int cls, int y0) throws Exception {
        int ok = 0;
        for (int dj = -1; dj <= 1; dj++) for (int di = -1; di <= 1; di++) {
            int ci = (int) (x / 4) + di, cj = (int) ((y - y0) / 4) + dj;
            if (ci < 0 || cj < 0 || ci >= W / 4 || cj >= (H - y0) / 4) continue;
            if (((Integer) vm.invoke(p, sc, ci * 4, y0 + cj * 4)).intValue() == cls) ok++;
        }
        return ok;
    }

    public static void main(String[] a) throws Exception {
        String path = a[0];
        boolean photo = a[1].equals("photo");
        int dens = Integer.parseInt(a[2]);
        STYLE = Integer.parseInt(a[3]);
        SF = Float.parseFloat(a[4]);
        ALPHA = Float.parseFloat(a[5]);
        int n = Integer.parseInt(a[6]);
        PLATE = false;
        String mod = "base";
        int bx0 = 0, by0 = 0, bx1 = 0, by1 = 0;
        int breathe = 0, tnoise = 0; boolean holdAlways = true, noSkip = false; boolean verbose = false, noise = false, anim = false, summary = false, extrasOpt = false; int lag = 0, fl = -1; long fms = 165; int glS = -1, glL = 0, glP = 0;
        float wx0 = -1, wy0 = -1, wr0 = 0; boolean gateOn = System.getenv("NOGATE") == null, clearOn = System.getenv("NOCLEAR") == null;
        String dump = null; String scene2 = null, erase = null, swap = null, fill = null; int at = -1, shiftDy = 0, fade = 0; long winOpt = -1;
        String framesDir = null, vidDir = null; double srcFps = 30; boolean validOpt = false;
        for (int i = 7; i < a.length; i++) {
            if (a[i].equals("plaka")) PLATE = true;
            else if (a[i].startsWith("frames=")) framesDir = a[i].substring(7);
            else if (a[i].startsWith("fps=")) srcFps = Double.parseDouble(a[i].substring(4));
            else if (a[i].startsWith("vid=")) vidDir = a[i].substring(4);
            else if (a[i].equals("valid")) validOpt = true;
            else if (a[i].equals("v")) verbose = true;
            else if (a[i].equals("noise")) noise = true;
            else if (a[i].equals("anim")) anim = true;
            else if (a[i].startsWith("breathe=")) breathe = Integer.parseInt(a[i].substring(8));
            else if (a[i].startsWith("tnoise=")) tnoise = Integer.parseInt(a[i].substring(7));
            else if (a[i].equals("noskip")) noSkip = true;
            else if (a[i].startsWith("ha=")) holdAlways = a[i].endsWith("1");
            else if (a[i].startsWith("sticky=")) PhotoDetector.sticky = a[i].endsWith("1");
            else if (a[i].startsWith("sd=")) PhotoDetector.stickyDist = Integer.parseInt(a[i].substring(3));
            else if (a[i].startsWith("sm=")) PhotoDetector.stickyMax = Integer.parseInt(a[i].substring(3));
            else if (a[i].startsWith("mv=")) PhotoDetector.stickyMove = Integer.parseInt(a[i].substring(3));
            else if (a[i].startsWith("bg=")) PhotoDetector.stickyBigPct = Integer.parseInt(a[i].substring(3));
            else if (a[i].equals("sum")) summary = true;
            else if (a[i].equals("extras")) extrasOpt = true;
            else if (a[i].equals("gate=0")) gateOn = false;
            else if (a[i].equals("clear=0")) clearOn = false;
            else if (a[i].startsWith("mod=")) mod = a[i].substring(4);
            else if (a[i].startsWith("lag=")) lag = Integer.parseInt(a[i].substring(4));
            else if (a[i].startsWith("fl=")) fl = Integer.parseInt(a[i].substring(3));
            else if (a[i].startsWith("win=")) winOpt = Long.parseLong(a[i].substring(4));
            else if (a[i].startsWith("fms=")) fms = Long.parseLong(a[i].substring(4));
            else if (a[i].startsWith("gl=")) { String[] gp = a[i].substring(3).split(":"); glS = Integer.parseInt(gp[0]); glL = Integer.parseInt(gp[1]); glP = gp.length > 2 ? Integer.parseInt(gp[2]) : 0; }
            else if (a[i].startsWith("scene2=")) scene2 = a[i].substring(7);
            else if (a[i].startsWith("erase=")) erase = a[i].substring(6);
            else if (a[i].startsWith("swap=")) swap = a[i].substring(5);
            else if (a[i].startsWith("fill=")) fill = a[i].substring(5);
            else if (a[i].startsWith("shift=")) shiftDy = Integer.parseInt(a[i].substring(6));
            else if (a[i].startsWith("at=")) at = Integer.parseInt(a[i].substring(3));
            else if (a[i].startsWith("fade=")) fade = Integer.parseInt(a[i].substring(5));
            else if (a[i].startsWith("dump=")) dump = a[i].substring(5);
            else if (a[i].startsWith("watch=")) { String[] p = a[i].substring(6).split(","); wx0 = Float.parseFloat(p[0]); wy0 = Float.parseFloat(p[1]); wr0 = Float.parseFloat(p[2]); }
            else if (a[i].startsWith("ignore=")) {
                String[] p = a[i].substring(7).split(",");
                bx0 = Integer.parseInt(p[0]); by0 = Integer.parseInt(p[1]); bx1 = Integer.parseInt(p[2]); by1 = Integer.parseInt(p[3]);
            }
        }
        // CaptureService'teki gibi: belirsiz pencere tarama araligiyla orantili (aralik x 6, en az 1 sn, en cok 4 sn); win=N verilirse o
        ChangeClock.WINDOW_MS = winOpt > 0 ? winOpt : Math.max(1000L, Math.min(4000L, fms * 6));
        final boolean useHold = !mod.equals("base");
        final boolean useSkip = mod.startsWith("skip");
        final boolean useGate = mod.equals("hold3") || mod.equals("skip3");
        final float wx = wx0, wy = wy0, wr = wr0;
        // Hareketli icerik (video / kaydirma): frames=DIZIN (360 px genislikte, ada gore sirali kareler), fps=kaynak kare hizi.
        // Yapay saatte s. islenen kare, kaynakta round(s * fms * fps / 1000). Her adimda ekranda gorunen simgeler o karenin temiz tespitiyle
        // karsilastirilir (dogruluk / kapsama / konum sapmasi). vid=DIZIN: simgeli kareleri PNG olarak yazar (ffmpeg ile videoya cevrilir).
        String[] frameFiles = null;
        if (framesDir != null) {
            File[] fl0 = new File(framesDir).listFiles();
            java.util.ArrayList<String> fn = new java.util.ArrayList<String>();
            if (fl0 != null) for (File f0 : fl0) { String nm = f0.getName().toLowerCase(); if (nm.endsWith(".png") || nm.endsWith(".jpg")) fn.add(f0.getPath()); }
            java.util.Collections.sort(fn);
            if (fn.isEmpty()) throw new IllegalArgumentException("frames= dizininde kare yok: " + framesDir);
            frameFiles = fn.toArray(new String[0]);
            path = frameFiles[0];
        }
        if (vidDir != null) new File(vidDir).mkdirs();
        int[] scene = load(path);
        Detector det = new Detector(W, H);
        PhotoDetector pd = new PhotoDetector(W, H);
        Detector mdet = new Detector(W, H);
        mdet.setSymbolDiscs(new float[0], 0);
        PhotoDetector mpd = new PhotoDetector(W, H);
        mpd.setSymbolDiscs(new float[0], 0);
        mpd.setIgnoreRect(bx0, by0, bx1, by1);
        long mIter = 0, mShown = 0, mShownOk = 0, mClean = 0, mCleanOk = 0, mDistN = 0, scanNs = 0, scanN = 0; double mDistSum = 0;
        long mLab = 0, mLabOk = 0, mRef = 0, mRefOk = 0;
        long visChanges = 0; String prevVisKey = null;
        java.lang.reflect.Method voteM = null;
        if (frameFiles != null && photo) { voteM = PhotoDetector.class.getDeclaredMethod("vote", int[].class, int.class, int.class); voteM.setAccessible(true); }
        int[] sceneB = scene;
        if (at >= 0) {
            if (scene2 != null) sceneB = load(scene2);
            else if (shiftDy != 0) { sceneB = new int[W * H]; for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { int sy = Math.max(0, Math.min(H - 1, y - shiftDy)); sceneB[y * W + x] = scene[sy * W + x]; } }
            else if (fill != null) { sceneB = scene.clone(); String[] e = fill.split(","); int ex0 = Integer.parseInt(e[0]), ey0 = Integer.parseInt(e[1]), ex1 = Integer.parseInt(e[2]), ey1 = Integer.parseInt(e[3]); int col = 0xFF000000 | Integer.parseInt(e[4], 16); for (int y = ey0; y < ey1; y++) for (int x = ex0; x < ex1; x++) sceneB[y * W + x] = col; }
            else if (swap != null) { sceneB = scene.clone(); String[] e = swap.split(","); int ex0 = Integer.parseInt(e[0]), ey0 = Integer.parseInt(e[1]), ex1 = Integer.parseInt(e[2]), ey1 = Integer.parseInt(e[3]); for (int y = ey0; y < ey1; y++) for (int x = ex0; x < ex1; x++) { int p = sceneB[y * W + x]; sceneB[y * W + x] = 0xFF000000 | ((p & 255) << 16) | (p & 0xFF00) | ((p >> 16) & 255); } }
            else if (erase != null) { sceneB = scene.clone(); String[] e = erase.split(","); int ex0 = Integer.parseInt(e[0]), ey0 = Integer.parseInt(e[1]), ex1 = Integer.parseInt(e[2]), ey1 = Integer.parseInt(e[3]); int ref0 = scene[((ey0 + ey1) / 2) * W + Math.max(0, ex0 - 6)]; for (int y = ey0; y < ey1; y++) for (int x = ex0; x < ex1; x++) sceneB[y * W + x] = ref0; }
        }
        // temiz ekranin (etiketsiz) tespiti: "dogru" kabul edilen olcut
        List<Detector.Item> clean;
        if (photo) { PhotoDetector pc = new PhotoDetector(W, H); pc.setSymbolDiscs(new float[0], 0); pc.setIgnoreRect(bx0, by0, bx1, by1); clean = pc.detect(scene, dens); }
        else { Detector dc = new Detector(W, H); dc.setSymbolDiscs(new float[0], 0); clean = dc.detect(scene); }
        List<Detector.Item> cleanB = clean;
        if (at >= 0) {
            if (photo) { PhotoDetector pc = new PhotoDetector(W, H); pc.setSymbolDiscs(new float[0], 0); pc.setIgnoreRect(bx0, by0, bx1, by1); cleanB = pc.detect(sceneB, dens); }
            else { Detector dc = new Detector(W, H); dc.setSymbolDiscs(new float[0], 0); cleanB = dc.detect(sceneB); }
        }
        StringBuilder timeline = new StringBuilder();
        final Stabilizer st = new Stabilizer();
        final ChangeClock clock = new ChangeClock(W, H);
        if (!mod.equals("base")) {
            if (wr > 0) st.setProbe(new Stabilizer.Probe() {
                public boolean changedSince(float x, float y, float w, float h, int since) {
                    boolean r = clock.changedSince(x, y, w, h, since);
                    if (Math.hypot(x - wx, y - wy) <= wr) System.out.println(String.format("      changedSince(%.0f,%.0f %.0fx%.0f since %d) -> %b", x, y, w, h, since, r));
                    return r;
                }
                public boolean dirtyIn(float x, float y, float w, float h) {
                    boolean r = clock.dirtyIn(x, y, w, h);
                    if (Math.hypot(x - wx, y - wy) <= wr) System.out.println(String.format("      dirtyIn(%.0f,%.0f %.0fx%.0f) -> %b", x, y, w, h, r));
                    return r;
                }
            });
            else st.setProbe(clock);
        }
        final boolean prod = !mod.equals("base");
        float[] discsA = new float[0], discsB = new float[0];
        List<Detector.Item> shown = new ArrayList<Detector.Item>(), lastItems = new ArrayList<Detector.Item>();
        List<Detector.Item> vis0 = shown, vis1 = shown;       // lag: karede gorunen / bir sonraki karede gorunecek cizili liste
        float[] drawnPacked = ChangeClock.EMPTY;
        int lastHash = 0, pendTries = 0, emptyStreak = 0, scans = 0, changes = 0, skipped = 0, quietScans = 0, resets = 0;
        boolean hasHash = false, firstScanDone = false;
        boolean gateOpen = false; int gateCalm = 0, gateTries = 0, clears = 0;
        int bigSeen = 0; boolean persistOn = System.getenv("NOPERSIST") == null; // CaptureService: buyuk degisim art arda 2 karede (NOPERSIST=1: kapali)
        boolean settled = true; long settleAt = 0; boolean settleOn = System.getenv("NOSETTLE") == null; // CaptureService: oturma taramasi (NOSETTLE=1: kapali)
        final int firstRow = photo ? pd.firstRow() : det.firstRow();
        int firstConfirmed = -1, shownAtConfirm = 0;
        java.util.ArrayList<float[]> clus = new java.util.ArrayList<float[]>(); int obsScans = 0;
        long diffNs = 0, diffN = 0; List<Detector.Item> lastRaw = new ArrayList<Detector.Item>();
        ArrayList<List<Detector.Item>> hist = new ArrayList<List<Detector.Item>>(); // her karenin basindaki cizili liste (fl=N icin)
        for (int s = 0; s < n; s++) {
            int[] sc = (at >= 0 && s >= at) ? sceneB : scene;
            if (frameFiles != null) {
                int fi = (int) Math.min(frameFiles.length - 1, Math.round(s * fms * srcFps / 1000.0));
                sc = load0(frameFiles[fi]); // onbellege alinmaz: uzun kayitlarda bellek dolmasin
                if (s >= 6) { // gorunen simgeler (shown) bu karenin icerigine uyuyor mu?
                    List<Detector.Item> cs = photo ? mpd.detect(sc, dens) : mdet.detect(sc);
                    mIter++;
                    mShown += shown.size();
                    mClean += cs.size();
                    for (Detector.Item it : shown) {
                        for (Detector.Item c : cs) if (c.cls == it.cls && Math.hypot(c.x - it.x, c.y - it.y) <= Math.max(5f, 0.5f * Math.min(c.w, c.h))) { mShownOk++; break; }
                    }
                    for (Detector.Item c : cs) {
                        double best = 1e9;
                        for (Detector.Item it : shown) if (it.cls == c.cls) best = Math.min(best, Math.hypot(c.x - it.x, c.y - it.y));
                        if (best <= Math.max(5f, 0.5f * Math.min(c.w, c.h))) mCleanOk++;
                        if (best < 60) { mDistSum += best; mDistN++; }
                    }
                    if (voteM != null) { // renk uyumu: simge altindaki renk simgenin adiyla ayni mi (tavan: temiz tespitin kendi simgeleri)
                        int fr = pd.firstRow();
                        // valid: her karede simgenin altindaki renk hala simgenin adiysa gorunur, degilse gizli (ucuz dogrulama)
                        StringBuilder vk = new StringBuilder();
                        for (Detector.Item it : shown) {
                            boolean okc = onColour(voteM, mpd, sc, it.x, it.y, it.cls, fr) >= 3;
                            if (validOpt && !okc) continue;
                            mLab++; if (okc) mLabOk++;
                            vk.append(it.cls).append('@').append(Math.round(it.x)).append(',').append(Math.round(it.y)).append(';');
                        }
                        String key = vk.toString();
                        if (prevVisKey != null && !key.equals(prevVisKey)) visChanges++;
                        prevVisKey = key;
                        for (Detector.Item c : cs) { mRef++; if (onColour(voteM, mpd, sc, c.x, c.y, c.cls, fr) >= 3) mRefOk++; }
                    }
                }
                if (vidDir != null) savePng(vidDir + String.format("/f%04d.png", s), overlayOn(sc, shown));
            }
            if (fade > 0 && at >= 0 && s >= at && s < at + fade) {
                float tt = (s - at + 1f) / (fade + 1f);
                int[] bl = new int[W * H];
                for (int i = 0; i < W * H; i++) {
                    int p0 = scene[i], q0 = sceneB[i];
                    int r0 = (int) (((p0 >> 16) & 255) * (1 - tt) + ((q0 >> 16) & 255) * tt);
                    int g0 = (int) (((p0 >> 8) & 255) * (1 - tt) + ((q0 >> 8) & 255) * tt);
                    int b0 = (int) ((p0 & 255) * (1 - tt) + (q0 & 255) * tt);
                    bl[i] = 0xFF000000 | (r0 << 16) | (g0 << 8) | b0;
                }
                sc = bl;
            }
            if (noise || anim) sc = sc.clone();
            if (noise) { int q = (H - 3) * W + (W - 3); sc[q] = (sc[q] & 0xFFFFFF00) | ((sc[q] + (s & 1) * 3) & 0xFF); }
            if (breathe > 0) { // tum ekran 0..breathe seviye karariyor ve aciliyor (nefes): sinirdaki renkler siniri asar
                sc = sc.clone();
                int dk = (int) Math.round(breathe * (0.5 + 0.5 * Math.sin(2 * Math.PI * s / 24.0)));
                for (int q = 0; q < sc.length; q++) {
                    int p = sc[q];
                    sc[q] = (p & 0xFF000000) | (Math.max(0, ((p >> 16) & 255) - dk) << 16) | (Math.max(0, ((p >> 8) & 255) - dk) << 8) | Math.max(0, (p & 255) - dk);
                }
            }
            if (tnoise > 0) { // yakalama gurultusu: her karede rastgele %20 pikselde +-tnoise seviye (ekran sabit, kare her seferinde biraz farkli)
                sc = sc.clone();
                java.util.Random nr = new java.util.Random(1234L + s * 7919L);
                for (int q = 0; q < sc.length; q++) {
                    if (nr.nextInt(5) != 0) continue;
                    int p = sc[q];
                    int r = Math.max(0, Math.min(255, ((p >> 16) & 255) + nr.nextInt(2 * tnoise + 1) - tnoise));
                    int g = Math.max(0, Math.min(255, ((p >> 8) & 255) + nr.nextInt(2 * tnoise + 1) - tnoise));
                    int b = Math.max(0, Math.min(255, (p & 255) + nr.nextInt(2 * tnoise + 1) - tnoise));
                    sc[q] = (p & 0xFF000000) | (r << 16) | (g << 8) | b;
                }
            }
            if (anim) {
                int bx = 20 + (s * 3) % (W - 60), byy = H - 70;
                for (int yy = byy; yy < byy + 10; yy++) for (int xx = bx; xx < bx + 10; xx++) {
                    int p = sc[yy * W + xx];
                    int r = Math.min(255, ((p >> 16) & 255) + 30), g = Math.min(255, ((p >> 8) & 255) + 30), b = Math.min(255, (p & 255) + 30);
                    sc[yy * W + xx] = 0xFF000000 | (r << 16) | (g << 8) | b;
                }
            }
            hist.add(shown);
            final long now = (long) s * fms; // yapay saat: her islenen kare icin fms ms (uygulamada kareler >= 165 ms arayla islenir)
            List<Detector.Item> shownAtCapture = fl >= 0 ? hist.get(Math.max(0, hist.size() - 1 - fl)) : (lag > 0 ? vis0 : shown);
            if (at >= 0 && s >= at && (s - at <= 6 || s - at == 8 || s - at == 12 || s - at == 20 || s - at == 40)) {
                int ex = 0, ms = 0;
                for (Detector.Item it : shown) { boolean ok = false; for (Detector.Item c : cleanB) if (c.cls == it.cls && Math.hypot(c.x - it.x, c.y - it.y) <= Math.max(5f, 0.5f * Math.min(c.w, c.h))) { ok = true; break; } if (!ok) ex++; }
                for (Detector.Item c : cleanB) { boolean ok = false; for (Detector.Item it : shown) if (c.cls == it.cls && Math.hypot(c.x - it.x, c.y - it.y) <= Math.max(5f, 0.5f * Math.min(c.w, c.h))) { ok = true; break; } if (!ok) ms++; }
                timeline.append(String.format(" +%d:%d/%d", s - at, ex, ms));
            }
            if (s >= 8) { obsScans++; boolean[] hit = new boolean[clus.size()]; for (Detector.Item it : shown) { int bi = -1; float bd = 6f; for (int ci = 0; ci < clus.size(); ci++) { float[] c = clus.get(ci); if ((int) c[0] != it.cls) continue; float d = (float) Math.hypot(c[1] - it.x, c[2] - it.y); if (d <= bd) { bd = d; bi = ci; } } if (bi < 0) { clus.add(new float[]{it.cls, it.x, it.y, 0}); bi = clus.size() - 1; hit = java.util.Arrays.copyOf(hit, clus.size()); } if (!hit[bi]) { hit[bi] = true; clus.get(bi)[3]++; } } }
            int[] frame = overlayOn(sc, shownAtCapture);
            if (glS >= 0) { // gl=baslangic:uzunluk[:periyot]: yakalamadan gelen bozuk (siyah) kareler
                boolean bad = false;
                for (int g0 = glS; g0 < n && !bad; g0 += (glP > 0 ? glP : n)) if (s >= g0 && s < g0 + glL) bad = true;
                if (bad) { frame = new int[W * H]; java.util.Arrays.fill(frame, 0xFF000000); }
            }
            // Uygulamadaki sira: diff -> atla? -> commit -> tarama -> endScan -> advance
            int hash = 17;
            boolean sceneChanged = true;
            boolean skipIt;
            if (prod) {
                long t0 = System.nanoTime();
                int nflag = clock.diff(frame, firstRow, bx0, by0, bx1, by1, now);
                diffNs += System.nanoTime() - t0; diffN++;
                if (verbose) System.out.println(String.format("s%3d nflag=%d (%.1f%% of ROI)", s, nflag, 100.0 * nflag / ((H - firstRow) * (double) W)));
                int roiPx = (H - firstRow) * W;
                if (gateOn && gateOpen && !photo && clearOn && clock.hasRef() && nflag > (int) (ChangeClock.CLEAR_FRAC * roiPx)) {
                    // buyuk ekran degisimi: tek bozuk / siyah kare silmesin (CaptureService ile ayni): ust uste 2 karede (siyah kareyse 4) buyukse sil
                    bigSeen++;
                    if (persistOn && bigSeen < (clock.blank(frame) ? 4 : 2)) { if (verbose) System.out.println(String.format("s%3d buyuk degisim ilk kare: bekle (nflag=%d)", s, nflag)); continue; }
                    bigSeen = 0;
                    // tum simgeleri ve izleri sil, ekran oturunca sifirdan tara
                    clock.reset(ChangeClock.EMPTY, now); settled = true; drawnPacked = ChangeClock.EMPTY; quietScans = 0; emptyStreak = 0; pendTries = 0;
                    st.reset(); discsA = new float[0]; discsB = new float[0]; lastItems = new ArrayList<Detector.Item>();
                    shown = new ArrayList<Detector.Item>(); vis0 = shown; vis1 = shown; firstScanDone = false;
                    gateOpen = false; gateCalm = 0; gateTries = 0; clears++;
                    if (verbose) System.out.println(String.format("s%3d TEMIZLE (nflag=%d)", s, nflag));
                }
                if (!(gateOn && gateOpen && !photo && clearOn && clock.hasRef() && nflag > (int) (ChangeClock.CLEAR_FRAC * roiPx))) bigSeen = 0;
                if (gateOn && !gateOpen) {
                    boolean calm = clock.hasRef() && nflag <= (int) (ChangeClock.GATE_FRAC * roiPx);
                    gateCalm = calm ? gateCalm + 1 : 0;
                    if (wr > 0) System.out.println(String.format("s%3d kapi: nflag=%d esik=%d sakin=%b", s, nflag, (int) (ChangeClock.GATE_FRAC * roiPx), calm));
                    if (gateCalm >= ChangeClock.GATE_CALM || ++gateTries > ChangeClock.GATE_TRIES) gateOpen = true;
                    else { clock.commit(st.scanNo() + 1, frame); continue; }
                }
                sceneChanged = nflag > ChangeClock.SCENE_THR;
                final boolean settleDue = settleOn && !settled && now >= settleAt;
                skipIt = !sceneChanged && quietScans >= 2 && !settleDue;
                if (settleDue && !skipIt) settled = true;
                if (skipIt && st.hasPending() && pendTries < 6) { skipIt = false; pendTries++; }
                else if (!skipIt && sceneChanged) pendTries = 0;
            } else {
                for (int y = firstRow; y < H; y++) {
                    boolean inBand = y >= by0 && y < by1;
                    for (int x = 0; x < W; x++) {
                        if (!(inBand && x >= bx0 && x < bx1)) hash = hash * 31 + (frame[y * W + x] | 0xFF000000);
                    }
                }
                skipIt = hasHash && hash == lastHash;
                if (skipIt && photo && pendTries < 3 && st.hasPending()) { skipIt = false; pendTries++; }
                else if (!skipIt) pendTries = 0;
            }
            if (noSkip) skipIt = false; // noskip: telefondaki gibi her kare taransin (atlama hic olmasin)
            if (skipIt) { skipped++; continue; }
            if (prod) clock.commit(st.scanNo() + 1, frame);
            lastHash = hash;
            hasHash = true;
            float[] all = new float[discsA.length + discsB.length];
            System.arraycopy(discsA, 0, all, 0, discsA.length);
            System.arraycopy(discsB, 0, all, discsA.length, discsB.length);
            List<Detector.Item> raw;
            long tScan0 = System.nanoTime();
            if (photo) {
                pd.setSymbolDiscs(all, all.length / DISC);
                pd.setIgnoreRect(bx0, by0, bx1, by1);
                pd.setHold(holdAlways || sceneChanged);
                raw = pd.detect(frame, dens);
            } else {
                det.setSymbolDiscs(all, all.length / DISC);
                raw = det.detect(frame);
            }
            scanNs += System.nanoTime() - tScan0; scanN++;
            if (raw.isEmpty()) emptyStreak++; else emptyStreak = 0;
            if (wr > 0) {
                StringBuilder wb = new StringBuilder();
                for (Detector.Item it : raw) if (Math.hypot(it.x - wx, it.y - wy) <= wr) wb.append(String.format("%s%s(%.0f,%.0f %.0fx%.0f) ", SymbolPainter.CODES[it.cls], it.ball ? "*" : "", it.x, it.y, it.w, it.h));
                System.out.println(String.format("s%3d ham: %s", s, wb));
            }
            lastRaw = raw;
            List<Detector.Item> items = photo ? st.update(raw, true) : st.update(raw);
            if (wr > 0) { StringBuilder sb2 = new StringBuilder(); for (Detector.Item it : items) if (Math.hypot(it.x - wx, it.y - wy) <= wr) sb2.append(String.format("%s%s(%.0f,%.0f %.0fx%.0f) ", SymbolPainter.CODES[it.cls], it.ball ? "*" : "", it.x, it.y, it.w, it.h)); System.out.println("      gosterilen: " + sb2 + "  [pend=" + st.hasPending() + " sceneChanged=" + sceneChanged + " quiet=" + quietScans + "]"); }
            scans++;
            if (wr > 0 && prod) System.out.println("      dirty(once) kutu=" + clock.dirtyIn(wx, wy, 16, 16) + "  sceneChanged=" + sceneChanged);
            if (prod) clock.endScan(all, now);
            if (wr > 0 && prod) System.out.println("      dirty(sonra) kutu=" + clock.dirtyIn(wx, wy, 16, 16));
            if (raw.isEmpty() && !lastItems.isEmpty() && emptyStreak < 2) { if (prod) clock.advance(drawnPacked, now); quietScans = 0; continue; }
            float[] nd = new float[items.size() * DISC];
            for (int i = 0; i < items.size(); i++) {
                Detector.Item it = items.get(i);
                int o = i * DISC;
                nd[o] = it.x; nd[o + 1] = it.y;
                nd[o + 2] = Detector.symbolRadius(it, SF);
                nd[o + 3] = Detector.fillRadius(it, SF);
                nd[o + 4] = Detector.innerRadius(it);
                nd[o + 5] = it.cls;
            }
            discsB = discsA;
            discsA = nd;
            boolean lookChanged = !firstScanDone;
            firstScanDone = true;
            boolean changed = lookChanged || !same(items, lastItems);
            if (changed) { shown = items; drawnPacked = ChangeClock.pack(items, SF); settled = false; settleAt = now + ChangeClock.WINDOW_MS + 60; }
            if (prod) {
                if (lookChanged) { clock.reset(drawnPacked, now); resets++; } else clock.advance(drawnPacked, now);
            }
            if (changed || sceneChanged) quietScans = 0; else quietScans++;
            if (changed && prod) pendTries = 0;
            if (changed && !items.isEmpty() && firstConfirmed < 0) { firstConfirmed = s; shownAtConfirm = items.size(); }
            if (changed && firstConfirmed >= 0 && s > firstConfirmed) changes++;
            if (verbose) System.out.println(String.format("it %3d  ham %2d  tutulan %d  gosterilen %2d  %s  %s", s, raw.size(), 0, items.size(), changed ? "DEGISTI" : "       ", show(items)));
            lastItems = items;
            if (lag > 0) { vis0 = vis1; vis1 = shown; } else { vis0 = shown; vis1 = shown; }
        }
        lastShown = shown; lastCleanB = cleanB;
        if (dump != null) {
            int[] fin = (at >= 0) ? sceneB : scene;
            savePng(dump + "_son.png", overlayOn(fin, shown));
            savePng(dump + "_temiz.png", overlayOn(fin, cleanB));
            savePng(dump + "_ham.png", fin);
        }
        if (extrasOpt) {
            for (Detector.Item it : shown) {
                boolean ok = false; for (Detector.Item c : cleanB) if (c.cls == it.cls && Math.hypot(c.x - it.x, c.y - it.y) <= Math.max(5f, 0.5f * Math.min(c.w, c.h))) { ok = true; break; }
                if (ok) continue;
                String rawNear = "-", cleanNear = "-";
                for (Detector.Item r : lastRaw) if (Math.hypot(r.x - it.x, r.y - it.y) <= 0.8f * Math.min(it.w, it.h) + 4) rawNear = SymbolPainter.CODES[r.cls] + String.format("(%.0f,%.0f)", r.x, r.y);
                for (Detector.Item c : cleanB) if (Math.hypot(c.x - it.x, c.y - it.y) <= 0.8f * Math.min(it.w, it.h) + 4) cleanNear = SymbolPainter.CODES[c.cls] + String.format("(%.0f,%.0f)", c.x, c.y);
                System.out.println(String.format("   FAZLA %s%s (%.0f,%.0f) %.0fx%.0f | son ham yakin: %s | temiz yakin: %s", SymbolPainter.CODES[it.cls], it.ball ? "*" : "", it.x, it.y, it.w, it.h, rawNear, cleanNear));
            }
        }
        if (extrasOpt) {
            for (Detector.Item c : cleanB) {
                boolean ok = false; for (Detector.Item it : shown) if (c.cls == it.cls && Math.hypot(c.x - it.x, c.y - it.y) <= Math.max(5f, 0.5f * Math.min(c.w, c.h))) { ok = true; break; }
                if (ok) continue;
                String rawNear = "-", shownNear = "-";
                for (Detector.Item r : lastRaw) if (Math.hypot(r.x - c.x, r.y - c.y) <= 0.8f * Math.min(c.w, c.h) + 4) rawNear += " " + SymbolPainter.CODES[r.cls] + (r.ball ? "*" : "") + String.format("(%.0f,%.0f %.0fx%.0f)", r.x, r.y, r.w, r.h);
                for (Detector.Item it : shown) if (Math.hypot(it.x - c.x, it.y - c.y) <= 0.8f * Math.min(c.w, c.h) + 4) shownNear += " " + SymbolPainter.CODES[it.cls] + (it.ball ? "*" : "") + String.format("(%.0f,%.0f)", it.x, it.y);
                System.out.println(String.format("   EKSIK %s%s (%.0f,%.0f) %.0fx%.0f | son ham yakin: %s | gosterilen yakin: %s", SymbolPainter.CODES[c.cls], c.ball ? "*" : "", c.x, c.y, c.w, c.h, rawNear, shownNear));
            }
        }
        int flick = 0; StringBuilder fb = new StringBuilder();
        for (float[] c : clus) { double f = c[3] / (double) Math.max(1, obsScans); if (f > 0.04 && f < 0.96) { flick++; if (flick <= 14) fb.append(String.format("    %s(%.0f,%.0f)  gorunme %.0f%%\n", SymbolPainter.CODES[(int) c[0]], c[1], c[2], f * 100)); } }
        if (summary) System.out.print(fb);
        if (at >= 0) System.out.println("  olay sonrasi (tarama:fazla/eksik)" + timeline + "   [hedef temiz=" + cleanB.size() + "]");
        // dogruluk: son gosterilen etiketler / temiz ekran tespiti
        int extra = 0, missing = 0;
        for (Detector.Item it : shown) { boolean ok = false; for (Detector.Item c : clean) if (c.cls == it.cls && Math.hypot(c.x - it.x, c.y - it.y) <= Math.max(5f, 0.5f * Math.min(c.w, c.h))) { ok = true; break; } if (!ok) extra++; }
        for (Detector.Item c : clean) { boolean ok = false; for (Detector.Item it : shown) if (c.cls == it.cls && Math.hypot(c.x - it.x, c.y - it.y) <= Math.max(5f, 0.5f * Math.min(c.w, c.h))) { ok = true; break; } if (!ok) missing++; }
        if (frameFiles != null) {
            // Hareketli icerik ozeti. dogruluk = ekrandaki simgelerin kacı o karenin icerigiyle uyusuyor; kapsama = karedeki renk alanlarinin
            // kaci bir simgeyle kapli; sapma = simge ile ayni sinifin gercek yeri arasindaki ort. uzaklik (piksel, 360 px genislikte).
            // guncelleme/sn = simge listesinin yeniden cizilme sikligi (az = sakin, cok = titrek).
            double secs = n * fms / 1000.0;
            System.out.println(String.format("HAREKET %-12s %-5s fms=%d fps=%.0f | adim=%d tarama=%d atlanan=%d | guncelleme/sn=%.1f | dogruluk=%.0f%% kapsama=%.0f%% sapma=%.1fpx | simge/kare=%.1f temiz/kare=%.1f | renk-uyumu=%.0f%% (tavan %.0f%%) gorunen=%.1f/kare gorunen-degisim/sn=%.1f%s | tarama=%.2fms (JVM)",
                    new File(framesDir).getName(), photo ? "foto" + dens : "basit", fms, srcFps, n, scans, skipped, changes / Math.max(0.001, secs),
                    mShown == 0 ? 0.0 : 100.0 * mShownOk / mShown, mClean == 0 ? 0.0 : 100.0 * mCleanOk / mClean, mDistN == 0 ? 0.0 : mDistSum / mDistN,
                    mIter == 0 ? 0.0 : mShown / (double) mIter, mIter == 0 ? 0.0 : mClean / (double) mIter,
                    mLab == 0 ? 0.0 : 100.0 * mLabOk / mLab, mRef == 0 ? 0.0 : 100.0 * mRefOk / mRef,
                    mIter == 0 ? 0.0 : mLab / (double) mIter, visChanges / Math.max(0.001, secs), validOpt ? " [valid]" : "", scanN == 0 ? 0.0 : scanNs / 1e6 / scanN));
            return;
        }
        System.out.println(String.format("%-22s %-5s mod=%-4s | ilk=%2d son=%2d temiz=%2d fazla=%2d eksik=%2d | tarama=%3d atlanan=%3d | degisim=%3d titreyen=%2d/%2d | D=%d T=%d tutma=%d diff=%.2fms",
                new File(path).getName().replace(".jpg", ""), photo ? "foto" + dens : "basit", mod, shownAtConfirm, shown.size(), clean.size(), extra, missing, scans, skipped, changes, flick, clus.size(), st.flickD, st.flickT, 0, diffN == 0 ? 0.0 : diffNs / 1e6 / diffN));
    }
}
