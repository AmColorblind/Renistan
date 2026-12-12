package com.renkayirt.oyun;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;

import java.util.Locale;

/**
 * Rengi sesli soyle (12 Aralik 2026): kullanici tek bir rengi sordugunda (kamera ve resim modunda noktaya dokununca,
 * nisangahta parmagini kaldirinca) rengin adi telefonun kendi konusma motoruyla (TextToSpeech) okunur. Izin gerekmez,
 * internet gerekmez; motor yoksa ya da Turkce ses yuklu degilse sessizce gecilir (yoksa motorun kendi dili), cokmez.
 * Ayni ad 1.5 saniyede bir kereden sik soylenmez. Motor ilk soyleyiste acilir, kapat() ile birakilir.
 * Ayar: "sesli" (varsayilan acik), Araclar kartinda "Rengi sesli soyle".
 * Android 11+ motoru gorebilmek icin AndroidManifest.xml'de <queries> TTS_SERVICE satiri gerekir.
 * Kapatmak: Ozellik.SESLI_SOYLE = false.
 */
final class Seslendir {
    /** SharedPreferences "ayar" anahtari (acik / kapali). */
    static final String AYAR = "sesli";
    /** Ayni metin bu sureden once tekrar soylenmez (ms). */
    static final long AYNI_MS = 1500;
    /** Nisangah: parmak kalkinca yeni okuma bu sure icinde gelmezse son okunan renk soylenir (ms). */
    static final long GEC_MS = 700;

    private final Context ctx;
    private final Handler ana = new Handler(Looper.getMainLooper());
    // asagidakiler yalniz ana is parcacigindan kullanilir
    private TextToSpeech tts;
    private boolean hazir;      // motor acildi
    private boolean bozuk;      // motor yok / acilamadi: bu nesne artik denemez
    private boolean kapandi;    // kapat() cagrildi
    private String bekleyen;    // motor hazir olmadan istenen metin
    private int dilIcin = -1;   // motora verilen dil: 0 Turkce, 1 Ingilizce
    private String son;
    private long sonAt;
    // nisangah (her is parcacigindan)
    private volatile int sonSinif;
    private volatile boolean parmakBekliyor;

    Seslendir(Context c) {
        Context app = c.getApplicationContext();
        ctx = app != null ? app : c;
    }

    /** Ayar ekranindaki kutunun altindaki not. */
    static String aciklama() {
        return Dil.t("Kamera, resim ve nişangâhta dokunduğun yerin rengini telefon sesli söyler. "
                        + "Ses gelmezse telefonun sesini aç.",
                "In camera, picture and crosshair, the phone says the color where you tap. "
                        + "If you hear nothing, turn up the phone's volume.");
    }

    /** Ayar acik mi (ozellik derlemede kapaliysa hep false). */
    static boolean acik(Context c) {
        if (!Ozellik.SESLI_SOYLE || c == null) return false;
        try {
            return c.getSharedPreferences("ayar", Context.MODE_PRIVATE).getBoolean(AYAR, true);
        } catch (Exception e) {
            return false;
        }
    }

    /** Soylenecek ad: "Somon (açık kırmızı)" -> "Somon, açık kırmızı" (parantez okunmaz, aciklama yardimci olur). */
    static String okunus(String ad) {
        if (ad == null) return "";
        int p = ad.indexOf(" (");
        if (p > 0 && ad.endsWith(")")) return ad.substring(0, p) + ", " + ad.substring(p + 2, ad.length() - 1);
        return ad;
    }

    /** Renk sinifinin (1..30) adini soyler; 0 ya da gecersiz: hicbir sey. */
    void renk(int cls) {
        if (cls <= 0 || cls >= SymbolPainter.NAMES.length) return;
        metin(okunus(SymbolPainter.name(cls)));
    }

    /** Kamera / resim: noktanin cevresindeki rengi soyler. isik: isik okuma (lambanin rengi, kamera). */
    void nokta(int[] p, int w, int h, float fx, float fy, boolean isik) {
        if (!Ozellik.SESLI_SOYLE || p == null) return;
        if (isik) {
            String s = KareEtiket.lightName(KareEtiket.lightHue(p, w, h, fx, fy));
            // "KIRMIZI ışık" -> "kırmızı ışık": buyuk harfli kelimeyi bazi motorlar harf harf okur
            metin(s.toLowerCase(Dil.en ? Locale.US : new Locale("tr", "TR")));
        } else {
            renk(KareEtiket.probeClass(p, w, h, fx, fy));
        }
    }

