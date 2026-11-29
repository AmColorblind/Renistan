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
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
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

    /** Tek secimli liste: kayitli deger SharedPreferences'ta key ile durur, dugme kimlikleri base + sira. */
    private void addRadios(LinearLayout parent, String[] names, final String key, final int base, int def) {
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
            }
        });
        parent.addView(g);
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

        label(root, "RenkAyırt Oyun", 26, true);
        label(root, "Ekrandaki renklerin üstüne küçük şekil, harf, sayı veya 3 harfli renk kısaltması koyar. "
                + "Önce 1. adımı yap, sonra 2. adımla başlat, sonra oyuna geç. "
                + "Ekranda çıkan yuvarlak ON/OFF düğmesine dokunarak simgeleri açıp kapatırsın. "
                + "Düğmeyi basılı tutarsan bu ekran açılır, sürüklersen yerini değiştirirsin. "
                + "Uygulamayı son uygulamalar listesinden kaydırarak kapatırsan simgeler ve düğme de kapanır.", 15, false);

        status = label(root, "", 16, true);

        button(root, "1. Diğer uygulamaların üstünde gösterme iznini ver", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            }
        });
        button(root, "2. Başlat (ekran yakalama izni sorulur, TÜM EKRAN seç)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!Settings.canDrawOverlays(MainActivity.this)) {
                    Toast.makeText(MainActivity.this, "Önce 1. adımdaki izni ver", Toast.LENGTH_LONG).show();
                    return;
                }
                MediaProjectionManager m = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                startActivityForResult(m.createScreenCaptureIntent(), REQ_CAPTURE);
            }
        });
        button(root, "Durdur", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, CaptureService.class));
                Toast.makeText(MainActivity.this, "Durduruldu", Toast.LENGTH_SHORT).show();
            }
        });

        label(root, "Simge stili", 18, true);
        RadioGroup styles = new RadioGroup(this);
        String[] styleNames = {"Şekiller", "Harfler", "Sayılar", "3 harf (renk kısaltması)"};
        int curStyle = prefs.getInt("stil", 0);
        for (int i = 0; i < styleNames.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(styleNames[i]);
            rb.setTextColor(0xFFFFFFFF);
            rb.setId(100 + i);
            styles.addView(rb);
            if (i == curStyle) rb.setChecked(true);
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
        size.setMax(100);
        int curSize = prefs.getInt("boyut", 100);
        size.setProgress(curSize - 60);
        sizeLabel.setText("Simge boyutu: %" + curSize);
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                int v = 60 + progress;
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
        addRadios(root, new String[]{"Çerçeve (açık simge, siyah kenarlık)", "Koyu plaka (koyu zemine beyaz simge)"},
                "zemin", 500, 0);
        TextView plateInfo = label(root, "Çerçeve: şimdiki görünüm. Koyu plaka: simge koyu bir zeminin üstüne beyaz yazılır; "
                + "beyaz ya da siyah zeminde de net okunur. En alttaki simge listesinde ikisini de görebilirsin.", 13, false);
        plateInfo.setTextColor(0xFFB0B0B0);

        label(root, "Mod", 18, true);
        addRadios(root, new String[]{"Basit (oyun, düğme, sade ekran)",
                "Fotoğraf / karmaşık ekran (fotoğraf, video, galeri)"}, "mod", 300, 0);
        TextView modeInfo = label(root, "Basit: şimdiki gibi, sık tarar. "
                + "Fotoğraf: büyük renk alanlarının ortasına simge koyar (beyaz, gri ve siyah dahil), 3 kat seyrek tarar, "
                + "telefon daha az yorulur. Gölgeli koyu bölgeler kendi adını almaz, yanındaki ana renge katılır "
                + "(ör. kırmızı topun koyu kenarı da Kırmızı olur). "
                + "Ekranın 2/3'ünden fazlasını tek renk kaplarsa o renk sağ üst köşedeki kutuda gösterilir.", 13, false);
        modeInfo.setTextColor(0xFFB0B0B0);

        label(root, "Simge yoğunluğu (sadece Fotoğraf modunda)", 18, true);
        addRadios(root, new String[]{"Az (en büyük alanların 8'de biri)", "Orta (yarısı)",
                "Çok (hepsi) - ısınabilir, takılabilir"}, "yogun", 400, 1);
        TextView denseInfo = label(root, "Simgeler en büyük renk alanından başlayarak konur. "
                + "Ekranda en fazla: Az 12, Orta 40, Çok 120 simge. "
                + "Çok: ekran simgeyle dolar, telefonu daha çok yorar; ısınma ya da takılma olabilir. "
                + "Isınırsa Az veya Orta'ya dön.", 13, false);
        denseInfo.setTextColor(0xFFB0B0B0);

        label(root, "Yenileme hızı", 18, true);
        RadioGroup speeds = new RadioGroup(this);
        String[] speedNames = {"Yavaş (serin, 4/sn)", "Orta (6/sn)", "Hızlı (10/sn, ısıtır)"};
        int curSpeed = prefs.getInt("hiz", 1);
        for (int i = 0; i < speedNames.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(speedNames[i]);
            rb.setTextColor(0xFFFFFFFF);
            rb.setId(200 + i);
            speeds.addView(rb);
            if (i == curSpeed) rb.setChecked(true);
        }
        speeds.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup g, int id) {
                prefs.edit().putInt("hiz", id - 200).apply();
            }
        });
        root.addView(speeds);
        TextView speedInfo = label(root, "Fotoğraf modunda tarama bunun 3 kat seyreğidir.", 13, false);
        speedInfo.setTextColor(0xFFB0B0B0);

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
        TextView saveInfo = label(root, "Kareler arasında ekran yakalamayı durdurur, telefon daha az ısınır. "
                + "Bu telefonda çalışmazsa kendi kendine kapanır.", 13, false);
        saveInfo.setTextColor(0xFFB0B0B0);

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
        TextView statInfo = label(root, "ON/OFF düğmesinin yanındaki 5 satır: tarama = bir taramanın süresi, "
                + "tarama/sn = saniyede kaç tarama, kare/sn = sistemin saniyede verdiği kare "
                + "(yanındaki sayı pil sıcaklığı, derece). "
                + "titreme = bir karonun simgesi silinip kısa sürede geri geldi: D = yerine başka şey göründü, "
                + "T = bir süre bulunamadı. son = en son olan (harf, yer, neden, kaç tarama yoktu).", 13, false);
        statInfo.setTextColor(0xFFB0B0B0);

        TextView verInfo = label(root, "Sürüm: " + versionText(), 13, false);
        verInfo.setTextColor(0xFFB0B0B0);

        label(root, "Deney: temiz ekran görüntüsü (Android 14 ve üstü)", 18, true);
        TextView probeInfo = label(root, "Erişilebilirlik servisi, simgelerimizi görmeden uygulamanın kendi "
                + "penceresinin görüntüsünü alabiliyor mu diye dener. Sol üstte küçük bir önizleme çıkar "
                + "(dokunursan kapanır), 3 dakika sonra kendi durur. Önizlemede simge yoksa yöntem işe yarıyor "
                + "demektir. Hiçbir şey kaydedilmez ya da gönderilmez.\n\n"
                + "Adımlar: 1) Düğmeye bas, açılan listeden RenkAyırt'ı aç. "
                + "2) \"Kısıtlı ayar\" çıkarsa: Ayarlar → Uygulamalar → RenkAyırt → sağ üst ⋮ → "
                + "Kısıtlı ayara izin ver (yol telefona göre değişebilir), sonra tekrar aç. "
                + "3) Buraya dönüp düğmeye tekrar bas, simgeleri açıp Reels'e geç. İş bitince servisi kapat.", 13, false);
        probeInfo.setTextColor(0xFFB0B0B0);
        button(root, "Deneyi başlat (erişilebilirlik)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startProbe();
            }
        });

        label(root, "Simge listesi", 18, true);
        TextView legendInfo = label(root, "Renkler ailelere göre gruplu, her ailede açıktan koyuya sıralı. "
                + "Satırda renk adı, 3 harfli kod ve sayı yazar. "
                + "Daire içindeki renk, o rengin tipik görünümüdür. "
                + "Siyah ve Gri sadece Fotoğraf modunda kullanılır.", 13, false);
        legendInfo.setTextColor(0xFFB0B0B0);
        legend = new LegendView(this);
        root.addView(legend);

        setContentView(sv);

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

    /** Erisilebilirlik denemesi: servis aciksa 3 dakikalik deneyi baslatir, kapaliysa erisilebilirlik ayarlarini acar. */
    private void startProbe() {
        if (Build.VERSION.SDK_INT < 34) {
            Toast.makeText(this, "Bu deney Android 14 ve üstü ister (bu telefon: Android " + Build.VERSION.RELEASE + ")",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (AccessProbeService.restart()) {
            Toast.makeText(this, "Deney başladı (3 dk). Simgeleri açıp Reels'e geç, sol üstteki önizlemeye bak.",
                    Toast.LENGTH_LONG).show();
            moveTaskToBack(true);
            return;
        }
        Toast.makeText(this, "Önce listeden RenkAyırt'ı aç, sonra buraya dönüp düğmeye tekrar bas.",
                Toast.LENGTH_LONG).show();
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Exception e) {
            Toast.makeText(this, "Ayarlar açılamadı. Elle aç: Ayarlar → Erişilebilirlik", Toast.LENGTH_LONG).show();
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
            int st = pr.getInt("stil", 0);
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
