# Emülatör testi

Ürün APK'sına hiçbir şey eklemez. GitHub Actions'ta ücretsiz bir Android emülatörü açar ve **eski** (8639e7c) ile **yeni** (bu sürüm) APK'yı aynı yapay sahnede dener. Eski/yeni sırası iki tur, ABBA düzeniyle tekrarlanır (`REPEAT`), böylece ölçüm dalgalanması ve sıra etkisi görülür. Başta sayılmayan bir ısınma turu vardır.

- `sahne/` : ayrı küçük Android uygulaması (renkli kutular; istenirse hafif titreyen arka plan ya da alt satırlarda gezen parlak şerit). Ürünle ilgisi yok.
- `emutest.py` : testi yürütür, sonuçları yazı olarak iş günlüğüne basar (en sonda `KARSILASTIRMA` tablosu).
- `../../.github/workflows/emulator-test.yml` : iş akışı (elle başlatılır ya da bu klasör değişince).

Sahneler ve ölçülenler:
- **temiz-sabit**, **gurultulu-sabit** (canlı ama değişmeyen ekran), **hareketli-nesne** (küçük karelerin hizasında yavaş bir parlak nesne gider): simge haritasının değişmesi (titreme), CPU, ürünün kendi ölçüm yazısı (tarama/sn, kare/sn, titreme D/T; ekrandan kırpılıp OCR ile okunur).
- **sahne-degisimi**: sahne 5 kez değiştirilir, simgelerin yeni haline oturma süresi ölçülür.
- **soğuk başlatma** (`STARTS`): her sürüm sıfırdan kurulup başlatılır; simgelerin kaç saniyede geldiği ölçülür. Gelmezse ekran değişince geliyor mu diye bakılır.

Notlar:
- Emülatör Xiaomi telefonun yerine geçmez. Sıcaklık, pil ve HyperOS bunda ölçülmez; mutlak süreler (ms) emülatöre özgüdür, eski/yeni karşılaştırması anlamlıdır.
- Ekran görüntüleri küçültülüp `IMG:` satırları olarak (base64) günlüğe yazılır.

## Hata avı (hunt.py) — oyun benzeri sahnede dört soru

`emutest.py` düz renkli sahnelerde eski/yeni karşılaştırır. `hunt.py` ise **oyun benzeri** sahnede (parlak toplar, top yığını, blok ızgarası; `make_scene.py` ile kendi çizimimiz, telifsiz) şunu sorar:

- **F – Titreme:** eski/yeni, nefes alan (canlı) ve yavaş hareketli sahnede simge haritası oynuyor mu?
- **P – Konum:** her simge, resimdeki *gerçek* öge konumuna yakın mı? Tam ekran, 3 tuşlu gezinme, hareketli gezinme çubuğu, kesik (notch) ve 3 ekran boyutu (720x1280, 720x1560, 1080x2400). Sonuç: üst/orta/alt kayma (px), yanlış ve eksik simge.
- **L – Uzun koşu:** YENI 8 dakika (8 x 60 sn) çalışınca CPU, bellek, tarama hızı, titreme bozuluyor mu?
- **S – Başlatma:** soğuk başlatınca simgeler geliyor mu? (YENI 40, ESKI 16 deneme; YENI'de `patch_diag.py` ile eklenen RADIAG tanı günlüğü.)

Dosyalar: `make_scene.py` (sahne + gerçek konum JSON), `sahne/` (resim kipi: `--es resim oyun_1_720x1280.png`), `hunt.py`, `patch_diag.py` (yalnız test kopyasına günlük ekler), `mock_run.py` (emülatör olmadan sahte adb ile akışı dener: `python3 make_scene.py --toplu /tmp/mockassets /tmp/gt 720x1280 1,2 && python3 mock_run.py F,P,L,S`).
İş akışı 4 işi paralel koşar (matrix). Günlükte `BULGU F/P/L/S` satırları sonucu özetler.

Tanı çıktıları (F ve L fazları): `L MEM pencere N` (dumpsys meminfo: Java Heap / Native Heap / Graphics … ve Views, ViewRootImpl … sayıları; bellek hangi bölümde büyüyor), `L GFX pencere N` (gfxinfo önbellek satırları), `FLIP <ad>` + `IMG:FLIP-<ad>` resmi (ardışık simge haritalarında değişen hücreler: sarı = 1–3 kez, kırmızı = 4+ kez, mavi çerçeve = ölçüm yazısı maskesi; titreme simge kenarlarında mı, başka yerde mi), `F … D_dk= T_dk=` (uygulamanın HUD'undaki son-1-dk titreme sayaçları; `parse_hud` hem eski "titreme D.. T.." hem yeni "titreme/dk D.. T.." yazısını okur). Ortam değişkenleri: `F_SADECE_YENI=1` (F fazında ESKI sürüm atlanır, süre kısalır), `RADIAG_COK=N` (tanı sürümünde pencere başına dökülecek RADIAG satırı; varsayılan 60).

Bilinen bulgu (bilgisayarda, gerçek sınıflarla): ESKI sürümde tamamen sabit ekranda simgeler hiç çıkmayabiliyor — yeni öge 2 taramada onaylanır, ikinci tarama ise "kare aynı" diye atlanıyordu. YENI'de onay bekleyen simge için ek tarama hakkı var.
