package com.renkayirt.oyun;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Test kaydi klasoru dolunca hangi kare dosyalarinin silinecegini secer (saf Java; Android gerekmez, bu yuzden ayri sinif).
 * Eskiden en eski kareler silinirdi ve kaydin BASI kayboluyordu; simdi eski bolge SEYRELTILIR: kaydin ilk karesi ve en son
 * keepRecent kare oldugu gibi kalir, aradaki eski bolgede ardisik ciftlerden biri silinir (cift icinde olay 'o' ile aralik 'a'
 * varsa 'a' silinir, yoksa sonraki silinir). Her seyreltmede eski bolgenin yogunlugu yariya iner; kare kaydin basindan sonuna
 * yayilmis kalir ve olay kareleri kayirilir.
 */
final class RecordThin {
    private RecordThin() {
    }

    /** Dosya adi "k000123o.png" ise 'o' (etiket harfi uzantidan once gelir); okunamazsa 'a'. */
    static char tag(File f) {
        String n = f.getName();
        return n.length() >= 5 ? n.charAt(n.length() - 5) : 'a';
    }

    /**
     * @param sorted     ada gore (yani kayit sirasina gore) dizilmis kare dosyalari
     * @param maxFiles   bundan fazla dosya varsa seyreltilir
     * @param keepRecent en son kac dosya dokunulmadan kalir
     * @return silinecek dosyalar (bos olabilir)
     */
    static List<File> toDelete(File[] sorted, int maxFiles, int keepRecent) {
        List<File> out = new ArrayList<File>();
        if (sorted.length <= maxFiles) return out;
        int end = sorted.length - keepRecent; // [1, end) eski bolge; sorted[0] (kaydin ilk karesi) hep kalir
        for (int i = 1; i + 1 < end; i += 2) {
            File x = sorted[i];
            File y = sorted[i + 1];
            out.add(tag(x) == 'a' && tag(y) != 'a' ? x : y);
        }
        return out;
    }
}
