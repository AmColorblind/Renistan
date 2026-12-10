package com.renkayirt.oyun;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Fotograf ve karmasik ekranlar icin seyrek, az simgeli tarama. Android'e bagimli degildir.
 * Ekrani CELL x CELL piksellik karelere boler, her karenin rengini adlandirir (Detector.nameOf; beyaz, gri ve
 * siyah dahil), ayni renkli komsu kareleri alan olarak birlestirir ve her buyuk alanin en ic noktasina bir simge koyar.
 * Golgeli (koyu) bir bolge, yumusak gecisle bagli ayni tondaki daha acik bolgeye katilir: ana renk adi kalir.
 * Ekranin 2/3'unden fazlasini tek renk kaplarsa o renge simge konmaz; renk kosedeki rozetle bildirilir (badge()).
 * Yogunluk: FEW = en buyuk alanlarin 8'de biri, MID = yarisi, ALL = hepsi.
 */
final class PhotoDetector {

    static final int FEW = 0, MID = 1, ALL = 2;

    private static final int CELL = 4;                      // kare boyu (kucuk olcekte piksel)
    private static final float DOMINANT = 2f / 3f;          // bu orandan fazlasini kaplayan renk rozetle gosterilir
    private static final float DOMINANT_KEEP = 0.6f;        // rozet bir kez cikinca bu oranin altina inene kadar kalir (titremesin)
    private static final float SKIP_TOP = 0.045f;           // durum cubugu
    private static final float SKIP_BOTTOM = 0.045f;        // gezinme cubugu
    private static final float MIN_INSCRIBED = 5f;          // simge konacak alanin en az ic yaricapi (piksel)
    private static final float SYM_MIN = 7f, SYM_MAX = 15f; // simge yaricapi siniri (piksel)
    private static final int MAX_FEW = 12, MAX_MID = 40, MAX_ALL = 120; // ekranda en fazla kac simge
    // siyah / gri / beyaz yalnizca genis alanlara yazilir; siyah ve gri icin en fazla ikiser etiket (ekran kalabaligi azalir)
    private static final float NEUTRAL_MIN_INSCRIBED = 9f;  // bu renkler icin en az ic yaricap (piksel)
    private static final int MAX_NEUTRAL = 2;               // siyah ve gri icin en fazla kac etiket
    // yapisik yer: simge, onceki taramadaki yeri hala ayni alanin derininde ise yerinden oynamaz
    private static final float STICKY_FRAC = 0.75f;         // eski yer, alanin en derin noktasinin en az bu kadari derinlikte olmali
    // her karenin icinde bakilan 4 nokta (dagilik)
    private static final int[] SX = {0, 3, 1, 2};
    private static final int[] SY = {1, 0, 3, 2};
    // golge birlestirme: koyu "varyant" siniflar, yumusak gecisle bagli daha acik komsu alana katilir
    private static final int MAXV = 48, NB = 6;            // en fazla varyant alan, alan basina izlenen komsu sayisi
    private static final int SMOOTH_DV = 38;               // komsu iki karenin parlaklik farki (0-255) bundan azsa gecis yumusak
    private static final float SMOOTH_DH = 25f;            // ... ve ton farki (derece) bundan azsa
    private static final int MIN_SMOOTH = 3;               // en az bu kadar yumusak kenar cifti
    private static final float LIGHTER = 0.08f;            // hedef alan ortalamada en az bu kadar daha parlak olmali
    private static final boolean[] VARIANT = new boolean[64];
    static {
        VARIANT[Detector.BROWN] = true;
        VARIANT[Detector.OLIVE] = true;
        VARIANT[Detector.DKGREEN] = true;
        VARIANT[Detector.DKTEAL] = true;
        VARIANT[Detector.NAVY] = true;
        VARIANT[Detector.DKPURPLE] = true;
        VARIANT[Detector.DKMAGENTA] = true;
    }

