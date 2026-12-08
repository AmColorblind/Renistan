package com.renkayirt.oyun;

import java.util.ArrayList;
import java.util.List;

/**
 * Taramadan taramaya titreyen simgeleri yumusatir. Android'e bagimli degildir.
 * - Yeni ogeyi ancak ust uste 2 taramada gorulurse gosterir. Arada 2 tarama kacirirsa iz silinir: ekran degisirken
 *   gecici olusan parcalar, birkac tarama sonra yine gorunse de onaylanmaz.
 * - Kaybolan ogeyi birkac tarama daha tutar (toplar icin daha az).
 * - Ayni yerde sinif degisirse ancak 2 taramada ust uste degisirse simgeyi degistirir.
 * - Boyut ve konum kucuk oynamalari yumusatilir.
 * - "Kanit yoksa degisiklik yok": Probe verilirse, cevresi son gorulusunden beri degismemis bir etiket bu taramada
 *   bulunamadi ya da baska sinifta bulundu diye silinmez / degistirilmez, cevresi degismemis yerde yeni etiket acilmaz.
 * - "Parcalanmis iz": kendi simgelerimiz bir nesneyi ancak PARCALAYABILIR (altini boyayip ikiye boler), hicbir zaman
 *   birlestiremez. Ekran degisirken eski simgeler yeni sahnenin ustunde kalir; o birkac karede nesne parcalanip parcalar
 *   onaylanabilir ve "kanit yok" kurali onlari sonsuza kadar tutardi. Parcalari merkezinde tasiyan daha buyuk bir oge
 *   ust uste 2 taramada bulunursa parcalar o ogeye katilir (bkz. update, adim 1b).
 */
final class Stabilizer {

    private static final int CONFIRM = 2;
    private static final int MISS_MAX = 3;
    private static final int MISS_MAX_BALL = 2;
    private static final int MISS_MAX_NEW = 1;  // onaylanmamis iz en fazla 1 tarama kacirabilir: onay ust uste 2 gorulmekle olur
    private static final float RELOCATE = 1.2f; // tasima yaricapi: etiket boyunun kati (sadece fotograf modu)
    private static final float BALL_DEAD = 2.5f; // topun konumu bu kadar piksele kadar oynarsa etiket yerinde kalir

    /**
     * "Gormedigim sey yok demek degildir": etiketin altini kendi simgemiz kapatiyor, kucuk nesne taramada bulunamayabilir.
     * Nesnenin cevresi (kendi degisen simgelerimiz haric) son gorulusunden beri DEGISMEDIYSE nesne de degismemistir;
     * bu taramada bulunamamasi kanit sayilmaz (iz tutulur, kayip sayilmaz, yerine yeni oge acilmaz).
     */
    interface Probe {
        /** x,y,w,h kutusunda `since` taramasindan SONRA ekran (kendi simgelerimiz haric) degisti mi? */
        boolean changedSince(float x, float y, float w, float h, int since);

        /** Kutuda, degismis ama henuz hicbir taramada (simge dairelerimizin DISINDA) temiz gorulmemis piksel var mi? */
        boolean dirtyIn(float x, float y, float w, float h);
    }

    private Probe probe;            // null: eski davranis

    void setProbe(Probe p) {
        probe = p;
    }

    private static final class Track {
        int seenAt;      // en son gercekten eslestigi tarama no
        float x, y, w, h;
        float px = Float.NaN, py = Float.NaN; // son konum degisiminden onceki konum (geri sekme tespiti)
        int cls;
        boolean ball;
        int hits;
        int miss;
        int pendCls;
        int pendN;
        boolean dead;
    }

    private final ArrayList<Track> tracks = new ArrayList<Track>();
    // Parca yutan aday ogeler: {sinif, x, y, w, h, ust uste kac taramadir goruldu}
    private final ArrayList<float[]> chal = new ArrayList<float[]>();

