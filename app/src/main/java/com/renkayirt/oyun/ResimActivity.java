package com.renkayirt.oyun;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.MediaStore;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;

/**
 * Resim modu: galeriden secilen ya da baska uygulamadan "Paylas -> RenkAyirt" ile gelen resimdeki renklere etiket
 * (ya da desen) konur. Iki parmakla buyutup kaydirinca gorunen kisim yeniden etiketlenir (kucuk ayrintilar buyuyunce
 * etiket alir). Dokunulan noktanin rengi altta. Etiketli hali galeriye kaydedilebilir ya da gonderilebilir.
 * Resim yalniz telefonda islenir; izin gerekmez (secici / paylasim gecici okuma izni verir).
 */
public class ResimActivity extends Activity {
    private static final int REQ_PICK = 51;
    private static final int SHORT = 360;           // tarama karesinin genisligi
    private static final int MAX_SIDE = 2400;       // yuklenen resmin en uzun kenari (bellek)
    private static final long SETTLE_MS = 180;      // hareket bitince bu kadar bekle, sonra tara

    private SharedPreferences prefs;
    private FrameLayout root;
    private FrameLayout stage;
    private ImgView img;
    private OverlayView ov;
    private TextView readout;
    private LinearLayout bar;
    private HandlerThread workThread;
    private Handler workH;

    private Bitmap photo;
    private final Matrix mx = new Matrix();
    private final float[] mv = new float[9];
    private volatile KareEtiket lab;
    private volatile int[] capPx;
    private volatile int capW, capH;
    private float probeX = -1f, probeY = -1f;     // gorunumde oran; -1: nokta yok
    private volatile int scanGen;
    private boolean picking;
    private volatile boolean sameMode;           // ayni rengi bul
    private volatile int sameCls;
    private Button sameBtn;
    private Seslendir ses;                       // Ozellik.SESLI_SOYLE: dokunulan rengin adi sesli (null: kapali)

    private static String t(String tr, String en) {
        return Dil.t(tr, en);
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("ayar", Context.MODE_PRIVATE);
        Dil.load(prefs);
        if (Ozellik.SESLI_SOYLE) ses = new Seslendir(this);
        buildUi();
        workThread = new HandlerThread("resim");
        workThread.start();
        workH = new Handler(workThread.getLooper());
        Uri u = imageUri(getIntent());
        if (u != null) load(u);
        else if (b == null) pick();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        Uri u = imageUri(i);
        if (u != null) load(u);
    }

    @Override
    protected void onResume() {
        super.onResume();
        CaptureService.kameraAcik = true; // ekran etiketleri resmin ustune ikinci kez konmasin
    }

    @Override
    protected void onPause() {
        CaptureService.kameraAcik = false;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (Ozellik.SESLI_SOYLE && ses != null) ses.kapat(); // konusma motorunu birak
        if (workThread != null) workThread.quitSafely();
        super.onDestroy();
    }

    private static Uri imageUri(Intent i) {
        if (i == null) return null;
        if (Intent.ACTION_SEND.equals(i.getAction())) {
            Object o = i.getParcelableExtra(Intent.EXTRA_STREAM);
            if (o instanceof Uri) return (Uri) o;
            if (i.getClipData() != null && i.getClipData().getItemCount() > 0) return i.getClipData().getItemAt(0).getUri();
            return null;
        }
        if (Intent.ACTION_VIEW.equals(i.getAction())) return i.getData();
        return null;
    }