    private final int w, h;
    private final int y0;                                   // taranan ilk piksel satiri
    private final int gw, gh;                               // izgara boyutu (kare sayisi)
    private final byte[] g, g2;                             // kare siniflari: ham ve yumusatilmis
    private final int[] lab;                                // alan numarasi (-1: yok)
    private final int[] dt;                                 // en yakin kenara uzaklik (3-4 agirlikli, 1 kare = 3)
    private final int[] queue;
    private final int[] rArea, rBest, rBestDt, rSumX, rSumY;
    private final int[] rSumR, rSumG, rSumB;                // alan renk toplamlari (golge birlestirme icin)
    private final byte[] rCls;
    private final int[] cellRgb;                            // her karenin temsilci rengi (oyu kazanan ornek)
    private final int[] rSlot, mergeTo;                     // alan -> varyant yuvasi; varyant alan -> katilacagi alan
    private final int[] vReg = new int[MAXV];
    private final int[] nbReg = new int[MAXV * NB], nbTot = new int[MAXV * NB], nbSm = new int[MAXV * NB];
    private final byte[] nameCache = new byte[1 << 15];     // 5-5-5 bit renk -> sinif (-1: henuz hesaplanmadi)
    private final int[] cnt = new int[64];
    private final float[] rect = new float[4];
    private final float[] ign = new float[4];               // kendi dugmemiz: bu dikdortgen okunmaz
    // Gecerli alan (erisilebilirlik kaynagi: yalniz on plandaki uygulama penceresi goruntude var; disi okunmaz)
    private final float[] valid = {-1e9f, -1e9f, 1e9f, 1e9f};
    private float[] discs = new float[0];
    private int nDisc = 0;
    private int badge = 0;
    private int voteRgb = 0;
    /** "Sabit etiket" (deneme, ayar "sabit"): sinirdaki karenin sinifi, onceki taramadaki sinifin YAKININDA kaliyorsa degismez. */
    static volatile boolean sticky = true;  // urun varsayilani acik (ayar "sabit"); testlerde sticky=0 ile kapatilir
    /** "Yakin" olcusu: renk, onceki sinifa giren en yakin renkten en fazla bu kadar RGB seviyesi (oklid) uzaktaysa eski etiket kalir. */
    static volatile int stickyDist = 16;
    /** Eski etiket en fazla bu kadar ardisik taramada tutulur; sonra yeni sinif kabul edilir (kalici bayat etiket kalmasin). */
    static volatile int stickyMax = 24;
    /** Eski etiket yalnizca renk iki tarama arasinda bu kadar RGB seviyesinden (oklid) az oynadiysa tutulur; buyuk degisim (yeni sahne) hemen gecer. */
    static volatile int stickyMove = 90;
    /** Onceki taramada da okunan karelerin en cok yuzde kaci stickyMove'dan fazla oynarsa ekran "degisti" sayilir ve bu taramada hic tutma yapilmaz. */
    static volatile int stickyBigPct = 10;
    /** Tutma acik mi (urunde her zaman acik; testler kapatabilir). 5 Aralik'ta yalniz ekran degisirken aciktik; ama telefon duran
     *  ekranda da surekli tarayabiliyor ve gurultu sinirdaki kareleri oynatip etiketleri dalgalandiriyordu (6 Aralik). Yeni sahnede
     *  bayat etiketi stickyBigPct (genis degisimde tutma yok) ve stickyMax birakir; 11 sahne cifti + parcali olaylarda fark yok. */
    private volatile boolean holdNow = true;
    void setHold(boolean on) { holdNow = on; }
    private final byte[] cvNew;                              // bu taramanin ham oy sonucu (tutma karari verilmeden once)
    private final int[] rgbNew;
    private final byte[] holdN;                              // her karenin ardisik tutma sayaci
    private final byte[] prevG;                              // onceki taramanin ham kare siniflari
    private boolean prevValid = false;
    private float[][] prevPos = new float[0][];             // onceki taramanin simgeleri {x, y, sinif}

    PhotoDetector(int w, int h) {
        this(w, h, false);
    }

    /** full: karenin tamami okunur (kamera goruntusu: durum / gezinme cubugu yok). */
    PhotoDetector(int w, int h, boolean full) {
        this.w = w;
        this.h = h;
        y0 = full ? 0 : (int) (SKIP_TOP * h);
        int y1 = full ? h : h - (int) (SKIP_BOTTOM * h);
        gw = Math.max(1, w / CELL);
        gh = Math.max(1, (y1 - y0) / CELL);
        int n = gw * gh;
        g = new byte[n];
        g2 = new byte[n];
        lab = new int[n];
        dt = new int[n];
        queue = new int[n];
        rArea = new int[n];
        rBest = new int[n];
        rBestDt = new int[n];
        rSumX = new int[n];
        rSumY = new int[n];
        rCls = new byte[n];
        rSumR = new int[n];
        rSumG = new int[n];
        rSumB = new int[n];
        cellRgb = new int[n];
        prevG = new byte[n];
        holdN = new byte[n];
        cvNew = new byte[n];
        rgbNew = new int[n];
        rSlot = new int[n];
        mergeTo = new int[n];
        Arrays.fill(nameCache, (byte) -1);
    }

    /** Taranan ilk satir. Bunun ustundeki pikseller (durum cubugu) okunmaz. */
    int firstRow() { return y0; }

    /** Kose rozeti (ekranin cogunu kaplayan renk, sag ust kose) acik mi. Kamera ve resimde kapali: rozet alani okunmaz
     *  oldugu icin oradaki nesne (ornegin resmin sag ust kosesindeki karo) etiketsiz kaliyordu. Varsayilan acik. */
    private boolean badgeOn = true;
    void setBadgeOn(boolean on) { badgeOn = on; }

    /** Ekranda cizili sembol dairelerini (x, y, sembol yaricapi, doldurma yaricapi; kucuk olcekte) bildirir. */
    void setSymbolDiscs(float[] d, int n) {
        discs = d;
        nDisc = n;
    }

    /** Okunmayacak dikdortgen (kucuk olcekte; kendi yuzen dugmemiz ve olcum yazisi). Bos dikdortgen = yok. */
    /** Yalniz bu dikdortgenin icindeki kareler okunur (kucuk olcek). x1 <= x0 ise sinir yok. */
    void setValidArea(int x0, int y0, int x1, int y1) {
        if (x1 <= x0 || y1 <= y0) {
            valid[0] = valid[1] = -1e9f;
            valid[2] = valid[3] = 1e9f;
        } else {
            valid[0] = x0;
            valid[1] = y0;
            valid[2] = x1;
            valid[3] = y1;
        }
    }

