package com.renkayirt.oyun;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Oyun ekranindaki renkli kare, blok ve toplari bulur. Android'e bagimli degildir.
 * Girdi: kucultulmus ekran goruntusu (ARGB). Cikti: sembol konulacak yerler.
 */
public final class Detector {

    public static final int WHITE = 1, YELLOW = 2, ORANGE = 3, SALMON = 4, DKRED = 5, PINK = 6,
            PURPLE = 7, BLUE = 8, CYAN = 9, DKGREEN = 10, GREEN = 11, LIME = 12,
            TEAL = 13, MAGENTA = 14, BROWN = 15,
            NAVY = 16, LAVENDER = 17, PERI = 18, MINT = 19, CREAM = 20, PEACH = 21, ROSE = 22,
            MAUVE = 23, OLIVE = 24, DKPURPLE = 25, DKTEAL = 26, DKMAGENTA = 27, BEIGE = 28;
    /** Siyah ve gri: sadece fotograf modunda adlandirilir (PhotoDetector). Oyun modu bunlari hic uretmez. */
    public static final int BLACK = 29, GRAY = 30;
    public static final int NCLS = 30;
    private static final int AZURE_PART = 60; // sadece ic etiket, disariya CYAN olarak cikar

    public static final class Item {
        public final float x, y, w, h;
        public final int cls;
        public final boolean ball;
        Item(float x, float y, float w, float h, int cls, boolean ball) {
            this.x = x; this.y = y; this.w = w; this.h = h; this.cls = cls; this.ball = ball;
        }
    }

    private static final float ROI_TOP = 0.29f;
    // siki baglanti: sadece bitisik pikseller (bosluk atlama yok)
    private static final int[] ALL_DX = {1, 2, 3, 0, 0, 0, 1, 2, -1, -2};
    private static final int[] ALL_DY = {0, 0, 0, 1, 2, 3, 1, 2, 1, 2};
    // siki baglantida sadece bitisik komsular: (1,0) (0,1) (1,1) (-1,1)
    private static final int[] STRICT_DX = {1, 0, 1, -1};
    private static final int[] STRICT_DY = {0, 1, 1, 1};
    // ALL listesinde her ofsetin "asil" komsusu: asil komsu ayni etiketliyse bu baglanti zaten dolayli olarak var
    // (ornegin (1,0) bagliysa (2,0) ve (3,0) o komsunun kendi baglantilariyla zaten ayni bilesende). -1: asil
    private static final int[] ALL_PRIMARY = {-1, 0, 0, -1, 3, 3, -1, 6, -1, 8};

    private final int w, h;
    private final byte[] cls;
    private final byte[] safe;
    private final byte[] alt;
    private final byte[] split;
    private final int[] parent;
    private final int[] minX, maxX, minY, maxY, area;
    private final int[] roots;
    private final int[] linAll = new int[ALL_DX.length];
    private final int[] linStrict = new int[STRICT_DX.length];
    // renk -> sinif onbellegi (ayni renk tekrar tekrar hesaplanmasin; sonuc renkten baska seye bagli degil)
    private static final int CACHE_BITS = 15;
    private final int[] ctab = new int[2 << CACHE_BITS]; // [anahtar+1, deger] ciftleri
    private final int[] discCnt = new int[64];

    private float[] discs = new float[0];
    private int nDisc = 0;

    // ---- Degrade devam: soluk karolarin (ust parlak, alt koyu) alt yarisi sinif esiginin altina dusup karoyu ikiye boluyordu ----
    private final boolean[] dmask;          // kendi simge dairelerimizin ici
    private final int[] gCls, gRgb, gLen;   // sutun basina: tohum sinifi, son piksel rengi, tohumdan sonra kac satir
    private final float[] gHue;             // sutun basina tohum tonu
    private final int[] gRun;               // bu satirda ayni soluk sinifin yatay kosu uzunlugu (simge dairesi joker)
    private static final int GROW_RUN = 26;      // tohum: en az bu kadar genis yatay kosu (karo; toplar bundan dar)
    private static final int GROW_STEP = 9;      // dikeyde ust uste iki pikselin en buyuk kanal farki (degrade adimi ~2-4)
    private static final int GROW_MAX = 32;      // son tohum pikselinden sonra en fazla bu kadar satir
    private static final float GROW_HUE = 22f;   // tohum tonundan en fazla sapma (derece)

    /** Ekranda cizili sembol dairelerini (x, y, sembol yaricapi, doldurma yaricapi; kucuk olcekte) bildirir. */
    /**
     * Simge boyutu sinirlari (yuzde). %130 ustunde simge (ve zemini) kucuk nesneyi tamamen ortuyor; nesnenin rengi
     * gorunmez olunca ekrandan bulunamaz, simge kaybolur ya da yanip soner.
     */
    public static final int SIZE_MIN = 60, SIZE_MAX = 130;

    /** Kayitli boyut tercihini (yuzde) sinirlar icine alir; eski surumde %130 ustu kaydedilmis olabilir. */
    public static int clampSize(int pct) { return Math.max(SIZE_MIN, Math.min(SIZE_MAX, pct)); }