    // ---- Kayip tanisi (olcum yazisi icin): gorunen kutu izi silinip kisa surede ayni yerde geri gelirse sayilir ----
    private static final int FLICK_SCANS = 25;
    private int scanNo;
    private final ArrayList<float[]> recent = new ArrayList<float[]>(); // {x, y, sinif, tarama no, neden(0=D,1=T), bos tarama sayisi}
    volatile int flickD, flickT;       // D: yerine baska oge geldi, T: sure doldu (hic bulunamadi)
    volatile int lastReason = -1;      // son geri gelen kaybin nedeni (-1: henuz yok)
    volatile int lastCls, lastGone;    // sinifi, kac tarama yoktu
    volatile float lastX, lastY;

    void reset() {
        tracks.clear();
        recent.clear();
        chal.clear();
    }

    /**
     * Karara baglanmamis iz var mi? Yeni oge ya da sinif degisikligi bir tarama daha bekliyor, ya da kayip sayilan bir iz
     * silinmek icin birkac tarama daha bekliyor. Ekran sabit olsa da bu durumda birkac tarama daha yapilmali.
     */
    boolean hasPending() {
        for (int k = 0; k < tracks.size(); k++) {
            Track t = tracks.get(k);
            if (t.hits < CONFIRM || t.pendN > 0 || t.miss > 0) return true;
        }
        return false;
    }

    /** Son yapilan taramanin numarasi (bir sonraki update bunun 1 fazlasidir). */
    int scanNo() {
        return scanNo;
    }

    private static float matchRadius(Track t, Detector.Item it) {
        if (t.ball) return Math.max(9f, 1.0f * (t.w + it.w));
        return Math.max(4f, 0.35f * Math.min(t.w, t.h));
    }

    /** `it` ogesi, onayli `t` izini parcasi olarak yutar mi? (iz belirgin kucuk ve merkezi ogenin kutusunun icinde) */
    private static boolean swallows(Detector.Item it, Track t) {
        if (it.ball || t.ball || t.hits < CONFIRM) return false;
        if (it.w * it.h < 1.4f * t.w * t.h) return false;
        return Math.abs(t.x - it.x) <= 0.5f * it.w && Math.abs(t.y - it.y) <= 0.5f * it.h;
    }

    private static void apply(Track t, Detector.Item it) {
        if (t.ball) {
            float d = (float) Math.hypot(it.x - t.x, it.y - t.y);
            boolean bounce = d > 2.5f && !Float.isNaN(t.px) && Math.hypot(it.x - t.px, it.y - t.py) <= 0.35f * t.w;
            if (!bounce && d > BALL_DEAD) { // kucuk oynamalar yok sayilir: duran topta etiket titremesin
                t.px = t.x; t.py = t.y;
                t.x = it.x; t.y = it.y;
            }
            t.w = 0.5f * t.w + 0.5f * it.w;
            t.h = 0.5f * t.h + 0.5f * it.h;
        } else {
            float dx = it.x - t.x, dy = it.y - t.y;
            if (Math.abs(dx) <= 3f && Math.abs(dy) <= 3f) { t.x += 0.5f * dx; t.y += 0.5f * dy; }
            else { t.x = it.x; t.y = it.y; }
            t.w = 0.5f * t.w + 0.5f * it.w;
            t.h = 0.5f * t.h + 0.5f * it.h;
        }
        t.hits++;
        t.miss = 0;
    }

    /** Yeni bir kutu izi, yakinda silinmis ayni sinifli bir izin yerinde mi acildi? Oyleyse titreme say. */
    private void noteReturn(Detector.Item it) {
        float lim = 0.5f * Math.min(it.w, it.h);
        for (int k = recent.size() - 1; k >= 0; k--) {
            float[] r = recent.get(k);
            if ((int) r[2] != it.cls) continue;
            if (Math.hypot(it.x - r[0], it.y - r[1]) > lim) continue;
            if (r[4] == 0) flickD++; else flickT++;
            lastReason = (int) r[4];
            lastCls = it.cls;
            lastX = it.x;
            lastY = it.y;
            lastGone = scanNo - ((int) r[3] - (int) r[5]) - 1; // en son goruldugu taramadan bu yana bos gecen tarama
            recent.remove(k);
            return;
        }
    }