    void setIgnoreRect(int x0, int y0, int x1, int y1) {
        if (x1 <= x0 || y1 <= y0) {
            ign[0] = ign[1] = ign[2] = ign[3] = 0f;
        } else {
            ign[0] = x0 - 2f;
            ign[1] = y0 - 2f;
            ign[2] = x1 + 2f;
            ign[3] = y1 + 2f;
        }
    }

    /** Son taramada ekranin 2/3'unden fazlasini kaplayan renk (0 = yok). */
    int badge() { return badge; }

    /** Onceki taramanin simge yerlerini unutur (mod degisti, ekran kesildi). */
    void reset() { prevPos = new float[0][]; prevValid = false; }

    /** Olcum goruntusu icin son taramanin alan haritasi (kopya; kare basina alan no, -1 yok). geo = {gw, gh, y0, CELL}. */
    private int lastNr;

    /** Son taramadaki alan sayisi (regionMap'teki numaralar 0..n-1). */
    int regionCount() {
        return lastNr;
    }

    /** Alanin renk sinifi (1..30; 0 = adsiz) ve kare sayisi: desen gosterimi icin. */
    int regionClass(int r) {
        return r >= 0 && r < lastNr ? rCls[r] : 0;
    }

    int regionArea(int r) {
        return r >= 0 && r < lastNr ? rArea[r] : 0;
    }

    int[] regionMap(int[] geo) {
        geo[0] = gw;
        geo[1] = gh;
        geo[2] = y0;
        geo[3] = CELL;
        return lab.clone();
    }

    /** Kose rozetinin yeri (kucuk olcekte): sag ust, durum cubugunun hemen alti. out = {sol, ust, sag, alt}. */
    static void badgeRect(int w, int h, float[] out) {
        float size = w * 0.12f;
        float margin = w * 0.02f;
        out[2] = w - margin;
        out[0] = out[2] - size;
        out[1] = h * SKIP_TOP + margin;
        out[3] = out[1] + size;
    }

    /** Tek bir rengin (24 bit RGB) adi: 1..Detector.NCLS. Beyaz, gri ve siyah da ad alir. Testler de kullanir. */
    static int classOf(int rgb) {
        int c = Detector.nameOf(rgb);
        return c != 0 ? c : soft(rgb);
    }

    /** Onbellekli ad: renk 5-5-5 bite indirilir (fotografta 8 seviyelik fark onemsiz), kovanin ortasi adlandirilir. */
    private int name(int px) {
        return nameKey(((px >> 19) & 31) << 10 | ((px >> 11) & 31) << 5 | ((px >> 3) & 31));
    }

    /** Kova anahtarinin (5-5-5 bit) adi; kovanin ortasi adlandirilir, sonuc onbellekte tutulur. */
    private int nameKey(int key) {
        int v = nameCache[key];
        if (v < 0) {
            int r = ((key >> 10) << 3) | 4, g = (((key >> 5) & 31) << 3) | 4, b = ((key & 31) << 3) | 4;
            v = classOf((r << 16) | (g << 8) | b);
            nameCache[key] = (byte) v;
        }
        return v;
    }

    /** Iki renk arasi oklid mesafe stickyMove seviyeden az mi (renk neredeyse yerinde mi). */
    private static boolean moved(int a, int b) {
        int dr = ((a >> 16) & 255) - ((b >> 16) & 255), dg = ((a >> 8) & 255) - ((b >> 8) & 255), db = (a & 255) - (b & 255);
        int m = stickyMove;
        return dr * dr + dg * dg + db * db <= m * m;
    }

    /** v seviyesinin [8*kova, 8*kova+7] araligina uzakligi (icindeyse 0). */
    private static int gap(int v, int kova) {
        int lo = kova << 3, hi = lo + 7;
        return v < lo ? lo - v : (v > hi ? v - hi : 0);
    }

    private static float hueOf(int r, int g, int b, int mx, int mn) {
        float d = mx - mn, hue;
        if (mx == r) hue = 60f * ((g - b) / d);
        else if (mx == g) hue = 60f * ((b - r) / d + 2f);
        else hue = 60f * ((r - g) / d + 4f);
        if (hue < 0f) hue += 360f;
        return hue;
    }