    /**
     * Simge dairesi dizisinde her dairenin float sayisi: x, y, simge yaricapi, dolgu yaricapi, nesnenin ic yaricapi,
     * simgenin cizildigi sinif.
     */
    public static final int DISC = 6;

    public void setSymbolDiscs(float[] d, int n) { discs = d; nDisc = n; }

    /** Taranan ilk satir. Bunun ustundeki pikseller okunmaz. */
    public int firstRow() { return (int) (ROI_TOP * h); }

    /** Bir ogenin ustune cizilecek sembolun yaricapi (kucuk olcekte). */
    public static float symbolRadius(Item it, float sizeFactor) {
        return Math.min(it.w, it.h) * 0.5f * 0.55f * sizeFactor;
    }

    /** Nesnenin ic yaricapi (kisa kenarin yarisi): simge ve halka bunun icinde kalmali. */
    public static float innerRadius(Item it) {
        return 0.5f * Math.min(it.w, it.h);
    }

    /**
     * Kendi cizdigimiz sembolun altini doldururken kullanilacak yaricap. Toplarda topun tamamini kapsar. Nesnenin disina
     * (komsu renge) tasmaz: buyuk simge boyutlarinda (%130+) dolgu komsuyu boyayip nesneyi siliyordu.
     */
    public static float fillRadius(Item it, float sizeFactor) {
        float dr = symbolRadius(it, sizeFactor);
        float r = it.ball ? Math.max(dr * 1.3f, it.w * 0.5f * 0.95f) : dr * 1.3f;
        return Math.min(r, Math.max(dr + 2f, innerRadius(it) + 1f));
    }

    public Detector(int w, int h) {
        this.w = w; this.h = h;
        int n = w * h;
        cls = new byte[n]; safe = new byte[n]; alt = new byte[n]; split = new byte[n]; parent = new int[n];
        minX = new int[n]; maxX = new int[n]; minY = new int[n]; maxY = new int[n]; area = new int[n];
        roots = new int[n];
        dmask = new boolean[n];
        gCls = new int[w]; gRgb = new int[w]; gLen = new int[w]; gHue = new float[w]; gRun = new int[w];
        for (int k = 0; k < ALL_DX.length; k++) linAll[k] = ALL_DY[k] * w + ALL_DX[k];
        for (int k = 0; k < STRICT_DX.length; k++) linStrict[k] = STRICT_DY[k] * w + STRICT_DX[k];
    }

    /** Tek bir rengin (24 bit RGB) sinifi: dusuk 8 bit sinif, sonraki 8 bit alt isareti, bit 16 guvenli bolge. */
    private static int classifyPixel(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        float v = mx / 255f;
        if (v < 0.33f) return 0; // cok koyu: hicbir sinif degil
        float s = mx == 0 ? 0f : (mx - mn) / (float) mx;
        if (s < 0.12f) return v >= 0.93f ? WHITE : 0; // gri/beyaz: ton hesabina gerek yok
        float hue = 0f;
        if (mx != mn) {
            float d = mx - mn;
            if (mx == r) hue = 60f * ((g - b) / d); // (g-b)/d her zaman -1..1 arasi, % 6 bir sey degistirmez
            else if (mx == g) hue = 60f * ((b - r) / d + 2f);
            else hue = 60f * ((r - g) / d + 4f);
            if (hue < 0) hue += 360f;
        }
        float luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f;
        byte base = classifyBase(hue, s, v, luma);
        byte cc = refine(base, hue, s, v);
        int a = cc != base ? (base | 0x80) : 0;
        int sf = (hue >= 190 && hue <= 215 && s >= 0.12f && s <= 0.32f && v >= 0.85f) ? 1 : 0;
        return (cc & 0xFF) | (a << 8) | (sf << 16);
    }

    /** Tek bir rengin (RGB) adi: 1..NCLS arasi sinif, 0 = adsiz (gri, siyah, koyu, soluk). Fotograf modu kullanir. */
    static int nameOf(int rgb) {
        int c = classifyPixel(rgb & 0xFFFFFF) & 0xFF;
        return c == AZURE_PART ? CYAN : c;
    }

