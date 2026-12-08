#!/bin/bash
# Cevrimdisi test duzenegini derler. Gereken: JDK 11+ (javac). Android SDK gerekmez.
# Kullanim: tools/offline-test/build.sh [cikis_dizini]      (varsayilan /tmp/offline-test)
# Urun kaynagi baska bir dizinden alinacaksa: SRC=/yol/.../com/renkayirt/oyun build.sh
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
REPO=$(cd "$HERE/../.." && pwd)
OUT=${1:-/tmp/offline-test}
SRC=${SRC:-$REPO/app/src/main/java/com/renkayirt/oyun}
rm -rf "$OUT"
mkdir -p "$OUT/classes"
javac -nowarn -d "$OUT/classes" \
  "$HERE"/shim/android/graphics/*.java "$HERE"/shim/android/content/*.java \
  "$SRC"/Detector.java "$SRC"/PhotoDetector.java "$SRC"/Stabilizer.java "$SRC"/ChangeClock.java \
  "$SRC"/ColorGroups.java "$SRC"/SymbolPainter.java "$SRC"/AlanCizgisi.java "$SRC"/Snapshot.java "$SRC"/Dil.java \
  "$HERE"/src/com/renkayirt/oyun/*.java 2>&1 | grep -v "^Note:" || true
test -f "$OUT/classes/com/renkayirt/oyun/StaticLoop3.class"
echo "derlendi: $OUT/classes"
