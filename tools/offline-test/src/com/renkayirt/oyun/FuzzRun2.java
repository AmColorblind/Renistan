package com.renkayirt.oyun;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.*;

/**
 * Gecmise bagimlilik testi (ogeye hizali olaylar): (A -> olay -> B) sonunda gosterilen simgeler, B'den baslayan
 * calismanin simgeleriyle ayni mi? Olay kutulari A sahnesindeki bir ogenin kutusudur (nesne tamamen kaybolur/boyanir/renk degistirir).
 */
public class FuzzRun2 {
    static List<Detector.Item> run(String... args) throws Exception {
        PrintStream old = System.out;
        System.setOut(new PrintStream(new ByteArrayOutputStream(), true, "UTF-8"));
        try { StaticLoop3.main(args); } finally { System.setOut(old); }
        return new ArrayList<Detector.Item>(StaticLoop3.lastShown);
    }
    static boolean match(Detector.Item a, Detector.Item b) {
        if (a.cls != b.cls) return false;
        float tol = (a.ball || b.ball) ? Math.max(7f, 0.9f * Math.min(a.w, a.h)) : Math.max(5f, 0.5f * Math.min(a.w, a.h));
        return Math.hypot(a.x - b.x, a.y - b.y) <= tol;
    }
    static String show(Detector.Item it) { return String.format("%s%s(%.0f,%.0f %.0fx%.0f)", SymbolPainter.CODES[it.cls], it.ball ? "*" : "", it.x, it.y, it.w, it.h); }
    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]);
        int per = Integer.parseInt(a[1]);
        String style = a[2];
        boolean verbose = a[3].equals("v");
        List<String> names = new ArrayList<String>(), paths = new ArrayList<String>();
        for (int i = 4; i < a.length; i++) { String[] kv = a[i].split("=", 2); names.add(kv[0]); paths.add(kv[1]); }
        Random rnd = new Random(seed);
        String flEnv = System.getenv("FL"); // ornek FL=0,2 : lag=0|1 yerine fl=0 ve fl=2 (kare gecikmesi) denenir
        String[] lagVals = flEnv != null ? flEnv.split(",") : new String[]{"0", "1"};
        int bad = 0, total = 0, sumMis = 0;
        for (int si = 0; si < paths.size(); si++) {
            String path = paths.get(si);
            // olay kutulari: A sahnesinin sabit durumdaki ogeleri (birimler: bloklar, toplar)
            List<String> b0 = new ArrayList<String>(Arrays.asList(path, "simple", "0", style, "1.0", "0.8", "60", "mod=prod"));
            List<Detector.Item> items = run(b0.toArray(new String[0]));
            List<Detector.Item> pool = new ArrayList<Detector.Item>();
            for (Detector.Item it : items) if (it.y > 270) pool.add(it);
            for (int noise = 0; noise < 2; noise++) for (String lag : lagVals) {
                for (int k = 0; k < per; k++) {
                    String[] kinds = {"erase", "fill", "swap", "shift"};
                    String kind = kinds[rnd.nextInt(4)];
                    String ev;
                    if (kind.equals("shift")) { int[] d = {-30, -12, 12, 30}; ev = "shift=" + d[rnd.nextInt(4)]; }
                    else {
                        Detector.Item it = pool.get(rnd.nextInt(pool.size()));
                        int x0 = Math.round(it.x - it.w / 2f) - 2, x1 = Math.round(it.x + it.w / 2f) + 2;
                        int y0 = Math.round(it.y - it.h / 2f) - 2, y1 = Math.round(it.y + it.h / 2f) + 2;
                        x0 = Math.max(0, x0); y0 = Math.max(0, y0); x1 = Math.min(359, x1); y1 = Math.min(StaticLoop3.H - 1, y1);
                        if (kind.equals("fill")) ev = String.format("fill=%d,%d,%d,%d,%06X", x0, y0, x1, y1, rnd.nextInt(0xFFFFFF));
                        else ev = String.format("%s=%d,%d,%d,%d", kind, x0, y0, x1, y1);
                    }
                    List<String> base = new ArrayList<String>(Arrays.asList(path, "simple", "0", style, "1.0", "0.8", "80"));
                    if (noise == 1) base.add("noise");
                    base.add((flEnv != null ? "fl=" : "lag=") + lag); base.add("mod=prod");
                    List<String> ar = new ArrayList<String>(base); ar.add("at=20"); ar.add(ev);
                    List<String> rf = new ArrayList<String>(base); rf.add("at=0"); rf.add(ev);
                    List<Detector.Item> got = run(ar.toArray(new String[0]));
                    List<Detector.Item> ref = run(rf.toArray(new String[0]));
                    int mis = 0; StringBuilder det = new StringBuilder();
                    for (Detector.Item it : got) { boolean ok = false; for (Detector.Item c : ref) if (match(it, c)) { ok = true; break; } if (!ok) { mis++; det.append(" +").append(show(it)); } }
                    for (Detector.Item c : ref) { boolean ok = false; for (Detector.Item it : got) if (match(it, c)) { ok = true; break; } if (!ok) { mis++; det.append(" -").append(show(c)); } }
                    total++; sumMis += mis;
                    boolean badc = mis > 1;
                    if (badc) bad++;
                    System.out.println(String.format("%-5s noise=%d lag=%s %-34s fark=%d%s%s", names.get(si), noise, lag, ev, mis, badc ? "  <<<<" : "", (badc || verbose) ? det : ""));
                }
            }
        }
        System.out.println("TOPLAM " + total + " BOZUK " + bad + " TOPLAM_FARK " + sumMis);
    }
}
