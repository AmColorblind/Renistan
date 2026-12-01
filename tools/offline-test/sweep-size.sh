#!/bin/bash
# Simge boyutu taramasi: %100..%160 sabit ekranda (titreyen / eksik).
# Kullanim: tools/offline-test/sweep-size.sh SINIF_DIZINI RESIM [RESIM ...]
CP=$1/classes; shift
for sf in 1.0 1.2 1.3 1.4 1.6; do for f in "$@"; do
  echo -n "sf=$sf "; java -cp "$CP" com.renkayirt.oyun.StaticLoop3 "$f" simple 0 3 $sf 0.8 120 noise lag=1 mod=prod 2>&1 | grep -v "Picked up" | tail -n 1
done; done