    /**
     * Ince renk ayrimi: eski (kaba) sinifi daha ayrintili siniflara boler.
     * Kaba sinif 0 ise soluk/koyu/ozel tonlari arar. Sonuc kaba sinifla ayni olabilir.
     */
    static byte refine(byte base, float hue, float s, float v) {
        if (v >= 0.33f && hue >= 6 && hue <= 27 && s >= 0.45f && s <= 0.8f) return BROWN; // turuncudan ayri
        switch (base) {
            case BLUE: return (byte) (v < 0.6f ? NAVY : BLUE);
            case PURPLE: return (byte) (v < 0.6f ? DKPURPLE : PURPLE);
            case MAGENTA: return (byte) (v < 0.6f ? DKMAGENTA : MAGENTA);
            case TEAL: return (byte) (v < 0.62f ? DKTEAL : TEAL);
            case YELLOW: return (byte) (v < 0.6f ? OLIVE : YELLOW);
            case LIME: return (byte) (v < 0.6f ? OLIVE : LIME);
            case 0: break;
            default: return base;
        }
        if (v < 0.33f) return 0;
        if (hue >= 151 && hue <= 200 && s >= 0.45f && v < 0.62f) return DKTEAL;
        if (s >= 0.32f && (hue >= 335 || hue <= 12) && v >= 0.8f) return ROSE;
        if (hue >= 13 && hue <= 60 && s >= 0.18f && s <= 0.5f && v >= 0.55f && v < 0.92f) return BEIGE;
        if (hue >= 13 && hue <= 43 && s >= 0.32f && s <= 0.6f && v >= 0.92f) return PEACH;
        if (hue >= 44 && hue <= 100 && s >= 0.32f && s <= 0.5f && v >= 0.92f) return CREAM;
        if (hue >= 101 && hue <= 150 && s >= 0.32f && s < 0.45f && v >= 0.8f) return MINT;
        if (hue >= 222 && hue <= 249 && s >= 0.32f && s < 0.65f && v >= 0.85f) return PERI;
        if (hue >= 250 && hue <= 282 && s >= 0.32f && s < 0.5f && v >= 0.8f) return LAVENDER;
        if (hue >= 283 && hue <= 334 && s >= 0.28f && s < 0.5f && v >= 0.55f) return MAUVE;
        return 0;
    }

    static byte classifyBase(float hue, float s, float v, float luma) {
        if (v < 0.33f) return 0;
        if ((s < 0.12f && v >= 0.93f) || (s < 0.25f && v >= 0.95f && hue >= 170 && hue <= 215)) return WHITE;
        if (s >= 0.12f && s < 0.45f && hue >= 280 && hue <= 315 && v >= 0.90f) return PINK;
        if (s < 0.32f) return 0;
        if ((hue >= 335 || hue <= 12) && s >= 0.5f) return (byte) (luma >= 0.435f ? SALMON : DKRED);
        if (hue >= 13 && hue <= 43 && s >= 0.6f) return ORANGE;
        if (hue >= 44 && hue <= 68 && s >= 0.5f) return YELLOW;
        if (hue >= 69 && hue <= 100 && s >= 0.5f) return LIME;
        if (hue >= 101 && hue <= 150 && s >= 0.45f) return (byte) (v < 0.62f ? DKGREEN : GREEN);
        if (hue >= 170 && hue <= 200 && s >= 0.33f && v >= 0.9f) return CYAN;
        if (hue >= 222 && hue <= 245 && s >= 0.65f) return BLUE;
        if (hue >= 250 && hue <= 282 && s >= 0.5f) return PURPLE;
        // oyunda su an gorunmeyen ama olasi yeni renkler (renk cemberindeki bosluklar)
        if (hue >= 151 && hue <= 169 && s >= 0.45f) return TEAL;
        // acik mavinin 201-221 derece kismi (ham/sRGB renk farki ve acik mavi blok golgesi): ayri etiketlenir, sonra acik maviye katilir
        if (hue >= 201 && hue <= 221 && s >= 0.5f && v >= 0.78f) return AZURE_PART;
        if (hue >= 283 && hue <= 334 && s >= 0.5f) return MAGENTA;
        return 0;
    }

    private int find(int a) {
        while (parent[a] != a) { parent[a] = parent[parent[a]]; a = parent[a]; }
        return a;
    }

    private void union(int a, int b) {
        int ra = find(a), rb = find(b);
        if (ra == rb) return;
        if (ra < rb) parent[rb] = ra; else parent[ra] = rb;
    }