    /**
     * Oyunun esikleri soluk ve koyu renkleri adsiz birakir. Fotografta bunlari ton ailesine gore adlandir.
     * Cok koyu (en parlak kanal < 56) = siyah. Renksiz (doygunluk < 0.18): en parlak kanal < 80 siyah, >= 224 beyaz, arasi gri.
     * En parlak kanal < 80 ve doygunluk < 0.35 de siyah sayilir (goze siyah gorunur).
     * Esikler 8'in kati: onbellek renkleri 8'lik kovalara indirdigi icin esik kovanin ortasindan gecmez.
     */
    private static int soft(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        if (mx < 56) return Detector.BLACK;
        float v = mx / 255f;
        float s = (mx - mn) / (float) mx;
        if (s < 0.18f) return mx < 80 ? Detector.BLACK : (mx >= 224 ? Detector.WHITE : Detector.GRAY);
        if (mx < 80 && s < 0.35f) return Detector.BLACK; // cok koyu ve soluk: goze siyah gorunur
        float hue = hueOf(r, g, b, mx, mn);
        if (hue < 10f || hue >= 340f) return v < 0.55f ? Detector.DKRED : (s < 0.45f ? Detector.ROSE : Detector.SALMON);
        if (hue < 45f) return s >= 0.55f ? (v < 0.6f ? Detector.BROWN : Detector.ORANGE) : (v < 0.55f ? Detector.BROWN : Detector.BEIGE);
        if (hue < 70f) return v < 0.6f ? Detector.OLIVE : (s < 0.5f ? Detector.CREAM : Detector.YELLOW);
        if (hue < 100f) return v < 0.6f ? Detector.OLIVE : (s < 0.45f ? Detector.CREAM : Detector.LIME);
        if (hue < 160f) return v < 0.62f ? Detector.DKGREEN : (s < 0.4f ? Detector.MINT : Detector.GREEN);
        if (hue < 200f) return v < 0.62f ? Detector.DKTEAL : (s < 0.4f ? Detector.CYAN : Detector.TEAL);
        if (hue < 222f) return v < 0.55f ? Detector.NAVY : (s < 0.5f ? Detector.CYAN : Detector.BLUE);
        if (hue < 250f) return v < 0.55f ? Detector.NAVY : (s < 0.5f ? Detector.PERI : Detector.BLUE);
        if (hue < 283f) return v < 0.55f ? Detector.DKPURPLE : (s < 0.45f ? Detector.LAVENDER : Detector.PURPLE);
        return v < 0.55f ? Detector.DKMAGENTA : (s < 0.45f ? Detector.MAUVE : Detector.MAGENTA);
    }

    /**
     * rgb rengi k sinifinin zaten yakininda mi: k adini alan en yakin renk en fazla stickyDist seviye (oklid) uzaktaysa evet.
     * Sinirdaki renk iki taramada iki sinifa dusup etiketi yanip sondurmesin diye kullanilir. Eskiden yalnizca tek kanalda
     * +-8'e bakiliyordu; ekranin parlakligi oynayinca uc kanal birden kaydigindan sinir bu olcuyle kaciyordu. Oklid mesafe
     * capraz kaymayi da yakalar.
     */
    private boolean nearClass(int rgb, int k) {
        final int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        final int d = stickyDist, d2 = d * d;
        if (d <= 0) return false;
        final int reach = (d + 7) >> 3;                      // kac kova uzaga bakilir
        final int r0 = Math.max(0, (r >> 3) - reach), r1 = Math.min(31, (r >> 3) + reach);
        final int g0 = Math.max(0, (g >> 3) - reach), g1 = Math.min(31, (g >> 3) + reach);
        final int b0 = Math.max(0, (b >> 3) - reach), b1 = Math.min(31, (b >> 3) + reach);
        for (int ir = r0; ir <= r1; ir++) {
            final int dr = gap(r, ir), dr2 = dr * dr;
            if (dr2 > d2) continue;
            for (int ig = g0; ig <= g1; ig++) {
                final int dg = gap(g, ig), drg2 = dr2 + dg * dg;
                if (drg2 > d2) continue;
                for (int ib = b0; ib <= b1; ib++) {
                    final int db = gap(b, ib);
                    if (drg2 + db * db <= d2 && nameKey(ir << 10 | ig << 5 | ib) == k) return true;
                }
            }
        }
        return false;
    }

    /** Karenin 4 noktasinin cogunlugu (esitlikte ilk gorulen). Kazanan sinifin ilk ornek rengi voteRgb'ye yazilir. */
    private int vote(int[] px, int x0, int yTop) {
        int p0 = px[(yTop + SY[0]) * w + x0 + SX[0]];
        int p1 = px[(yTop + SY[1]) * w + x0 + SX[1]];
        int p2 = px[(yTop + SY[2]) * w + x0 + SX[2]];
        int p3 = px[(yTop + SY[3]) * w + x0 + SX[3]];
        int a = name(p0), b = name(p1), c = name(p2), d = name(p3);
        int na = 1 + (b == a ? 1 : 0) + (c == a ? 1 : 0) + (d == a ? 1 : 0);
        int nb = b == a ? 0 : 1 + (c == b ? 1 : 0) + (d == b ? 1 : 0);
        int nc = (c == a || c == b) ? 0 : 1 + (d == c ? 1 : 0);
        int nd = (d == a || d == b || d == c) ? 0 : 1;
        int best = a, bn = na;
        voteRgb = p0;
        if (nb > bn) { best = b; bn = nb; voteRgb = p1; }
        if (nc > bn) { best = c; bn = nc; voteRgb = p2; }
        if (nd > bn) { best = d; voteRgb = p3; }
        return best;
    }

    /** Karenin merkezi rozetin ya da yuzen dugmenin altinda mi? */
    private boolean masked(float cx, float cy) {
        if (cx < valid[0] || cx >= valid[2] || cy < valid[1] || cy >= valid[3]) return true;
        if (cx >= rect[0] && cx < rect[2] && cy >= rect[1] && cy < rect[3]) return true;
        return cx >= ign[0] && cx < ign[2] && cy >= ign[1] && cy < ign[3];
    }

