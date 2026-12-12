package com.renkayirt.oyun;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Izinleri verir, servisi baslatir, simge ayarlarini gosterir. Metinler iki dilde (Dil.t): telefon diline gore ya da
 * ayardaki "Dil / Language" secimiyle. Test araclari (olcum yazisi, sabit etiket denemesi, test kaydi) gizli
 * "Gelistirici" bolumunde: surum satirina 5 kez dokununca acilir / kapanir (ayar "gelistirici").
 */
public class MainActivity extends Activity {

    private static final int REQ_CAPTURE = 1;
    private String kurulanSonUyg; // "Bu uygulama" karti hangi uygulama icin kuruldu (onResume'da degistiyse yeniden kur)
    private static final int REQ_NOTIF = 2;
    private SharedPreferences prefs;
    private TextView status;
    private CheckBox saveBox;
    private LegendView legend;
    private View lines;
    private int verTaps;
    private long verTapAt;

    private static String t(String tr, String en) {
        return Dil.t(tr, en);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** Derleme tarihi ve commit kodu (app/build.gradle'dan gelir). Hangi APK'nin kurulu oldugunu gostermek icin. */
    @SuppressWarnings("deprecation")
    private String versionText() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "-" : v;
        } catch (Exception e) {
            return "-";
        }
    }

    /** Ayar degisince simge listesi yeniden cizilir (tarama yapmaz, sadece cizim). */
    private void refreshViews() {
        SymbolPainter.load(prefs, null);
        if (legend != null) legend.invalidate();
        if (lines != null) lines.invalidate();
    }

    private TextView label(LinearLayout parent, String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(0xFFFFFFFF);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setPadding(0, dp(10), 0, dp(4));
        parent.addView(t);
        return t;
    }

    /** Secim yapilinca haber verir (sira: 0'dan baslar). */
    private interface Pick {
        void picked(int index);
    }

    /** Tek secimli liste: kayitli deger SharedPreferences'ta key ile durur, dugme kimlikleri base + sira. */
    private void addRadios(LinearLayout parent, String[] names, String key, int base, int def) {
        addRadios(parent, names, key, base, def, null);
    }

