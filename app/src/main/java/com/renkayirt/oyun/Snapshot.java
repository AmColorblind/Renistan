package com.renkayirt.oyun;

import java.util.List;

/**
 * Olcum goruntusu: yuzen dugmeye uzun basildigi anda son taramanin dondurulmus kopyasi (yakalanan kare, alan haritasi,
 * gosterilen etiketler). Ayar ekranindaki "Olcum goruntusu" bunu cizer. Canli ekrana hicbir sey cizilmez; boylece olcum
 * gorunumu kendi cizimini olcup algilamayi bozmaz (5 Aralik canli surumu bu yuzden "sacma" calisiyordu).
 */
final class Snapshot {
    static volatile Snapshot last;

    final int w, h;            // yakalama boyutu (kucuk olcek)
    final int[] px;            // yakalanan kare (bizim simgeler dahil, uygulamanin gordugu gibi)
    final boolean photo;       // Karmasik mod mu (alan haritasi yalniz orada var)
    final int gw, gh, y0, cell; // alan izgarasi
    final int[] lab;           // kare basina alan numarasi (-1: alan yok); photo degilse null
    final List<Detector.Item> items;
    final int style;
    final boolean plate;
    final float sf;
    final long time;

    Snapshot(int w, int h, int[] px, boolean photo, int[] geo, int[] lab, List<Detector.Item> items, int style, boolean plate,
             float sf, long time) {
        this.w = w;
        this.h = h;
        this.px = px;
        this.photo = photo && lab != null;
        this.gw = geo[0];
        this.gh = geo[1];
        this.y0 = geo[2];
        this.cell = geo[3];
        this.lab = lab;
        this.items = items;
        this.style = style;
        this.plate = plate;
        this.sf = sf;
        this.time = time;
    }

    /** Etiketin durdugu karenin alan numarasi (-1: yok). */
    int regionAt(float x, float y) {
        if (lab == null || cell <= 0) return -1;
        int i = (int) (x / cell), j = (int) ((y - y0) / cell);
        if (i < 0 || j < 0 || i >= gw || j >= gh) return -1;
        return lab[j * gw + i];
    }
}