    /** Ayni renkli komsu kareleri alan olarak birlestir (4 komsu). Alan sayisini dondurur. */
    private int labelRegions(int total) {
        Arrays.fill(lab, -1);
        int nr = 0;
        for (int s = 0; s < total; s++) {
            int c = g2[s];
            if (c == 0 || lab[s] >= 0) continue;
            int qh = 0, qt = 0, area = 0, sumX = 0, sumY = 0, sr = 0, sg = 0, sb = 0;
            queue[qt++] = s;
            lab[s] = nr;
            while (qh < qt) {
                int cur = queue[qh++];
                int cx = cur % gw, cy = cur / gw;
                area++;
                sumX += cx;
                sumY += cy;
                int p = cellRgb[cur];
                sr += (p >> 16) & 255;
                sg += (p >> 8) & 255;
                sb += p & 255;
                if (cx > 0 && lab[cur - 1] < 0 && g2[cur - 1] == c) { lab[cur - 1] = nr; queue[qt++] = cur - 1; }
                if (cx < gw - 1 && lab[cur + 1] < 0 && g2[cur + 1] == c) { lab[cur + 1] = nr; queue[qt++] = cur + 1; }
                if (cy > 0 && lab[cur - gw] < 0 && g2[cur - gw] == c) { lab[cur - gw] = nr; queue[qt++] = cur - gw; }
                if (cy < gh - 1 && lab[cur + gw] < 0 && g2[cur + gw] == c) { lab[cur + gw] = nr; queue[qt++] = cur + gw; }
            }
            rArea[nr] = area;
            rSumX[nr] = sumX;
            rSumY[nr] = sumY;
            rSumR[nr] = sr;
            rSumG[nr] = sg;
            rSumB[nr] = sb;
            rCls[nr] = (byte) c;
            rBestDt[nr] = -1;
            rBest[nr] = s;
            nr++;
        }
        return nr;
    }

    /** Alanin ortalama parlakligi (0..1). */
    private float meanV(int r) {
        int m = Math.max(rSumR[r], Math.max(rSumG[r], rSumB[r]));
        return m / (255f * rArea[r]);
    }

    /** Iki komsu karenin rengi yumusak bir gecis mi (golge/isik degisimi), yoksa keskin bir kenar mi? */
    private static boolean smoothPair(int pa, int pb) {
        int ra = (pa >> 16) & 255, ga = (pa >> 8) & 255, ba = pa & 255;
        int rb = (pb >> 16) & 255, gb = (pb >> 8) & 255, bb = pb & 255;
        int mxa = Math.max(ra, Math.max(ga, ba)), mna = Math.min(ra, Math.min(ga, ba));
        int mxb = Math.max(rb, Math.max(gb, bb)), mnb = Math.min(rb, Math.min(gb, bb));
        if (Math.abs(mxa - mxb) > SMOOTH_DV) return false;
        if (mxa == 0 || mxb == 0 || (mxa - mna) < 0.18f * mxa || (mxb - mnb) < 0.18f * mxb) return false; // renksizde ton belirsiz
        float dh = Math.abs(hueOf(ra, ga, ba, mxa, mna) - hueOf(rb, gb, bb, mxb, mnb));
        if (dh > 180f) dh = 360f - dh;
        return dh <= SMOOTH_DH;
    }

    /** Varyant alan (ka'nin alani) ile renkli komsusu (kb'nin alani) arasindaki bir kenar ciftini sayar. */
    private void countPair(int ka, int kb) {
        int ra = lab[ka], rb = lab[kb];
        if (ra < 0 || rb < 0 || ra == rb) return;
        int sa = rSlot[ra], sb = rSlot[rb];
        if ((sa >= 0) == (sb >= 0)) return;
        int slot = sa >= 0 ? sa : sb;
        int other = sa >= 0 ? rb : ra;
        int oc = rCls[other];
        if (oc < 2 || oc > 28 || VARIANT[oc]) return; // beyaz/siyah/gri ve baska varyantlar hedef olamaz
        boolean sm = smoothPair(cellRgb[ka], cellRgb[kb]);
        int base = slot * NB;
        for (int e = 0; e < NB; e++) {
            int idx = base + e;
            if (nbReg[idx] == other) { nbTot[idx]++; if (sm) nbSm[idx]++; return; }
            if (nbReg[idx] < 0) { nbReg[idx] = other; nbTot[idx] = 1; nbSm[idx] = sm ? 1 : 0; return; }
        }
    }