    private void pick() {
        picking = true;
        Intent i;
        if (Build.VERSION.SDK_INT >= 33) {
            i = new Intent(MediaStore.ACTION_PICK_IMAGES); // sistemin resim secicisi: izin gerekmez
        } else {
            i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
        }
        try {
            startActivityForResult(i, REQ_PICK);
        } catch (Exception e) {
            picking = false;
            readout.setText(t("Resim seçici açılamadı.", "Could not open the picture picker."));
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK) return;
        picking = false;
        if (res == RESULT_OK && data != null && data.getData() != null) load(data.getData());
        else if (photo == null) finish(); // hic resim yokken vazgecildi
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        stage = new FrameLayout(this);
        img = new ImgView(this);
        stage.addView(img, new FrameLayout.LayoutParams(-1, -1));
        ov = new OverlayView(this);
        stage.addView(ov, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, -1);
        root.addView(stage, sp);

        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(0xE0101010);
        int pad = (int) dp(10);
        bar.setPadding(pad, pad, pad, pad);
        readout = new TextView(this);
        readout.setTextColor(0xFFFFFFFF);
        readout.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        readout.setText(t("Resim açılıyor…", "Opening picture…"));
        bar.addView(readout);
        TextView hint = new TextView(this);
        hint.setTextColor(0xFFBBBBBB);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setText(t("Rengini öğrenmek istediğin yere dokun. İki parmakla büyüt: küçük yerler de etiket alır.",
                "Tap where you want to know the color. Zoom with two fingers: small spots get labels too."));
        bar.addView(hint);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        rowButton(row, t("Başka resim", "Other picture"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pick();
            }
        });
        sameBtn = rowButton(row, t("Aynı renk", "Same color"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setSameMode(!sameMode);
            }
        });
        rowButton(row, t("Kaydet", "Save"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveLabeled(false);
            }
        });
        rowButton(row, t("Gönder", "Send"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveLabeled(true);
            }
        });
        bar.addView(row);
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        MainActivity.fitSystemBars(root);
        setContentView(root);
        // goruntu alani: cubugun ustunde kalan yer
        bar.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int tp, int r, int bt, int ol, int ot, int or, int ob) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) stage.getLayoutParams();
                int want = bt - tp;
                if (lp.bottomMargin != want) {
                    lp.bottomMargin = want;
                    stage.setLayoutParams(lp);
                }
            }
        });
        img.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int tp, int r, int bt, int ol, int ot, int or, int ob) {
                if (r - l != or - ol || bt - tp != ob - ot) {
                    fitImage();
                    scheduleScan();
                }
            }
        });
    }

    private Button rowButton(LinearLayout row, String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        row.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
        return b;
    }

    /** Ayni rengi bul: noktadaki renk; resimde o renkteki her yer cizgiyle isaretlenir. Baska yere dokununca o renk. */
    private void setSameMode(boolean on) {
        if (on) {
            int c = probeX >= 0f ? KareEtiket.probeClass(capPx, capW, capH, probeX, probeY) : 0;
            if (c <= 0) {
                Toast.makeText(this, t("Önce bir renge dokun", "Tap a color first"), Toast.LENGTH_SHORT).show();
                return;
            }
            sameCls = c;
        }
        sameMode = on;
        sameBtn.setText(on ? t("Aynı renk ✓", "Same color ✓") : t("Aynı renk", "Same color"));
        scheduleScan();
    }

    /** Resmi yukler (en uzun kenar en fazla MAX_SIDE; Android 9+ dondurme bilgisine uyar). */
    private void load(final Uri u) {
        readout.setText(t("Resim açılıyor…", "Opening picture…"));
        workH.post(new Runnable() {
            @Override
            public void run() {
                final Bitmap b = decode(u);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (b == null) {
                            readout.setText(t("Resim açılamadı.", "Could not open the picture."));
                            return;
                        }
                        if (photo != null && photo != b) photo.recycle();
                        photo = b;
                        probeX = probeY = -1f;
                        fitImage();
                        img.invalidate();
                        readout.setText(t("Rengini öğrenmek istediğin yere dokun.", "Tap where you want to know the color."));
                        scheduleScan();
                    }
                });
            }
        });
    }

    private Bitmap decode(Uri u) {
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                android.graphics.ImageDecoder.Source src = android.graphics.ImageDecoder.createSource(getContentResolver(), u);
                return android.graphics.ImageDecoder.decodeBitmap(src, new android.graphics.ImageDecoder.OnHeaderDecodedListener() {
                    @Override
                    public void onHeaderDecoded(android.graphics.ImageDecoder d, android.graphics.ImageDecoder.ImageInfo info,
                                                android.graphics.ImageDecoder.Source s) {
                        int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                        float k = Math.min(1f, MAX_SIDE / (float) Math.max(w, h));
                        if (k < 1f) d.setTargetSize(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)));
                        d.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE); // getPixels icin
                    }
                });
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in = getContentResolver().openInputStream(u);
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, o);
            in.close();
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / s > MAX_SIDE) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            in = getContentResolver().openInputStream(u);
            if (in == null) return null;
            Bitmap b = BitmapFactory.decodeStream(in, null, o2);
            in.close();
            return b;
        } catch (Throwable e) {
            return null;
        }
    }

    /** Resmi gorunume sigdir (ortala). */
    private void fitImage() {
        if (photo == null || img.getWidth() <= 0 || img.getHeight() <= 0) return;
        float vw = img.getWidth(), vh = img.getHeight();
        float k = Math.min(vw / photo.getWidth(), vh / photo.getHeight());
        mx.reset();
        mx.postScale(k, k);
        mx.postTranslate((vw - photo.getWidth() * k) / 2f, (vh - photo.getHeight() * k) / 2f);
    }

    private float minScale() {
        if (photo == null || img.getWidth() <= 0) return 1f;
        return Math.min(img.getWidth() / (float) photo.getWidth(), img.getHeight() / (float) photo.getHeight());
    }

    /** Buyutme sinirlari (sigdirilmis halin 1-8 kati) ve kaydirma siniri (resim gorunumden kacmasin). */
    private void clampMatrix() {
        if (photo == null) return;
        mx.getValues(mv);
        float k = mv[Matrix.MSCALE_X], min = minScale(), max = min * 8f;
        if (k < min || k > max) {
            float f = (k < min ? min : max) / k;
            mx.postScale(f, f, img.getWidth() / 2f, img.getHeight() / 2f);
            mx.getValues(mv);
            k = mv[Matrix.MSCALE_X];
        }
        float pw = photo.getWidth() * k, ph = photo.getHeight() * k;
        float vw = img.getWidth(), vh = img.getHeight();
        float tx = mv[Matrix.MTRANS_X], ty = mv[Matrix.MTRANS_Y];
        float nx = pw <= vw ? (vw - pw) / 2f : Math.min(0f, Math.max(vw - pw, tx));
        float ny = ph <= vh ? (vh - ph) / 2f : Math.min(0f, Math.max(vh - ph, ty));
        mx.postTranslate(nx - tx, ny - ty);
    }

    private final Runnable scanSoon = new Runnable() {
        @Override
        public void run() {
            scan();
        }
    };

    /** Hareket boyunca etiketler gizlenir; durunca gorunen kisim yeniden taranir. */
    private void scheduleScan() {
        img.removeCallbacks(scanSoon);
        img.postDelayed(scanSoon, SETTLE_MS);
    }

    private void hideLabels() {
        KareEtiket.clear(ov, Math.max(1, capW), Math.max(1, capH));
    }

    /** ui: gorunen kismi kucuk kareye cizer, is parcacigina verir. */
    private void scan() {
        if (photo == null || img.getWidth() <= 0 || img.getHeight() <= 0) return;
        final int vw = img.getWidth(), vh = img.getHeight();
        final int cw = SHORT, ch = Math.max(16, Math.round(SHORT * vh / (float) vw));
        final float k = cw / (float) vw;
        final Bitmap small = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(small);
        c.drawColor(0xFF000000);
        Matrix m = new Matrix(mx);
        m.postScale(k, k);
        Paint pp = new Paint(Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(photo, m, pp);
        // resmin kucuk karedeki yeri: disi (siyah zemin) okunmaz
        RectF r = new RectF(0, 0, photo.getWidth(), photo.getHeight());
        m.mapRect(r);
        final int x0 = Math.max(0, (int) Math.ceil(r.left)), y0 = Math.max(0, (int) Math.ceil(r.top));
        final int x1 = Math.min(cw, (int) Math.floor(r.right)), y1 = Math.min(ch, (int) Math.floor(r.bottom));
        final int gen = ++scanGen;
        workH.post(new Runnable() {
            @Override
            public void run() {
                if (gen != scanGen) {
                    small.recycle();
                    return;
                }
                int[] p = new int[cw * ch];
                small.getPixels(p, 0, cw, 0, 0, cw, ch);
                small.recycle();
                KareEtiket l = lab;
                if (l == null || l.w != cw || l.h != ch) l = new KareEtiket(cw, ch, false);
                lab = l;
                l.reset();
                l.setValid(x0, y0, x1, y1);
                l.only = sameMode ? sameCls : 0;
                try {
                    l.run(p, prefs, ov);
                } catch (Throwable e) {
                    // bir tarama hatasi ekrani bozmasin
                }
                capPx = p;
                capW = cw;
                capH = ch;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        showProbe();
                    }
                });
            }
        });
    }

    private void showProbe() {
        KareEtiket l = lab;
        if (sameMode && sameCls > 0 && l != null) {
            readout.setText(t("Aynı renk: ", "Same color: ") + KareEtiket.nameCode(sameCls) + "  ·  " + l.onlyCount
                    + t(" yer", l.onlyCount == 1 ? " place" : " places"));
            return;
        }
        if (probeX < 0f) return;
        readout.setText(t("Noktadaki renk: ", "Color at the dot: ") + KareEtiket.probeText(capPx, capW, capH, probeX, probeY));
    }

    /** Etiketli gorunumu (gorunen resim + katman, nokta haric) kaydeder; send: sonra gonderir. */
    private void saveLabeled(final boolean send) {
        if (photo == null || img.getWidth() <= 0) return;
        RectF r = new RectF(0, 0, photo.getWidth(), photo.getHeight());
        mx.mapRect(r);
        int l = Math.max(0, (int) r.left), tp = Math.max(0, (int) r.top);
        int rr = Math.min(img.getWidth(), (int) r.right), bt = Math.min(img.getHeight(), (int) r.bottom);
        if (rr - l < 8 || bt - tp < 8) return;
        final Bitmap out = Bitmap.createBitmap(rr - l, bt - tp, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.translate(-l, -tp);
        boolean probe = probeX >= 0f;
        img.showProbe = false;
        img.draw(c);
        img.showProbe = probe;
        ov.draw(c);
        workH.post(new Runnable() {
            @Override
            public void run() {
                final Uri u = KareEtiket.save(ResimActivity.this, out);
                out.recycle();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (u == null) {
                            Toast.makeText(ResimActivity.this, t("Kaydedilemedi", "Could not save"), Toast.LENGTH_LONG).show();
                            return;
                        }
                        Toast.makeText(ResimActivity.this, t("Galeriye kaydedildi (Resimler/RenkAyirt)",
                                "Saved to the gallery (Pictures/RenkAyirt)"), Toast.LENGTH_SHORT).show();
                        if (send) KareEtiket.share(ResimActivity.this, u);
                    }
                });
            }
        });
    }

    /** Resmi matrisle cizer; iki parmakla buyutme, tek parmakla kaydirma, cift dokunma: sigdir, tek dokunma: nokta. */
    private final class ImgView extends View {
        private final Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean showProbe = true;
        private final ScaleGestureDetector sg;
        private final GestureDetector gd;

        ImgView(Context c) {
            super(c);
            sg = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScaleBegin(ScaleGestureDetector d) {
                    hideLabels();
                    return true;
                }

                @Override
                public boolean onScale(ScaleGestureDetector d) {
                    mx.postScale(d.getScaleFactor(), d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                    clampMatrix();
                    invalidate();
                    return true;
                }
            });
            gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                    hideLabels();
                    mx.postTranslate(-dx, -dy);
                    clampMatrix();
                    invalidate();
                    return true;
                }

                @Override
                public boolean onSingleTapConfirmed(MotionEvent e) {
                    probeX = Math.max(0f, Math.min(1f, e.getX() / getWidth()));
                    probeY = Math.max(0f, Math.min(1f, e.getY() / getHeight()));
                    invalidate();
                    if (Ozellik.SESLI_SOYLE && ses != null) ses.nokta(capPx, capW, capH, probeX, probeY, false);
                    if (sameMode) {
                        int c = KareEtiket.probeClass(capPx, capW, capH, probeX, probeY);
                        if (c > 0 && c != sameCls) {
                            sameCls = c;
                            scheduleScan();
                            return true;
                        }
                    }
                    showProbe();
                    return true;
                }

                @Override
                public boolean onDoubleTap(MotionEvent e) {
                    hideLabels();
                    fitImage();
                    invalidate();
                    scheduleScan();
                    return true;
                }
            });
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            sg.onTouchEvent(e);
            gd.onTouchEvent(e);
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) scheduleScan();
            return true;
        }

        @Override
        protected void onDraw(Canvas c) {
            if (photo == null) return;
            c.drawBitmap(photo, mx, bp);
            if (!showProbe || probeX < 0f) return;
            float x = probeX * getWidth(), y = probeY * getHeight(), r = dp(14);
            for (int pass = 0; pass < 2; pass++) {
                pt.setStyle(Paint.Style.STROKE);
                pt.setColor(pass == 0 ? 0xFF000000 : 0xFFFFFFFF);
                pt.setStrokeWidth(pass == 0 ? dp(4) : dp(1.8f));
                c.drawCircle(x, y, r, pt);
                c.drawLine(x - r * 1.6f, y, x - r * 0.5f, y, pt);
                c.drawLine(x + r * 0.5f, y, x + r * 1.6f, y, pt);
                c.drawLine(x, y - r * 1.6f, x, y - r * 0.5f, pt);
                c.drawLine(x, y + r * 0.5f, x, y + r * 1.6f, pt);
            }
        }
    }
}
