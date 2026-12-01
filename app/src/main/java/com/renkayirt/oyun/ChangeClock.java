package com.renkayirt.oyun;

import java.util.Arrays;
import java.util.List;

/**
 * "Kanit yoksa degisiklik yok" kurali icin ekran degisim saati. Android'e bagimli degildir.
 *
 * Sabit ekranda simgelerin yanip sonmesinin nedeni: kendi simgelerimiz ekran goruntusune giriyor, altindaki kucuk
 * nesne bulunamayinca simge siliniyor, nesne yine gorununce geri geliyor. Cozum: ekranin hangi pikseli en son hangi
 * taramada gercekten degisti, bunu tutariz. Bir etiketin cevresi son gorulusunden beri degismediyse etiket de
 * degismemistir (bulunamamasi kanit sayilmaz). Cevresi degistiyse eskisi gibi davranilir.
 *
 * Kendi simgelerimizin cizim degisiklikleri (yeni, silinen, tasinan simge) "degisim" sayilmaz. Cizimin ekran
 * goruntusune yansimasi bir tarama gec kalabilir; bu yuzden son 3 taramadaki cizili listeler tutulur, uc listede de
 * birebir ayni olmayan simgelerin daireleri "belirsiz" sayilir.
 *
 * Kullanim sirasi (her kare): diff -> (atlanmadiysa) commit -> tarama + Stabilizer -> endScan -> advance.
 */
final class ChangeClock implements Stabilizer.Probe {

    /** Bir pikselin "degisti" sayilmasi icin en buyuk kanal farki. */
    static final int PIX_TH = 14;
    /** Bir kutuda bundan fazla piksel degistiyse kutu "degisti" sayilir. */
    static final int LOCAL_THR = 2;
    /** Tum ekranda bundan fazla piksel degistiyse "ekran degisti" sayilir. */
    static final int SCENE_THR = 6;

    /**
     * Ekran oturma kapisi: bir karede aranan alanin bu oranindan azi degistiyse kare "sakin" sayilir.
     * Acilista ve buyuk ekran degisiminde (CLEAR_FRAC) simgeler silinir; GATE_CALM ust uste sakin kare gorulunce
     * ekran sifirdan taranir. Ekran GATE_TRIES kareden fazla oturmazsa (video, surekli animasyon) kapi yine de acilir.
     */
    static final float GATE_FRAC = 0.03f;
    static final int GATE_CALM = 2;
    static final int GATE_TRIES = 8;
    /** Tek karede aranan alanin bu oranindan fazlasi degistiyse (pencere, sayfa, solma) eski simgeler silinir. */
    static final float CLEAR_FRAC = 0.15f;

    static final float[] EMPTY = new float[0];
    private static final int STRIDE = 5; // cizili liste: {sinif, x, y, simge yaricapi, dolgu yaricapi}

    private final int w, h, n;
    private final int[] ref;          // son bilinen kare; bir piksel ancak degisince (ya da belirsiz dairedeyse) guncellenir
    private final int[] changedAt;    // piksel en son hangi tarama icin degisti
    private final boolean[] dirty;    // degisti ama henuz simge dairelerimizin disinda temiz gorulmedi
    private final boolean[] mark;     // gecici: belirsiz / maskeli daireler
    private final int[] flagged;      // son diff'te degisen piksellerin dizinleri
    private int nflag;
    private boolean hasRef;
    private boolean anyDirty;
    private int firstRow;
    /**
     * Simge cizildikten sonra yakalanan karede gorunmesi icin taninan sure (ms). Cizimden yansimaya gercek cihazda 1-3 kare
     * (kare basi >= 165 ms) gecebilir (emulatorde daha cok). Bu sure boyunca kendi simgemizin belirmesi / kaybolmasi
     * "ekran degisti" sayilmaz; yoksa simge yansidiginda program kendi simgesini ekran degisimi sanip yeniden tarar, yanip soner.
     */
    static long WINDOW_MS = 1000;
    private static final int EV_MAX = 12;
    private final float[][] evList = new float[EV_MAX][]; // son cizim olaylari: cizilen liste (0 = en yeni)
    private final long[] evTime = new long[EV_MAX];       // olayin zamani (ms)
    private int evN;