    /**
     * Golgeli koyu bolgeleri ana renge katar: koyu varyant sinifli (kahverengi, zeytin, koyu yesil/turkuaz/mor/fuşya, lacivert)
     * bir alanin, kenarinin cogu yumusak gecisle (ayni ton, yakin parlaklik) bagli oldugu DAHA ACIK renkli bir komsusu varsa
     * o komsunun sinifina gecer. Keskin kenarla ayrilan ya da tek basina duran koyu renkler adini korur.
     * Bir seyi degistirdiyse true doner (alanlar yeniden numaralanmali).
     */
    private boolean mergeShades(int nr, int total) {
        int nv = 0;
        for (int r = 0; r < nr; r++) {
            if (VARIANT[rCls[r]] && nv < MAXV) {
                rSlot[r] = nv;
                vReg[nv] = r;
                mergeTo[r] = -1;
                nv++;
            } else {
                rSlot[r] = -1;
            }
        }
        if (nv == 0) return false;
        Arrays.fill(nbReg, 0, nv * NB, -1);
        Arrays.fill(nbTot, 0, nv * NB, 0);
        Arrays.fill(nbSm, 0, nv * NB, 0);
        for (int y = 0; y < gh; y++) {
            for (int x = 0; x < gw; x++) {
                int k = y * gw + x;
                if (g2[k] == 0) continue;
                if (x < gw - 1 && g2[k + 1] != 0 && g2[k + 1] != g2[k]) countPair(k, k + 1);
                if (y < gh - 1 && g2[k + gw] != 0 && g2[k + gw] != g2[k]) countPair(k, k + gw);
            }
        }
        boolean any = false;
        for (int s = 0; s < nv; s++) {
            int rv = vReg[s];
            float vMean = meanV(rv);
            int bestIdx = -1, bestSm = 0;
            for (int e = 0; e < NB; e++) {
                int idx = s * NB + e;
                int o = nbReg[idx];
                if (o < 0) break;
                if (nbSm[idx] < MIN_SMOOTH || nbSm[idx] * 2 < nbTot[idx]) continue;
                if (meanV(o) < vMean + LIGHTER) continue;
                if (nbSm[idx] > bestSm) { bestSm = nbSm[idx]; bestIdx = idx; }
            }
            if (bestIdx >= 0) {
                mergeTo[rv] = nbReg[bestIdx];
                any = true;
            }
        }
        if (!any) return false;
        for (int k = 0; k < total; k++) {
            int r = lab[k];
            if (r >= 0 && rSlot[r] >= 0 && mergeTo[r] >= 0) g2[k] = rCls[mergeTo[r]];
        }
        return true;
    }

