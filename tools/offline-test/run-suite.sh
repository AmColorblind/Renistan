#!/bin/bash
# Cevrimdisi gerileme takimi: sabit ekran, ekran gecisi, solma, hareketli nesne, simge boyutu, fotograf modu.
# Kullanim: tools/offline-test/run-suite.sh SINIF_DIZINI RESIM_DIZINI [CIKTI_DOSYASI]
#   SINIF_DIZINI : build.sh cikisi (icinde classes/)
#   RESIM_DIZINI : en az 2 png/jpg ekran goruntusu (ornek: make_scene.py ile uretilen oyun_*_720x1280.png)
# Ortam: NOGATE=1 / NOCLEAR=1 (eski akisi karsilastirmak icin), HIZ=kisa (daha az senaryo)
# Son satir "KONTROL: GECTI" ya da "KONTROL: KALDI ..." (cikis kodu 0 / 1).
CP=$1/classes; IMGS=$2; OUT=${3:-/dev/stdout}
mapfile -t F < <(ls "$IMGS"/*.png "$IMGS"/*.jpg 2>/dev/null | sort)
[ ${#F[@]} -ge 2 ] || { echo "RESIM_DIZINI'nde en az 2 resim olmali"; exit 2; }
run() { java -cp "$CP" com.renkayirt.oyun.StaticLoop3 "$@" 2>&1 | grep -v "Picked up"; }
TMP=$(mktemp)
{
echo "### BITISIK KAROLAR (sentetik: golgeli alt kenar komsu karoya yapismamali; her karo tam bir simge ve dogru sinif)"
java -cp "$CP" com.renkayirt.oyun.TileMergeCheck 2>&1 | grep -v "Picked up"
echo "### SOLUK KAROLAR (sentetik: ust parlak, alt koyu karo ikiye bolunup minik toplara donmemeli; karanlik 0 / 4 / 8)"
java -cp "$CP" com.renkayirt.oyun.PaleTileCheck 2>&1 | grep -v "Picked up"
echo "### STATIK (120 tarama, gurultu var; yansima gecikmesi: lag=0/1 ve fl=2/4 kare)"
for lg in lag=0 lag=1 fl=2 fl=4; do
  echo "-- $lg"
  for f in "${F[@]}"; do run "$f" simple 0 3 1.0 0.8 120 noise $lg mod=prod | tail -n 1; done
done
echo "### YAVAS TARAMA (isinma / yavas islemci: kare araligi 400-1200 ms; belirsiz pencere araliga gore uzar)"
for cfg in "400 fl=2" "400 fl=4" "800 fl=1" "800 fl=3" "1200 fl=2"; do set -- $cfg; echo -n "fms=$1 $2  "; run "${F[0]}" simple 0 3 1.0 0.8 120 noise fms=$1 $2 mod=prod | tail -n 1; done
echo "### BOZUK KARE (yakalamadan tek tuk siyah kare: 1 ve 3 kare, her 40 karede; simgeler yanip sonmemeli)"
for gl in gl=30:1:40 gl=30:3:40; do for lg in lag=0 fl=2; do echo -n "$gl $lg  "; run "${F[0]}" simple 0 3 1.0 0.8 160 noise $lg $gl mod=prod | tail -n 1; done; done
echo "### SIMGE BOYUTU (%120, %130; sabit ekran)"
for sf in 1.2 1.3; do for f in "${F[@]}"; do echo -n "sf=$sf "; run "$f" simple 0 3 $sf 0.8 120 noise lag=1 mod=prod | tail -n 1; done; done
echo "### GECIS (ilk -> ikinci ekran, 20. karede)"
for lg in lag=0 lag=1 fl=2; do echo -n "$lg  "; run "${F[0]}" simple 0 3 1.0 0.8 70 noise at=20 scene2="${F[1]}" $lg mod=prod | grep olay; done
echo "### SOLARAK GECIS (5 karede)"
for lg in lag=1 fl=2; do echo -n "fade $lg  "; run "${F[0]}" simple 0 3 1.0 0.8 80 noise at=20 scene2="${F[1]}" fade=5 $lg mod=prod | grep olay; done
echo "### HAREKETLI KUCUK NESNE (urun akisi; yansima gecikmesi 0 / 2 kare)"
for m in base prod; do run "${F[0]}" simple 0 3 1.0 0.8 120 noise anim mod=$m | tail -n 1; done
run "${F[0]}" simple 0 3 1.0 0.8 120 noise anim fl=2 mod=prod | tail -n 1
echo "### NEFES + HAREKETLI NESNE (tum ekran 3 sn dalgayla 0..8/255 kararir; soluk karolarin simgeleri yanip sonmemeli)"
for f in "${F[@]}"; do run "$f" simple 0 3 1.0 0.8 120 noise anim breathe mod=prod | tail -n 1; done
if [ "$HIZ" != "kisa" ]; then
echo "### FOTOGRAF MODU (yogunluk 0,1,2)"
for d in 0 1 2; do run "${F[0]}" photo $d 3 1.0 0.8 120 noise lag=0 mod=prod | tail -n 1; done
fi
} > "$TMP" 2>&1
cat "$TMP" > "$OUT"
# --- kontrol (yalniz urun akisi "mod=prod" satirlari): sabit ekranda titreyen / D / T sifir; gecislerde 40. taramada fazla=eksik=0
bad=""
while IFS= read -r l; do
  case "$l" in
    *"mod=prod"*"titreyen="*)
      t=$(echo "$l" | sed -E 's/.*titreyen= *([0-9]+)\/.*/\1/'); d=$(echo "$l" | sed -E 's/.*\| D=([0-9]+).*/\1/'); tt=$(echo "$l" | sed -E 's/.* T=([0-9]+).*/\1/')
      [ "$t" != "0" ] && bad="$bad [titreyen=$t: ${l:0:24}]"
      [ "$d" != "0" ] && bad="$bad [D=$d: ${l:0:24}]"
      [ "$tt" != "0" ] && bad="$bad [T=$tt: ${l:0:24}]" ;;
    *"karo-birlesme: KALDI"*) bad="$bad [karo-birlesme]" ;;
    *"soluk-karo: KALDI"*) bad="$bad [soluk-karo]" ;;
    *"+40:"*)
      end=$(echo "$l" | sed -E 's/.*\+40:([0-9]+\/[0-9]+).*/\1/')
      [ "$end" != "0/0" ] && bad="$bad [gecis-sonu=$end]" ;;
  esac
done < "$TMP"
rm -f "$TMP"
if [ -z "$bad" ]; then msg="KONTROL: GECTI"; code=0; else msg="KONTROL: KALDI$bad"; code=1; fi
echo "$msg" >> "$OUT"
[ "$OUT" = /dev/stdout ] || echo "$msg"
exit $code