    /**
     * lab dizisindeki ayni etiketli pikselleri (kucuk bosluklari atlayarak) birlestirir.
     * Kok her zaman bilesenin en kucuk indisli pikselidir; sonunda tum pikseller dogrudan kokune bakar.
     */
    private int label(byte[] lab, int y0, boolean strict) {
        Arrays.fill(parent, -1);
        int n = w * h;
        for (int i = y0 * w; i < n; i++) if (lab[i] != 0) parent[i] = i;
        final int[] dx = strict ? STRICT_DX : ALL_DX;
        final int[] dy = strict ? STRICT_DY : ALL_DY;
        final int[] lin = strict ? linStrict : linAll;
        final int no = dx.length;
        for (int y = y0; y < h; y++) {
            int row = y * w;
            boolean yin = y + 3 < h;
            for (int x = 0; x < w; x++) {
                int i = row + x;
                if (parent[i] < 0) continue;
                byte li = lab[i];
                boolean inner = yin && x >= 2 && x + 3 < w;
                int ri = -1;
                int linked = 0;
                for (int oi = 0; oi < no; oi++) {
                    if (!strict) {
                        int pr = ALL_PRIMARY[oi];
                        if (pr >= 0 && ((linked >> pr) & 1) != 0) continue;
                    }
                    int j;
                    if (inner) {
                        j = i + lin[oi];
                    } else {
                        int nx = x + dx[oi], ny = y + dy[oi];
                        if (nx < 0 || nx >= w || ny >= h) continue;
                        j = ny * w + nx;
                    }
                    if (parent[j] < 0 || lab[j] != li) continue;
                    linked |= 1 << oi;
                    if (ri < 0) ri = find(i);
                    int rj = parent[j];
                    if (rj != j) rj = find(j);
                    if (rj == ri) continue;
                    if (ri < rj) { parent[rj] = ri; } else { parent[ri] = rj; ri = rj; }
                }
            }
        }
        int nr = 0;
        for (int y = y0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int i = row + x;
                int p = parent[i];
                if (p < 0) continue;
                if (p == i) {
                    roots[nr++] = i;
                    minX[i] = x; maxX[i] = x; minY[i] = y; maxY[i] = y; area[i] = 1;
                } else {
                    int r = parent[p]; // p < i, zaten islendi: dogrudan kok
                    parent[i] = r;
                    if (x < minX[r]) minX[r] = x;
                    if (x > maxX[r]) maxX[r] = x;
                    if (y < minY[r]) minY[r] = y;
                    if (y > maxY[r]) maxY[r] = y;
                    area[r]++;
                }
            }
        }
        return nr;
    }

    private static final class Cand {
        float x, y, w, h, r; int cls; boolean ball; int area;
    }

    /** Sembol konulacak yerleri dondurur. Her ekranda calisir (ust %29 taranmaz). */
    public List<Item> detect(int[] px) {
        List<Item> out = new ArrayList<Item>();
        int y0 = (int) (ROI_TOP * h);
        Arrays.fill(cls, (byte) 0);
        Arrays.fill(safe, (byte) 0);
        int total = (h - y0) * w, safeN = 0;
        int prevC = -1, prevPk = 0;
        for (int y = y0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int i = row + x;
                int c = px[i] & 0xFFFFFF;
                int pk;
                if (c == prevC) {
                    pk = prevPk;
                } else {
                    int hs = ((c * 0x9E3779B1) >>> (32 - CACHE_BITS)) << 1;
                    if (ctab[hs] == c + 1) {
                        pk = ctab[hs + 1];
                    } else {
                        pk = classifyPixel(c);
                        ctab[hs] = c + 1;
                        ctab[hs + 1] = pk;
                    }
                    prevC = c;
                    prevPk = pk;
                }
                cls[i] = (byte) pk;
                alt[i] = (byte) (pk >> 8);
                if ((pk & 0x10000) != 0) { safe[i] = 1; safeN++; }
            }
        }
        if (total == 0) return out;

        // Ince ayrilan renkler (kahverengi, soluk ve koyu tonlar) sadece genis dolu alanlarda kalsin.
        // Kenar golgesi, parilti gibi ince cizgiler eski (kaba) sinifina donsun.
        for (int y = y0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if ((alt[i] & 0x80) == 0) continue;
                byte me = cls[i];
                int cnt = 0;
                for (int yy = Math.max(y0, y - 2); yy <= Math.min(h - 1, y + 2); yy++)
                    for (int xx = Math.max(0, x - 2); xx <= Math.min(w - 1, x + 2); xx++)
                        if (cls[yy * w + xx] == me) cnt++;
                if (cnt < 13) alt[i] |= 0x40;
            }
        }
        for (int y = y0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if ((alt[i] & 0xC0) == 0xC0) cls[i] = (byte) (alt[i] & 0x3F);
            }
        }

        // Kendi cizdigimiz semboller yakalanan goruntuye girer: dairenin icini cevresindeki renkle doldur
        Arrays.fill(dmask, false);
        for (int di = 0; di < nDisc; di++) {
            float cx = discs[di * DISC], cy = discs[di * DISC + 1], dr = discs[di * DISC + 2];
            // Halka nesnenin icinde kalmali: simge buyudukce 1.5 x yaricap nesnenin disina (komsu renge) cikiyordu
            float rr = Math.min(1.5f * dr, Math.max(dr + 1.5f, 0.85f * discs[di * DISC + 4]));
            int[] cnt = discCnt;
            Arrays.fill(cnt, 0);
            int inb = 0;
            for (int a = 0; a < 16; a++) {
                double ang = a * Math.PI / 8.0;
                int sx = Math.round(cx + (float) Math.cos(ang) * rr);
                int sy = Math.round(cy + (float) Math.sin(ang) * rr);
                if (sx < 0 || sx >= w || sy < y0 || sy >= h) continue;
                inb++;
                cnt[cls[sy * w + sx]]++;
            }
            int best = 0, bc = 0;
            for (int k = 1; k < 64; k++) if (cnt[k] > bc) { bc = cnt[k]; best = k; }
            // Halka, simgenin cizildigi sinifla uyusmuyorsa altindaki nesne degismis (ya da yer degistirmis) demektir:
            // eski dairenin yeni nesnenin ustunu komsu renkle boyamasin, bos birak.
            byte fillCls = (inb > 0 && bc * 2 >= inb && best == (int) discs[di * DISC + 5]) ? (byte) best : 0;
            float mr = discs[di * DISC + 3];
            int x0 = Math.max(0, (int) (cx - mr) - 1), x1 = Math.min(w - 1, (int) (cx + mr) + 1);
            int yy0 = Math.max(y0, (int) (cy - mr) - 1), yy1 = Math.min(h - 1, (int) (cy + mr) + 1);
            for (int yy = yy0; yy <= yy1; yy++)
                for (int xx = x0; xx <= x1; xx++) {
                    float ddx = xx - cx, ddy = yy - cy;
                    if (ddx * ddx + ddy * ddy <= mr * mr) { cls[yy * w + xx] = fillCls; dmask[yy * w + xx] = true; }
                }
        }
        growGradient(px, y0);

        // kasa gibi buyuk soluk mavi bolgeleri disarida birak
        int ns = safeN > 2200 ? label(safe, y0, false) : 0;
        List<int[]> zones = new ArrayList<int[]>();
        for (int k = 0; k < ns; k++) {
            int r = roots[k];
            if (area[r] > 2200) zones.add(new int[]{minX[r] - 2, minY[r] - 2, maxX[r] + 2, maxY[r] + 2});
        }

        int nr = label(cls, y0, false);
        List<Cand> units = new ArrayList<Cand>();
        List<Cand> balls = new ArrayList<Cand>();
        Arrays.fill(split, (byte) 0);
        int nSplit = collect(nr, units, balls, true);
        if (nSplit > 0) {
            // Beyaz blok, yanindaki beyaz cizgi/parcayla birlesmisti: sadece bitisik piksellerle yeniden ayir
            int nr2 = label(split, y0, true);
            collect(nr2, units, balls, false);
        }

        // buyuk parcalar once: ic ice gelen kucuk parcalari at
        Collections.sort(units, new Comparator<Cand>() {
            public int compare(Cand a, Cand b) { return Integer.compare(b.area, a.area); }
        });
        List<Cand> acc = new ArrayList<Cand>();
        for (Cand c : units) {
            if (inZone(zones, c.x, c.y)) continue;
            boolean ok = true;
            for (Cand a : acc) {
                if (a.cls != c.cls && Math.abs(c.x - a.x) <= a.w / 2f + 1.5f && Math.abs(c.y - a.y) <= a.h / 2f + 1.5f) { ok = false; break; }
                if (a.cls == c.cls && Math.abs(c.x - a.x) < a.w * 0.4f && Math.abs(c.y - a.y) < a.h * 0.4f) { ok = false; break; }
            }
            if (ok) acc.add(c);
        }
        Collections.sort(balls, new Comparator<Cand>() {
            public int compare(Cand a, Cand b) { return Float.compare(b.r, a.r); }
        });
        List<Cand> accBalls = new ArrayList<Cand>();
        for (Cand c : balls) {
            if (inZone(zones, c.x, c.y)) continue;
            boolean ok = true;
            for (Cand a : acc) {
                if (Math.abs(c.x - a.x) <= a.w / 2f + 1.5f && Math.abs(c.y - a.y) <= a.h / 2f + 1.5f) { ok = false; break; }
            }
            if (!ok) continue;
            for (Cand a : accBalls) {
                float d = (float) Math.hypot(c.x - a.x, c.y - a.y);
                if (a.cls == c.cls) { if (d < 1.5f * Math.max(a.r, c.r)) { ok = false; break; } }
                else if (d < 0.9f * a.r) { ok = false; break; }
            }
            if (ok) accBalls.add(c);
        }
        for (Cand c : acc) out.add(new Item(c.x, c.y, c.w, c.h, c.cls, false));
        for (Cand c : accBalls) out.add(new Item(c.x, c.y, c.r * 2f, c.r * 2f, c.cls, true));
        return out;
    }

    private static boolean pale(int k) {
        return k == WHITE || k == PINK || k == CYAN || k == LAVENDER || k == PERI || k == MINT || k == CREAM || k == PEACH || k == ROSE;
    }

    /** Ton (0..360); renk grisse (mx == mn) 0. */
    private static float hueOf(int r, int g, int b) {
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        if (mx == mn) return 0f;
        float d = mx - mn, hue;
        if (mx == r) hue = 60f * ((g - b) / d);
        else if (mx == g) hue = 60f * ((b - r) / d + 2f);
        else hue = 60f * ((r - g) / d + 4f);
        return hue < 0 ? hue + 360f : hue;
    }

    /**
     * Parlak karolarin golgeli alt yarisi (ust: acik pembe / acik mavi / beyaz, alt: ayni tonun koyusu) sinif esiginin
     * altina dusup ya sinifsiz kaliyor ya da kardes sinifa (pembe -> eflatun) geciyordu; karo ikiye bolunup kucuk toplar
     * ("PEM PEM", "EFL EFL") ciktiyordu ve ekranin hafif kararip acilmasi (nefes) sinirin yerini oynatip etiketi titretiyordu.
     * Cozum: soluk sinifli bir pikselin hemen altindaki, ona dikeyde yumusak (kucuk adimli) bagli ve ayni tonda pikseller
     * ayni sinifa katilir. Kendi simge dairelerimizin ici atlanir (nesne altinda devam eder).
     */
    private void growGradient(int[] px, int y0) {
        Arrays.fill(gCls, 0);
        for (int y = y0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; ) {
                int k = cls[row + x] & 0xFF;
                if (dmask[row + x] || !pale(k)) { gRun[x++] = 0; continue; }
                int x2 = x;
                while (x2 < w && ((cls[row + x2] & 0xFF) == k || dmask[row + x2])) x2++;
                for (int q = x; q < x2; q++) gRun[q] = x2 - x;
                x = x2;
            }
            for (int x = 0; x < w; x++) {
                int i = row + x;
                int st = gCls[x];
                if (dmask[i]) {
                    if (st != 0) { cls[i] = (byte) st; gLen[x]++; }
                    continue;
                }
                int k = cls[i] & 0xFF;
                int c = px[i] & 0xFFFFFF;
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (pale(k) && gRun[x] >= GROW_RUN) {
                    gCls[x] = k;
                    gRgb[x] = c;
                    gLen[x] = 0;
                    gHue[x] = k == WHITE ? 0f : hueOf(r, g, b);
                    continue;
                }
                if (st == 0) continue;
                int p = gRgb[x];
                int pr = (p >> 16) & 255, pg = (p >> 8) & 255, pb = p & 255;
                boolean ok = gLen[x] < GROW_MAX
                        && Math.abs(r - pr) <= GROW_STEP && Math.abs(g - pg) <= GROW_STEP && Math.abs(b - pb) <= GROW_STEP;
                if (ok) {
                    int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
                    float s = mx == 0 ? 0f : (mx - mn) / (float) mx;
                    if (mx < 140) ok = false;                                  // cok koyu (v < 0.55)
                    else if (st == WHITE) ok = s < 0.14f;                       // beyazin devami: gri
                    else if (s < 0.12f) ok = false;
                    else {
                        float dh = Math.abs(hueOf(r, g, b) - gHue[x]);
                        if (dh > 180f) dh = 360f - dh;
                        ok = dh <= GROW_HUE;
                    }
                }
                if (ok) {
                    cls[i] = (byte) st;
                    gRgb[x] = c;
                    gLen[x]++;
                } else {
                    gCls[x] = 0;
                }
            }
        }
    }

    /** Etiketli parcalari gezer: blok (unit) ya da top adaylari toplar. Ertelenen beyaz parca sayisini dondurur. */
    private int collect(int nr, List<Cand> units, List<Cand> balls, boolean allowSplit) {
        int deferred = 0;
        for (int k = 0; k < nr; k++) {
            int r = roots[k];
            int bw = maxX[r] - minX[r] + 1, bh = maxY[r] - minY[r] + 1;
            int a = area[r];
            if (a < 40) continue;
            int k0 = cls[r];
            if (k0 == AZURE_PART) k0 = CYAN;
            boolean touchesBottom = maxY[r] >= h - 1;
            float fill = a / (float) (bw * bh);
            boolean unit = bw >= 20 && bh >= 22 && bw <= 3.2f * bh && fill >= 0.45f && bw <= 140 && bh <= 140;
            boolean slice = !unit && touchesBottom && bw >= 40 && bw <= 80 && bh >= 8 && fill >= 0.5f;
            int mx0 = minX[r], my0 = minY[r];
            // Ince seritle baglanmis birden cok dolu karo (ornegin koyu | parlak | koyu): once ayir
            if (k0 != WHITE && a >= 400 && bw >= 44 && bh >= 22 && bh <= 140 && fill < 0.75f && splitThin(r, k0, mx0, my0, bw, bh, units)) continue;
            if (!unit && !slice && k0 != WHITE && bw >= 28 && bh >= 28 && bw <= 140 && bh <= 140 && fill >= 0.3f) {
                // Karoya yapisan ince cikinti (serit diregi gibi) sinir kutusunu sisirip karoyu "top" yapiyordu: cikintiyi kirp
                int[] core = trimCore(r, mx0, my0, bw, bh, a);
                if (core != null) {
                    mx0 = core[0]; my0 = core[1]; bw = core[2]; bh = core[3]; a = core[4];
                    fill = a / (float) (bw * bh);
                    unit = true;
                }
            }
            if (unit && fill < 0.6f && k0 != WHITE && bw >= 28 && bh >= 28) {
                // Birim testini gecse de dolulugu dusukse: parlak karonun golgeli alt kenari (koyu kardes sinifa dusen 2-3 satir)
                // ve kose kenar pikseli, 3 piksellik bosluk atlamasiyla yandaki koyu karoya baglanip iki karoyu tek genis birim
                // yapar; parlak karo adsiz kalir, tek isim ikisinin arasina yazilir. Ince cikintiyi kirp. Cekirdek dolu bir
                // karo degilse (ornegin top) trimCore null doner, hicbir sey degismez.
                int[] core = trimCore(r, mx0, my0, bw, bh, a);
                if (core != null && (core[2] < bw || core[3] < bh)) {
                    // Satir sayimi iki karonun toplandigi satirdan sisebildigi icin trimCore yuksekligi gereksiz kisaltabilir:
                    // x araligini cekirdekten al, dikey kapsami o sutunlardaki kendi piksellerinden hesapla.
                    int cx1 = core[0] + core[2] - 1, ty0 = -1, ty1 = -1, ta = 0;
                    for (int yy = my0; yy < my0 + bh; yy++)
                        for (int xx = core[0]; xx <= cx1; xx++) {
                            int j = yy * w + xx;
                            if (parent[j] >= 0 && find(j) == r) { ta++; if (ty0 < 0) ty0 = yy; ty1 = yy; }
                        }
                    if (ty0 >= 0 && ty1 - ty0 + 1 >= 22) {
                        mx0 = core[0]; my0 = ty0; bw = core[2]; bh = ty1 - ty0 + 1; a = ta;
                        fill = a / (float) (bw * bh);
                    }
                }
            }
            if (!allowSplit && bh > 3.5f * bw) continue; // ayrilan parca ince uzun serit (kasa duvari): simge yok
            if (allowSplit && k0 == WHITE && !unit && !slice && a >= 200 && (bw > 40 || bh > 40)) {
                // sekli tutmayan buyuk beyaz parca: sonra ayrica ayrilacak
                for (int yy = minY[r]; yy <= maxY[r]; yy++)
                    for (int xx = minX[r]; xx <= maxX[r]; xx++) {
                        int j = yy * w + xx;
                        if (parent[j] >= 0 && find(j) == r) split[j] = WHITE;
                    }
                deferred++;
                continue;
            }
            if (unit || slice) {
                addCells(r, k0, mx0, my0, bw, bh, a, units);
                continue;
            }
            if (bh > 150 || bw > 400) continue;
            ballPeaks(r, k0, bw, bh, balls);
        }
        return deferred;
    }

    /** Bir birimi sutun/satir hucrelerine boler; her hucre icin (yeterince doluysa) bir aday ekler. */
    private void addCells(int r, int k0, int mx0, int my0, int bw, int bh, int a, List<Cand> units) {
        int nCols, nRows;
        if (bw >= 52 && bw <= 74) { nCols = 1; nRows = Math.max(1, Math.round(bh / 28.5f)); }
        else { nCols = Math.max(1, Math.round(bw / 42f)); nRows = Math.max(1, Math.round(bh / 41f)); }
        float cw = bw / (float) nCols, ch = bh / (float) nRows;
        for (int cy = 0; cy < nRows; cy++) {
            for (int cx = 0; cx < nCols; cx++) {
                float rx0 = mx0 + cx * cw, ry0 = my0 + cy * ch;
                int ix0 = (int) (rx0 + cw * 0.25f), ix1 = (int) (rx0 + cw * 0.75f);
                int iy0 = (int) (ry0 + ch * 0.25f), iy1 = (int) (ry0 + ch * 0.75f);
                int cnt = 0, tot = 0;
                for (int yy = iy0; yy <= iy1 && yy < h; yy++) {
                    for (int xx = ix0; xx <= ix1 && xx < w; xx++) {
                        tot++;
                        int j = yy * w + xx;
                        if (parent[j] >= 0 && find(j) == r) cnt++;
                    }
                }
                if (tot == 0 || cnt < 0.35f * tot) continue;
                Cand c = new Cand();
                c.x = rx0 + cw / 2f; c.y = ry0 + ch / 2f; c.w = cw; c.h = ch; c.cls = k0; c.area = a / (nCols * nRows);
                c.r = Math.min(cw, ch) / 2f; c.ball = false;
                units.add(c);
            }
        }
    }

    /**
     * Ince seritlerle (parlak karonun golgeli alt kenari, kose kenar pikseli) birbirine baglanmis dolu karolari ayirir.
     * Sutun basina parca pikseli en cok THIN olan sutunlar "serit" sayilir; aralarinda kalan genis (>= 20) ve dolu
     * parcalardan en az ikisi varsa her biri ayri birim olur ve true doner. Tek parca kalirsa (ya da hic) false doner, hicbir
     * sey eklenmez. Genis bir karonun ortasindaki harf/rakam sutunlari da kalabaliktir (>= 9 piksel), karoyu bolmez.
     */
    private boolean splitThin(int r, int k0, int mx0, int my0, int bw, int bh, List<Cand> units) {
        final int THIN = 5;
        int[] cols = new int[bw];
        for (int yy = 0; yy < bh; yy++) {
            int base = (my0 + yy) * w + mx0;
            for (int xx = 0; xx < bw; xx++) {
                int j = base + xx;
                if (parent[j] >= 0 && find(j) == r) cols[xx]++;
            }
        }
        int[][] runs = new int[8][];
        int found = 0, xx = 0;
        while (xx < bw) {
            if (cols[xx] <= THIN) { xx++; continue; }
            int xa = xx;
            while (xx < bw && cols[xx] > THIN) xx++;
            int rw = xx - xa;
            if (rw < 20 || rw > 140 || found >= runs.length) continue;
            int ty0 = -1, ty1 = -1, ta = 0;
            for (int yy = my0; yy < my0 + bh; yy++)
                for (int x2 = mx0 + xa; x2 < mx0 + xa + rw; x2++) {
                    int j = yy * w + x2;
                    if (parent[j] >= 0 && find(j) == r) { ta++; if (ty0 < 0) ty0 = yy; ty1 = yy; }
                }
            int rh = ty1 - ty0 + 1;
            if (ty0 < 0 || rh < 22 || rh > 140 || ta < 0.6f * rw * rh) continue;
            runs[found++] = new int[]{mx0 + xa, ty0, rw, rh, ta};
        }
        if (found < 2) return false;
        for (int i = 0; i < found; i++) addCells(r, k0, runs[i][0], runs[i][1], runs[i][2], runs[i][3], runs[i][4], units);
        return true;
    }

    /**
     * Birim testini gecemeyen bir parcanin ince cikintilarini (satir/sutun sayisi en kalabaligin yarisindan az)
     * kirpar. Kalan cekirdek dolu bir karo gibiyse {x, y, genislik, yukseklik, alan} dondurur, degilse null.
     */
    private int[] trimCore(int r, int x0, int y0, int bw, int bh, int a) {
        int[] rows = new int[bh];
        for (int yy = 0; yy < bh; yy++) {
            int base = (y0 + yy) * w + x0, c = 0;
            for (int xx = 0; xx < bw; xx++) {
                int j = base + xx;
                if (parent[j] >= 0 && find(j) == r) c++;
            }
            rows[yy] = c;
        }
        int maxRow = 0;
        for (int v : rows) if (v > maxRow) maxRow = v;
        int top = 0, bot = bh - 1;
        while (top < bot && rows[top] * 2 < maxRow) top++;
        while (bot > top && rows[bot] * 2 < maxRow) bot--;
        int th = bot - top + 1;
        if (th < 24) return null;
        int[] cols = new int[bw];
        for (int yy = top; yy <= bot; yy++) {
            int base = (y0 + yy) * w + x0;
            for (int xx = 0; xx < bw; xx++) {
                int j = base + xx;
                if (parent[j] >= 0 && find(j) == r) cols[xx]++;
            }
        }
        int maxCol = 0;
        for (int v : cols) if (v > maxCol) maxCol = v;
        int left = 0, right = bw - 1;
        while (left < right && cols[left] * 2 < maxCol) left++;
        while (right > left && cols[right] * 2 < maxCol) right--;
        int tw = right - left + 1;
        if (tw < 24 || tw > 3.2f * th) return null;
        int ta = 0;
        for (int xx = left; xx <= right; xx++) ta += cols[xx];
        // Cekirdek dolu bir karo olmali (tek bir top ~0.78 doluluk verir, o gecmez) ve parcanin buyuk kismini icermeli
        if (ta < 0.8f * tw * th || ta < 0.5f * a) return null;
        return new int[]{x0 + left, y0 + top, tw, th, ta};
    }

    private static boolean inZone(List<int[]> zones, float x, float y) {
        for (int[] z : zones) if (x >= z[0] && x <= z[2] && y >= z[1] && y <= z[3]) return true;
        return false;
    }

    /** Kucuk parcalarda (toplar) uzaklik donusumu ile her topun merkezini bulur. */
    private void ballPeaks(int root, int k0, int bw, int bh, List<Cand> outList) {
        int pw = bw + 2, ph = bh + 2;
        int[] d = new int[pw * ph];
        int big = 1 << 20;
        for (int yy = 0; yy < bh; yy++) {
            for (int xx = 0; xx < bw; xx++) {
                int j = (minY[root] + yy) * w + (minX[root] + xx);
                d[(yy + 1) * pw + (xx + 1)] = (parent[j] >= 0 && find(j) == root) ? big : 0;
            }
        }
        for (int y = 1; y <= bh; y++) {
            for (int x = 1; x <= bw; x++) {
                int i = y * pw + x;
                if (d[i] == 0) continue;
                int m = d[i];
                m = Math.min(m, d[i - 1] + 3);
                m = Math.min(m, d[i - pw] + 3);
                m = Math.min(m, d[i - pw - 1] + 4);
                m = Math.min(m, d[i - pw + 1] + 4);
                d[i] = m;
            }
        }
        for (int y = bh; y >= 1; y--) {
            for (int x = bw; x >= 1; x--) {
                int i = y * pw + x;
                if (d[i] == 0) continue;
                int m = d[i];
                m = Math.min(m, d[i + 1] + 3);
                m = Math.min(m, d[i + pw] + 3);
                m = Math.min(m, d[i + pw + 1] + 4);
                m = Math.min(m, d[i + pw - 1] + 4);
                d[i] = m;
            }
        }
        int dmax = 0;
        for (int v : d) if (v > dmax) dmax = v;
        float rmax = dmax / 3f;
        if (rmax < 5.5f || rmax > 26f) return;
        for (int y = 1; y <= bh; y++) {
            for (int x = 1; x <= bw; x++) {
                int i = y * pw + x;
                int v = d[i];
                if (v < 5.5f * 3) continue;
                boolean peak = true;
                for (int dy = -1; dy <= 1 && peak; dy++)
                    for (int dx = -1; dx <= 1; dx++)
                        if (d[i + dy * pw + dx] > v) { peak = false; break; }
                if (!peak) continue;
                Cand c = new Cand();
                c.x = minX[root] + x - 1; c.y = minY[root] + y - 1; c.r = v / 3f; c.w = c.r * 2f; c.h = c.r * 2f;
                c.cls = k0; c.ball = true; c.area = 0;
                outList.add(c);
            }
        }
    }
}