    ChangeClock(int w, int h) {
        this.w = w;
        this.h = h;
        this.n = w * h;
        ref = new int[n];
        changedAt = new int[n];
        dirty = new boolean[n];
        mark = new boolean[n];
        flagged = new int[n];
        evList[0] = EMPTY;
        evTime[0] = Long.MIN_VALUE / 4;
        evN = 1;
    }

    /** Cizili liste: simge dairelerini ve boyutlarini sabit bir dizide tutar. */
    static float[] pack(List<Detector.Item> items, float sf) {
        if (items.isEmpty()) return EMPTY;
        float[] a = new float[items.size() * STRIDE];
        for (int i = 0; i < items.size(); i++) {
            Detector.Item it = items.get(i);
            a[i * STRIDE] = it.cls;
            a[i * STRIDE + 1] = it.x;
            a[i * STRIDE + 2] = it.y;
            a[i * STRIDE + 3] = Detector.symbolRadius(it, sf);
            a[i * STRIDE + 4] = Detector.fillRadius(it, sf);
        }
        return a;
    }

    boolean hasRef() {
        return hasRef;
    }

    /**
     * Kare (neredeyse) tamamen siyah mi? Yakalama yeniden baglanirken ya da korumali icerikte tek tuk siyah / bos kare gelebilir;
     * bu "ekran bastan sona degisti" sayilip tum simgeleri silmesin diye CaptureService once birkac kare bekler.
     * 16x16 noktadan en az %98'i siyahsa (en buyuk kanal <= 6) true. Yalniz buyuk degisimde (seyrek) cagrilir.
     */
    boolean blank(int[] frame) {
        int y0 = Math.max(0, Math.min(firstRow, h - 1));
        int sy = Math.max(1, (h - y0) / 16), sx = Math.max(1, w / 16);
        int tot = 0, dark = 0;
        for (int y = y0 + sy / 2; y < h; y += sy) {
            int o = y * w;
            for (int x = sx / 2; x < w; x += sx) {
                int p = frame[o + x];
                tot++;
                if (((p >> 16) & 255) <= 6 && ((p >> 8) & 255) <= 6 && (p & 255) <= 6) dark++;
            }
        }
        return tot > 0 && dark * 100 >= tot * 98;
    }

    /**
     * Her sey degismis sayilsin (mod / acma-kapama / stil degisti): bir sonraki karede tum ekran "degisti" olur.
     * cur: o an cizili liste. Bos degilse 2 tarama boyunca "belirsiz" sayilir (gorunumu yeni degismis olabilir).
     */
    void reset(float[] cur, long now) {
        hasRef = false;
        anyDirty = false;
        nflag = 0;
        evList[0] = EMPTY;
        evTime[0] = Long.MIN_VALUE / 4;
        evN = 1;
        if (cur.length > 0) evPush(cur, now); // gorunumu yeni degismis olabilir: pencere boyunca "belirsiz"
    }

    private void evPush(float[] cur, long now) {
        int n = Math.min(evN, EV_MAX - 1);
        for (int k = n; k > 0; k--) {
            evList[k] = evList[k - 1];
            evTime[k] = evTime[k - 1];
        }
        evList[0] = cur;
        evTime[0] = now;
        evN = n + 1;
    }

    /** Pencereden eski olaylari at: pencere icindekiler + pencerenin hemen oncesindeki (o sirada gorunen) durum kalir. */
    private void evPrune(long now) {
        for (int k = 0; k < evN; k++) {
            if (evTime[k] <= now - WINDOW_MS) {
                evN = k + 1;
                return;
            }
        }
    }

