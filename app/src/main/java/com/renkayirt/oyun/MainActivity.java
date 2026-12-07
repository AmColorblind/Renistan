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

/** Izinleri verir, servisi baslatir, simge ayarlarini gosterir. */
public class MainActivity extends Activity {

    private static final int REQ_CAPTURE = 1;
    private static final int REQ_NOTIF = 2;
    private SharedPreferences prefs;
    private TextView status;
    private CheckBox saveBox;
    private LegendView legend;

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
        if (legend != null) legend.invalidate();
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
            b.append(open ? "  daha az" : "  daha fazla");
            b.setSpan(new ForegroundColorSpan(0xFF8AB4F8), from, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            view.setText(b);
        }
    }

    // Mod aciklamalari: kisa (tek satir) ve uzun ("daha fazla")
    private static final String BASIT_SHORT = "Net, düz renkler: bulmaca, düğme, sade ekran.";
    private static final String BASIT_LONG = "Basit: ekrandaki düz renkli kutu, düğme ve şekillerin üstüne simge koyar. "
            + "Hızı sabittir (saniyede yaklaşık 6 tarama). Ekran değişmiyorsa taramayı atlar.";
    private static final String KARMASIK_SHORT = "İç içe renkler: fotoğraf, video, galeri.";
    private static final String KARMASIK_LONG = "Karmaşık: büyük renk alanlarının ortasına simge koyar (beyaz, gri ve siyah dahil). "
            + "Gölgeli koyu bölgeler kendi adını almaz, yanındaki ana renge katılır "
            + "(ör. kırmızı topun koyu kenarı da Kırmızı olur). "
            + "Ekranın 2/3'ünden fazlasını tek renk kaplarsa o renk sağ üst köşedeki kutuda gösterilir. "
            + "Çok hızlı kayan görüntüde simgeler geç gelebilir ya da bir süre eski yerde kalabilir.";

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
        head.setText(snap.photo
                ? "Uygulamanın gördüğü ekran (" + snap.items.size() + " etiket). Sarı çizgi: etiketin ölçtüğü alanın sınırı; "
                        + "ince beyaz: etiket konmayan alanlar (çok küçük ya da sınır dolu: etiket onları kapatırdı). "
                        + "Bir etikete dokun: yalnız onun alanı beyaz boyanır. Tekrar dokun: hepsi."
                : "Uygulamanın gördüğü ekran (" + snap.items.size() + " etiket). Sarı kutu: etiketin ölçtüğü nesne. "
                        + "Bir etikete dokun: yalnız o. Tekrar dokun: hepsi.");
        box.addView(head);
        final SnapshotView sv = new SnapshotView(this, snap);
        box.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button save = new Button(this);
        save.setText("İndirilenler'e kaydet");
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String n = sv.savePng();
                Toast.makeText(MainActivity.this, n != null ? "Kaydedildi: İndirilenler/" + n : "Kaydedilemedi (Android 10 ve üstü gerekir)",
                        Toast.LENGTH_LONG).show();
            }
        });
        Button close = new Button(this);
        close.setText("Kapat");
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
        parent.addView(b);
        return b;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("ayar", Context.MODE_PRIVATE);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF202124);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(32));
        sv.addView(root);

        label(root, "RenkAyırt", 26, true);
        Info intro = new Info(root, "Ekrandaki renklerin üstüne 3 harfli kısaltma koyar. Önce 1., sonra 2. adım.",
                "Ekrandaki renklerin üstüne 3 harfli renk kısaltması (ya da sayı) koyar. "
                + "Önce 1. adımı yap, sonra 2. adımla başlat, sonra oyuna geç. "
                + "Ekranda çıkan yuvarlak ON/OFF düğmesine dokunarak simgeleri açıp kapatırsın. "
                + "Düğmeyi basılı tutarsan bu ekran açılır, sürüklersen yerini değiştirirsin. "
                + "Uygulamayı son uygulamalar listesinden kaydırarak kapatırsan simgeler ve düğme de kapanır.");
        intro.view.setTextSize(15);
        intro.view.setTextColor(0xFFFFFFFF);

        status = label(root, "", 16, true);

        // Olcum goruntusu: yuzen dugmeye uzun basildigi andaki ekranin dondurulmus olcumu
        final Snapshot snap = Snapshot.last;
        if (snap != null && System.currentTimeMillis() - snap.time < 10 * 60 * 1000L) {
            String hm = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(new java.util.Date(snap.time));
            button(root, "Az önceki ekranın ölçümünü göster (" + hm + ")", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showSnapshot(snap);
                }
            });
        } else {
            TextView sHint = label(root, "Ölçüm görüntüsü: bir ekrandayken yüzen düğmeye uzun bas; bu ekran açılır ve "
                    + "en üstte \"ölçümü göster\" düğmesi çıkar.", 13, false);
            sHint.setTextColor(0xFFB0B0B0);
        }

        button(root, "1. Diğer uygulamaların üstünde gösterme iznini ver", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            }
        });
        // Play surumu: erisilebilirlik ile baslat (izin bir kez; her seferinde ekran yakalama izni sorulmaz; simge katmani
        // goruntude olmadigi icin etiket kendini olcmez). GitHub APK'sinda bu bolum yok (servis derlenmez).
        if (ErisimKoprusu.built()) {
            final boolean on = ErisimKoprusu.provider != null;
            note(root, "Önerilen: erişilebilirlik ile çalıştır. İzin bir kez verilir. Ekran görüntüsü yalnız telefonda "
                    + "işlenir; hiçbir şey kaydedilmez ya da gönderilmez (uygulamanın internet izni yok). Saniyede en fazla "
                    + "3 tarama: fotoğraf, oyun ve uygulamalar için yeterli; hızlı video için aşağıdaki ekran yakalamayı kullan.");
            button(root, on ? "2. Başlat (erişilebilirlik)" : "2. Erişilebilirliği aç (bir kez): RenkAyırt renk etiketleri",
                    new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!Settings.canDrawOverlays(MainActivity.this)) {
                        Toast.makeText(MainActivity.this, "Önce 1. adımdaki izni ver", Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (ErisimKoprusu.provider == null) {
                        Toast.makeText(MainActivity.this, "Listeden \"RenkAyırt renk etiketleri\"ni aç, sonra buraya dön",
                                Toast.LENGTH_LONG).show();
                        try {
                            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Ayarlar → Erişilebilirlik bölümünü aç", Toast.LENGTH_LONG).show();
                        }
                        return;
                    }
                    Intent i = new Intent(MainActivity.this, CaptureService.class);
                    i.setAction(CaptureService.ACTION_ERISIM);
                    startService(i);
                    moveTaskToBack(true);
                }
            });
            CheckBox areaBox = new CheckBox(this);
            areaBox.setText("Etiket alanını göster (sarı çizgi)");
            areaBox.setTextColor(0xFFFFFFFF);
            areaBox.setChecked(prefs.getBoolean("alan", true));
            areaBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton b, boolean on) {
                    prefs.edit().putBoolean("alan", on).apply();
                }
            });
            root.addView(areaBox);
            new Info(root, "Etiket alanı ne gösterir?",
                    "Her etiketin ölçtüğü alanın sınırını sarı-siyah ince bir çizgiyle çizer; çizgi algılanan alanın "
                    + "kendi biçimini izler. Yalnız erişilebilirlik ile ve Android 14 ve üstünde çalışır: bu yolda "
                    + "çizgiler uygulamanın gördüğü görüntüye girmez, ölçümü bozmaz. Ekran yakalama ile başlatınca "
                    + "çizilmez (orada yüzen düğmeye uzun basıp \"ölçümü göster\"i kullan). Ayar anında geçerli olur.");
        }
        button(root, ErisimKoprusu.built() ? "Ya da: ekran yakalama ile başlat (hızlı, her seferinde izin sorar)"
                : "2. Başlat (ekran yakalama izni sorulur, TÜM EKRAN seç)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!Settings.canDrawOverlays(MainActivity.this)) {
                    Toast.makeText(MainActivity.this, "Önce 1. adımdaki izni ver", Toast.LENGTH_LONG).show();
                    return;
                }
                MediaProjectionManager m = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                // Android 14+ izin penceresi "Tüm ekran" ve "Tek bir uygulama" seçeneklerini birlikte sunar; ikisi de açık
                // (kullanıcı seçsin). Tek uygulamada takılma / donma / etiket kayması olabilir: ayar ekranındaki nota bak.
                Intent capture = m.createScreenCaptureIntent();
                startActivityForResult(capture, REQ_CAPTURE);
            }
        });
        note(root, "Ekran yalnız telefonda işlenir, kaydedilmez (Test kaydı hariç). Tek uygulama da seçilebilir: takılma, donma, etiket kayması olabilir.");
        button(root, "Durdur", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, CaptureService.class));
                Toast.makeText(MainActivity.this, "Durduruldu", Toast.LENGTH_SHORT).show();
            }
        });

        label(root, "Simge stili", 18, true);
        note(root, "Simge listesi en altta.");
        RadioGroup styles = new RadioGroup(this);
        // Sekil ve harf stilleri kaldirildi (1 Aralik 2026): kayitli deger 2 = sayi, 3 = 3 harf; eski 0 / 1 -> 3 harf
        String[] styleNames = {"3 harf (renk kısaltması)", "Sayılar"};
        int[] styleVals = {SymbolPainter.STYLE_CODE, SymbolPainter.STYLE_NUMBER};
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

        final TextView sizeLabel = label(root, "", 18, true);
        SeekBar size = new SeekBar(this);
        size.setMax(Detector.SIZE_MAX - Detector.SIZE_MIN);
        int curSize = Detector.clampSize(prefs.getInt("boyut", 100));
        size.setProgress(curSize - Detector.SIZE_MIN);
        sizeLabel.setText("Simge boyutu: %" + curSize);
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                int v = Detector.SIZE_MIN + progress;
                sizeLabel.setText("Simge boyutu: %" + v);
                prefs.edit().putInt("boyut", v).apply();
                refreshViews();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) { }

            @Override
            public void onStopTrackingTouch(SeekBar s) { }
        });
        root.addView(size);

        label(root, "Simge zemini", 18, true);
        addRadios(root, new String[]{"Çerçeve (açık simge, siyah kenarlık)", "Sarı plaka (sarı zemine siyah simge)"},
                "zemin", 500, 0);
        new Info(root, "Sarı plaka her renkte net okunur.",
                "Çerçeve: koyu renklerde çok net. Sarı plaka: sarı zemine siyah yazı; "
                + "açık ya da koyu her renkte net okunur (sarı, renk körlerinin de iyi seçtiği bir renktir). "
                + "En alttaki simge listesinde ikisini de görebilirsin.");

        // Renk avcisi: yalniz bir renk ailesine simge koy (ekran sadelesir; "kirmizilar nerede?")
        label(root, "Renk avcısı", 18, true);
        Spinner huntPick = new Spinner(this);
        String[] huntOpts = new String[ColorGroups.TITLES.length + 1];
        huntOpts[0] = "Kapalı (tüm renkler)";
        for (int i = 0; i < ColorGroups.TITLES.length; i++) huntOpts[i + 1] = "Sadece " + ColorGroups.TITLES[i];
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
        new Info(root, "Bir aile seçersen yalnız o renklere simge konur.",
                "Örneğin \"Sadece Kırmızılar\": yalnız Gül, Somon ve Kırmızı alanlara simge konur, diğer renkler boş kalır. "
                + "Ekran sadeleşir, \"kırmızılar nerede?\" sorusu tek bakışta cevaplanır, telefon da daha az çizer. "
                + "Ailelerin üyeleri en alttaki simge listesinde yazar. Ayar anında geçerli olur.");

        // Bozuk sanilmasin: hangi renkler neden etiketlenmez (7 Aralik, Hasan)
        new Info(root, "Bazı renkler neden etiketlenmez?",
                "• Etiket, rengin yeterince büyük tek parça olduğu yere konur. Yaklaşık 2 milimetreden küçük renk "
                + "parçaları (küçük uygulama simgelerinin içi, ince yazılar, çizgiler) etiketlenmez: etiket onları "
                + "tamamen kapatırdı. Fotoğrafı iki parmakla büyütünce etiketler gelir.\n"
                + "• Siyah ve gri için ekranda en fazla 2 etiket konur (kalabalık olmasın).\n"
                + "• Yoğunluk (Az / Orta / Çok) ekrandaki en fazla etiket sayısıdır: 12 / 40 / 120.\n"
                + "• Renk avcısı açıksa yalnız seçilen aile gösterilir; yüzen düğmede ailenin kısaltması yazar.\n"
                + "• Ekran hızla değişirken etiketler kısa süre kaybolur, ekran durunca yeniden gelir.\n"
                + "• Basit mod yalnız net, düz renkli nesneleri etiketler; fotoğraf ve videoda Karmaşık modu seç.\n"
                + "• Bir etiketin ekranda hangi alanı ölçtüğünü görmek için yüzen düğmeye uzun bas, en üstteki "
                + "\"ölçümü göster\"e dokun.");

        // Mod: Basit (net, düz renkler) ya da Karmaşık (iç içe renkler, video). Yoğunluk ve hız yalnız Karmaşık'ta görünür;
        // Basit'in hızı sabittir (CaptureService.GAP_BASE_MS).
        label(root, "Mod", 18, true);
        final LinearLayout karmasik = new LinearLayout(this);
        karmasik.setOrientation(LinearLayout.VERTICAL);
        final Info[] modeInfoRef = new Info[1];
        final Pick modePick = new Pick() {
            @Override
            public void picked(int index) {
                karmasik.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
                if (modeInfoRef[0] != null) {
                    if (index == 1) modeInfoRef[0].set(KARMASIK_SHORT, KARMASIK_LONG);
                    else modeInfoRef[0].set(BASIT_SHORT, BASIT_LONG);
                }
            }
        };
        addRadios(root, new String[]{"Basit", "Karmaşık"}, "mod", 300, 0, modePick);
        modeInfoRef[0] = new Info(root, BASIT_SHORT, BASIT_LONG);
        root.addView(karmasik);

        label(karmasik, "Simge yoğunluğu", 18, true);
        addRadios(karmasik, new String[]{"Az (en büyük alanların 8'de biri)", "Orta (yarısı)",
                "Çok (hepsi) - ısınabilir, takılabilir"}, "yogun", 400, 1);
        new Info(karmasik, "Çok: ekran simgeyle dolar, ısınabilir.",
                "Simgeler en büyük renk alanından başlayarak konur. "
                + "Ekranda en fazla: Az 12, Orta 40, Çok 120 simge. "
                + "Çok: ekran simgeyle dolar, telefonu daha çok yorar; ısınma ya da takılma olabilir. "
                + "Isınırsa Az veya Orta'ya dön.");

        label(karmasik, "Yenileme hızı", 18, true);
        addRadios(karmasik, new String[]{"Normal (6/sn)", "Aşırı (12/sn) - ısınabilir, pil çabuk biter"}, "hizk", 200, 0,
                new Pick() {
                    @Override
                    public void picked(int index) {
                        if (index == 1) {
                            Toast.makeText(MainActivity.this, "Aşırı hız: telefon ısınabilir, pil çabuk biter.",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
        new Info(karmasik, "Aşırı: video gibi hızlı görüntü için; ısınır.",
                "Normal: saniyede yaklaşık 6 tarama. Aşırı: saniyede yaklaşık 12 tarama; hızlı değişen görüntüde (video) "
                + "simgeler daha çabuk yenilenir ama telefon ısınır, pil çabuk biter. "
                + "Telefon çok ısınırsa uygulama kendiliğinden yavaşlar. Isınırsa Normal'e dön. "
                + "Ekran değişmiyorsa tarama atlanır; bu yüzden hız yalnız hareketli görüntüde fark yaratır.");
        modePick.picked(prefs.getInt("mod", 0) == 1 ? 1 : 0);

        saveBox = new CheckBox(this);
        saveBox.setText("Güç tasarrufu modu (deneysel)");
        saveBox.setTextColor(0xFFFFFFFF);
        saveBox.setChecked(prefs.getBoolean("tasarruf", CaptureService.SAVE_DEFAULT));
        saveBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean("tasarruf", on).apply();
            }
        });
        root.addView(saveBox);
        new Info(root, "Kareler arasında yakalamayı durdurur.",
                "Kareler arasında ekran yakalamayı durdurur, telefon daha az ısınır. "
                + "Bu telefonda çalışmazsa kendi kendine kapanır.");

        CheckBox statBox = new CheckBox(this);
        statBox.setText("Ölçüm yazısını göster");
        statBox.setTextColor(0xFFFFFFFF);
        statBox.setChecked(prefs.getBoolean("olcum", true));
        statBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean("olcum", on).apply();
            }
        });
        root.addView(statBox);
        new Info(root, "Düğmenin yanındaki iki kutunun anlamı.",
                "ON/OFF düğmesinin yanında iki kutu var. Soldaki kutu şimdiki değerler (5 satır), "
                + "sağdaki kutu 1 dakika önceki değerlerdir (ilk dakika boş kalır). Satırlar: tarama = bir taramanın süresi, "
                + "tarama/sn = saniyede kaç tarama, kare/sn = sistemin saniyede verdiği kare "
                + "(yanındaki sayılar: pil sıcaklığı derece, sonra uygulamanın kullandığı bellek MB). "
                + "titreme/dk = son 1 dakikada bir karonun simgesi silinip kısa sürede geri geldi: D = yerine başka şey göründü, "
                + "T = bir süre bulunamadı (sabit ekranda 0 olmalı; sondaki k138 = simge katmanı 138 piksel kısa). "
                + "son = en son olan (renk kodu, yer, neden, kaç tarama yoktu).");

        // Sabit etiket (deneme): sinirdaki renkte eski etiketi tut (yalniz Karmasik mod); karsilastirmak icin ac / kapa
        CheckBox stickyBox = new CheckBox(this);
        stickyBox.setText("Deneme: sabit etiket (titremeyi azaltır)");
        stickyBox.setTextColor(0xFFFFFFFF);
        stickyBox.setChecked(prefs.getBoolean("sabit", true));
        stickyBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean("sabit", on).apply();
            }
        });
        root.addView(stickyBox);
        new Info(root, "Sabit etiket ne yapar?",
                "Yalnız Karmaşık modda. Bir renk iki rengin sınırındaysa (örneğin turuncu ile kahverengi), ekran azıcık değişince etiket "
                + "bir şuna bir buna dönmesin diye önceki etiket korunur. Titremeyi azaltması beklenir; çok nadiren eski etiket "
                + "birkaç tarama fazla kalabilir. Karşılaştırmak için açıp kapatın. Ayar anında geçerli olur.");

        // Test kaydı: taranan kareyi ve bulunan simgeleri saklar (harici ekran kaydı yakalamamızı durdurduğu için)
        CheckBox recBox = new CheckBox(this);
        recBox.setText("Test kaydı (kareleri sakla)");
        recBox.setTextColor(0xFFFFFFFF);
        recBox.setChecked(prefs.getBoolean("kayit", false));
        recBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean("kayit", on).apply();
            }
        });
        root.addView(recBox);
        new Info(root, "Test kaydı ne yapar?",
                "Açıkken uygulama, taradığı ekranı (kendi simgelerimiz dahil, taramadaki küçük boyutta) her 3 saniyede bir "
                + "ve titreme ya da çift etiket olunca (öncesiyle birlikte) saklar; yanına bulunan simge listesini, ölçüm yazısını "
                + "ve cihaz bilgisini yazar. En fazla 250 kare tutulur, eskileri silinir. Ekranda ne varsa kareye girer: "
                + "mesaj gibi özel şeyler açıkken kapatın. \"Kaydı zip yap\" tek zip dosyasını İndirilenler klasörüne yazar; "
                + "oradan sohbete ekleyebilirsiniz. Açıkken biraz daha fazla pil kullanır, sadece test için.");
        button(root, "Kaydı zip yap (İndirilenler)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Toast.makeText(MainActivity.this, "Zip hazırlanıyor, bekleyin...", Toast.LENGTH_SHORT).show();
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
        button(root, "Kaydı sil", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int n = TestRecorder.clear(MainActivity.this);
                Toast.makeText(MainActivity.this, n + " dosya silindi", Toast.LENGTH_SHORT).show();
            }
        });

        TextView verInfo = label(root, "Sürüm: " + versionText(), 13, false);
        verInfo.setTextColor(0xFFB0B0B0);
        note(root, "© 2026 AmColorblind · GPL-3.0 (ücretsiz, açık kaynak)");

        // Yalniz ayri DENEY uygulamasinda (com.renkayirt.oyun.deney, tools/deney/hazirla.py): erisilebilirlik ile temiz ekran goruntusu
        if (getPackageName().endsWith(".deney")) {
            label(root, "Deney: temiz ekran görüntüsü (Android 14 ve üstü)", 18, true);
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

        label(root, "Simge listesi", 18, true);
        new Info(root, "Siyah ve Gri sadece Karmaşık modunda.",
                "Renkler ailelere göre gruplu, her ailede açıktan koyuya sıralı. "
                + "Satırda renk adı, 3 harfli kod ve sayı yazar. "
                + "Daire içindeki renk, o rengin tipik görünümüdür. "
                + "Siyah ve Gri sadece Karmaşık modunda kullanılır.");
        legend = new LegendView(this);
        root.addView(legend);

        setContentView(sv);
        fitSystemBars(sv);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        status.setText(Settings.canDrawOverlays(this)
                ? "Üstte gösterme izni: VAR"
                : "Üstte gösterme izni: YOK (1. adımı yap)");
        if (saveBox != null) saveBox.setChecked(prefs.getBoolean("tasarruf", CaptureService.SAVE_DEFAULT)); // servis kapatmis olabilir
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
            Toast.makeText(this, "Başladı. Oyuna geçip ON/OFF düğmesini kullan.", Toast.LENGTH_LONG).show();
            moveTaskToBack(true);
        } else {
            Toast.makeText(this, "Ekran yakalama izni verilmedi", Toast.LENGTH_LONG).show();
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
                    c.drawText(ColorGroups.title(row), rowH * 0.3f, y + headH / 2f + rowH * 0.1f, textPaint);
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
                SymbolPainter.draw(c, row, st, cx, cy, rowH * 0.3f, shapePaint, plate);
                textPaint.setTextSize(rowH * 0.3f);
                textPaint.setColor(0xFFFFFFFF);
                c.drawText(SymbolPainter.NAMES[row], rowH * 1.3f, cy - rowH * 0.04f, textPaint);
                textPaint.setTextSize(rowH * 0.26f);
                textPaint.setColor(0xFFB0B0B0);
                c.drawText(SymbolPainter.CODES[row] + ", " + row, rowH * 1.3f, cy + rowH * 0.28f, textPaint);
                y += rowH;
            }
        }
    }
}