    private boolean nearHeld(boolean[] held, Detector.Item it) {
        for (int k = 0; k < held.length; k++) {
            if (!held[k]) continue;
            Track t = tracks.get(k);
            if (Math.hypot(it.x - t.x, it.y - t.y) < 0.6f * Math.min(t.w, t.h)) return true;
        }
        return false;
    }

    List<Detector.Item> update(List<Detector.Item> items) {
        return update(items, false);
    }

    /**
     * relocate = true (fotograf modu): onayli bir etiketin nesnesi ayni sinifla biraz kaydiysa (sayfa kaydi, simge yer
     * degistirdi) etiket hemen yeni yere tasinir; eski yerde hayalet kalmaz, yeni yer 2 tarama beklemez.
     */
    List<Detector.Item> update(List<Detector.Item> items, boolean relocate) {
        int nt = tracks.size();
        int ni = items.size();
        boolean[] used = new boolean[nt];
        boolean[] done = new boolean[ni];
        scanNo++;
        for (int k = recent.size() - 1; k >= 0; k--) {
            if (scanNo - (int) recent.get(k)[3] > FLICK_SCANS) recent.remove(k);
        }

        // 1) ayni sinif, yakin konum
        for (int i = 0; i < ni; i++) {
            Detector.Item it = items.get(i);
            int best = -1;
            float bd = Float.MAX_VALUE;
            for (int k = 0; k < nt; k++) {
                if (used[k]) continue;
                Track t = tracks.get(k);
                if (t.cls != it.cls || t.ball != it.ball) continue;
                float d = (float) Math.hypot(it.x - t.x, it.y - t.y);
                if (d <= matchRadius(t, it) && d < bd) { bd = d; best = k; }
            }
            if (best >= 0) {
                used[best] = true;
                done[i] = true;
                Track t = tracks.get(best);
                t.pendN = 0;
                apply(t, it);
                t.seenAt = scanNo;
            }
        }

        // 1b) parcalanmis iz: eslesmemis kucuk onayli izlerin merkezini tasiyan buyuk oge ust uste 2 taramada gorulurse
        //     o izler ayni nesnenin parcalaridir. En yakin parca ogenin olcusunu alir, digerleri silinir.
        //     Fotograf modunda (relocate) yapilmaz: orada ogeler keyfi parcalardir, buyuk-kucuk degisimi parcalanma degildir.
        ArrayList<float[]> nextChal = new ArrayList<float[]>();
        for (int i = 0; i < ni; i++) {
            if (done[i]) continue;
            Detector.Item it = items.get(i);
            if (it.ball || relocate) continue;
            int first = -1;
            float fd = Float.MAX_VALUE;
            for (int k = 0; k < nt; k++) {
                if (used[k] || !swallows(it, tracks.get(k))) continue;
                Track t = tracks.get(k);
                float d = (float) Math.hypot(it.x - t.x, it.y - t.y);
                if (d < fd) { fd = d; first = k; }
            }
            if (first < 0) continue;
            int streak = 1;
            for (float[] c : chal) {
                if ((int) c[0] == it.cls && Math.abs(c[1] - it.x) <= 3f && Math.abs(c[2] - it.y) <= 3f
                        && Math.abs(c[3] - it.w) <= 6f && Math.abs(c[4] - it.h) <= 6f) {
                    streak = (int) c[5] + 1;
                    break;
                }
            }
            if (streak < 2) {
                nextChal.add(new float[]{it.cls, it.x, it.y, it.w, it.h, streak});
                continue;
            }
            Track keep = tracks.get(first);
            keep.x = it.x; keep.y = it.y; keep.w = it.w; keep.h = it.h;
            keep.cls = it.cls;
            keep.miss = 0; keep.pendN = 0; keep.pendCls = 0;
            keep.seenAt = scanNo;
            used[first] = true;
            done[i] = true;
            for (int k = 0; k < nt; k++) {
                if (used[k] || !swallows(it, tracks.get(k))) continue;
                tracks.get(k).dead = true;
                used[k] = true;
            }
        }
        chal.clear();
        chal.addAll(nextChal);

        // 2) ayni yerde baska sinif: ancak ust uste 2 taramada gorulurse degistir
        for (int i = 0; i < ni; i++) {
            if (done[i]) continue;
            Detector.Item it = items.get(i);
            for (int k = 0; k < nt; k++) {
                if (used[k]) continue;
                Track t = tracks.get(k);
                if (t.ball != it.ball) continue;
                float lim = t.ball ? 0.6f * t.w : 0.5f * Math.min(t.w, t.h);
                if (Math.hypot(it.x - t.x, it.y - t.y) > lim) continue;
                used[k] = true;
                done[i] = true;
                if (probe != null && t.hits >= CONFIRM && !probe.changedSince(it.x, it.y, it.w, it.h, t.seenAt)) {
                    t.miss = 0; t.pendN = 0; t.pendCls = 0; // ekran degismedi: sinif degisimi kendi simgemizin yan etkisi, eski sinif surer
                    break;
                }
                if (t.pendCls == it.cls) t.pendN++; else { t.pendCls = it.cls; t.pendN = 1; }
                if (t.pendN >= 2) {
                    t.cls = it.cls;
                    t.pendN = 0;
                    t.pendCls = 0;
                    apply(t, it);
                    t.seenAt = scanNo;
                } else {
                    t.miss = 0; // eski sinif gorunmeye devam eder
                }
                break;
            }
        }

        // 2b) ayni sinifli nesne az kaydi: onayli, bu taramada bulunamayan en yakin iz onunla birlikte tasinir
        if (relocate) {
            for (int i = 0; i < ni; i++) {
                if (done[i]) continue;
                Detector.Item it = items.get(i);
                if (it.ball) continue;
                if (probe != null && !probe.dirtyIn(it.x, it.y, it.w, it.h)) continue; // ekran orada degismedi: nesne oraya tasinmis olamaz
                int best = -1;
                float bd = Float.MAX_VALUE;
                for (int k = 0; k < nt; k++) {
                    if (used[k]) continue;
                    Track t = tracks.get(k);
                    if (t.ball || t.cls != it.cls || t.hits < CONFIRM) continue;
                    float d = (float) Math.hypot(it.x - t.x, it.y - t.y);
                    if (d <= RELOCATE * Math.min(t.w, t.h) && d < bd) { bd = d; best = k; }
                }
                if (best >= 0) {
                    used[best] = true;
                    done[i] = true;
                    Track t = tracks.get(best);
                    t.pendN = 0;
                    t.pendCls = 0;
                    apply(t, it);
                    t.seenAt = scanNo;
                }
            }
        }

        // 2c) kanit yok: eslesmeyen onayli iznin cevresi degismediyse iz tutulur (kayip sayilmaz, D ile silinmez)
        boolean[] held = new boolean[nt];
        if (probe != null) {
            for (int k = 0; k < nt; k++) {
                if (used[k]) continue;
                Track t = tracks.get(k);
                if (t.ball || t.hits < CONFIRM) continue;
                if (!probe.changedSince(t.x, t.y, t.w, t.h, t.seenAt)) {
                    held[k] = true;
                }
            }
        }

        // 3) yeni izler
        for (int i = 0; i < ni; i++) {
            if (done[i]) continue;
            Detector.Item it = items.get(i);
            if (probe != null && !it.ball && nearHeld(held, it)) continue; // tutulan izin yerinde cikan "yeni oge" kendi simgemizin yan etkisi
            if (probe != null && !probe.dirtyIn(it.x, it.y, it.w, it.h)) continue; // ekran orada degismedi: bu oge yeni olamaz
            Track t = new Track();
            t.x = it.x; t.y = it.y; t.w = it.w; t.h = it.h; t.cls = it.cls; t.ball = it.ball;
            t.hits = 1;
            t.seenAt = scanNo;
            tracks.add(t);
            if (!it.ball) noteReturn(it);
        }

        // 4) eslesmeyen eski izler: kayip say, yerine baska oge geldiyse hemen sil
        for (int k = 0; k < nt; k++) {
            if (used[k] || held[k]) continue;
            Track t = tracks.get(k);
            t.miss++;
            float lim = 0.6f * Math.min(t.w, t.h);
            for (int i = 0; i < ni; i++) {
                Detector.Item it = items.get(i);
                if (Math.hypot(it.x - t.x, it.y - t.y) < lim) { t.dead = true; break; }
            }
        }
        for (int k = tracks.size() - 1; k >= 0; k--) {
            Track t = tracks.get(k);
            if (t.dead || t.miss > (t.hits < CONFIRM ? MISS_MAX_NEW : t.ball ? MISS_MAX_BALL : MISS_MAX)) {
                if (!t.ball && t.hits >= CONFIRM) {
                    recent.add(new float[]{t.x, t.y, t.cls, scanNo, t.dead ? 0 : 1, t.miss});
                }
                tracks.remove(k);
            }
        }

        List<Detector.Item> out = new ArrayList<Detector.Item>();
        for (Track t : tracks) {
            if (t.hits >= CONFIRM) out.add(new Detector.Item(t.x, t.y, t.w, t.h, t.cls, t.ball));
        }
        return dropNested(out);
    }