    /** px: kucultulmus ekran goruntusu (ARGB, w x h). density: FEW / MID / ALL. */
    List<Detector.Item> detect(int[] px, int density) {
        List<Detector.Item> out = new ArrayList<Detector.Item>();
        final int prevBadge = badge;
        badge = 0;
        final float[][] prev = prevPos;                      // erken donuslerde bos kalir
        prevPos = new float[0][];
        if (badgeOn) badgeRect(w, h, rect);
        else rect[0] = rect[1] = rect[2] = rect[3] = 0f; // bos dikdortgen: hicbir kare maskelenmez
        final int total = gw * gh;
        final boolean st = sticky && prevValid && holdNow;

        // 1) her karenin rengi (rozetin ve yuzen dugmenin altindaki kareler okunmaz)
        int seen = 0, big = 0;                               // onceki taramada da okunan kare / renginin cok oynadigi kare
        for (int j = 0; j < gh; j++) {
            int top = y0 + j * CELL;
            for (int i = 0; i < gw; i++) {
                int idx = j * gw + i;
                if (masked(i * CELL + CELL / 2f, top + CELL / 2f)) {
                    g[idx] = 0;
                    prevG[idx] = 0;
                    holdN[idx] = 0;
                    cellRgb[idx] = 0;
                    cvNew[idx] = 0;
                } else {
                    int cv = vote(px, i * CELL, top);
                    cvNew[idx] = (byte) cv;
                    rgbNew[idx] = voteRgb;
                    if (prevG[idx] != 0 && cellRgb[idx] != 0) {
                        seen++;
                        if (!moved(voteRgb, cellRgb[idx])) big++;
                    }
                }
            }
        }
        // Karelerin cogu bir taramada cok oynadiysa ekran degisti (yeni sahne): eski etiket tutulmaz, sifirdan oku.
        // Tutma yalnizca ekran "ayni" kalip renkler azicik kaydiginda (parlaklik oynamasi, gradyan) isler.
        final boolean hold = st && big * 100 <= seen * stickyBigPct;
        for (int idx = 0; idx < total; idx++) {
            if (cvNew[idx] == 0) continue;                    // maskeli kare (yukarida sifirlandi)
            int cv = cvNew[idx], rgb = rgbNew[idx];
            int pv = prevG[idx];
            int pr = cellRgb[idx];                           // bu karenin onceki taramadaki rengi (0: yoktu)
            if (hold && pv != 0 && cv != pv && pr != 0 && holdN[idx] < stickyMax && moved(rgb, pr) && nearClass(rgb, pv)) {
                cv = pv;                                     // sinirda: onceki etiket kalsin (en fazla stickyMax tarama)
                holdN[idx]++;
            } else {
                holdN[idx] = 0;
            }
            g[idx] = (byte) cv;
            prevG[idx] = (byte) cv;
            cellRgb[idx] = rgb;
        }

        prevValid = true;

        // 2) kendi cizdigimiz semboller yakalanan goruntuye girer: dairenin icini cevresindeki renkle doldur
        for (int di = 0; di < nDisc; di++) {
            float cx = discs[di * Detector.DISC], cy = discs[di * Detector.DISC + 1], dr = discs[di * Detector.DISC + 2];
            Arrays.fill(cnt, 0);
            int inb = 0;
            for (int a = 0; a < 16; a++) {
                double ang = a * Math.PI / 8.0;
                int sx = Math.round(cx + (float) Math.cos(ang) * dr * 1.5f);
                int sy = Math.round(cy + (float) Math.sin(ang) * dr * 1.5f);
                if (sx < 0 || sy < y0) continue;
                int ci = sx / CELL, cj = (sy - y0) / CELL;
                if (ci >= gw || cj >= gh) continue;
                inb++;
                cnt[g[cj * gw + ci]]++;
            }
            int best = 0, bc = 0;
            for (int k = 1; k < 64; k++) if (cnt[k] > bc) { bc = cnt[k]; best = k; }
            byte fillCls = (inb > 0 && bc * 2 >= inb) ? (byte) best : 0;
            int fillRgb = 0;
            if (fillCls != 0) {
                // dolgu karelerinin rengi: halkada bu sinifi tasiyan ilk karenin rengi (golge birlestirme icin)
                for (int a = 0; a < 16; a++) {
                    double ang = a * Math.PI / 8.0;
                    int sx = Math.round(cx + (float) Math.cos(ang) * dr * 1.5f);
                    int sy = Math.round(cy + (float) Math.sin(ang) * dr * 1.5f);
                    if (sx < 0 || sy < y0) continue;
                    int ci = sx / CELL, cj = (sy - y0) / CELL;
                    if (ci >= gw || cj >= gh) continue;
                    if (g[cj * gw + ci] == fillCls) { fillRgb = cellRgb[cj * gw + ci]; break; }
                }
            }
            float mr = Math.max(dr * 1.3f, discs[di * Detector.DISC + 3]);
            int i0 = Math.max(0, (int) ((cx - mr) / CELL)), i1 = Math.min(gw - 1, (int) ((cx + mr) / CELL));
            int j0 = Math.max(0, (int) ((cy - mr - y0) / CELL)), j1 = Math.min(gh - 1, (int) ((cy + mr - y0) / CELL));
            for (int j = j0; j <= j1; j++) {
                for (int i = i0; i <= i1; i++) {
                    float ddx = (i + 0.5f) * CELL - cx, ddy = y0 + (j + 0.5f) * CELL - cy;
                    if (ddx * ddx + ddy * ddy <= mr * mr) {
                        int idx = j * gw + i;
                        if (masked((i + 0.5f) * CELL, y0 + (j + 0.5f) * CELL)) continue; // maskeli kareler bos kalsin
                        g[idx] = fillCls;
                        cellRgb[idx] = fillRgb;
                    }
                }
            }
        }

        // 3) tek tuk lekeleri sil: 3x3 komsulukta yarindan fazlasi baska siniftaysa o sinifa gec
        Arrays.fill(cnt, 0);
        for (int j = 0; j < gh; j++) {
            for (int i = 0; i < gw; i++) {
                int idx = j * gw + i;
                int me = g[idx];
                int n = 0;
                for (int dj = -1; dj <= 1; dj++) {
                    int jj = j + dj;
                    if (jj < 0 || jj >= gh) continue;
                    for (int di = -1; di <= 1; di++) {
                        int ii = i + di;
                        if (ii < 0 || ii >= gw) continue;
                        cnt[g[jj * gw + ii]]++;
                        n++;
                    }
                }
                int bestC = me, bestN = cnt[me];
                for (int dj = -1; dj <= 1; dj++) {
                    int jj = j + dj;
                    if (jj < 0 || jj >= gh) continue;
                    for (int di = -1; di <= 1; di++) {
                        int ii = i + di;
                        if (ii < 0 || ii >= gw) continue;
                        int c = g[jj * gw + ii];
                        if (cnt[c] > bestN) { bestN = cnt[c]; bestC = c; }
                    }
                }
                g2[idx] = (bestC != me && bestN * 2 > n) ? (byte) bestC : (byte) me;
                for (int dj = -1; dj <= 1; dj++) {
                    int jj = j + dj;
                    if (jj < 0 || jj >= gh) continue;
                    for (int di = -1; di <= 1; di++) {
                        int ii = i + di;
                        if (ii < 0 || ii >= gw) continue;
                        cnt[g[jj * gw + ii]] = 0;
                    }
                }
            }
        }

        // 4) ayni renkli komsu kareleri alan yap; golgeli koyu alanlari yumusak gecisle bagli acik komsuya kat
        int nr = labelRegions(total);
        if (nr > 0 && mergeShades(nr, total)) nr = labelRegions(total);
        lastNr = nr;

        // 5) ekranin 2/3'unden fazlasini tek renk kapliyorsa: rozet
        Arrays.fill(cnt, 0);
        for (int k = 0; k < total; k++) cnt[g2[k]]++;
        if (!badgeOn) {
            badge = 0;
        } else if (prevBadge > 0 && cnt[prevBadge] >= DOMINANT_KEEP * total) {
            badge = prevBadge;
        } else {
            for (int c = 1; c < 64; c++) {
                if (cnt[c] >= DOMINANT * total) { badge = c; break; }
            }
        }
        if (nr == 0) return out;

        // 6) kenara uzaklik (3-4 agirlikli): alanin en ic noktasi simgenin yeri olur
        final int INF = 1 << 28;
        for (int k = 0; k < total; k++) {
            int c = g2[k];
            if (c == 0) { dt[k] = 0; continue; }
            int x = k % gw, y = k / gw;
            boolean border = x == 0 || y == 0 || x == gw - 1 || y == gh - 1
                    || g2[k - 1] != c || g2[k + 1] != c || g2[k - gw] != c || g2[k + gw] != c;
            dt[k] = border ? 3 : INF;
        }
        for (int y = 0; y < gh; y++) {
            for (int x = 0; x < gw; x++) {
                int k = y * gw + x;
                if (g2[k] == 0) continue;
                int d = dt[k];
                if (x > 0) d = Math.min(d, dt[k - 1] + 3);
                if (y > 0) {
                    d = Math.min(d, dt[k - gw] + 3);
                    if (x > 0) d = Math.min(d, dt[k - gw - 1] + 4);
                    if (x < gw - 1) d = Math.min(d, dt[k - gw + 1] + 4);
                }
                dt[k] = d;
            }
        }
        for (int y = gh - 1; y >= 0; y--) {
            for (int x = gw - 1; x >= 0; x--) {
                int k = y * gw + x;
                if (g2[k] == 0) continue;
                int d = dt[k];
                if (x < gw - 1) d = Math.min(d, dt[k + 1] + 3);
                if (y < gh - 1) {
                    d = Math.min(d, dt[k + gw] + 3);
                    if (x < gw - 1) d = Math.min(d, dt[k + gw + 1] + 4);
                    if (x > 0) d = Math.min(d, dt[k + gw - 1] + 4);
                }
                dt[k] = d;
            }
        }
        for (int k = 0; k < total; k++) {
            if (g2[k] == 0) continue;
            int r = lab[k];
            if (dt[k] > rBestDt[r]) rBestDt[r] = dt[k];
        }
        // en ic bolge duz bir seritse (ince uzun alan) simge ortada dursun: en ic bolgenin merkeze en yakin karesi
        float[] bestD2 = new float[nr];
        Arrays.fill(bestD2, Float.MAX_VALUE);
        for (int k = 0; k < total; k++) {
            if (g2[k] == 0) continue;
            int r = lab[k];
            if (dt[k] < rBestDt[r] - 1) continue;
            float mx = (float) rSumX[r] / rArea[r], my = (float) rSumY[r] / rArea[r];
            float dx = k % gw - mx, dy = k / gw - my;
            float d2 = dx * dx + dy * dy;
            if (d2 < bestD2[r]) { bestD2[r] = d2; rBest[r] = k; }
        }

        // 7) aday alanlar: yeterince genis olanlar, buyukten kucuge (siyah/gri/beyaz icin daha genis)
        List<Integer> cand = new ArrayList<Integer>();
        for (int r = 0; r < nr; r++) {
            if (rCls[r] == badge) continue;
            float ins = (rBestDt[r] / 3f - 0.5f) * CELL;
            boolean neutral = rCls[r] == Detector.BLACK || rCls[r] == Detector.GRAY || rCls[r] == Detector.WHITE;
            float need = neutral ? Math.max(MIN_INSCRIBED, NEUTRAL_MIN_INSCRIBED) : MIN_INSCRIBED;
            if (ins >= need) cand.add(r);
        }
        Collections.sort(cand, new Comparator<Integer>() {
            public int compare(Integer a, Integer b) {
                int d = Integer.compare(rArea[b], rArea[a]);
                return d != 0 ? d : Integer.compare(a, b);
            }
        });

        // 8) birbirine binen simgeleri ele (buyuk alan kazanir)
        List<float[]> acc = new ArrayList<float[]>(); // {x, y, simge yaricapi, sinif}
        for (int r : cand) {
            int k = rBest[r];
            float ins = (rBestDt[r] / 3f - 0.5f) * CELL;
            float rs = Math.max(SYM_MIN, Math.min(SYM_MAX, 0.62f * ins));
            float x = (k % gw + 0.5f) * CELL, y = y0 + (k / gw + 0.5f) * CELL;
            // yapisik yer: onceki simgenin yeri hala ayni alanin (ayni sinif) derinindeyse orada kal
            for (float[] pp : prev) {
                if ((int) pp[2] != rCls[r]) continue;
                int pcx = (int) (pp[0] / CELL), pcy = (int) ((pp[1] - y0) / CELL);
                if (pcx < 0 || pcy < 0 || pcx >= gw || pcy >= gh) continue;
                int kp = pcy * gw + pcx;
                if (g2[kp] != 0 && lab[kp] == r && dt[kp] >= STICKY_FRAC * rBestDt[r]) { x = pp[0]; y = pp[1]; break; }
            }
            boolean ok = true;
            if (rCls[r] == Detector.BLACK || rCls[r] == Detector.GRAY) {
                int same = 0;
                for (float[] a : acc) if ((int) a[3] == rCls[r]) same++;
                if (same >= MAX_NEUTRAL) ok = false;
            }
            for (float[] a : acc) {
                float d = (float) Math.hypot(x - a[0], y - a[1]);
                if (d < 1.1f * (rs + a[2])) { ok = false; break; }
            }
            if (ok) acc.add(new float[]{x, y, rs, rCls[r]});
        }

        // 9) yogunluk: en buyuk alanlardan baslayarak hepsi / yarisi / 8'de biri
        int n = acc.size();
        int keep = density == ALL ? Math.min(n, MAX_ALL)
                : (density == MID ? Math.min((n + 1) / 2, MAX_MID) : Math.min((n + 7) / 8, MAX_FEW));
        int kept = Math.min(keep, n);
        prevPos = new float[kept][];
        for (int i = 0; i < kept; i++) {
            float[] a = acc.get(i);
            float diam = a[2] / 0.275f; // Detector.symbolRadius = en kucuk kenar x 0.5 x 0.55
            out.add(new Detector.Item(a[0], a[1], diam, diam, (int) a[3], false));
            prevPos[i] = new float[]{a[0], a[1], a[3]};
        }
        return out;
    }
}
