package com.renkayirt.oyun;
import java.util.List;
public class ListItems {
    public static void main(String[] a) throws Exception {
        int[] sc = StaticLoop3.load(a[0]);
        boolean photo = a[1].equals("photo");
        List<Detector.Item> l;
        if (photo) { PhotoDetector p = new PhotoDetector(StaticLoop3.W, StaticLoop3.H); p.setSymbolDiscs(new float[0], 0); l = p.detect(sc, Integer.parseInt(a[2])); }
        else { Detector d = new Detector(StaticLoop3.W, StaticLoop3.H); d.setSymbolDiscs(new float[0], 0); l = d.detect(sc); }
        for (Detector.Item it : l) if (Math.min(it.w, it.h) <= 24) System.out.println(String.format("%s%s (%.0f,%.0f) %.0fx%.0f", SymbolPainter.CODES[it.cls], it.ball ? "*" : "", it.x, it.y, it.w, it.h));
    }
}
