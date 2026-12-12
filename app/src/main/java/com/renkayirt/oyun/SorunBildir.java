package com.renkayirt.oyun;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

import java.net.URLEncoder;

/**
 * "Sorun bildir" (12 Aralik 2026, Hasan'in secimi): tarayicida GitHub'da yeni bildirim sayfasini, baslik ve
 * sablonla doldurulmus olarak acar. Uygulamanin internet izni yok ve olmayacak: gonderen tarayici, gonderme karari
 * kullanicinin. Sayfada yazilan her sey herkese acik gorunur; kullanici gondermeden once degistirebilir.
 * Kapatmak: Ozellik.SORUN_BILDIR = false.
 */
final class SorunBildir {
    static final String ADRES = "https://github.com/AmColorblind/Renistan/issues/new";

    private SorunBildir() {
    }

    static String govde(String surum, String paket) {
        String telefon = (Build.MANUFACTURER + " " + Build.MODEL).trim();
        return Dil.t("**Ne oldu?**\n\n\n**Ne olmasını bekliyordun?**\n\n\n**Hangi uygulamada / oyunda? Hangi mod (Basit / Karmaşık / Kamera / Resim)?**\n\n\n",
                "**What happened?**\n\n\n**What did you expect?**\n\n\n**In which app / game? Which mode (Simple / Complex / Camera / Picture)?**\n\n\n")
                + "---\n"
                + "RenkAyırt: " + surum + " (" + paket + ")\n"
                + "Android: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                + Dil.t("Telefon: ", "Phone: ") + telefon + "\n";
    }

    static String adres(String surum, String paket) {
        try {
            return ADRES + "?title=" + URLEncoder.encode(Dil.t("Sorun: ", "Problem: "), "UTF-8")
                    + "&body=" + URLEncoder.encode(govde(surum, paket), "UTF-8");
        } catch (Exception e) {
            return ADRES;
        }
    }

    static void ac(Activity a, String surum) {
        String url = adres(surum, a.getPackageName());
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addCategory(Intent.CATEGORY_BROWSABLE);
            a.startActivity(i);
        } catch (ActivityNotFoundException | SecurityException e) {
            // Tarayici yoksa (bazi cocuk / kurumsal telefonlar): adresi panoya koy, kullaniciya soyle
            try {
                ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("RenkAyirt", ADRES));
            } catch (Exception ignored) {
            }
            Toast.makeText(a, Dil.t("Tarayıcı bulunamadı. Adres panoya kopyalandı: ", "No browser found. Address copied: ")
                    + ADRES, Toast.LENGTH_LONG).show();
        }
    }
}
