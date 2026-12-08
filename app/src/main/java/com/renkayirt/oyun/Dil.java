package com.renkayirt.oyun;

import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Uygulama dili: Turkce ya da Ingilizce. Ayar "dil": 0 = telefonun diline gore (Turkce telefon -> Turkce, digerleri ->
 * Ingilizce), 1 = Turkce, 2 = English. Metinler kodda iki dilde yazilir: Dil.t("turkce", "english").
 * Test kaydi ve log satirlari her zaman Turkce kodlarla yazilir (cozumleme araclari onlari okur).
 */
final class Dil {
    static final int AUTO = 0, TR = 1, EN = 2;

    /** Ingilizce mi gosterilecek (her is parcacigindan okunur). */
    static volatile boolean en = !phoneIsTurkish();

    private Dil() { }

    static boolean phoneIsTurkish() {
        return "tr".equalsIgnoreCase(Locale.getDefault().getLanguage());
    }

    /** Ayardan dili yeniden okur (ucuz: SharedPreferences bellekte). */
    static void load(SharedPreferences p) {
        int d = p == null ? AUTO : p.getInt("dil", AUTO);
        en = d == EN || (d != TR && !phoneIsTurkish());
    }

    static String t(String tr, String english) {
        return en ? english : tr;
    }
}