    /** Tarama bitti: cizili liste degistiyse yeni bir cizim olayi say (atlanan kareler ve ayni liste olay uretmez). */
    void advance(float[] cur, long now) {
        if (evN == 0 || (evList[0] != cur && !Arrays.equals(evList[0], cur))) evPush(cur, now);
        evPrune(now);
    }

    private static boolean same(float[] s, int i, float[] t, int j) {
        return s[i] == t[j] && Math.abs(s[i + 1] - t[j + 1]) < 1e-3f && Math.abs(s[i + 2] - t[j + 2]) < 1e-3f
                && Math.abs(s[i + 3] - t[j + 3]) < 1e-3f;
    }

    private static boolean has(float[] list, float[] s, int i) {
        for (int j = 0; j + STRIDE <= list.length; j += STRIDE) {
            if (same(s, i, list, j)) return true;
        }
        return false;
    }

    private void markDisc(float cx, float cy, float r) {
        int x0 = Math.max(0, (int) Math.floor(cx - r)), x1 = Math.min(w - 1, (int) Math.ceil(cx + r));
        int y0 = Math.max(0, (int) Math.floor(cy - r)), y1 = Math.min(h - 1, (int) Math.ceil(cy + r));
        float r2 = r * r;
        for (int y = y0; y <= y1; y++) {
            float dy = y - cy;
            for (int x = x0; x <= x1; x++) {
                float dx = x - cx;
                if (dx * dx + dy * dy <= r2) mark[y * w + x] = true;
            }
        }
    }

    /** Son 3 listede birebir ayni olmayan simgelerin dairelerini isaretler. Isaretlenen varsa true. */
    private boolean markUncertain(long now) {
        evPrune(now);
        int n = evN;
        if (n <= 1) return false; // pencere icinde cizim degismedi: gorunen liste belli
        boolean any = false;
        for (int k = 0; k < n; k++) {
            float[] s = evList[k];
            for (int i = 0; i + STRIDE <= s.length; i += STRIDE) {
                boolean everywhere = true;
                for (int m = 0; m < n && everywhere; m++) {
                    if (m != k && !has(evList[m], s, i)) everywhere = false;
                }
                if (everywhere) continue;
                if (!any) {
                    Arrays.fill(mark, false);
                    any = true;
                }
                markDisc(s[i + 1], s[i + 2], s[i + 4] + 3f);
            }
        }
        return any;
    }

    /**
     * Kareyi son bilinen kareyle karsilastirir; degisen piksellerin listesini hazirlar (henuz islemez, bkz. commit).
     * Kendi simgelerimizin belirsiz daireleri ve dugme bolgesi (bx0..bx1, by0..by1) degisim sayilmaz.
     * Donus: degisen piksel sayisi. Referans yoksa tum ekran sayilir.
     */
    int diff(int[] frame, int firstRow, int bx0, int by0, int bx1, int by1, long now) {
        this.firstRow = firstRow;
        nflag = 0;
        if (!hasRef) return n;
        boolean unc = markUncertain(now);
        for (int y = firstRow; y < h; y++) {
            boolean band = y >= by0 && y < by1;
            int o = y * w;
            for (int x = 0; x < w; x++) {
                int i = o + x;
                int p = frame[i], q = ref[i];
                if (p == q) continue;
                if (unc && mark[i]) {
                    ref[i] = p; // bizim simgelerimiz: degisim sayilmaz, referans guncel kalir
                    continue;
                }
                if (band && x >= bx0 && x < bx1) continue;
                int dr = Math.abs(((p >> 16) & 255) - ((q >> 16) & 255));
                int dg = Math.abs(((p >> 8) & 255) - ((q >> 8) & 255));
                int db = Math.abs((p & 255) - (q & 255));
                if (Math.max(dr, Math.max(dg, db)) > PIX_TH) flagged[nflag++] = i;
            }
        }
        return nflag;
    }

