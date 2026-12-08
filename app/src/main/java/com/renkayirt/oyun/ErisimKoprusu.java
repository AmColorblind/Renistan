package com.renkayirt.oyun;

/**
 * Erisilebilirlik koprusu: ekran goruntusunu MediaProjection yerine erisilebilirlik servisinden almak icin.
 * Ana uygulama (GitHub surumu) bu sinifin yalniz arayuzunu bilir; saglayiciyi (RenkErisimService) yalniz Play surumu
 * ekler (tools/play/hazirla.py). Boylece GitHub APK'si erisilebilirlik bildirmez ve Play Protect engeline takilmaz.
 *
 * Erisilebilirlik pencere goruntusu (Android 14+, takeScreenshotOfWindow) bizim simge katmanimizi ICERMEZ (emulator
 * testi U7: simge acik/kapali farki %0) ama saniyede en fazla ~3 goruntu verir.
 */
final class ErisimKoprusu {
    private ErisimKoprusu() { }

    /** Karenin ek bilgisi (yalniz erisilebilirlikte; her alan bos olabilir). */
    static final class Extra {
        /** On plandaki uygulamanin paketi (uygulamaya gore mod; uygulama degisince hemen yeniden tarama). */
        String pkg;
        /** Pencere basligi (ayar ekraninda uygulamanin adi olarak gosterilir). */
        String title;
        /** Dugme / kutu sinirlari, yakalama olceginde (x0, y0, x1, y1, ...). Yalniz wantBoxes acikken toplanir. */
        float[] boxes;
        /** Pencere guvenli: uygulama ekran goruntusune izin vermiyor (banka, film uygulamalari). */
        boolean secure;
    }

    /** Kare istegi sonucu (cagri saglayicinin is parcaciginda gelir). */
    interface Sink {
        /** argb: capW x capH, tum ekran (pencere disi siyah); null = alinamadi. clean: bizim simgeler goruntude yok mu.
         *  vx0..vy1: pencerenin goruntudeki yeri (kucuk olcek); disi okunmamali. extra: ek bilgi (null olabilir). */
        void onFrame(int[] argb, boolean clean, int vx0, int vy0, int vx1, int vy1, String why, Extra extra);
    }

    /** Dugme / kutu sinirlari istensin mi (Basit modda acik; dugmeleri sistemden okumak biraz zaman alir). */
    static volatile boolean wantBoxes;

    interface Provider {
        /** Bir kare ister: on plandaki uygulama penceresinin goruntusu, tum ekran olceginde capW x capH. */
        void request(int capW, int capH, int realW, int realH, Sink sink);
    }

    /** Erisilebilirlik servisi bagliyken dolu (Play surumu); yoksa null. */
    static volatile Provider provider;

    /** Bu derlemede erisilebilirlik saglayicisi var mi (Play surumu). */
    static boolean built() {
        try {
            Class.forName("com.renkayirt.oyun.RenkErisimService");
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
