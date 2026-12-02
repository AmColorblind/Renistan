package com.renkayirt.oyun;

/**
 * Renk tutarliligi: uygulamanin listede gosterdigi her rengi (SymbolPainter.REP_COLORS) kendi siniflandiricisi kendi adiyla
 * tanimali. Telefonlarin ekran goruntusu/yakalama renkleri sRGB'den hafif kayabilir (ornegin Display-P3 kodlu goruntu):
 * ayni kontrol sRGB rengin P3 kodlu karsiligi icin de yapilir. Somon, kahve sinirinin yaninda oldugu icin P3'te "KAH"
 * cikiyordu (parlak renk kahve sayiliyordu); bu test onu yakalar.
 * Cikti son satiri: "renk-tutarlilik: GECTI" ya da "renk-tutarlilik: KALDI ...".
 */
public class RepColourCheck {
    static double dec(double v) { v /= 255.0; return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); }

    static int enc(double l) {
        l = Math.max(0, Math.min(1, l));
        double v = l <= 0.0031308 ? 12.92 * l : 1.055 * Math.pow(l, 1 / 2.4) - 0.055;
        return (int) Math.round(v * 255);
    }

    /** sRGB rengin Display-P3 kodlu (ayni sRGB egrisiyle) degeri: ekran goruntusunde P3 kodlu piksel degerleri boyle gorunur. */
    static int toP3(int rgb) {
        double r = dec((rgb >> 16) & 255), g = dec((rgb >> 8) & 255), b = dec(rgb & 255);
        double x = 0.4124564 * r + 0.3575761 * g + 0.1804375 * b;
        double y = 0.2126729 * r + 0.7151522 * g + 0.0721750 * b;
        double z = 0.0193339 * r + 0.1191920 * g + 0.9503041 * b;
        double pr = 2.4934969 * x - 0.9313836 * y - 0.4027108 * z;
        double pg = -0.8294890 * x + 1.7626641 * y + 0.0236247 * z;
        double pb = 0.0358458 * x - 0.0761724 * y + 0.9568845 * z;
        return (enc(pr) << 16) | (enc(pg) << 8) | enc(pb);
    }

    public static void main(String[] a) {
        StringBuilder bad = new StringBuilder();
        for (int k = 1; k < SymbolPainter.REP_COLORS.length; k++) {
            int rep = SymbolPainter.REP_COLORS[k];
            int c0 = PhotoDetector.classOf(rep), c1 = PhotoDetector.classOf(toP3(rep));
            if (c0 != k) bad.append(" [sRGB ").append(SymbolPainter.CODES[k]).append("->").append(c0 == 0 ? "-" : SymbolPainter.CODES[c0]).append("]");
            if (c1 != k) bad.append(" [P3 ").append(SymbolPainter.CODES[k]).append("->").append(c1 == 0 ? "-" : SymbolPainter.CODES[c1]).append("]");
        }
        // Kahve ailesi kararliligi: kahvenin gercek aralikta (hue 10-18, doygunluk 0.60-0.72, parlaklik 0.70-0.86) her renk KAH kalmali;
        // aksi halde ayni renkteki karolar bir KAH bir baska etiket alir (2 Aralik telefon kaydi: terrakota karolar KAH/TUR).
        int brownBad = 0, brownN = 0;
        for (int h = 10; h <= 18; h += 2)
            for (int s = 60; s <= 72; s += 3)
                for (int v = 70; v <= 86; v += 2) {
                    int rgb = java.awt.Color.HSBtoRGB(h / 360f, s / 100f, v / 100f) & 0xFFFFFF;
                    brownN++;
                    if (PhotoDetector.classOf(rgb) != Detector.BROWN) brownBad++;
                }
        if (brownBad > 0) bad.append(" [kahve ailesi ").append(brownBad).append('/').append(brownN).append(" KAH degil]");
        System.out.println(bad.length() == 0 ? "renk-tutarlilik: GECTI (30 renk, sRGB ve P3; kahve ailesi kararli)" : "renk-tutarlilik: KALDI" + bad);
    }
}
