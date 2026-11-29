package com.renkayirt.oyun;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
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

import java.util.Collections;
import java.util.List;

/** Izinleri verir, servisi baslatir, simge ayarlarini gosterir. */
public class MainActivity extends Activity {

    private static final int REQ_CAPTURE = 1;
    private static final int REQ_NOTIF = 2;
    private SharedPreferences prefs;
    private TextView status;
    private CheckBox saveBox;
    private PreviewView preview;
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

    /** Ayar degisince onizleme ve simge listesi yeniden cizilir (tarama yapmaz, sadece cizim). */
    private void refreshViews() {
        if (preview != null) preview.invalidate();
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
                + "beyaz ya da siyah zeminde de net okunur. Üstteki önizlemede ikisini de deneyebilirsin.", 13, false);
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

        label(root, "Simge listesi", 18, true);
        TextView legendInfo = label(root, "Siyah ve Gri sadece Fotoğraf modunda kullanılır. "
                + "Daire içindeki renk, o rengin tipik görünümüdür.", 13, false);
        legendInfo.setTextColor(0xFFB0B0B0);
        legend = new LegendView(this);
        root.addView(legend);

        // Sayfa: ustte sabit onizleme (kaydirilmaz), altta ayarlar
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFF202124);
        preview = new PreviewView(this);
        page.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView previewInfo = new TextView(this);
        previewInfo.setText("Önizleme: sol yarı siyah, sağ yarı beyaz zemin. Sağ üstteki kutu: ekranın çoğunu kaplayan renk.");
        previewInfo.setTextSize(11);
        previewInfo.setTextColor(0xFFB0B0B0);
        previewInfo.setPadding(dp(12), dp(3), dp(12), dp(3));
        page.addView(previewInfo);
        page.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(page);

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

    /** Tum renklerin simgesini ve adini listeler. Her satirda rengin tipik gorunumu (daire) ve ustunde simge. */
    static final class LegendView extends View {
        private final Paint shapePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int rowH;

        LegendView(Context c) {
            super(c);
            rowH = Math.round(56 * c.getResources().getDisplayMetrics().density);
            textPaint.setColor(0xFFFFFFFF);
            textPaint.setTextSize(rowH * 0.32f);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            setMeasuredDimension(View.MeasureSpec.getSize(wSpec), rowH * Detector.NCLS);
        }

        @Override
        protected void onDraw(Canvas c) {
            SharedPreferences pr = getContext().getSharedPreferences("ayar", Context.MODE_PRIVATE);
            int st = pr.getInt("stil", 0);
            boolean plate = pr.getInt("zemin", 0) == 1;
            for (int k = 1; k <= Detector.NCLS; k++) {
                float cy = (k - 1) * rowH + rowH / 2f;
                float cx = rowH * 0.6f;
                bgPaint.setColor(0xFF000000 | SymbolPainter.REP_COLORS[k]);
                c.drawCircle(cx, cy, rowH * 0.44f, bgPaint);
                bgPaint.setStyle(Paint.Style.STROKE);
                bgPaint.setStrokeWidth(rowH * 0.02f);
                bgPaint.setColor(0xFF7A7A7A);
                c.drawCircle(cx, cy, rowH * 0.44f, bgPaint); // koyu/siyah daire de secilsin
                bgPaint.setStyle(Paint.Style.FILL);
                SymbolPainter.draw(c, k, st, cx, cy, rowH * 0.3f, shapePaint, plate);
                String detail = SymbolPainter.SHAPE_NAMES[k] + ", " + SymbolPainter.LETTERS[k] + ", " + k
                        + ", " + SymbolPainter.CODES[k];
                textPaint.setTextSize(rowH * 0.3f);
                textPaint.setColor(0xFFFFFFFF);
                c.drawText(SymbolPainter.NAMES[k], rowH * 1.3f, cy - rowH * 0.04f, textPaint);
                textPaint.setTextSize(rowH * 0.24f);
                textPaint.setColor(0xFFB0B0B0);
                c.drawText(detail, rowH * 1.3f, cy + rowH * 0.28f, textPaint);
            }
        }
    }

    /**
     * Ustte sabit duran onizleme: yarisi siyah, yarisi beyaz zeminde golgeli renkli toplar. Simgelerin yeri
     * Fotograf modunun gercek mantigiyla (PhotoDetector) bir kez bulunur; sonra sadece cizilir, hic tarama yok.
     * Simge stili, boyutu ve zemini ayarlardan okunur, her degisiklikte yeniden cizilir.
     */
    static final class PreviewView extends View {
        private static final int SW = 360, SH = 140; // yakalama olcegi: gercek ekranin 360 piksellik kucuk hali
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF dst = new RectF();
        private final float[] rect = new float[4];
        private final SharedPreferences pr;
        private Bitmap bmp;
        private List<Detector.Item> items = Collections.emptyList();

        PreviewView(Context c) {
            super(c);
            pr = c.getSharedPreferences("ayar", Context.MODE_PRIVATE);
            build();
        }

        private static void ball(Canvas c, Paint p, float cx, float cy, float r, int rgb) {
            int mid = 0xFF000000 | rgb;
            int edge = 0xFF000000 | (((rgb >> 16) & 255) * 38 / 100) << 16 | (((rgb >> 8) & 255) * 38 / 100) << 8
                    | ((rgb & 255) * 38 / 100);
            p.setShader(new RadialGradient(cx - r * 0.3f, cy - r * 0.3f, r * 1.5f, new int[]{mid, mid, edge},
                    new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, p);
            p.setShader(null);
        }

        private void build() {
            bmp = Bitmap.createBitmap(SW, SH, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(0xFF0A0A0A);
            c.drawRect(0, 0, SW / 2f, SH, p);
            p.setColor(0xFFF4F4F4);
            c.drawRect(SW / 2f, 0, SW, SH, p);
            // sari, yesil, mavi, kirmizi | turuncu, mor, turkuaz, fusya
            int[] cls = {Detector.YELLOW, Detector.GREEN, Detector.BLUE, Detector.DKRED,
                    Detector.ORANGE, Detector.PURPLE, Detector.TEAL, Detector.MAGENTA};
            float[] xs = {40, 125, 40, 125, 225, 285, 225, 285};
            float[] ys = {42, 42, 100, 100, 42, 42, 100, 100};
            for (int i = 0; i < 8; i++) ball(c, p, xs[i], ys[i], 25f, SymbolPainter.REP_COLORS[cls[i]]);
            int[] px = new int[SW * SH];
            bmp.getPixels(px, 0, SW, 0, 0, SW, SH);
            items = new PhotoDetector(SW, SH).detect(px, PhotoDetector.ALL);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = View.MeasureSpec.getSize(wSpec);
            setMeasuredDimension(w, Math.round(w * SH / (float) SW));
        }

        @Override
        protected void onDraw(Canvas c) {
            float sx = getWidth() / (float) SW, sy = getHeight() / (float) SH;
            dst.set(0, 0, getWidth(), getHeight());
            c.drawBitmap(bmp, null, dst, bmpPaint);
            int st = pr.getInt("stil", 0);
            boolean plate = pr.getInt("zemin", 0) == 1;
            float sf = pr.getInt("boyut", 100) / 100f;
            for (Detector.Item it : items) {
                float r = Detector.symbolRadius(it, sf) * sx;
                if (r < 6f) continue;
                SymbolPainter.draw(c, it.cls, st, it.x * sx, it.y * sy, r, paint, plate);
            }
            // Kose kutusu (ekranin cogunu kaplayan renk): ornek olarak Kirmizi
            PhotoDetector.badgeRect(SW, SH, rect);
            float l = rect[0] * sx, t = rect[1] * sy, rr = rect[2] * sx, bt = rect[3] * sy;
            float side = rr - l;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xD0101010);
            c.drawRoundRect(l, t, rr, bt, side * 0.18f, side * 0.18f, paint);
            SymbolPainter.draw(c, Detector.DKRED, st, (l + rr) / 2f, (t + bt) / 2f, side * 0.3f, paint, plate);
        }
    }
}
