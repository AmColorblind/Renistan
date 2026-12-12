package com.renkayirt.oyun;

import android.content.SharedPreferences;

/**
 * Uygulamaya gore kapali (12 Aralik 2026): ayar ekranindaki "Bu uygulama" kartinda "Kapali" secilen uygulama on
 * plandayken etiket konmaz ve tarama yapilmaz (pil harcanmaz). Baska uygulamaya gecince her sey eskisi gibi calisir.
 * Yalniz erisilebilirlik ile (Play surumu): ekran yakalamada uygulama hangi uygulamada oldugunu bilmez.
 *
 * Ayar AYRI bir anahtarda durur: "kapali@paket" = true. "mod@paket" (0 Basit, 1 Karmasik, 2 Otomatik) hic degismez;
 * boylece ozellik kaldirilirsa ya da eski bir surum kurulursa uygulama o uygulamada onceki moduyla calisir (mod@ icine
 * 3 yazilsaydi eski kod onu Basit sayardi, ayar ekrani da Otomatik gosterirdi).
 *
 * Kapaliyken servis erisilebilirlikten yalniz on plandaki uygulamanin adini ister (ekran goruntusu alinmaz,
 * RenkErisimService yalnizPaket'e bakar); uygulama degisince hemen normal taramaya doner. Nisangah acikken kapali
 * uygulamada da calisir (kullanici kendisi acti).
 * Kapatmak: Ozellik.UYGULAMAYA_GORE_KAPALI = false.
 */
final class UygulamaKapali {
    /** Ayar anahtarinin basi: "kapali@" + paket. */
    static final String ON = "kapali@";
    /** Kapali uygulamada iki istek arasi en az (ms): yalniz uygulamanin adi sorulur, ucuz. */
    static final long BEKLE_MS = 500;

    /** Erisilebilirlik saglayicisina (RenkErisimService): yalniz paket adi yeter, ekran goruntusu alma. */
    static volatile boolean yalnizPaket;

    // yalniz servisin bg is parcacigi yazar; ayar ekrani acilirken (ui) okunur
    private volatile boolean simdi;

    /** Bu uygulama "Kapali" mi (ozellik derlemede kapaliysa hep false). */
    static boolean kapali(SharedPreferences p, String pkg) {
        return Ozellik.UYGULAMAYA_GORE_KAPALI && p != null && pkg != null && p.getBoolean(ON + pkg, false);
    }

    /** Ayar ekrani: "Kapali" secildi (true) ya da baska bir secenek secildi (false: anahtar silinir). */
    static void ayarla(SharedPreferences p, String pkg, boolean kapali) {
        if (p == null || pkg == null) return;
        if (kapali) p.edit().putBoolean(ON + pkg, true).apply();
        else p.edit().remove(ON + pkg).apply();
    }

    /** "Bu uygulama" kartindaki secenek. */
    static String secenek() {
        return Dil.t("Kapalı (bu uygulamada etiket yok)", "Off (no labels in this app)");
    }

    /** Secenegin altindaki not. */
    static String not() {
        return Dil.t("Kapalı: bu uygulamaya dönünce etiket konmaz, pil harcanmaz. Başka uygulamaya geçince etiketler "
                        + "yine gelir. Nişangâh burada da çalışır.",
                "Off: when you go back to this app there are no labels and no battery use. In other apps the labels "
                        + "come back. The crosshair still works here.");
    }

    /**
     * Servis (bg, her erisilebilirlik isteginden once): on plandaki uygulamaya gore durumu gunceller.
     * Donus: 1 = simdi kapandi (etiketleri sil), -1 = simdi acildi (ekran oturunca yeniden tara), 0 = degismedi.
     * nisan: nisangah acik (kapali uygulamada da calissin, tam kare gerekir).
     */
    int guncelle(SharedPreferences p, String pkg, boolean nisan) {
        boolean k = !nisan && kapali(p, pkg);
        yalnizPaket = k;
        if (k == simdi) return 0;
        simdi = k;
        return k ? 1 : -1;
    }

    /** Su an on plandaki uygulama kapali mi. */
    boolean simdi() {
        return simdi;
    }

    /** Servis durdu: saglayici yeniden tam kare versin. */
    void bitir() {
        simdi = false;
        yalnizPaket = false;
    }
}