    /**
     * Kare islenecek: degisen piksellerin saatini "scan" yapar (scan = Stabilizer'in bu taramadaki numarasi),
     * referansi gunceller, "degisti ama temiz gorulmedi" isareti koyar. Referans yoksa tum ekran degismis sayilir.
     */
    void commit(int scan, int[] frame) {
        if (!hasRef) {
            System.arraycopy(frame, 0, ref, 0, n);
            Arrays.fill(changedAt, scan);
            Arrays.fill(dirty, true);
            anyDirty = true;
            hasRef = true;
            nflag = 0;
            return;
        }
        for (int q = 0; q < nflag; q++) {
            int i = flagged[q];
            changedAt[i] = scan;
            ref[i] = frame[i];
            dirty[i] = true;
        }
        if (nflag > 0) anyDirty = true;
        nflag = 0;
    }

    /**
     * Tarama bitti: simge dairelerimizin (bu taramada maskelenenler: Detector.DISC float'luk gruplar; x, y, simge yaricapi, dolgu yaricapi ...)
     * DISINDAKI piksellerde "degisti ama temiz gorulmedi" isareti kalkar. Dairelerin ici o an gorulemedi sayilir.
     */
    void endScan(float[] discs, long now) {
        if (!anyDirty) return;
        evPrune(now);
        Arrays.fill(mark, false);
        boolean any = false;
        for (int q = 0; q + Detector.DISC <= discs.length; q += Detector.DISC) {
            markDisc(discs[q], discs[q + 1], discs[q + 3] + 1f);
            any = true;
        }
        if (evN > 1) {
            // Cizimi yeni degisen listelerin dairelerinde (kalkan / yeni cikan simge) eski simge hala gorunuyor olabilir
            // (yansima gecikmesi): oraya "temiz goruldu" demeyiz, yoksa simge kalkinca yerindeki yeni oge hic izlenemez.
            for (int k = 0; k < evN; k++) {
                float[] s = evList[k];
                for (int i = 0; i + STRIDE <= s.length; i += STRIDE) {
                    markDisc(s[i + 1], s[i + 2], s[i + 4] + 1f);
                    any = true;
                }
            }
        }
        if (!any) {
            Arrays.fill(dirty, false);
            anyDirty = false;
            return;
        }
        for (int i = 0; i < n; i++) {
            if (!mark[i]) dirty[i] = false;
        }
    }

    private int half(float bw, float bh) {
        return Math.round(Math.max(bw, bh) * 0.5f) + 2;
    }

    @Override
    public boolean changedSince(float x, float y, float bw, float bh, int since) {
        if (!hasRef) return true;
        int half = half(bw, bh);
        int cx = Math.round(x), cy = Math.round(y);
        int x0 = Math.max(0, cx - half), x1 = Math.min(w - 1, cx + half);
        int y0 = Math.max(firstRow, cy - half), y1 = Math.min(h - 1, cy + half);
        int cnt = 0;
        for (int yy = y0; yy <= y1; yy++) {
            int o = yy * w;
            for (int xx = x0; xx <= x1; xx++) {
                if (changedAt[o + xx] > since && ++cnt > LOCAL_THR) return true;
            }
        }
        return false;
    }

    @Override
    public boolean dirtyIn(float x, float y, float bw, float bh) {
        if (!hasRef) return true;
        int half = half(bw, bh);
        int cx = Math.round(x), cy = Math.round(y);
        int x0 = Math.max(0, cx - half), x1 = Math.min(w - 1, cx + half);
        int y0 = Math.max(firstRow, cy - half), y1 = Math.min(h - 1, cy + half);
        int cnt = 0;
        for (int yy = y0; yy <= y1; yy++) {
            int o = yy * w;
            for (int xx = x0; xx <= x1; xx++) {
                if (dirty[o + xx] && ++cnt > LOCAL_THR) return true;
            }
        }
        return false;
    }
}
