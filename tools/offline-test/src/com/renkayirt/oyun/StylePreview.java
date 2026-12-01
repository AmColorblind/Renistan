package com.renkayirt.oyun;

import android.graphics.Canvas;
import android.graphics.Paint;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

/**
 * Tek karelik gorunum onizlemesi (tasarim karari icin): bir resmi (ekran goruntusu ya da fotograf) tarar, bulunan
 * simgeleri gercek SymbolPainter ile, telefondaki gibi ekran olceginde ve %80 saydamlikla ustune cizer.
 * Kullanim: StylePreview resim cikti.png simple|photo yogunluk plaka(0|1) [stil(2|3)] [cikti_genislik] [boyut_carpani]
 * Ornek: StylePreview oyun_1.png /tmp/o.png simple 0 1 3 720
 * Tarama telefondakiyle ayni 360 px genislikte yapilir; stabilizer yok (tek kare ham sonuc).
 */
public class StylePreview {
    static final int W = 360;

    public static void main(String[] a) throws Exception {
        BufferedImage src = ImageIO.read(new File(a[0]));
        boolean photo = a[2].equals("photo");
        int dens = Integer.parseInt(a[3]);
        boolean plate = a[4].equals("1");
        int style = a.length > 5 ? Integer.parseInt(a[5]) : 3; // 3 = 3 harfli kisaltma, 2 = sayi
        int outW = a.length > 6 ? Integer.parseInt(a[6]) : 720;
        float sf = a.length > 7 ? Float.parseFloat(a[7]) : 1.0f;

        int H = Math.round(src.getHeight() * 360f / src.getWidth());
        Image sc = src.getScaledInstance(W, H, Image.SCALE_AREA_AVERAGING);
        BufferedImage small = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g0 = small.createGraphics();
        g0.drawImage(sc, 0, 0, null);
        g0.dispose();
        int[] pixels = small.getRGB(0, 0, W, H, null, 0, W);

        List<Detector.Item> items;
        if (photo) {
            PhotoDetector pd = new PhotoDetector(W, H);
            pd.setSymbolDiscs(new float[0], 0);
            pd.setIgnoreRect(0, 0, 0, 0);
            items = pd.detect(pixels, dens);
        } else {
            Detector d = new Detector(W, H);
            d.setSymbolDiscs(new float[0], 0);
            items = d.detect(pixels);
        }

        int outH = Math.round(src.getHeight() * (float) outW / src.getWidth());
        BufferedImage out = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(src.getScaledInstance(outW, outH, Image.SCALE_AREA_AVERAGING), 0, 0, null);

        BufferedImage layer = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gl = layer.createGraphics();
        Canvas canvas = new Canvas(gl);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        float sx = outW / (float) W, sy = outH / (float) H;
        int n = 0;
        for (Detector.Item it : items) {
            float r = Detector.symbolRadius(it, sf) * sx;
            if (r < 6f) continue;
            SymbolPainter.draw(canvas, it.cls, style, it.x * sx, it.y * sy, r, paint, plate);
            n++;
        }
        gl.dispose();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.8f)); // CaptureService: lp.alpha = 0.8
        g.drawImage(layer, 0, 0, null);
        g.dispose();
        ImageIO.write(out, "png", new File(a[1]));
        System.out.println("simge: " + n + " / bulunan " + items.size() + "  -> " + a[1]);
    }
}
