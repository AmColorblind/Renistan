package com.renkayirt.oyun;

/**
 * Ac/kapa anahtarlari (Surum 1.0.1, 12 Aralik 2026). Bir ozelligi kapatmak icin degerini false yap ve yeniden derle.
 */
final class Ozellik {
    private Ozellik() {
    }

    /** Android 15 QPR1 / 16 ekran kilitlenince ekran yakalamayi durdurur: "Yeniden baslatmak icin dokun" bildirimi. Dosya: KilitBildirimi.java */
    static final boolean KILITTE_YENIDEN_BASLAT = true;

    /** Acik dosya tanitici birikirse etiket katmanini yeniden kurar (Android 16 emulatorunde gorulen sizintiya onlem). Dosya: FdBekcisi.java */
    static final boolean FD_BEKCISI = true;
}
