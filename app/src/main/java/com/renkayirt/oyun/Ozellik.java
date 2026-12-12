package com.renkayirt.oyun;

/**
 * Yeni ozelliklerin ac/kapa anahtarlari (12 Aralik 2026). Hasan: "istenmeyen bir seyi cikarmak kolay olacak sekilde yap".
 * Bir ozelligi kapatmak icin degerini false yap ve yeniden derle; tamamen silmek icin docs/OZELLIKLER.md'deki
 * dosya listesine bak (her ozellik kendi dosyasinda, ana koda yalniz bir "if (Ozellik.X)" satiri ile baglanir).
 */
final class Ozellik {
    private Ozellik() {
    }

    /** Ayarlar -> Hakkinda -> "Sorun bildir": tarayicida GitHub'da hazir doldurulmus bildirim sayfasi. Dosya: SorunBildir.java */
    static final boolean SORUN_BILDIR = true;
}
