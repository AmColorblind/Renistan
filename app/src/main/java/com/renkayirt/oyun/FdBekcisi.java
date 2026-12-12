package com.renkayirt.oyun;

import java.io.File;

/**
 * Dosya tanitici bekcisi (12 Aralik 2026). Zorlama testinde Android 16 emulatorunde etiket katmani cizildikce surecin acik
 * "sync_file" (cizim cit) tanitici sayisi dakikada ~100-150 artti (simgeler kapaliyken artmadi; Android 8-15'te artmadi).
 * Emulatore ozgu olabilir, telefonda olculmedi. Sinira (Android'de cogu zaman 32768) ulasirsa uygulama coker. Onlem: sayi
 * baslangictan ESIK kadar artinca etiket katmani penceresi kaldirilip yeniden eklenir (pencere yuzeyi ve citleri serbest
 * kalir); etiketler korunur. Sizinti yoksa hic tetiklenmez. Kapatmak: Ozellik.FD_BEKCISI.
 */
final class FdBekcisi {
    private static final long ARALIK_MS = 15000;
    private long son = 0;
    private int taban = -1;
    int yenileme = 0; // kac kez yenilendi (durum / test icin)

    /** /proc/self/fd icindeki girdi sayisi; okunamazsa -1. */
    static int sayi() {
        try {
            String[] l = new File("/proc/self/fd").list();
            return l == null ? -1 : l.length;
        } catch (Exception e) {
            return -1;
        }
    }

    /** Saniyede bir cagrilir (arka plan). true: katman yenilenmeli. esik: ayar "fd_esik"; 0 = bekci kapali (varsayilan,
     * 12 Aralik: emulatorde katmani yenilemenin taniticilari serbest biraktigi henuz kanitlanmadi). */
    boolean bak(long now, int esik) {
        if (!Ozellik.FD_BEKCISI || esik <= 0 || now - son < ARALIK_MS) return false;
        son = now;
        int n = sayi();
        if (n < 0) return false;
        if (taban < 0 || n < taban) {
            taban = n;
            return false;
        }
        if (n - taban < Math.max(100, esik)) return false;
        taban = -1; // yenilemeden sonra yeni taban olculur
        yenileme++;
        return true;
    }
}
