package com.renkayirt.oyun;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Ilk acilis tanitimi (10 Aralik 2026): 5 sayfa, her sayfada kendi cizimimiz (telifsiz) ve kisa yazi. "Atla" ya da son
 * sayfada "Basla" ile kapanir, bir daha kendiliginden acilmaz (ayar "rehber"). Ayarlarin "Hakkinda" kartindan tekrar acilir.
 */
final class Rehber {
    private Rehber() { }

    private static String t(String tr, String en) {
        return Dil.t(tr, en);
    }

    private static final String[][] TITLE = {
            {"RenkAyırt'a hoş geldin", "Welcome to RenkAyırt"},
            {"Nasıl başlarım?", "How do I start?"},
            {"Mod seç", "Choose a mode"},
            {"Araçlar", "Tools"},
            {"Sana göre ayarla", "Make it yours"}};
    private static final String[][] TEXT = {
            {"Ekrandaki renklerin üstüne kısa adlarını yazar: KRM kırmızı, YEŞ yeşil, MAV mavi… Renge değil yazıya bakarsın.",
                    "It writes short names on the colors on your screen: RED, GRN, BLU… You read the text instead of the color."},
            {"1. Diğer uygulamaların üstünde gösterme iznini ver.\n2. Başlat'a bas, sonra oyuna ya da uygulamaya geç.\n"
                    + "Ekranda yuvarlak bir düğme çıkar: dokununca etiketler açılır / kapanır, basılı tutunca ayarlar açılır, "
                    + "sürükleyince yeri değişir.",
                    "1. Allow display over other apps.\n2. Press Start, then switch to your game or app.\n"
                            + "A round button appears: tap it to turn labels on / off, hold it to open the settings, "
                            + "drag it to move it."},
            {"Basit: düz renkli oyunlar, düğmeler.\nKarmaşık: fotoğraf, video, galeri.\nOtomatik: ekrana bakıp kendisi seçer.",
                    "Simple: flat colored games, buttons.\nComplex: photos, video, gallery.\nAutomatic: looks at the screen and picks by itself."},
            {"Nişangâh: küçük bir noktanın rengini söyler.\nKamera: etrafındaki eşyaların renkleri.\n"
                    + "Resim: galeriden seç ya da bir resimde Paylaş → RenkAyırt. Etiketli hali kaydedip gönderebilirsin.",
                    "Crosshair: tells the color of a small spot.\nCamera: the colors of things around you.\n"
                            + "Picture: pick from the gallery or Share → RenkAyırt on a picture. You can save and send the labeled picture."},
            {"Karıştırdığım renkler: yalnız sana karışan renklere etiket.\nDesen ve renge özel alan çizgileri: rengin "
                    + "ailesini şekilden tanı.\nBu tanıtım ayarların \"Hakkında\" kartından yeniden açılır.",
                    "Colors I mix up: labels only for the colors you mix up.\nPatterns and a line per color: know the color "
                            + "family by its shape.\nYou can open this introduction again from the \"About\" card in the settings."}};