    private void addRadios(LinearLayout parent, String[] names, final String key, final int base, int def, final Pick pick) {
        RadioGroup g = new RadioGroup(this);
        int cur = prefs.getInt(key, def);
        for (int i = 0; i < names.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(names[i]);
            rb.setTextColor(0xFFFFFFFF);
            rb.setId(base + i);
            g.addView(rb);
            if (i == cur) rb.setChecked(true);
        }
        g.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int id) {
                prefs.edit().putInt(key, id - base).apply();
                refreshViews();
                if (pick != null) pick.picked(id - base);
            }
        });
        parent.addView(g);
    }

    /** Ayar kutusu (acik/kapali), degisince hemen kaydedilir. */
    private CheckBox checkBox(LinearLayout parent, String text, final String key, boolean def) {
        CheckBox b = new CheckBox(this);
        b.setText(text);
        b.setTextColor(0xFFFFFFFF);
        b.setChecked(prefs.getBoolean(key, def));
        b.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton cb, boolean on) {
                prefs.edit().putBoolean(key, on).apply();
            }
        });
        parent.addView(b);
        return b;
    }

    /** Gri aciklama: varsayilan olarak tek satir; "daha fazla"ya dokununca tamami acilir, "daha az" ile kapanir. */
    private final class Info {
        final TextView view;
        private String shortText;
        private String longText;
        private boolean open;

        Info(LinearLayout parent, String shortText, String longText) {
            view = new TextView(MainActivity.this);
            view.setTextSize(13);
            view.setTextColor(0xFFB0B0B0);
            view.setPadding(0, dp(2), 0, dp(8));
            view.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    open = !open;
                    render();
                }
            });
            parent.addView(view);
            set(shortText, longText);
        }

        /** Metni degistirir (ornegin mod degisince); acik/kapali durumu korunur. */
        void set(String shortText, String longText) {
            this.shortText = shortText;
            this.longText = longText;
            render();
        }

        private void render() {
            SpannableStringBuilder b = new SpannableStringBuilder(open ? longText : shortText);
            int from = b.length();
            b.append(open ? t("  daha az", "  less") : t("  daha fazla", "  more"));
            b.setSpan(new ForegroundColorSpan(0xFF8AB4F8), from, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            view.setText(b);
        }
    }

    // Mod aciklamalari: kisa (tek satir) ve uzun ("daha fazla")
    private static String basitShort() {
        return t("Net, düz renkler: bulmaca, düğme, sade ekran.", "Clear, flat colors: puzzles, buttons, simple screens.");
    }

    private static String basitLong() {
        return t("Basit: ekrandaki düz renkli kutu, düğme ve şekillerin üstüne simge koyar. "
                        + "Hızı sabittir (saniyede yaklaşık 6 tarama). Ekran değişmiyorsa taramayı atlar.",
                "Simple: puts a label on flat colored boxes, buttons and shapes. "
                        + "Fixed speed (about 6 scans per second). If the screen does not change, the scan is skipped.");
    }

    private static String karmasikShort() {
        return t("İç içe renkler: fotoğraf, video, galeri.", "Mixed colors: photos, video, gallery.");
    }

    private static String karmasikLong() {
        return t("Karmaşık: büyük renk alanlarının ortasına simge koyar (beyaz, gri ve siyah dahil). "
                        + "Gölgeli koyu bölgeler kendi adını almaz, yanındaki ana renge katılır "
                        + "(ör. kırmızı topun koyu kenarı da Kırmızı olur). "
                        + "Ekranın 2/3'ünden fazlasını tek renk kaplarsa o renk sağ üst köşedeki kutuda gösterilir. "
                        + "Çok hızlı kayan görüntüde simgeler geç gelebilir ya da bir süre eski yerde kalabilir.",
                "Complex: puts a label in the middle of large color areas (white, gray and black included). "
                        + "Shaded dark parts do not get their own name; they join the main color next to them "
                        + "(e.g. the dark edge of a red ball is also Red). "
                        + "If one color covers more than 2/3 of the screen, it is shown in the box at the top right. "
                        + "With very fast moving images, labels may come late or stay in the old place for a moment.");
    }

    private static String otoShort() {
        return t("Ekrana bakıp Basit ya da Karmaşık'ı kendisi seçer.", "Picks Simple or Complex by itself by looking at the screen.");
    }

    private static String otoLong() {
        return t("Otomatik: ekranın ne kadarının düz renk olduğuna bakar. Düz renkli ekranda (bulmaca, düğmeler) Basit, "
                        + "fotoğraf ve videoda Karmaşık çalışır. Karar birkaç taramada bir değişir, ekran değişmedikçe oynamaz. "
                        + "Aşağıdaki yoğunluk ve hız ayarları Karmaşık'a geçince geçerlidir.",
                "Automatic: looks at how much of the screen is flat color. On flat screens (puzzles, buttons) it runs "
                        + "Simple, on photos and video Complex. The choice changes only after a few scans and stays put while "
                        + "the screen does not change. The density and speed settings below apply when it is in Complex.");
    }

    /** Kisa, tek parca gri not (acilir kapanir degil). */
    private TextView note(LinearLayout parent, String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(0xFFB0B0B0);
        t.setPadding(0, dp(2), 0, dp(8));
        parent.addView(t);
        return t;
    }

    /** DENEY uygulamasi: servis aciksa 3 dakikalik deneyi baslatir, kapaliysa erisilebilirlik ayarlarini acar.
     *  Servis sinifi yalniz deney uygulamasinda var (ana uygulamada derlenmez), bu yuzden yansima ile cagrilir. */
    private void startProbe() {
        if (Build.VERSION.SDK_INT < 34) {
            Toast.makeText(this, "Bu deney Android 14 ve üstü ister (bu telefon: Android " + Build.VERSION.RELEASE + ")",
                    Toast.LENGTH_LONG).show();
            return;
        }
        boolean started = false;
        try {
            Object r = Class.forName("com.renkayirt.oyun.AccessProbeService").getMethod("restart").invoke(null);
            started = Boolean.TRUE.equals(r);
        } catch (Throwable t) {
            Toast.makeText(this, "Deney servisi bu uygulamada yok.", Toast.LENGTH_LONG).show();
            return;
        }
        if (started) {
            Toast.makeText(this, "Deney başladı (3 dk). Galeri / oyun / Reels'e geç, sol üstteki önizlemeye bak.",
                    Toast.LENGTH_LONG).show();
            moveTaskToBack(true);
            return;
        }
        Toast.makeText(this, "Önce listeden RenkAyırt Deney'i aç, sonra buraya dönüp düğmeye tekrar bas.",
                Toast.LENGTH_LONG).show();
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Exception e) {
            Toast.makeText(this, "Ayarlar açılamadı. Elle aç: Ayarlar → Erişilebilirlik", Toast.LENGTH_LONG).show();
        }
    }

    /** Olcum goruntusunu tam ekran gosterir: her etiketin olctugu alanin siniri sari cizgiyle. Dokununca kapanir. */
    private void showSnapshot(Snapshot snap) {
        final android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFF000000);
        box.setPadding(dp(8), dp(8), dp(8), dp(8));
        TextView head = new TextView(this);
        head.setTextColor(0xFFFFFFFF);
        head.setTextSize(13);
        int n = snap.items.size();
        head.setText(snap.photo
                ? t("Uygulamanın gördüğü ekran (" + n + " etiket). Sarı çizgi: etiketin ölçtüğü alanın sınırı; "
                        + "ince beyaz: etiket konmayan alanlar (çok küçük ya da sınır dolu: etiket onları kapatırdı). "
                        + "Bir etikete dokun: yalnız onun alanı beyaz boyanır. Tekrar dokun: hepsi.",
                "The screen as the app saw it (" + n + " labels). Yellow line: border of the area a label measured; "
                        + "thin white: areas without a label (too small or crowded: a label would cover them). "
                        + "Tap a label: only its area is painted white. Tap again: all.")
                : t("Uygulamanın gördüğü ekran (" + n + " etiket). Sarı kutu: etiketin ölçtüğü nesne. "
                        + "Bir etikete dokun: yalnız o. Tekrar dokun: hepsi.",
                "The screen as the app saw it (" + n + " labels). Yellow box: the object a label measured. "
                        + "Tap a label: only that one. Tap again: all."));
        box.addView(head);
        final SnapshotView sv = new SnapshotView(this, snap);
        box.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button save = new Button(this);
        save.setText(t("İndirilenler'e kaydet", "Save to Downloads"));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(final View v) {
                // PNG sikistirma arayuz is parcaciginda yapilmaz (Lint WrongThread, 12 Aralik): eski / yavas telefonda
                // ekran donar. Kayit bitene kadar dugme kapali (ust uste basinca iki dosya olmasin).
                v.setEnabled(false);
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final String n = sv.savePng();
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                v.setEnabled(true);
                                Toast.makeText(MainActivity.this, n != null
                                                ? t("Kaydedildi: İndirilenler/", "Saved: Downloads/") + n
                                                : t("Kaydedilemedi (Android 10 ve üstü gerekir)", "Could not save (needs Android 10 or newer)"),
                                        Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                }, "renkayirt-kaydet").start();
            }
        });
        Button close = new Button(this);
        close.setText(t("Kapat", "Close"));
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                d.dismiss();
            }
        });
        row.addView(save, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(close, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(row);
        d.setContentView(box);
        fitSystemBars(box);
        d.show();
    }

    /** Android 15+ (hedef API 35+) pencereler kenardan kenara cizilir: icerik durum ve gezinme cubugunun altina
     *  girmesin diye cubuk yukseklikleri kadar ic bosluk eklenir (eski surumlerde sistem zaten yapiyor). */
    static void fitSystemBars(final View v) {
        if (Build.VERSION.SDK_INT < 30) return;
        final int l0 = v.getPaddingLeft(), t0 = v.getPaddingTop(), r0 = v.getPaddingRight(), b0 = v.getPaddingBottom();
        v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public android.view.WindowInsets onApplyWindowInsets(View view, android.view.WindowInsets in) {
                android.graphics.Insets b = in.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout());
                view.setPadding(l0 + b.left, t0 + b.top, r0 + b.right, b0 + b.bottom);
                return in;
            }
        });
        v.requestApplyInsets();
    }

    private Button button(LinearLayout parent, String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        styleButton(b, s.startsWith("1. ") || s.startsWith("2. "));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(4);
        parent.addView(b, lp);
        return b;
    }

    // ------------------------------------------------------------ koyu kartlar (10 Aralik 2026, Hasan'in secimi)
    static final int PAGE_BG = 0xFF131417, CARD_BG = 0xFF24272C, ACCENT = 0xFFFFD84D;

    /** Yuvarlak koseli dugme: ana adimlar (1., 2.) sari zemin siyah yazi, digerleri koyu gri zemin beyaz yazi. */
    private void styleButton(Button b, boolean primary) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(primary ? ACCENT : 0xFF3A3F47);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(primary ? 0x40000000 : 0x40FFFFFF), g, null));
        b.setTextColor(primary ? 0xFF000000 : 0xFFFFFFFF);
        b.setTextSize(15);
        b.setMinHeight(dp(50));
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        b.setStateListAnimator(null);
    }

    /** Kart basligi: cardify() bu yazidan baslayip bir sonraki basliga kadar olan her seyi bir karta koyar. */
    private TextView section(LinearLayout parent, String title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(19);
        t.setTextColor(ACCENT);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setPadding(0, 0, 0, dp(6));
        t.setTag("kart");
        parent.addView(t);
        return t;
    }

    /** Sayfanin cocuklarini kartlara toplar: ilk basliktan oncekiler (ad + giris) kartsiz kalir. */
    private void cardify(LinearLayout page) {
        java.util.List<View> kids = new java.util.ArrayList<View>();
        for (int i = 0; i < page.getChildCount(); i++) kids.add(page.getChildAt(i));
        page.removeAllViews();
        LinearLayout card = null;
        for (View v : kids) {
            if ("kart".equals(v.getTag())) {
                card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setCornerRadius(dp(18));
                g.setColor(CARD_BG);
                card.setBackground(g);
                card.setPadding(dp(16), dp(14), dp(16), dp(14));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = dp(12);
                page.addView(card, lp);
            }
            ViewGroupHelper.add(card != null ? card : page, v);
        }
    }

    /** Kaydirma cubugu ayari: baslik "ad: %deger", min..max, kaydedilir; degisince on (null olabilir) cagrilir. */
    private SeekBar slider(LinearLayout parent, final String title, final String key, final int min, int max, int def,
                           final Runnable on) {
        final TextView lab = label(parent, "", 16, true);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        int cur = Math.max(min, Math.min(max, prefs.getInt(key, def)));
        sb.setProgress(cur - min);
        lab.setText(title + ": %" + cur);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                int v = min + progress;
                lab.setText(title + ": %" + v);
                if (!fromUser) return;
                prefs.edit().putInt(key, v).apply();
                SymbolPainter.load(prefs, null);
                refreshViews();
                if (on != null) on.run();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) { }

            @Override
            public void onStopTrackingTouch(SeekBar s) { }
        });
        parent.addView(sb);
        return sb;
    }

    /** Gorunum tasima: eski ebeveynden cikarip yenisine ekler. */
    private static final class ViewGroupHelper {
        static void add(LinearLayout to, View v) {
            if (v.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) v.getParent()).removeView(v);
            android.view.ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp != null) to.addView(v, lp);
            else to.addView(v);
        }
    }

    private String needOverlayText() {
        return t("Önce 1. adımdaki izni ver", "First give the permission in step 1");
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("ayar", Context.MODE_PRIVATE);
        Dil.load(prefs);
        SymbolPainter.load(prefs, null);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(PAGE_BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(20), dp(14), dp(32));
        sv.addView(root);

        label(root, "RenkAyırt", 26, true);
        Info intro = new Info(root,
                t("Ekrandaki renklerin üstüne 3 harfli kısaltma koyar. Önce 1., sonra 2. adım.",
                        "Puts a 3-letter color code on the colors on your screen. Do step 1, then step 2."),
                t("Ekrandaki renklerin üstüne 3 harfli renk kısaltması (ya da sayı) koyar. "
                                + "Önce 1. adımı yap, sonra 2. adımla başlat, sonra oyuna geç. "
                                + "Ekranda çıkan yuvarlak ON/OFF düğmesine dokunarak simgeleri açıp kapatırsın. "
                                + "Düğmeyi basılı tutarsan bu ekran açılır, sürüklersen yerini değiştirirsin. "
                                + "Uygulamayı son uygulamalar listesinden kaydırarak kapatırsan simgeler ve düğme de kapanır.",
                        "Puts a 3-letter color code (or a number) on the colors on your screen. "
                                + "Do step 1, start with step 2, then switch to your game or app. "
                                + "Tap the round ON/OFF button on the screen to turn the labels on and off. "
                                + "Hold the button to open this screen; drag it to move it. "
                                + "If you swipe the app away in the recent apps list, the labels and the button close too."));
        intro.view.setTextSize(15);
        intro.view.setTextColor(0xFFFFFFFF);

        section(root, t("Başlat", "Start"));
        status = label(root, "", 16, true);

        // Olcum goruntusu: yuzen dugmeye uzun basildigi andaki ekranin dondurulmus olcumu
        final Snapshot snap = Snapshot.last;
        if (snap != null && System.currentTimeMillis() - snap.time < 10 * 60 * 1000L) {
            String hm = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(new java.util.Date(snap.time));
            button(root, t("Az önceki ekranın ölçümünü göster (", "Show the measurement of the last screen (") + hm + ")",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            showSnapshot(snap);
                        }
                    });
        } else {
            TextView sHint = label(root, t("Ölçüm görüntüsü: bir ekrandayken yüzen düğmeye uzun bas; bu ekran açılır ve "
                            + "en üstte \"ölçümü göster\" düğmesi çıkar.",
                    "Measurement view: while on a screen, hold the floating button; this screen opens and a "
                            + "\"show the measurement\" button appears at the top."), 13, false);
            sHint.setTextColor(0xFFB0B0B0);
        }

        button(root, t("1. Diğer uygulamaların üstünde gösterme iznini ver", "1. Allow display over other apps"),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                    }
                });
        // Play surumu: erisilebilirlik ile baslat (izin bir kez; her seferinde ekran yakalama izni sorulmaz; simge katmani
        // goruntude olmadigi icin etiket kendini olcmez). GitHub APK'sinda bu bolum yok (servis derlenmez).
        // Android 10 ve alti: erisilebilirlik ekran goruntusu (takeScreenshot) yok; dugme "ON" gosterip hic etiket koymuyordu
        // (12 Aralik zorlama testi, Android 10 emulatoru). Orada dugme yerine aciklama: ekran yakalama ile baslat.
        if (ErisimKoprusu.built() && Build.VERSION.SDK_INT < 30) {
            note(root, t("Bu telefonda Android " + Build.VERSION.RELEASE + " var. Erişilebilirlik ile çalıştırmak Android 11 ve "
                            + "üstünde mümkün. Aşağıdaki \"ekran yakalama ile başlat\" düğmesini kullan.",
                    "This phone has Android " + Build.VERSION.RELEASE + ". Running with accessibility needs Android 11 or "
                            + "newer. Use the \"start with screen capture\" button below."));
        } else if (ErisimKoprusu.built()) {
            final boolean on = ErisimKoprusu.provider != null;
            final String svcName = getString(getResources().getIdentifier("erisim_ad", "string", getPackageName()));
            note(root, t("Önerilen: erişilebilirlik ile çalıştır. İzin bir kez verilir. Ekran görüntüsü yalnız telefonda "
                            + "işlenir; hiçbir şey kaydedilmez ya da gönderilmez (uygulamanın internet izni yok). Saniyede en fazla "
                            + "3 tarama: fotoğraf, oyun ve uygulamalar için yeterli; hızlı video için aşağıdaki ekran yakalamayı kullan.",
                    "Recommended: run with accessibility. The permission is given once. The screen image is processed only "
                            + "on the phone; nothing is saved or sent (the app has no internet permission). At most 3 scans "
                            + "per second: enough for photos, games and apps; for fast video use screen capture below."));
            button(root, on ? t("2. Başlat (erişilebilirlik)", "2. Start (accessibility)")
                            : t("2. Erişilebilirliği aç (bir kez): ", "2. Turn on accessibility (once): ") + svcName,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            if (!Settings.canDrawOverlays(MainActivity.this)) {
                                Toast.makeText(MainActivity.this, needOverlayText(), Toast.LENGTH_LONG).show();
                                return;
                            }
                            if (ErisimKoprusu.provider == null) {
                                Toast.makeText(MainActivity.this, t("Listeden \"" + svcName + "\"ni aç, sonra buraya dön",
                                        "Turn on \"" + svcName + "\" in the list, then come back here"), Toast.LENGTH_LONG).show();
                                try {
                                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                                } catch (Exception e) {
                                    Toast.makeText(MainActivity.this, t("Ayarlar → Erişilebilirlik bölümünü aç",
                                            "Open Settings → Accessibility"), Toast.LENGTH_LONG).show();
                                }
                                return;
                            }
                            Intent i = new Intent(MainActivity.this, CaptureService.class);
                            i.setAction(CaptureService.ACTION_ERISIM);
                            startService(i);
                            moveTaskToBack(true);
                        }
                    });
        }
        // Uygulamaya gore mod ve gorunus (yalniz erisilebilirlik: on plandaki uygulamayi bilir). Son kullanilan uygulama
        // icin secim. Kendi kartinda, Durdur'dan sonra (perApp sonra sayfaya tasinir).
        final LinearLayout perApp = new LinearLayout(this);
        perApp.setOrientation(LinearLayout.VERTICAL);
        if (ErisimKoprusu.built()) {
            final String sonUyg = prefs.getString("son_uyg", null);
            kurulanSonUyg = sonUyg;
            if (sonUyg != null) {
                String ad = prefs.getString("son_uyg_ad", sonUyg);
                section(perApp, t("Bu uygulama: ", "This app: ") + ad);
                label(perApp, t("Mod", "Mode"), 16, true);
                final String key = "mod@" + sonUyg;
                RadioGroup g = new RadioGroup(this);
                String[] opts = {t("Genel ayar (aşağıdaki Mod)", "General setting (Mode below)"), t("Basit", "Simple"),
                        t("Karmaşık", "Complex"), t("Otomatik", "Automatic")};
                int cur = prefs.contains(key) ? 1 + Math.max(0, Math.min(2, prefs.getInt(key, 0))) : 0;
                if (Ozellik.UYGULAMAYA_GORE_KAPALI) { // UygulamaKapali.java: 5. secenek "Kapali" (ayri anahtar kapali@paket)
                    opts = new String[]{opts[0], opts[1], opts[2], opts[3], UygulamaKapali.secenek()};
                    if (UygulamaKapali.kapali(prefs, sonUyg)) cur = 4;
                }
                for (int i = 0; i < opts.length; i++) {
                    RadioButton rb = new RadioButton(this);
                    rb.setText(opts[i]);
                    rb.setTextColor(0xFFFFFFFF);
                    rb.setId(700 + i);
                    g.addView(rb);
                    if (i == cur) rb.setChecked(true);
                }
                g.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(RadioGroup group, int id) {
                        int i = id - 700;
                        if (Ozellik.UYGULAMAYA_GORE_KAPALI) { // Kapali: mod@ degismez (ozellik kalkarsa onceki mod doner)
                            UygulamaKapali.ayarla(prefs, sonUyg, i == 4);
                            if (i == 4) return;
                        }
                        if (i == 0) prefs.edit().remove(key).apply();
                        else prefs.edit().putInt(key, i - 1).apply();
                    }
                });
                perApp.addView(g);
                if (Ozellik.UYGULAMAYA_GORE_KAPALI) note(perApp, UygulamaKapali.not());
                new Info(perApp, t("Uygulama değişince mod kendiliğinden değişir.", "The mode changes by itself when you switch apps."),
                        t("Erişilebilirlik ile çalışırken uygulama hangi uygulamada olduğunu bilir. Burada son kullandığın "
                                        + "uygulama için Basit ya da Karmaşık seçersen, o uygulamaya her dönüşünde bu mod kullanılır "
                                        + "(örneğin oyunda Basit, galeride Karmaşık). \"Genel ayar\" seçiliyse aşağıdaki Mod geçerlidir. "
                                        + "Uygulama değişince etiketler hemen silinir ve yeni ekran taranır.",
                                "With accessibility the app knows which app you are in. If you choose Simple or Complex here "
                                        + "for the app you used last, that mode is used every time you go back to it (for example "
                                        + "Simple in a game, Complex in the gallery). With \"General setting\" the Mode below applies. "
                                        + "When you switch apps, the labels are removed at once and the new screen is scanned."));
                buildPerAppLook(perApp, sonUyg);
            }
        }
        button(root, ErisimKoprusu.built()
                        ? t("Ya da: ekran yakalama ile başlat (hızlı, her seferinde izin sorar)",
                        "Or: start with screen capture (fast, asks permission every time)")
                        : t("2. Başlat (ekran yakalama izni sorulur, TÜM EKRAN seç)",
                        "2. Start (asks for screen capture, choose ENTIRE SCREEN)"),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (!Settings.canDrawOverlays(MainActivity.this)) {
                            Toast.makeText(MainActivity.this, needOverlayText(), Toast.LENGTH_LONG).show();
                            return;
                        }
                        MediaProjectionManager m = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                        // Android 14+ izin penceresi "Tüm ekran" ve "Tek bir uygulama" seçeneklerini birlikte sunar; ikisi de açık
                        // (kullanıcı seçsin). Tek uygulamada takılma / donma / etiket kayması olabilir: ayar ekranındaki nota bak.
                        Intent capture = m.createScreenCaptureIntent();
                        startActivityForResult(capture, REQ_CAPTURE);
                    }
                });
        note(root, t("Ekran yalnız telefonda işlenir, kaydedilmez. Tek uygulama da seçilebilir: takılma, donma, etiket kayması olabilir.",
                "The screen is processed only on the phone and is not saved. You can also pick a single app: it may lag, "
                        + "freeze or shift labels."));
        button(root, t("Durdur", "Stop"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, CaptureService.class));
                Toast.makeText(MainActivity.this, t("Durduruldu", "Stopped"), Toast.LENGTH_SHORT).show();
            }
        });

        while (perApp.getChildCount() > 0) ViewGroupHelper.add(root, perApp.getChildAt(0));

        section(root, t("Araçlar", "Tools"));
        // Nisangah: kucuk bir yerin rengi (surüklenebilir arti + buyutec). Etiketler calisirken acilir.
        button(root, t("Nişangâh: küçük bir yerin rengini öğren", "Crosshair: find the color of a small spot"),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (!CaptureService.running) {
                            Toast.makeText(MainActivity.this, t("Önce 2. adımla başlat", "Start with step 2 first"),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        Intent i = new Intent(MainActivity.this, CaptureService.class);
                        i.setAction(CaptureService.ACTION_NISAN);
                        startService(i);
                        moveTaskToBack(true);
                    }
                });
        new Info(root, t("Etiket sığmayan küçük yerler için.", "For small spots where a label does not fit."),
                t("Ekranın ortasında bir artı ve büyüteç çıkar. Artıyı parmağınla sürükle; büyüteç parmağının altında "
                                + "kalan yeri büyütüp gösterir, altında artının üstündeki rengin adı ve kodu yazar. "
                                + "Nişangâh açıkken renk etiketleri gizlenir. Kapatmak için büyütecin köşesindeki ✕'e dokun.",
                        "A crosshair and a magnifier appear in the middle of the screen. Drag the crosshair with your "
                                + "finger; the magnifier shows the spot under your finger enlarged, with the color name and "
                                + "code below it. Color labels are hidden while the crosshair is open. Tap the ✕ on the "
                                + "magnifier to close it."));

        // Kamera modu: gercek dunyadaki renkler (kiyafet, meyve, kablo). Ekran yakalama gerekmez.
        button(root, t("Kamera modu: etraftaki renkleri etiketle", "Camera mode: label colors around you"),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(MainActivity.this, KameraActivity.class));
                    }
                });
        new Info(root, t("Kamerayı bir şeye doğrult, renkler etiketlenir.", "Point the camera at something, colors get labels."),
                t("Arka kamera açılır; görüntüdeki renklere etiket (ya da desen) konur, bunun için ekran izni gerekmez. "
                                + "Rengini öğrenmek istediğin yere dokun: alttaki yazı o noktanın rengini söyler. \"Dondur\" "
                                + "görüntüyü durdurur, durmuş görüntüde de noktayı gezdirebilirsin. Karanlıkta \"Fener\". "
                                + "\"Aynı renk\": noktadaki renkteki her yer işaretlenir (dokununca aranan renk değişir). "
                                + "\"Işık\": şarj aleti, modem gibi küçük lambaların rengini söyler (görüntü kararır, lambayı "
                                + "halkanın içine al). "
                                + "Işığın rengi ve kamera, renkleri biraz kaydırabilir: ekran etiketlerinden daha az kesindir. "
                                + "Görüntü yalnız telefonda işlenir, kaydedilmez.",
                        "The back camera opens; colors in the picture get labels (or patterns), no screen permission is "
                                + "needed. Tap where you want to know the color: the text at the bottom tells the color at that "
                                + "dot. \"Freeze\" stops the picture, and you can still move the dot on it. \"Same color\": every "
                                + "place with the color at the dot is marked (tap to change it). \"Light\": tells the color of small "
                                + "lamps like a charger or router light (the picture gets dark; put the lamp in the ring). In the dark, "
                                + "\"Torch\". The color of the light and the camera can shift colors a little: less exact than "
                                + "screen labels. The picture is processed only on the phone and is not saved."));
        button(root, t("Resim modu: galerideki resmi etiketle", "Picture mode: label a picture from the gallery"),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        startActivity(new Intent(MainActivity.this, ResimActivity.class));
                    }
                });
        new Info(root, t("Galeriden seç ya da resimde Paylaş → RenkAyırt.", "Pick from the gallery, or Share → RenkAyırt on a picture."),
                t("Bir resim seç (ya da WhatsApp, galeri gibi bir uygulamada resmi aç, Paylaş → RenkAyırt). Resimdeki renklere "
                                + "etiket konur. İki parmakla büyütüp kaydırınca görünen kısım yeniden etiketlenir: küçük yerler de "
                                + "etiket alır. Dokunduğun yerin rengi altta yazar. \"Aynı renk\" o renkteki her yeri işaretler. "
                                + "\"Kaydet\" etiketli hali galeriye (Resimler/"
                                + "RenkAyirt) kaydeder, \"Gönder\" başkasına yollar. Kamera ekranında da aynı iki düğme var. "
                                + "Resim yalnız telefonda işlenir.",
                        "Pick a picture (or open a picture in an app like WhatsApp or the gallery, Share → RenkAyırt). The "
                                + "colors in it get labels. Zoom and move with two fingers: the visible part is labeled again, so "
                                + "small spots get labels too. The color where you tap is shown at the bottom. \"Save\" saves "
                                + "the labeled picture to the gallery (Pictures/RenkAyirt), \"Send\" sends it to someone. The "
                                + "camera screen has the same two buttons. The picture is processed only on the phone."));
        // Rengi sesli soyle (Ozellik.SESLI_SOYLE, Seslendir.java): kamera, resim, nisangah
        if (Ozellik.SESLI_SOYLE) {
            checkBox(root, t("Rengi sesli söyle", "Say the color aloud"), Seslendir.AYAR, true);
            note(root, Seslendir.aciklama());
        }

        // Dil / Language: telefona gore (varsayilan), Turkce, English. Degisince ekran yeniden kurulur.
        section(root, "Dil / Language");
        addRadios(root, new String[]{t("Telefonun dili", "Phone language"), "Türkçe", "English"}, "dil", 600, Dil.AUTO,
                new Pick() {
                    @Override
                    public void picked(int index) {
                        Dil.load(prefs);
                        recreate();
                    }
                });

        section(root, t("Etiket görünüşü", "Label look"));
        label(root, t("Simge stili", "Label style"), 16, true);
        note(root, t("Simge listesi en altta.", "The list of labels is at the bottom."));
        RadioGroup styles = new RadioGroup(this);
        // Sekil ve harf stilleri kaldirildi (1 Aralik 2026): kayitli deger 2 = sayi, 3 = 3 harf; eski 0 / 1 -> 3 harf
        boolean playB = ErisimKoprusu.built();
        // 12 Aralik (Hasan): Desen normal surumde de secilir; orada yalniz Kamera ve Resim modunda cizilir (ekranda ekran
        // yakalama kendi cizgimizi gorup olcumu bozar, oyun ekraninda 3 harf kalir). Ozellik.DESEN_NORMAL_SURUMDE
        boolean desenVar = playB || Ozellik.DESEN_NORMAL_SURUMDE;
        String[] styleNames = desenVar
                ? new String[]{t("3 harf (renk kısaltması)", "3 letters (color code)"), t("Sayılar", "Numbers"),
                playB ? t("Desen (taralı alan)", "Pattern (hatched areas)")
                        : t("Desen (taralı alan, kamera ve resimde)", "Pattern (hatched areas, camera and picture)")}
                : new String[]{t("3 harf (renk kısaltması)", "3 letters (color code)"), t("Sayılar", "Numbers")};
        int[] styleVals = desenVar
                ? new int[]{SymbolPainter.STYLE_CODE, SymbolPainter.STYLE_NUMBER, SymbolPainter.STYLE_PATTERN}
                : new int[]{SymbolPainter.STYLE_CODE, SymbolPainter.STYLE_NUMBER};
        int curStyle = SymbolPainter.normalizeStyle(prefs.getInt("stil", SymbolPainter.STYLE_CODE));
        for (int i = 0; i < styleNames.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(styleNames[i]);
            rb.setTextColor(0xFFFFFFFF);
            rb.setId(100 + styleVals[i]);
            styles.addView(rb);
            if (styleVals[i] == curStyle) rb.setChecked(true);
        }
        styles.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup g, int id) {
                prefs.edit().putInt("stil", id - 100).apply();
                refreshViews();
            }
        });
        root.addView(styles);
        if (!playB && desenVar) {
            new Info(root, t("Desen: kamera ve resimde taralı alan.", "Pattern: hatched areas in camera and picture."),
                    t("Desen seçilince Kamera ve Resim modunda etiket yerine her renk alanı kendi deseniyle taranır; alttaki "
                                    + "renk aralardan görünür. Desenin türü renk ailesini söyler: Kırmızılar / eğik çizgi, "
                                    + "Turuncular \\ eğik çizgi, Sarılar nokta, Yeşiller dikey çizgi, Turkuazlar çapraz kafes, "
                                    + "Maviler yatay çizgi, Morlar artı kafes, Pembeler halka, Kahveler zikzak, beyaz-gri-siyah "
                                    + "kısa tire. Kalınlık açıklığı söyler: açık renk ince ve seyrek, koyu renk kalın ve sık. "
                                    + "Oyun ekranında bu sürümde 3 harf gösterilir (desen ekran yakalamada ölçümü bozar). "
                                    + "\"Karıştırdığım renkler\" açıksa yalnız o renkler taranır.",
                            "With Pattern, in Camera and Picture mode every color area is hatched with its own pattern "
                                    + "instead of a label; the color still shows between the lines. The kind of pattern tells "
                                    + "the color family: Reds / lines, Oranges \\ lines, Yellows dots, Greens vertical lines, "
                                    + "Turquoises cross-hatch, Blues horizontal lines, Purples grid, Pinks rings, Browns zigzag, "
                                    + "white-gray-black dashes. Thickness tells lightness. On the game screen this version "
                                    + "shows 3 letters (the pattern would spoil screen-capture measuring). With \"Colors I mix "
                                    + "up\" on, only those colors are hatched."));
        }
        if (playB) {
            new Info(root, t("Desen: her renk kendi taramasıyla.", "Pattern: every color gets its own hatching."),
                    t("Desen seçilince etiket yerine her renk alanı kendi deseniyle taranır; alttaki renk aralardan görünür. "
                                    + "Desenin türü renk ailesini söyler: Kırmızılar / eğik çizgi, Turuncular \\ eğik çizgi, "
                                    + "Sarılar nokta, Yeşiller dikey çizgi, Turkuazlar çapraz kafes, Maviler yatay çizgi, "
                                    + "Morlar artı kafes, Pembeler halka, Kahveler zikzak, beyaz-gri-siyah kısa tire. "
                                    + "Kalınlık açıklığı söyler: açık renk ince ve seyrek, koyu renk kalın ve sık. "
                                    + "Hepsi en alttaki simge listesinde görünür. Yalnız erişilebilirlik ile ve Android 14 ve "
                                    + "üstünde çalışır; ekran yakalamada 3 harf gösterilir. Renk avcısı açıksa yalnız o aile taranır.",
                            "With Pattern, every color area is hatched with its own pattern instead of a label; the color "
                                    + "still shows between the lines. The kind of pattern tells the color family: Reds / lines, "
                                    + "Oranges \\ lines, Yellows dots, Greens vertical lines, Turquoises cross-hatch, Blues "
                                    + "horizontal lines, Purples grid, Pinks rings, Browns zigzag, white-gray-black dashes. "
                                    + "Thickness tells lightness: light colors thin and sparse, dark colors thick and dense. "
                                    + "All are shown in the list at the bottom. Works only with accessibility on Android 14 "
                                    + "and newer; with screen capture 3 letters are shown. With Color hunter on, only that "
                                    + "family is hatched."));
        }

        final TextView sizeLabel = label(root, "", 18, true);
        SeekBar size = new SeekBar(this);
        size.setMax(Detector.SIZE_MAX - Detector.SIZE_MIN);
        int curSize = Detector.clampSize(prefs.getInt("boyut", 100));
        size.setProgress(curSize - Detector.SIZE_MIN);
        sizeLabel.setText(t("Simge boyutu: %", "Label size: ") + curSize + t("", "%"));
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                int v = Detector.SIZE_MIN + progress;
                sizeLabel.setText(t("Simge boyutu: %", "Label size: ") + v + t("", "%"));
                prefs.edit().putInt("boyut", v).apply();
                refreshViews();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) { }

            @Override
            public void onStopTrackingTouch(SeekBar s) { }
        });
        root.addView(size);

        label(root, t("Simge zemini", "Label background"), 16, true);
        addRadios(root, new String[]{t("Çerçeve (açık simge, siyah kenarlık)", "Outline (light text, black edge)"),
                        t("Sarı plaka (sarı zemine siyah simge)", "Yellow plate (black text on yellow)")},
                "zemin", 500, 0);
        new Info(root, t("Sarı plaka her renkte net okunur.", "The yellow plate is easy to read on any color."),
                t("Çerçeve: koyu renklerde çok net. Sarı plaka: sarı zemine siyah yazı; "
                                + "açık ya da koyu her renkte net okunur (sarı, renk körlerinin de iyi seçtiği bir renktir). "
                                + "En alttaki simge listesinde ikisini de görebilirsin.",
                        "Outline: very clear on dark colors. Yellow plate: black text on yellow; easy to read on light "
                                + "and dark colors (yellow is a color that color blind people also see well). "
                                + "You can see both in the list at the bottom."));
        slider(root, t("Saydamlık (görünürlük)", "Opacity"), "saydam", 30, 100, 100, null);
        note(root, t("%100 tam görünür; azaldıkça etiketin altı görünür.", "100% fully visible; lower shows what is under the label."));
        slider(root, t("Harf kenarı kalınlığı", "Letter edge thickness"), "kenar", 40, 180, 100, null);
        note(root, t("Harflerin siyah kenarı (sarı plakada etkisi yok).", "The black edge of the letters (no effect on the yellow plate)."));
        button(root, customText(), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                editCodes((Button) v);
            }
        });
        new Info(root, t("KRM yerine istediğin kısaltmayı yaz.", "Write your own code instead of RED."),
                t("Listeden bir renge dokun ve en fazla 3 harf yaz (ör. Kırmızı için KIR). Etiketlerde, nişangâhta, kamerada "
                                + "ve listede senin yazdığın görünür. Boş bırakırsan uygulamanın kodu döner. \"Hepsini sıfırla\" "
                                + "hepsini geri alır.",
                        "Tap a color in the list and write up to 3 letters. Labels, the crosshair, the camera and the list show "
                                + "what you wrote. Leave it empty to get the app's code back. \"Reset all\" undoes all of them."));

        label(root, t("Etiket alanı", "Label area"), 16, true);
        checkBox(root, t("Etiket alanını göster (renge özel çizgi)", "Show label areas (line per color)"), "alan", true)
                .setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton cb, boolean on) {
                        prefs.edit().putBoolean("alan", on).apply();
                        refreshViews();
                    }
                });
        new Info(root, t("Her renk ailesinin kendi çizgisi var.", "Every color family has its own line."),
                t("Etiketin ölçtüğü alanın sınırı çizilir; çizgi alanın kendi şeklini izler (köşeli kutu değil). Çizginin "
                                + "türü renk ailesini söyler (aşağıdaki liste): Kırmızılar uzun kesik, Turuncular kesik-nokta, "
                                + "Sarılar nokta, Yeşiller düz, Turkuazlar kısa kesik, Maviler çift çizgi, Morlar kesik-iki nokta, "
                                + "Pembeler halka zinciri, Kahveler zikzak, beyaz-gri-siyah çentikli. Kamera ve resim modunda "
                                + "her zaman; ekranda yalnız erişilebilirlik ile Android 14 ve üstünde çalışır (ekran yakalamada "
                                + "çizgi görüntüye girip ölçümü bozardı).",
                        "The border of the area each label measured is drawn; the line follows the shape of the area (not a "
                                + "box). The kind of line tells the color family (list below): Reds long dashes, Oranges "
                                + "dash-dot, Yellows dots, Greens solid, Turquoises short dashes, Blues double line, Purples "
                                + "dash-dot-dot, Pinks ring chain, Browns zigzag, white-gray-black ticks. Always in camera and "
                                + "picture mode; on the screen only with accessibility on Android 14 and newer (with screen "
                                + "capture the line would get into the image and spoil the measurement)."));
        lines = new LineLegend(this);
        root.addView(lines);

        // Renk avcisi: yalniz bir renk ailesine simge koy (ekran sadelesir; "kirmizilar nerede?")
        section(root, t("Renk avcısı", "Color hunter"));
        Spinner huntPick = new Spinner(this);
        String[] huntOpts = new String[ColorGroups.TITLES.length + 1];
        huntOpts[0] = t("Kapalı (tüm renkler)", "Off (all colors)");
        for (int i = 0; i < ColorGroups.TITLES.length; i++) {
            huntOpts[i + 1] = t("Sadece ", "Only ") + ColorGroups.family(i);
        }
        ArrayAdapter<String> huntAd = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, huntOpts);
        huntAd.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        huntPick.setAdapter(huntAd);
        int huntCur = prefs.getInt("avci", -1);
        huntPick.setSelection(huntCur >= 0 && huntCur < ColorGroups.TITLES.length ? huntCur + 1 : 0);
        huntPick.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int pos, long id) {
                prefs.edit().putInt("avci", pos - 1).apply();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });
        root.addView(huntPick);
        new Info(root, t("Bir aile seçersen yalnız o renklere simge konur.", "Pick a family to label only those colors."),
                t("Örneğin \"Sadece Kırmızılar\": yalnız Gül, Somon ve Kırmızı alanlara simge konur, diğer renkler boş kalır. "
                                + "Ekran sadeleşir, \"kırmızılar nerede?\" sorusu tek bakışta cevaplanır, telefon da daha az çizer. "
                                + "Ailelerin üyeleri en alttaki simge listesinde yazar. Ayar anında geçerli olur.",
                        "For example \"Only Reds\": only Rose, Salmon and Red areas get a label, other colors stay empty. "
                                + "The screen gets simpler, \"where are the reds?\" is answered at a glance, and the phone "
                                + "draws less. The members of each family are in the list at the bottom. Applies at once."));

        // Karistirdigim renkler: yalniz secilen renklere etiket / desen (ekran sadelesir)
        section(root, t("Karıştırdığım renkler", "Colors I mix up"));
        checkBox(root, t("Yalnız seçtiğim renkleri göster", "Show only the colors I chose"), "karisik_on", false);
        final Button pickBtn = button(root, confusedText(), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickConfused((Button) v);
            }
        });
        new Info(root, t("Yalnız sana karışan renklere etiket konur.", "Only the colors you mix up get a label."),
                Ozellik.HAZIR_SECIM
                        ? t("Listeden karıştırdığın renkleri işaretle ve kutuyu aç: ekranda yalnız o renklere etiket (ya da desen) "
                                + "konur, diğerleri boş kalır. \"Kırmızı-yeşil\" hazır seçimi bu tür renk körlüğünde en sık karışan "
                                + "renkleri seçer (turuncu, somon, kırmızı, çam, yeşil, limon, kahverengi, nane, gül, zeytin). "
                                + "Renk avcısı da açıksa ikisine birden uyan renkler gösterilir.",
                        "Mark the colors you mix up and turn on the box: only those colors get a label (or pattern), "
                                + "the others stay empty. The \"Red-green\" preset picks the colors most often mixed up with "
                                + "this kind of color blindness (orange, salmon, red, forest, green, lime, brown, mint, rose, olive). "
                                + "With Color hunter also on, colors that fit both are shown.")
                        : t("\"Renkleri seç\"e dokun, listede her rengin yanındaki kutudan karıştırdığın renkleri işaretle, "
                                + "Tamam de. Ekranda yalnız o renklere etiket (ya da desen) konur, diğerleri boş kalır; yukarıdaki "
                                + "kutu kendiliğinden açılır. Hiç renk seçmezsen ya da \"Temizle\" dersen bütün renkler yine "
                                + "etiketlenir. Renk avcısı da açıksa ikisine birden uyan renkler gösterilir.",
                        "Tap \"Choose colors\", tick the colors you mix up in the list and press OK. Only those colors get "
                                + "a label (or pattern); the box above turns on by itself. With no color chosen, or after "
                                + "\"Clear\", all colors are labeled again. With Color hunter also on, colors that fit both are shown."));
        if (Ozellik.HAZIR_SECIM && Ozellik.MAVI_SARI_HAZIR) new Info(root, HazirSecim.kisa(), HazirSecim.uzun()); // Mavi-sari hazir secimi

        // Bozuk sanilmasin: hangi renkler neden etiketlenmez (7 Aralik, Hasan)
        new Info(root, t("Bazı renkler neden etiketlenmez?", "Why are some colors not labeled?"),
                t("• Etiket, rengin yeterince büyük tek parça olduğu yere konur. Yaklaşık 2 milimetreden küçük renk "
                                + "parçaları (küçük uygulama simgelerinin içi, ince yazılar, çizgiler) etiketlenmez: etiket onları "
                                + "tamamen kapatırdı. Fotoğrafı iki parmakla büyütünce etiketler gelir; küçük bir yerin rengi için "
                                + "Nişangâh'ı kullan.\n"
                                + "• Siyah ve gri için ekranda en fazla 2 etiket konur (kalabalık olmasın).\n"
                                + "• Yoğunluk (Az / Orta / Çok) ekrandaki en fazla etiket sayısıdır: 12 / 40 / 120.\n"
                                + "• Renk avcısı açıksa yalnız seçilen aile gösterilir; yüzen düğmede ailenin kısaltması yazar.\n"
                                + "• Ekran hızla değişirken etiketler kısa süre kaybolur, ekran durunca yeniden gelir.\n"
                                + "• Basit mod yalnız net, düz renkli nesneleri etiketler; fotoğraf ve videoda Karmaşık modu seç.\n"
                                + "• Bir etiketin ekranda hangi alanı ölçtüğünü görmek için yüzen düğmeye uzun bas, en üstteki "
                                + "\"ölçümü göster\"e dokun.",
                        "• A label is placed where a color is one large enough piece. Pieces smaller than about 2 mm "
                                + "(inside small app icons, thin text, lines) are not labeled: the label would cover them. "
                                + "Zoom in with two fingers and the labels come; for the color of a small spot use the Crosshair.\n"
                                + "• Black and gray get at most 2 labels on the screen (to avoid clutter).\n"
                                + "• Density (Low / Medium / High) is the maximum number of labels: 12 / 40 / 120.\n"
                                + "• With Color hunter on, only the chosen family is shown; the floating button shows its code.\n"
                                + "• While the screen changes fast, labels disappear for a moment and come back when it stops.\n"
                                + "• Simple mode labels only clear, flat colored objects; for photos and video choose Complex.\n"
                                + "• To see which area a label measured, hold the floating button and tap \"show the "
                                + "measurement\" at the top."));

        // Mod: Basit (net, düz renkler) ya da Karmaşık (iç içe renkler, video). Yoğunluk ve hız yalnız Karmaşık'ta görünür;
        // Basit'in hızı sabittir (CaptureService.GAP_BASE_MS).
        section(root, t("Mod", "Mode"));
        final LinearLayout karmasik = new LinearLayout(this);
        karmasik.setOrientation(LinearLayout.VERTICAL);
        final Info[] modeInfoRef = new Info[1];
        final Pick modePick = new Pick() {
            @Override
            public void picked(int index) {
                karmasik.setVisibility(index >= 1 ? View.VISIBLE : View.GONE);
                if (modeInfoRef[0] != null) {
                    if (index == 2) modeInfoRef[0].set(otoShort(), otoLong());
                    else if (index == 1) modeInfoRef[0].set(karmasikShort(), karmasikLong());
                    else modeInfoRef[0].set(basitShort(), basitLong());
                }
            }
        };
        addRadios(root, new String[]{t("Basit", "Simple"), t("Karmaşık", "Complex"), t("Otomatik", "Automatic")}, "mod", 300,
                0, modePick);
        modeInfoRef[0] = new Info(root, basitShort(), basitLong());
        root.addView(karmasik);

        label(karmasik, t("Simge yoğunluğu", "Label density"), 18, true);
        addRadios(karmasik, new String[]{t("Az (en büyük alanların 8'de biri)", "Low (1/8 of the largest areas)"),
                t("Orta (yarısı)", "Medium (half)"),
                t("Çok (hepsi) - ısınabilir, takılabilir", "High (all) - may heat up or lag")}, "yogun", 400, 1);
        new Info(karmasik, t("Çok: ekran simgeyle dolar, ısınabilir.", "High: the screen fills with labels, may heat up."),
                t("Simgeler en büyük renk alanından başlayarak konur. "
                                + "Ekranda en fazla: Az 12, Orta 40, Çok 120 simge. "
                                + "Çok: ekran simgeyle dolar, telefonu daha çok yorar; ısınma ya da takılma olabilir. "
                                + "Isınırsa Az veya Orta'ya dön.",
                        "Labels are placed starting from the largest color area. "
                                + "At most: Low 12, Medium 40, High 120 labels on the screen. "
                                + "High: the screen fills with labels and the phone works harder; it may heat up or lag. "
                                + "If it heats up, go back to Low or Medium."));

        label(karmasik, t("Yenileme hızı", "Refresh speed"), 18, true);
        addRadios(karmasik, new String[]{t("Normal (6/sn)", "Normal (6/s)"),
                        t("Aşırı (12/sn) - ısınabilir, pil çabuk biter", "Extreme (12/s) - may heat up, drains battery")},
                "hizk", 200, 0,
                new Pick() {
                    @Override
                    public void picked(int index) {
                        if (index == 1) {
                            Toast.makeText(MainActivity.this, t("Aşırı hız: telefon ısınabilir, pil çabuk biter.",
                                    "Extreme speed: the phone may heat up, the battery drains fast."), Toast.LENGTH_LONG).show();
                        }
                    }
                });
        new Info(karmasik, t("Aşırı: video gibi hızlı görüntü için; ısınır.", "Extreme: for fast images like video; heats up."),
                t("Normal: saniyede yaklaşık 6 tarama. Aşırı: saniyede yaklaşık 12 tarama; hızlı değişen görüntüde (video) "
                                + "simgeler daha çabuk yenilenir ama telefon ısınır, pil çabuk biter. "
                                + "Telefon çok ısınırsa uygulama kendiliğinden yavaşlar. Isınırsa Normal'e dön. "
                                + "Ekran değişmiyorsa tarama atlanır; bu yüzden hız yalnız hareketli görüntüde fark yaratır.",
                        "Normal: about 6 scans per second. Extreme: about 12 scans per second; with fast changing images "
                                + "(video) labels refresh sooner, but the phone heats up and the battery drains fast. "
                                + "If the phone gets very hot, the app slows down by itself. If it heats up, go back to Normal. "
                                + "If the screen does not change, the scan is skipped; so speed matters only for moving images."));
        int modeNow = prefs.getInt("mod", 0);
        modePick.picked(modeNow == 1 || modeNow == 2 ? modeNow : 0);

        saveBox = checkBox(root, t("Güç tasarrufu modu (deneysel)", "Power saving mode (experimental)"), "tasarruf",
                CaptureService.SAVE_DEFAULT);
        new Info(root, t("Kareler arasında yakalamayı durdurur.", "Pauses capture between frames."),
                t("Kareler arasında ekran yakalamayı durdurur, telefon daha az ısınır. "
                                + "Bu telefonda çalışmazsa kendi kendine kapanır.",
                        "Pauses screen capture between frames so the phone heats up less. "
                                + "If it does not work on this phone, it turns itself off."));

        section(root, t("Hakkında", "About"));
        button(root, t("Tanıtımı yeniden göster", "Show the introduction again"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Rehber.show(MainActivity.this, prefs);
            }
        });
        if (Ozellik.SORUN_BILDIR) {
            button(root, t("Sorun bildir (tarayıcıda açılır)", "Report a problem (opens in browser)"), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    SorunBildir.ac(MainActivity.this, versionText());
                }
            });
            note(root, t("GitHub sayfası açılır, GitHub hesabı gerekir. Yazdığın her şey herkese açık görünür; "
                            + "göndermeden önce değiştirebilirsin. Uygulama kendisi hiçbir şey göndermez.",
                    "A GitHub page opens; a GitHub account is needed. Everything you write is public; "
                            + "you can edit it before sending. The app itself sends nothing."));
        }
        // Gelistirici (test) araclari: surum satirina 5 kez dokununca gorunur
        final LinearLayout dev = new LinearLayout(this);
        dev.setOrientation(LinearLayout.VERTICAL);
        buildDevSection(dev);
        dev.setVisibility(prefs.getBoolean("gelistirici", false) ? View.VISIBLE : View.GONE);
        root.addView(dev);

        TextView verInfo = label(root, t("Sürüm: ", "Version: ") + versionText(), 13, false);
        verInfo.setTextColor(0xFFB0B0B0);
        verInfo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                long now = System.currentTimeMillis();
                verTaps = now - verTapAt < 1500 ? verTaps + 1 : 1;
                verTapAt = now;
                if (verTaps >= 5) {
                    verTaps = 0;
                    boolean on = !prefs.getBoolean("gelistirici", false);
                    prefs.edit().putBoolean("gelistirici", on).apply();
                    dev.setVisibility(on ? View.VISIBLE : View.GONE);
                    Toast.makeText(MainActivity.this, on ? t("Geliştirici araçları açıldı (sürümün üstünde)",
                                    "Developer tools shown (above the version)")
                                    : t("Geliştirici araçları gizlendi", "Developer tools hidden"),
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        note(root, t("© 2026 AmColorblind · GPL-3.0 (ücretsiz, açık kaynak)", "© 2026 AmColorblind · GPL-3.0 (free, open source)"));

        // Yalniz ayri DENEY uygulamasinda (com.renkayirt.oyun.deney, tools/deney/hazirla.py): erisilebilirlik ile temiz ekran goruntusu
        if (getPackageName().endsWith(".deney")) {
            section(root, "Deney: temiz ekran görüntüsü (Android 14 ve üstü)");
            TextView probeInfo = label(root, "Erişilebilirlik servisi, simgelerimizi görmeden uygulamanın kendi "
                    + "penceresinin görüntüsünü alabiliyor mu diye dener. Sol üstte küçük bir önizleme çıkar "
                    + "(dokunursan kapanır), 3 dakika sonra kendi durur. Önizlemede simge yoksa yöntem işe yarıyor "
                    + "demektir. Hiçbir şey kaydedilmez ya da gönderilmez.\n\n"
                    + "Adımlar: 1) Düğmeye bas, açılan listeden RenkAyırt Deney'i aç. "
                    + "2) \"Kısıtlı ayar\" çıkarsa: Ayarlar → Uygulamalar → RenkAyırt Deney → sağ üst ⋮ → "
                    + "Kısıtlı ayara izin ver (yol telefona göre değişebilir), sonra tekrar aç. "
                    + "3) Buraya dönüp simgeleri başlat, düğmeye tekrar bas, sonra galeri / oyun / Reels'e geç. "
                    + "İş bitince servisi kapat.", 13, false);
            probeInfo.setTextColor(0xFFB0B0B0);
            button(root, "Deneyi başlat (erişilebilirlik)", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startProbe();
                }
            });
        }

        section(root, t("Simge listesi", "List of labels"));
        new Info(root, t("Siyah ve Gri sadece Karmaşık modunda.", "Black and Gray only in Complex mode."),
                t("Renkler ailelere göre gruplu, her ailede açıktan koyuya sıralı. "
                                + "Satırda renk adı, 3 harfli kod ve sayı yazar. "
                                + "Daire içindeki renk, o rengin tipik görünümüdür. "
                                + "Siyah ve Gri sadece Karmaşık modunda kullanılır.",
                        "Colors are grouped by family, from light to dark in each family. "
                                + "Each row shows the color name, the 3-letter code and the number. "
                                + "The color in the circle is the typical look of that color. "
                                + "Black and Gray are used only in Complex mode."));
        legend = new LegendView(this);
        root.addView(legend);

        cardify(root);
        setContentView(sv);
        fitSystemBars(sv);
        if (!prefs.getBoolean("rehber", false)) Rehber.show(this, prefs); // ilk acilis tanitimi
        setShortcuts();

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        }
    }

    /**
     * Oyuna gore gorunus (yalniz erisilebilirlik): son kullanilan uygulamaya ozel stil, boyut ve saydamlik
     * ("stil@paket", "boyut@paket", "saydam@paket"). "Genel ayar" secilince bu anahtarlar silinir.
     */
    private void buildPerAppLook(LinearLayout parent, final String pkg) {
        label(parent, t("Görünüş", "Look"), 16, true);
        final LinearLayout own = new LinearLayout(this);
        own.setOrientation(LinearLayout.VERTICAL);
        RadioGroup g = new RadioGroup(this);
        String[] o = {t("Genel ayar (Etiket görünüşü kartı)", "General setting (Label look card)"),
                t("Bu uygulamaya özel", "Only for this app")};
        boolean has = prefs.contains("stil@" + pkg);
        for (int i = 0; i < o.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(o[i]);
            rb.setTextColor(0xFFFFFFFF);
            rb.setId(760 + i);
            g.addView(rb);
            if ((i == 1) == has) rb.setChecked(true);
        }
        g.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup gr, int id) {
                if (id == 760) {
                    prefs.edit().remove("stil@" + pkg).remove("boyut@" + pkg).remove("saydam@" + pkg).apply();
                    own.setVisibility(View.GONE);
                } else {
                    SharedPreferences.Editor e = prefs.edit();
                    if (!prefs.contains("stil@" + pkg)) e.putInt("stil@" + pkg, prefs.getInt("stil", SymbolPainter.STYLE_CODE));
                    if (!prefs.contains("boyut@" + pkg)) e.putInt("boyut@" + pkg, prefs.getInt("boyut", 100));
                    if (!prefs.contains("saydam@" + pkg)) e.putInt("saydam@" + pkg, prefs.getInt("saydam", 100));
                    e.apply();
                    recreate(); // ozel ayarlar guncel degerleriyle gorunsun
                }
            }
        });
        parent.addView(g);
        if (has) {
            RadioGroup st = new RadioGroup(this);
            String[] names = {t("3 harf", "3 letters"), t("Sayılar", "Numbers"), t("Desen", "Pattern")};
            final int[] vals = {SymbolPainter.STYLE_CODE, SymbolPainter.STYLE_NUMBER, SymbolPainter.STYLE_PATTERN};
            int cur = SymbolPainter.normalizeStyle(prefs.getInt("stil@" + pkg, SymbolPainter.STYLE_CODE));
            for (int i = 0; i < names.length; i++) {
                RadioButton rb = new RadioButton(this);
                rb.setText(names[i]);
                rb.setTextColor(0xFFFFFFFF);
                rb.setId(780 + vals[i]);
                st.addView(rb);
                if (vals[i] == cur) rb.setChecked(true);
            }
            st.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(RadioGroup gr, int id) {
                    prefs.edit().putInt("stil@" + pkg, id - 780).apply();
                }
            });
            own.addView(st);
            slider(own, t("Simge boyutu", "Label size"), "boyut@" + pkg, Detector.SIZE_MIN, Detector.SIZE_MAX, 100, null);
            slider(own, t("Saydamlık (görünürlük)", "Opacity"), "saydam@" + pkg, 30, 100, 100, null);
        }
        own.setVisibility(has ? View.VISIBLE : View.GONE);
        parent.addView(own);
        new Info(parent, t("Her oyunda farklı stil ve boyut.", "A different style and size in each game."),
                t("\"Bu uygulamaya özel\" seçilirse bu uygulamada aşağıdaki stil, boyut ve saydamlık kullanılır; diğer "
                                + "uygulamalarda genel ayar geçerli kalır. Örneğin bulmaca oyununda büyük 3 harf, galeride desen.",
                        "With \"Only for this app\", the style, size and opacity below are used in this app; other apps keep "
                                + "the general setting. For example big 3 letters in a puzzle game, pattern in the gallery."));
    }

    /** Etiket alani cizgilerinin listesi: her renk ailesi ve kendi cizgi turu (2 sutun x 5 satir). */
    static final class LineLegend extends View {
        private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        private final float d;

        LineLegend(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            setMeasuredDimension(View.MeasureSpec.getSize(wSpec), Math.round(5 * 40 * d + 6 * d));
        }

        @Override
        protected void onDraw(Canvas c) {
            float colW = getWidth() / 2f, rowH = 40 * d;
            for (int f = 0; f < ColorGroups.TITLES.length; f++) {
                float x = (f / 5) * colW, y = (f % 5) * rowH;
                tp.setColor(0xFFFFFFFF);
                tp.setTextSize(13.5f * d);
                tp.setFakeBoldText(true);
                c.drawText(ColorGroups.family(f), x, y + 15 * d, tp);
                path.reset();
                path.moveTo(x + 2 * d, y + 29 * d);
                path.lineTo(x + colW - 14 * d, y + 29 * d);
                RenkCizgisi.drawFamily(c, path, f, d, lp);
            }
        }
    }

    /** Uygulama simgesine uzun basinca: Kamera modu ve Resim modu (dile gore; ana ekrana da surüklenebilir). */
    private void setShortcuts() {
        try {
            android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
            if (sm == null) return;
            android.content.pm.ShortcutInfo kam = new android.content.pm.ShortcutInfo.Builder(this, "kamera")
                    .setShortLabel(t("Kamera", "Camera"))
                    .setLongLabel(t("Kamera modu", "Camera mode"))
                    .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_kisayol_kamera))
                    .setIntent(new Intent(Intent.ACTION_VIEW, null, this, KameraActivity.class))
                    .build();
            android.content.pm.ShortcutInfo res = new android.content.pm.ShortcutInfo.Builder(this, "resim")
                    .setShortLabel(t("Resim", "Picture"))
                    .setLongLabel(t("Resim modu", "Picture mode"))
                    .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_kisayol_resim))
                    .setIntent(new Intent(Intent.ACTION_MAIN, null, this, ResimActivity.class))
                    .build();
            sm.setDynamicShortcuts(java.util.Arrays.asList(kam, res));
        } catch (Exception e) {
            // kisayol yalniz kolaylik; hata uygulamayi durdurmasin
        }
    }

    /** "Kendi kisaltmalarim" dugmesinin yazisi: kac renk degisti. */
    private String customText() {
        int n = 0;
        for (int i = 1; i < SymbolPainter.CODES.length; i++) if (SymbolPainter.cleanCode(prefs.getString("kod@" + i, null)) != null) n++;
        return t("Kendi kısaltmalarım (" + n + " değişti)", "My own codes (" + n + " changed)");
    }

    /** Renk listesi: dokununca o rengin kisaltmasi yazilir. */
    private void editCodes(final Button btn) {
        int[] rows = ColorGroups.rows();
        int n = 0;
        for (int r : rows) if (r > 0) n++;
        final int[] cls = new int[n];
        String[] names = new String[n];
        int i = 0;
        for (int r : rows) {
            if (r <= 0) continue;
            cls[i] = r;
            String nm = SymbolPainter.name(r);
            int par = nm.indexOf(" (");
            String own = SymbolPainter.cleanCode(prefs.getString("kod@" + r, null));
            names[i] = (par > 0 ? nm.substring(0, par) : nm) + ":  " + SymbolPainter.code(r)
                    + (own != null ? t("   (asıl " , "   (app ") + SymbolPainter.defaultCode(r) + ")" : "");
            i++;
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle(t("Kendi kısaltmalarım", "My own codes"))
                .setItems(names, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        editOneCode(cls[which], btn);
                    }
                })
                .setNeutralButton(t("Hepsini sıfırla", "Reset all"), new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        SharedPreferences.Editor e = prefs.edit();
                        for (int k = 1; k < SymbolPainter.CODES.length; k++) e.remove("kod@" + k);
                        e.apply();
                        SymbolPainter.load(prefs, null);
                        refreshViews();
                        btn.setText(customText());
                    }
                })
                .setNegativeButton(t("Kapat", "Close"), null)
                .show();
    }

    private void editOneCode(final int c, final Button btn) {
        final android.widget.EditText ed = new android.widget.EditText(this);
        ed.setSingleLine(true);
        ed.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(3)});
        ed.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        ed.setHint(SymbolPainter.defaultCode(c));
        String own = SymbolPainter.cleanCode(prefs.getString("kod@" + c, null));
        if (own != null) ed.setText(own);
        ed.setTextSize(24);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(24), dp(8), dp(24), 0);
        box.addView(ed, new LinearLayout.LayoutParams(-1, -2));
        String nm = SymbolPainter.name(c);
        int par = nm.indexOf(" (");
        new android.app.AlertDialog.Builder(this)
                .setTitle((par > 0 ? nm.substring(0, par) : nm) + t(" için kısaltma (en fazla 3 harf)", ": code (up to 3 letters)"))
                .setView(box)
                .setPositiveButton(t("Tamam", "OK"), new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        String v = SymbolPainter.cleanCode(ed.getText().toString());
                        if (v == null || v.equals(SymbolPainter.defaultCode(c))) prefs.edit().remove("kod@" + c).apply();
                        else prefs.edit().putString("kod@" + c, v).apply();
                        SymbolPainter.load(prefs, null);
                        refreshViews();
                        btn.setText(customText());
                    }
                })
                .setNeutralButton(t("Uygulamanın kodu", "App's code"), new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        prefs.edit().remove("kod@" + c).apply();
                        SymbolPainter.load(prefs, null);
                        refreshViews();
                        btn.setText(customText());
                    }
                })
                .setNegativeButton(t("İptal", "Cancel"), null)
                .show();
    }

    /** "Karistirdigim renkler" dugmesinin yazisi: kac renk secili. */
    private String confusedText() {
        long m = prefs.getLong("karisik", 0L);
        int n = Long.bitCount(m & ~1L);
        return t("Renkleri seç (" + n + " seçili)", "Choose colors (" + n + " chosen)");
    }

    /** Coklu secim penceresi: 30 renk, aile sirasinda (aciktan koyuya). Kirmizi-yesil hazir secimi ve temizle. */
    private void pickConfused(final Button btn) {
        int[] rows = ColorGroups.rows();
        int n = 0;
        for (int r : rows) if (r > 0) n++;
        final int[] cls = new int[n];
        String[] names = new String[n];
        final boolean[] on = new boolean[n];
        long m = prefs.getLong("karisik", 0L);
        int i = 0;
        for (int r : rows) {
            if (r <= 0) continue;
            cls[i] = r;
            String nm = SymbolPainter.name(r);
            int par = nm.indexOf(" (");
            names[i] = (par > 0 ? nm.substring(0, par) : nm) + "  " + SymbolPainter.code(r);
            on[i] = ((m >> r) & 1L) != 0L;
            i++;
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle(t("Karıştırdığım renkler", "Colors I mix up"))
                .setMultiChoiceItems(names, on, new android.content.DialogInterface.OnMultiChoiceClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which, boolean checked) {
                        on[which] = checked;
                    }
                })
                .setPositiveButton(t("Tamam", "OK"), new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        long mm = 0L;
                        for (int k = 0; k < cls.length; k++) if (on[k]) mm |= 1L << cls[k];
                        // 12 Aralik (Hasan: "tum renklerin yanina kutu koy, insanlar kendileri secsin"): renk secip Tamam
                        // deyince suzgec kendiliginden acilir, hic renk secilmezse kapanir (ayrica kutuyu acmak gerekmez).
                        boolean eski = prefs.getBoolean("karisik_on", false);
                        prefs.edit().putLong("karisik", mm).putBoolean("karisik_on", mm != 0L).apply();
                        btn.setText(confusedText());
                        if (eski != (mm != 0L)) recreate(); // kutu dogru gorunsun
                    }
                })
                .setNeutralButton(!Ozellik.HAZIR_SECIM ? null
                                : Ozellik.MAVI_SARI_HAZIR ? HazirSecim.dugme() : t("Kırmızı-yeşil", "Red-green"),
                        new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        if (Ozellik.MAVI_SARI_HAZIR) { // HazirSecim.java: Kirmizi-yesil ya da Mavi-sari listesi
                            HazirSecim.sor(MainActivity.this, new HazirSecim.Sec() {
                                @Override
                                public void sec(int[] renkler) {
                                    hazirUygula(renkler, btn);
                                }
                            });
                            return;
                        }
                        hazirUygula(ColorGroups.RED_GREEN, btn);
                    }
                })
                .setNegativeButton(t("Temizle", "Clear"), new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        boolean eski = prefs.getBoolean("karisik_on", false);
                        prefs.edit().putLong("karisik", 0L).putBoolean("karisik_on", false).apply();
                        btn.setText(confusedText());
                        if (eski) recreate();
                    }
                })
                .show();
    }

    /** Hazir secimi uygular: listedeki renkler secilir, kutu acilir, ekran yeniden kurulur (kutu isaretli gorunsun). */
    private void hazirUygula(int[] renkler, Button btn) {
        long mm = 0L;
        for (int c : renkler) mm |= 1L << c;
        prefs.edit().putLong("karisik", mm).putBoolean("karisik_on", true).apply();
        btn.setText(confusedText());
        recreate(); // kutu isaretli gorunsun
    }

    /** Test icin olan ayarlar (normal kullaniciya gorunmez). */
    private void buildDevSection(LinearLayout dev) {
        label(dev, t("Geliştirici (test) araçları", "Developer (test) tools"), 18, true);
        checkBox(dev, t("Ölçüm yazısını göster", "Show the measurement text"), "olcum", false);
        new Info(dev, t("Düğmenin yanındaki iki kutunun anlamı.", "What the two boxes next to the button mean."),
                "ON/OFF düğmesinin yanında iki kutu var. Soldaki kutu şimdiki değerler (5 satır), "
                        + "sağdaki kutu 1 dakika önceki değerlerdir (ilk dakika boş kalır). Satırlar: tarama = bir taramanın süresi, "
                        + "tarama/sn = saniyede kaç tarama, kare/sn = sistemin saniyede verdiği kare "
                        + "(yanındaki sayılar: pil sıcaklığı derece, sonra uygulamanın kullandığı bellek MB). "
                        + "titreme/dk = son 1 dakikada bir karonun simgesi silinip kısa sürede geri geldi: D = yerine başka şey göründü, "
                        + "T = bir süre bulunamadı (sabit ekranda 0 olmalı; sondaki k138 = simge katmanı 138 piksel kısa). "
                        + "son = en son olan (renk kodu, yer, neden, kaç tarama yoktu).");

        // Sabit etiket (deneme): sinirdaki renkte eski etiketi tut (yalniz Karmasik mod); karsilastirmak icin ac / kapa
        checkBox(dev, t("Deneme: sabit etiket (titremeyi azaltır)", "Test: steady labels (less flicker)"), "sabit", true);
        new Info(dev, t("Sabit etiket ne yapar?", "What do steady labels do?"),
                "Yalnız Karmaşık modda. Bir renk iki rengin sınırındaysa (örneğin turuncu ile kahverengi), ekran azıcık değişince etiket "
                        + "bir şuna bir buna dönmesin diye önceki etiket korunur. Titremeyi azaltması beklenir; çok nadiren eski etiket "
                        + "birkaç tarama fazla kalabilir. Karşılaştırmak için açıp kapatın. Ayar anında geçerli olur.");

        // Test kaydı: taranan kareyi ve bulunan simgeleri saklar (harici ekran kaydı yakalamamızı durdurduğu için)
        checkBox(dev, t("Test kaydı (kareleri sakla)", "Test recording (keep frames)"), "kayit", false);
        new Info(dev, t("Test kaydı ne yapar?", "What does test recording do?"),
                "Açıkken uygulama, taradığı ekranı (kendi simgelerimiz dahil, taramadaki küçük boyutta) her 3 saniyede bir "
                        + "ve titreme ya da çift etiket olunca (öncesiyle birlikte) saklar; yanına bulunan simge listesini, ölçüm yazısını "
                        + "ve cihaz bilgisini yazar. En fazla 250 kare tutulur, eskileri silinir. Ekranda ne varsa kareye girer: "
                        + "mesaj gibi özel şeyler açıkken kapatın. \"Kaydı zip yap\" tek zip dosyasını İndirilenler klasörüne yazar; "
                        + "oradan sohbete ekleyebilirsiniz. Açıkken biraz daha fazla pil kullanır, sadece test için.");
        button(dev, t("Kaydı zip yap (İndirilenler)", "Zip the recording (Downloads)"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Toast.makeText(MainActivity.this, t("Zip hazırlanıyor, bekleyin...", "Preparing the zip, please wait..."),
                        Toast.LENGTH_SHORT).show();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final String r = TestRecorder.zip(MainActivity.this);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                Toast.makeText(MainActivity.this, r, Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                }).start();
            }
        });
        button(dev, t("Kaydı sil", "Delete the recording"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int n = TestRecorder.clear(MainActivity.this);
                Toast.makeText(MainActivity.this, n + t(" dosya silindi", " files deleted"), Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Ayar ekrani arka planda acik kalmisken baska uygulamadan (yuzen dugmeye uzun basinca) gelinirse "Bu uygulama"
        // karti eski uygulamayi gosteriyordu; secimler yanlis uygulamaya yazilirdi (12 Aralik ui-test U20). Yeniden kur.
        if (ErisimKoprusu.built() && !android.text.TextUtils.equals(prefs.getString("son_uyg", null), kurulanSonUyg)) {
            recreate();
            return;
        }
        status.setText(Settings.canDrawOverlays(this)
                ? t("Üstte gösterme izni: VAR", "Display over other apps: ALLOWED")
                : t("Üstte gösterme izni: YOK (1. adımı yap)", "Display over other apps: NOT ALLOWED (do step 1)"));
        if (saveBox != null) saveBox.setChecked(prefs.getBoolean("tasarruf", CaptureService.SAVE_DEFAULT)); // servis kapatmis olabilir
        // "RenkAyirt durdu, yeniden baslatmak icin dokun" bildiriminden gelindi (KilitBildirimi.java): izni hemen sor
        Intent gelen = getIntent();
        if (Ozellik.KILITTE_YENIDEN_BASLAT && gelen != null && gelen.getBooleanExtra(KilitBildirimi.EXTRA, false)) {
            gelen.removeExtra(KilitBildirimi.EXTRA);
            KilitBildirimi.kaldir(this);
            if (Settings.canDrawOverlays(this) && !ErisimKoprusu.built()) {
                try {
                    MediaProjectionManager m = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                    startActivityForResult(m.createScreenCaptureIntent(), REQ_CAPTURE);
                } catch (Exception e) {
                    // izin penceresi acilamadi: kullanici 2. adimla kendisi baslatir
                }
            }
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i); // bildirimden ikinci kez gelince de onResume yeni istegi gorsun
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_CAPTURE) return;
        if (res == RESULT_OK && data != null) {
            Intent s = new Intent(this, CaptureService.class);
            s.putExtra("code", res);
            s.putExtra("data", data);
            startForegroundService(s);
            Toast.makeText(this, t("Başladı. Oyuna geçip ON/OFF düğmesini kullan.",
                    "Started. Switch to your game or app and use the ON/OFF button."), Toast.LENGTH_LONG).show();
            moveTaskToBack(true);
        } else {
            Toast.makeText(this, t("Ekran yakalama izni verilmedi", "Screen capture permission was not given"),
                    Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Renkleri ailelere gore gruplu listeler (ColorGroups): aile basligi, altinda acıktan koyuya renkler.
     * Her satirda rengin tipik gorunumu (daire) ve icinde secili stildeki simge; yaninda renk adi, 3 harfli kod ve sayi.
     */
    static final class LegendView extends View {
        private final Paint shapePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int rowH;
        private final int headH;
        private final int[] rows = ColorGroups.rows();
        private final android.graphics.Path circ = new android.graphics.Path();

        LegendView(Context c) {
            super(c);
            rowH = Math.round(56 * c.getResources().getDisplayMetrics().density);
            headH = Math.round(rowH * 0.7f);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int h = 0;
            for (int row : rows) h += row < 0 ? headH : rowH;
            setMeasuredDimension(View.MeasureSpec.getSize(wSpec), h);
        }

        @Override
        protected void onDraw(Canvas c) {
            SharedPreferences pr = getContext().getSharedPreferences("ayar", Context.MODE_PRIVATE);
            int st = SymbolPainter.normalizeStyle(pr.getInt("stil", SymbolPainter.STYLE_CODE));
            boolean plate = pr.getInt("zemin", 0) == 1;
            float y = 0f;
            for (int row : rows) {
                if (row < 0) { // aile basligi: acik gri serit, kalin yazi
                    bgPaint.setStyle(Paint.Style.FILL);
                    bgPaint.setColor(0xFF3C4043);
                    c.drawRect(0, y, getWidth(), y + headH, bgPaint);
                    textPaint.setFakeBoldText(true);
                    textPaint.setTextSize(rowH * 0.3f);
                    textPaint.setColor(0xFFFFFFFF);
                    String head = ColorGroups.title(row);
                    if (st == SymbolPainter.STYLE_PATTERN) head += "  ·  " + Desen.name(-1 - row);
                    c.drawText(head, rowH * 0.3f, y + headH / 2f + rowH * 0.1f, textPaint);
                    if (pr.getBoolean("alan", true)) { // ailenin alan cizgisi (sagda kisa ornek)
                        circ.reset();
                        circ.moveTo(getWidth() - rowH * 1.6f, y + headH / 2f);
                        circ.lineTo(getWidth() - rowH * 0.25f, y + headH / 2f);
                        RenkCizgisi.drawFamily(c, circ, -1 - row, getResources().getDisplayMetrics().density, shapePaint);
                    }
                    textPaint.setFakeBoldText(false);
                    y += headH;
                    continue;
                }
                float cy = y + rowH / 2f;
                float cx = rowH * 0.6f;
                bgPaint.setStyle(Paint.Style.FILL);
                bgPaint.setColor(0xFF000000 | SymbolPainter.REP_COLORS[row]);
                c.drawCircle(cx, cy, rowH * 0.44f, bgPaint);
                bgPaint.setStyle(Paint.Style.STROKE);
                bgPaint.setStrokeWidth(rowH * 0.02f);
                bgPaint.setColor(0xFF7A7A7A);
                c.drawCircle(cx, cy, rowH * 0.44f, bgPaint); // koyu/siyah daire de secilsin
                bgPaint.setStyle(Paint.Style.FILL);
                if (st == SymbolPainter.STYLE_PATTERN) {
                    circ.reset();
                    circ.addCircle(cx, cy, rowH * 0.43f, android.graphics.Path.Direction.CW);
                    Desen.fill(c, circ, row, getResources().getDisplayMetrics().density, shapePaint);
                } else {
                    SymbolPainter.draw(c, row, st, cx, cy, rowH * 0.3f, shapePaint, plate);
                }
                textPaint.setTextSize(rowH * 0.3f);
                textPaint.setColor(0xFFFFFFFF);
                c.drawText(SymbolPainter.name(row), rowH * 1.3f, cy - rowH * 0.04f, textPaint);
                textPaint.setTextSize(rowH * 0.26f);
                textPaint.setColor(0xFFB0B0B0);
                c.drawText(SymbolPainter.code(row) + ", " + row, rowH * 1.3f, cy + rowH * 0.28f, textPaint);
                y += rowH;
            }
        }
    }
}