    /**
     * Ayni renkten ic ice etiketleri tek etikete indirir: bir kutunun alaninin en az %60'i ayni sinifli daha buyuk bir
     * kutunun icindeyse kucugu gosterilmez (izi silinmez, yalniz cizilmez). Sebep: genis karolarda kendi simgemiz karonun
     * ortasini kapatinca sol/sag artiklar ayri karo sanilip "MOR MOR MOR" gibi 2-3 etiket cikiyordu (zip 5 Aralik 13:47:
     * kayittaki 573 ust uste ciftin 571'i bu kuralla gider, Karmasik modda hicbir sey silinmez). Ayni sinif oldugu icin
     * bilgi kaybi yok. Toplar (ball) bu kurala girmez.
     */
    static List<Detector.Item> dropNested(List<Detector.Item> in) {
        int n = in.size();
        if (n < 2) return in;
        boolean[] drop = new boolean[n];
        boolean any = false;
        for (int i = 0; i < n; i++) {
            Detector.Item a = in.get(i);
            if (a.ball) continue;
            float areaA = a.w * a.h;
            for (int j = 0; j < n && !drop[i]; j++) {
                if (i == j) continue;
                Detector.Item b = in.get(j);
                if (b.ball || b.cls != a.cls) continue;
                float areaB = b.w * b.h;
                if (areaA > areaB || (areaA == areaB && i < j)) continue; // a kucuk olan olmali (esitse sonraki silinir)
                float iw = Math.min(a.x + a.w / 2f, b.x + b.w / 2f) - Math.max(a.x - a.w / 2f, b.x - b.w / 2f);
                float ih = Math.min(a.y + a.h / 2f, b.y + b.h / 2f) - Math.max(a.y - a.h / 2f, b.y - b.h / 2f);
                if (iw > 0f && ih > 0f && iw * ih >= 0.6f * areaA) { drop[i] = true; any = true; }
            }
        }
        if (!any) return in;
        List<Detector.Item> out = new ArrayList<Detector.Item>(n);
        for (int i = 0; i < n; i++) if (!drop[i]) out.add(in.get(i));
        return out;
    }
}