    static void show(final Activity a, final SharedPreferences prefs) {
        final Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        final float dp = a.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(MainActivity.PAGE_BG);
        int pad = Math.round(22 * dp);
        box.setPadding(pad, pad, pad, pad);
        final Pic pic = new Pic(a);
        box.addView(pic, new LinearLayout.LayoutParams(-1, 0, 1f));
        final TextView title = new TextView(a);
        title.setTextColor(MainActivity.ACCENT);
        title.setTextSize(26);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, Math.round(12 * dp), 0, Math.round(8 * dp));
        box.addView(title);
        final TextView text = new TextView(a);
        text.setTextColor(0xFFFFFFFF);
        text.setTextSize(17);
        text.setLineSpacing(0f, 1.2f);
        box.addView(text);
        final TextView dots = new TextView(a);
        dots.setTextColor(0xFFB0B0B0);
        dots.setTextSize(18);
        dots.setGravity(Gravity.CENTER);
        dots.setPadding(0, Math.round(14 * dp), 0, Math.round(10 * dp));
        box.addView(dots);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final Button skip = btn(a, t("Atla", "Skip"), false, dp);
        final Button back = btn(a, t("Geri", "Back"), false, dp);
        final Button next = btn(a, t("İleri", "Next"), true, dp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.leftMargin = lp.rightMargin = Math.round(4 * dp);
        row.addView(skip, lp);
        row.addView(back, new LinearLayout.LayoutParams(lp));
        row.addView(next, new LinearLayout.LayoutParams(lp));
        box.addView(row);
        final int[] page = {0};
        final Runnable render = new Runnable() {
            @Override
            public void run() {
                int p = page[0];
                int L = Dil.en ? 1 : 0;
                title.setText(TITLE[p][L]);
                text.setText(TEXT[p][L]);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < TITLE.length; i++) sb.append(i == p ? "●" : "○").append(i < TITLE.length - 1 ? "  " : "");
                dots.setText(sb);
                back.setVisibility(p == 0 ? View.INVISIBLE : View.VISIBLE);
                next.setText(p == TITLE.length - 1 ? t("Başla", "Start") : t("İleri", "Next"));
                pic.page = p;
                pic.invalidate();
            }
        };
        final Runnable close = new Runnable() {
            @Override
            public void run() {
                prefs.edit().putBoolean("rehber", true).apply();
                d.dismiss();
            }
        };
        skip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                close.run();
            }
        });
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (page[0] > 0) page[0]--;
                render.run();
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (page[0] >= TITLE.length - 1) {
                    close.run();
                    return;
                }
                page[0]++;
                render.run();
            }
        });
        d.setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
            @Override
            public void onCancel(android.content.DialogInterface di) {
                prefs.edit().putBoolean("rehber", true).apply(); // geri tusu = atla
            }
        });
        render.run();
        d.setContentView(box);
        MainActivity.fitSystemBars(box);
        d.show();
    }

    private static Button btn(Context c, String s, boolean primary, float dp) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(16);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(14 * dp);
        g.setColor(primary ? MainActivity.ACCENT : 0xFF3A3F47);
        b.setBackground(g);
        b.setTextColor(primary ? 0xFF000000 : 0xFFFFFFFF);
        b.setMinHeight(Math.round(50 * dp));
        b.setStateListAnimator(null);
        return b;
    }

    /** Sayfanin cizimi (kendi cizimimiz). */
    static final class Pic extends View {
        int page;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF r = new RectF();
        private final float d;

        Pic(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
        }

        private void tile(Canvas c, float cx, float cy, float s, int cls, int style) {
            r.set(cx - s, cy - s, cx + s, cy + s);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000 | SymbolPainter.REP_COLORS[cls]);
            c.drawRoundRect(r, s * 0.25f, s * 0.25f, p);
            if (style >= 0) SymbolPainter.draw(c, cls, style, cx, cy, s * 0.55f, sp, false);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f, u = Math.min(w, h) / 8f;
            int saveA = SymbolPainter.alpha;
            SymbolPainter.alpha = 255;
            switch (page) {
                case 0: // uc karo, uzerinde kisaltmalar
                    tile(c, cx - 2.3f * u, cy, u, 5, SymbolPainter.STYLE_CODE);
                    tile(c, cx, cy, u, 11, SymbolPainter.STYLE_CODE);
                    tile(c, cx + 2.3f * u, cy, u, 8, SymbolPainter.STYLE_CODE);
                    break;
                case 1: { // telefon + yuzen ON dugmesi
                    r.set(cx - 2f * u, cy - 3.4f * u, cx + 2f * u, cy + 3.4f * u);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(0.18f * u);
                    p.setColor(0xFFB0B0B0);
                    c.drawRoundRect(r, 0.5f * u, 0.5f * u, p);
                    tile(c, cx - 0.8f * u, cy - 1.4f * u, 0.6f * u, 3, SymbolPainter.STYLE_CODE);
                    tile(c, cx + 0.8f * u, cy - 1.4f * u, 0.6f * u, 7, SymbolPainter.STYLE_CODE);
                    tile(c, cx - 0.8f * u, cy + 0.2f * u, 0.6f * u, 9, SymbolPainter.STYLE_CODE);
                    tile(c, cx + 0.8f * u, cy + 0.2f * u, 0.6f * u, 12, SymbolPainter.STYLE_CODE);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFF000000);
                    c.drawCircle(cx + 1.1f * u, cy + 2.3f * u, 0.62f * u, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(0xFFFFFFFF);
                    p.setStrokeWidth(0.1f * u);
                    c.drawCircle(cx + 1.1f * u, cy + 2.3f * u, 0.62f * u, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(0.5f * u);
                    p.setFakeBoldText(true);
                    c.drawText("ON", cx + 1.1f * u, cy + 2.47f * u, p);
                    p.setFakeBoldText(false);
                    break;
                }
                case 2: { // Basit (duz karolar) ve Karmasik (ic ice alanlar)
                    tile(c, cx - 2.6f * u, cy - 0.9f * u, 0.8f * u, 2, SymbolPainter.STYLE_CODE);
                    tile(c, cx - 1.0f * u, cy - 0.9f * u, 0.8f * u, 13, SymbolPainter.STYLE_CODE);
                    tile(c, cx - 1.8f * u, cy + 0.8f * u, 0.8f * u, 6, SymbolPainter.STYLE_CODE);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFF000000 | SymbolPainter.REP_COLORS[9]);
                    r.set(cx + 0.4f * u, cy - 1.8f * u, cx + 3.2f * u, cy + 1.8f * u);
                    c.drawRoundRect(r, 0.3f * u, 0.3f * u, p);
                    p.setColor(0xFF000000 | SymbolPainter.REP_COLORS[11]);
                    c.drawOval(cx + 0.6f * u, cy + 0.0f * u, cx + 3.0f * u, cy + 1.7f * u, p);
                    p.setColor(0xFF000000 | SymbolPainter.REP_COLORS[2]);
                    c.drawCircle(cx + 2.3f * u, cy - 0.9f * u, 0.5f * u, p);
                    SymbolPainter.draw(c, 11, SymbolPainter.STYLE_CODE, cx + 1.8f * u, cy + 0.9f * u, 0.45f * u, sp, false);
                    SymbolPainter.draw(c, 9, SymbolPainter.STYLE_CODE, cx + 1.2f * u, cy - 1.1f * u, 0.4f * u, sp, false);
                    break;
                }
                case 3: { // nisangah halkasi + kamera + resim cercevesi
                    p.setStyle(Paint.Style.STROKE);
                    for (int pass = 0; pass < 2; pass++) {
                        p.setColor(pass == 0 ? 0xFF000000 : 0xFFFFFFFF);
                        p.setStrokeWidth(pass == 0 ? 0.25f * u : 0.1f * u);
                        float x = cx - 2.6f * u;
                        c.drawCircle(x, cy, 0.7f * u, p);
                        c.drawLine(x - 1.2f * u, cy, x - 0.35f * u, cy, p);
                        c.drawLine(x + 0.35f * u, cy, x + 1.2f * u, cy, p);
                        c.drawLine(x, cy - 1.2f * u, x, cy - 0.35f * u, p);
                        c.drawLine(x, cy + 0.35f * u, x, cy + 1.2f * u, p);
                    }
                    p.setColor(0xFFDDDDDD);
                    p.setStrokeWidth(0.14f * u);
                    r.set(cx - 0.9f * u, cy - 0.6f * u, cx + 0.9f * u, cy + 0.8f * u);
                    c.drawRoundRect(r, 0.25f * u, 0.25f * u, p);
                    c.drawCircle(cx, cy + 0.1f * u, 0.42f * u, p);
                    r.set(cx - 0.4f * u, cy - 0.85f * u, cx + 0.3f * u, cy - 0.6f * u);
                    c.drawRect(r, p);
                    r.set(cx + 1.6f * u, cy - 0.8f * u, cx + 3.4f * u, cy + 0.8f * u);
                    c.drawRect(r, p);
                    path.reset();
                    path.moveTo(cx + 1.75f * u, cy + 0.65f * u);
                    path.lineTo(cx + 2.35f * u, cy - 0.1f * u);
                    path.lineTo(cx + 2.7f * u, cy + 0.3f * u);
                    path.lineTo(cx + 2.95f * u, cy + 0.05f * u);
                    path.lineTo(cx + 3.25f * u, cy + 0.65f * u);
                    c.drawPath(path, p);
                    break;
                }
                default: { // desen ve renge ozgu cizgi ornekleri
                    float s = 0.9f * u;
                    int[] cls = {5, 11, 8};
                    for (int i = 0; i < 3; i++) {
                        float x = cx + (i - 1) * 2.3f * u, y = cy - 1.0f * u;
                        tile(c, x, y, s, cls[i], -1);
                        path.reset();
                        path.addRoundRect(new RectF(x - s, y - s, x + s, y + s), s * 0.25f, s * 0.25f, Path.Direction.CW);
                        Desen.fill(c, path, cls[i], d, sp);
                        path.reset();
                        path.moveTo(x - s, cy + 1.4f * u);
                        path.lineTo(x + s, cy + 1.4f * u);
                        RenkCizgisi.draw(c, path, cls[i], d, sp);
                    }
                    break;
                }
            }
            SymbolPainter.alpha = saveA;
        }
    }
}
