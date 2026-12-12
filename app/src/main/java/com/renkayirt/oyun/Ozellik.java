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

    /** Rengi sesli soyle: kamera, resim ve nisangahta dokunulan yerin renk adi telefonun konusma motoruyla okunur
     *  (Araclar kartinda "Rengi sesli soyle" kutusu). Dosya: Seslendir.java */
    static final boolean SESLI_SOYLE = true;

    /** "Karistirdigim renkler" penceresinde "Hazir secim" dugmesi: Kirmizi-yesil ya da Mavi-sari (ColorGroups.BLUE_YELLOW).
     *  false: ucuncu dugme eskisi gibi dogrudan "Kirmizi-yesil". Dosya: HazirSecim.java */
    static final boolean MAVI_SARI_HAZIR = true;

    /** "Bu uygulama" kartinda "Kapali" secenegi: o uygulama on plandayken etiket yok, tarama yok; baska uygulamada her sey
     *  eskisi gibi. Yalniz erisilebilirlik ile (Play surumu). Dosya: UygulamaKapali.java */
    static final boolean UYGULAMAYA_GORE_KAPALI = true;

    /** Android 15 QPR1 / 16 ekran kilitlenince ekran yakalamayi durdurur: "Yeniden baslatmak icin dokun" bildirimi. Dosya: KilitBildirimi.java */
    static final boolean KILITTE_YENIDEN_BASLAT = true;


    /** Normal (erisimsiz) surumde de "Desen" secilebilir; yalniz Kamera ve Resim modunda cizilir (12 Aralik, Hasan). */
    static final boolean DESEN_NORMAL_SURUMDE = true;

    /** Karistirdigim renkler penceresinde hazir secim dugmesi (Kirmizi-yesil, Mavi-sari). 12 Aralik Hasan: "aile olarak
     *  hazir yapma, tum renklerin yaninda kutu olsun, insanlar kendileri secsin" -> KAPALI. Kod duruyor (HazirSecim.java). */
    static final boolean HAZIR_SECIM = false;
}
