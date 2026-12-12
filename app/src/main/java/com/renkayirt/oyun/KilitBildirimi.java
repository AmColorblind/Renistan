package com.renkayirt.oyun;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/**
 * Ekran kilitlenince yeniden baslat (12 Aralik 2026). Android 15 QPR1 ve Android 16 ekran kilitlenince ekran yakalamayi
 * (MediaProjection) kendisi durdurur; servis kapanir, yuzen dugme kaybolur, kullanici neden etiket gelmedigini anlamaz
 * (Hasan'in telefonu Android 16). Sistem durdurunca (biz kapatmadan) sessiz bir bildirim birakilir: "Yeniden baslatmak
 * icin dokun". Dokununca ayar ekrani acilir ve ekran yakalama izni hemen sorulur (kullanici yalniz "Simdi baslat" der).
 * Arka plandan etkinlik acmak Android 10+ yasak oldugu icin bildirim tek yol. Kapatmak: Ozellik.KILITTE_YENIDEN_BASLAT.
 */
final class KilitBildirimi {
    static final String EXTRA = "yeniden_baslat";
    private static final String KANAL = "renkayirt_durdu";
    private static final int NO = 7;

    private KilitBildirimi() {
    }

    /** Sistem ekran yakalamayi durdurdu (servisten, herhangi bir is parcacigindan). */
    static void goster(Context c) {
        if (!Ozellik.KILITTE_YENIDEN_BASLAT) return;
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            nm.createNotificationChannel(new NotificationChannel(KANAL,
                    Dil.t("RenkAyırt durdu", "RenkAyirt stopped"), NotificationManager.IMPORTANCE_LOW));
            Intent i = new Intent(c, MainActivity.class);
            i.putExtra(EXTRA, true);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(c, NO, i,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = new Notification.Builder(c, KANAL)
                    .setContentTitle(Dil.t("RenkAyırt durdu", "RenkAyirt stopped"))
                    .setContentText(Dil.t("Ekran yakalama durdu (telefon kilitlendi ya da başka bir kayıt başladı). Yeniden başlatmak için dokun.",
                            "Screen capture stopped (the phone locked or another recording started). Tap to start again."))
                    .setStyle(new Notification.BigTextStyle().bigText(Dil.t(
                            "Ekran yakalama durdu (telefon kilitlendi ya da başka bir kayıt başladı). Yeniden başlatmak için dokun.",
                            "Screen capture stopped (the phone locked or another recording started). Tap to start again.")))
                    .setSmallIcon(android.R.drawable.ic_menu_view)
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build();
            nm.notify(NO, n);
        } catch (Exception e) {
            // bildirim izni yok ya da sistem reddetti: sessizce gec
        }
    }

    /** Servis yeniden basladi ya da kullanici bildirime dokundu: bildirimi kaldir. */
    static void kaldir(Context c) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NO);
        } catch (Exception e) {
            // yoksay
        }
    }
}
