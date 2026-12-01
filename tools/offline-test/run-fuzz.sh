#!/bin/bash
# Gecmise bagimlilik testi: (A ekrani -> yerel olay -> B) sonunda gosterilen simgeler, B'den baslayan calismayla ayni mi?
# Olaylar: erase (nesne silinir), fill (baska renge boyanir), swap (R/B kanali degisir), shift (ekran kayar).
# Kullanim: tools/offline-test/run-fuzz.sh SINIF_DIZINI TOHUM OLAY_SAYISI AD=resim [AD=resim ...]
# Son satir: TOPLAM <senaryo> BOZUK <fark>1'den fazla olan> TOPLAM_FARK <toplam fark>. Eski kodla karsilastirmak icin NOGATE=1.
CP=$1/classes; shift
exec java -cp "$CP" com.renkayirt.oyun.FuzzRun2 "$1" "$2" 0 q "${@:3}" 2>&1 | grep -v "Picked up"