    /** Nisangah: yeni okuma geldi (her is parcacigindan). Parmak yeni kalktiysa bu renk soylenir. */
    void okundu(int cls) {
        sonSinif = cls;
        if (parmakBekliyor && cls > 0) {
            parmakBekliyor = false;
            ana.removeCallbacks(yedek);
            renk(cls);
        }
    }

    /** Nisangah: parmak kalkti (ui). Yeni okuma gelince, en gec GEC_MS sonra son okunan renk soylenir. */
    void parmakKalkti() {
        if (!Ozellik.SESLI_SOYLE) return;
        parmakBekliyor = true;
        ana.removeCallbacks(yedek);
        ana.postDelayed(yedek, GEC_MS);
    }

    private final Runnable yedek = new Runnable() {
        @Override
        public void run() {
            if (!parmakBekliyor) return;
            parmakBekliyor = false;
            renk(sonSinif);
        }
    };

    /** Metni soyler (her is parcacigindan cagrilabilir; is ana is parcaciginda yapilir). */
    void metin(final String s) {
        if (!Ozellik.SESLI_SOYLE || s == null || s.isEmpty()) return;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            ana.post(new Runnable() {
                @Override
                public void run() {
                    metin(s);
                }
            });
            return;
        }
        if (kapandi || bozuk || !acik(ctx)) return;
        long now = SystemClock.uptimeMillis();
        if (s.equals(son) && now - sonAt < AYNI_MS) return;
        son = s;
        sonAt = now;
        if (tts == null) {
            bekleyen = s;
            baslat();
            return;
        }
        if (!hazir) {
            bekleyen = s;
            return;
        }
        soyle(s);
    }

    /** Motoru acar (ui). Sonuc onInit ile gelir; ana is parcacigina aktarilir. */
    private void baslat() {
        try {
            tts = new TextToSpeech(ctx, new TextToSpeech.OnInitListener() {
                @Override
                public void onInit(final int status) {
                    ana.post(new Runnable() {
                        @Override
                        public void run() {
                            hazirOldu(status == TextToSpeech.SUCCESS);
                        }
                    });
                }
            });
        } catch (Throwable t) {
            tts = null;
            bozuk = true;
        }
    }

    private void hazirOldu(boolean ok) {
        if (kapandi) return;
        if (!ok || tts == null) {
            bozuk = true; // telefonda konusma motoru yok ya da acilmadi: sessiz kal
            bekleyen = null;
            motoruKapat();
            return;
        }
        hazir = true;
        String s = bekleyen;
        bekleyen = null;
        if (s != null) soyle(s);
    }

    /** Dili (gerekirse) ayarlar ve soyler (ui). Dil yoksa motorun kendi dili kalir. */
    private void soyle(String s) {
        try {
            int en = Dil.en ? 1 : 0;
            if (en != dilIcin) {
                dilIcin = en;
                Locale loc = en == 1 ? Locale.US : new Locale("tr", "TR");
                if (tts.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE) tts.setLanguage(loc);
            }
            tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "renk");
        } catch (Throwable t) {
            // ses yalniz yardimci: hata uygulamayi durdurmasin
        }
    }

    /** Motoru birakir (onDestroy / pencere kapaninca). Sonra bu nesne bir sey soylemez. */
    void kapat() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            ana.post(new Runnable() {
                @Override
                public void run() {
                    kapat();
                }
            });
            return;
        }
        kapandi = true;
        parmakBekliyor = false;
        bekleyen = null;
        ana.removeCallbacksAndMessages(null);
        motoruKapat();
    }

    private void motoruKapat() {
        TextToSpeech t = tts;
        tts = null;
        hazir = false;
        if (t == null) return;
        try {
            t.stop();
        } catch (Throwable e) {
            // yoksay
        }
        try {
            t.shutdown();
        } catch (Throwable e) {
            // yoksay
        }
    }
}
