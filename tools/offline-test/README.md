# Çevrimdışı test düzeneği (bilgisayarda, telefonsuz, emülatörsüz)

Ürün APK'sına hiçbir şey eklemez. Telefondaki `CaptureService.processFrame` akışının bir kopyasını **gerçek** `Detector`, `PhotoDetector`, `Stabilizer`, `ChangeClock` sınıflarıyla çalıştırır: bir ekran görüntüsünü "ekran" sayar, bulunan simgeleri gerçek saydamlıkla üstüne çizer (telefondaki gibi kendi simgemiz yakalanan görüntüye girer) ve tekrar tarar. Android SDK gerekmez, yalnız JDK (11+) yeter. Bir senaryo ≈ 1–10 sn; emülatör testi ≈ 1 saat.

**Neden var:** sabit ekranda yanıp sönme, ekran değişince kalıcı hayalet / eksik simge, büyük simge boyutunda kaçırma gibi kusurlar telefonda gözle görülür ama bulunması zordur. Burada aynı ekranı yüzlerce kez, gecikmeli yansıma, gürültü ve ani değişimle tararız; sonuç sayıdır.

## Çalıştırma
```
tools/offline-test/build.sh /tmp/offline-test          # derle (ürün kaynağından)
tools/offline-test/run-suite.sh /tmp/offline-test RESIM_DIZINI [sonuc.txt]
tools/offline-test/run-fuzz.sh  /tmp/offline-test 3 4 SYN1=a.png SYN2=b.png
tools/offline-test/sweep-size.sh /tmp/offline-test a.png b.png
java -cp /tmp/offline-test/classes com.renkayirt.oyun.StylePreview GIRIS.png CIKIS.png simple|photo YOGUNLUK PLAKA(0|1) [STIL 2|3] [CIKTI_GENISLIK] [BOYUT_CARPANI]   # tek kare simge önizlemesi
```
`StylePreview` tek bir ekran görüntüsü üzerinde simgelerin nasıl görüneceğini PNG olarak çizer (algılama + gerçek `SymbolPainter`, telefondaki gibi %80 saydamlık, stabilizer yok); tasarım karşılaştırması (Çerçeve / sarı plaka vb.) için kullanılır, test sonucu üretmez.
`RESIM_DIZINI` en az 2 ekran görüntüsü içermeli. **Gerçek oyun ekran görüntüleri depoya KONMAZ (telif)**; depoda yalnız kendi ürettiğimiz sahneler kullanılır: `python3 tools/emulator-test/make_scene.py --toplu /tmp/sahneler /tmp/gt 720x1280 1,2` (yalnız `oyun_*_720x1280.png` dosyalarını bir dizine koy). Gerçek ekran görüntüleriyle denemek isteyen onları depo dışında tutar.

Eski akışı karşılaştırmak için: `NOGATE=1 NOCLEAR=1 NOSETTLE=1` (ekran oturma kapısı, büyük değişimde silme ve oturma taraması kapalı; değişkenin **var olması** yeter, `=0` yazmak da kapatır) ya da `mod=base`. Eski bir sürümü ölçmek için `SRC=<eski kaynak dizini> build.sh /tmp/eski`.

## Ne ölçer (çıktı sütunları)
`ilk son temiz fazla eksik | tarama atlanan | degisim titreyen a/b | D T`
- **temiz**: simgesiz ekranın tespiti = "doğru". **fazla / eksik**: son gösterilen liste bundan farkı. 
- **titreyen a/b**: sabit ekranda toplam b simgeden a'sı yanıp söndü (0 olmalı). **degisim**: onaydan sonra liste kaç kez değişti.
- **D / T**: ürünün kendi sayaçları (aynı yerde sınıf değişimi / iz kaybı; sabit ekranda 0 olmalı).
- **tarama / atlanan**: kaç karede ağır tarama yapıldı (düşük = pil için iyi).
- **olay sonrası (tarama:fazla/eksik)**: ekran değişiminden N tarama sonra fark; sonunda `0/0` olmalı (kalıcı hayalet yok).

`run-suite.sh` son satırda `KONTROL: GECTI` ya da `KALDI` yazar (çıkış kodu 0/1): sabit ekranda titreyen = D = T = 0 ve ekran geçişlerinin sonunda fazla = eksik = 0 olmalı. `.github/workflows/offline-test.yml` bunu ürün kodu değişince otomatik çalıştırır.

## Senaryolar
- **Sabit ekran** (gürültülü; yansıma gecikmesi `lag=0/1` ve `fl=2/4` kare), **simge boyutu** (%120/%130), **ekran geçişi** (A→B, ani ve 5 karede solarak), **hareketli küçük nesne**, **fotoğraf modu** (3 yoğunluk).
- **Bitişik karolar (`TileMergeCheck`, sentetik)**: gölgeli alt kenarı olan yan yana iki karo (açık | koyu, koyu | parlak | koyu, kırmızı eşdeğerleri) tek bileşene yapışıp tek simge almamalı; her karo tam bir simge ve doğru sınıf almalı. `run-suite.sh` başında çalışır, `karo-birlesme: GECTI/KALDI` yazar.
- **Çift etiket (`CiftEtiketCheck`, sentetik)**: aynı karoya aynı renkten 2–4 küçük etiket ("PEM PEM", "EFL EFL", iki "GÖK") çıkmamalı. Sebep: dikey parlaklık geçişli karo bir sınıf sınırını aşınca ince yatay şeritlere bölünüyor, 22 pikselden ince şerit top yoluna düşüyor ve şeridin düz sırtı boyunca birkaç "top" çıkıyordu (`Detector.CIFT_ETIKET_BIRLESTIR`). Sahneler: degradeli karolar (4 boy), genis duz karolar, ince seritler (her biri tek nesne: aynı-sınıf fazlası 0 olmalı) ve **ayrı ikizler / diskler**: yan yana ya da üst üste binen aynı renk ayrı karo/top (her biri kendi etiketini almalı: eksik 0). Ham tespit + ürün akışı (fl=0/2, plaka, fl=4 + %130). `run-suite.sh` içinde çalışır, `cift-etiket: GECTI/KALDI` yazar; farklı sınıf fazlası (aynı karoda PEM + EFL) yalnız bilgi olarak yazılır. `v` seçeneği nesne başına ayrıntı verir.
- **Hareketli içerik (`StaticLoop3 ... frames=DİZİN fps=30 fms=165 fl=2`)**: `make_motion.py pan|scroll|zoom GİRİŞ ÇIKIŞ_DİZİNİ KARE HIZ` bir resimden kamera kaydırma / liste kaydırma / yaklaşma kareleri üretir (gerçek bir ekran kaydı için: `ffmpeg -i kayit.mp4 -vf fps=30,scale=360:-2 DİZİN/f_%04d.png`). Çıktı `HAREKET` satırı: **renk-uyumu** = ekrandaki simgenin altındaki renk (3×3 kare) hâlâ simgenin adı mı (tavan = temiz tespitin kendi simgeleri); `gorunen` = karede kaç simge; `valid` seçeneği uymayanları gizler. Gerçek ekran kayıtlarını / fotoğrafları depoya koyma. Tarama aralığını (fms) değiştirirken `fl`'yi ≈ 330 ms / fms tut (yansıma gecikmesi süre olarak sabit); kaynak kare sayısı n·fms·fps/1000'den az olmasın.
- **Geçmişe bağımlılık (fuzz, `run-fuzz.sh`)**: (A → yerel olay → B) sonunda gösterilenler, B'den başlayanla aynı mı? Olay: sil, boya, renk kanalı değiş-tokuşu, kaydır. Ölçüt: `TOPLAM / BOZUK / TOPLAM_FARK`.

## Gecikmeli yansıma (capture lag)
Telefonda çizdiğimiz simge yakalanan görüntüye **birkaç kare sonra** girer (emülatörde ≥2 işlenen kare). Eskiden bu, sabit ekranda simgenin "kendi kendini" değiştirip yanıp sönmesine yol açıyordu. Düzeltme `ChangeClock`'ta: son `WINDOW_MS` (1000 ms) içinde çizilen her simge listesi "belirsiz" sayılır, yalnız hepsinde bulunan simgeler maske olarak güvenilir; çizimden sonra kirli kalan pikseller o pencere boyunca silinmez; pencere kapanınca bir **oturma taraması** (`settleDue`, `CaptureService` ile aynı) yapılır. `fl=N` bunu sınar (N kare gecikme), `win=ms` pencereyi değiştirir.

**Pencere tarama aralığıyla uzar.** Gecikme kare cinsinden ölçülünce süre olarak aralıkla büyür; sabit 1000 ms yetmezse (aralık 400 ms ve gecikme ≥2 kare, ya da aralık 800 ms ve gecikme ≥1 kare; telefon ısınıp `heatMult` aralığı büyütünce de aynı durum) sabit ekranda simgeler yanıp söner. Bu yüzden `CaptureService` her karede `ChangeClock.WINDOW_MS = clamp(aralık × 6, 1000, 4000)` ayarlar (aralık = 165 ms [Basit, Karmaşık-Normal] ya da 83 ms [Karmaşık-Aşırı], × `heatMult`, en az `lastCostMs × 4` [Aşırı: × 3]; boş-ekran ×3 çarpanı hariç; fotoğraf modunda eski "3 kat seyrek" kuralı 1 Aralık akşamı kaldırıldı). Harness `win=` verilmezse aynısını `fms`'ten hesaplar. `run-suite.sh` içindeki YAVAS TARAMA bölümü (fms=400/800/1200) bunu sınar; üst sınır 4 sn olduğundan (gecikme+1) × aralık > 4000 ms olan durumlar (örn. fms=1000, fl=4) kapsam dışıdır.

**Bozuk / siyah kare (`gl=S:L[:P]`):** yakalama yeniden bağlanırken tek tük siyah kare gelebilir (emülatörde uzun koşuda simgelerin birkaç saniye tamamen kaybolması bununla uyumlu; telefonda görülüp görülmediği BİLİNMİYOR). Eskiden %15'ten fazla değişim hemen tüm simgeleri siliyordu: 40 karede bir siyah kare → 50/50 simge yanıp sönüyordu. Şimdi büyük değişim **ardışık 2 karede** (siyah kareyse 4) sürerse silinir (`CaptureService.bigSeen`, `ChangeClock.blank`); gerçek ekran geçişinde silme bir kare (≈ 165 ms) geç olur. `NOPERSIST=1` kuralı kapatır.

**Bilinen sınır:** `fl≥3`te ekran geçişinden 40 tarama sonra 1–3 öge eksik/fazla kalabilir (fl≤2'de 0/0). Telefondaki gerçek gecikme bilinmiyor; emülatör ≥2.

## Dürüst sınırlar
- Ekran görüntüsü + sentetik hareket: gerçek video, gerçek compositor gecikmesi, HyperOS, ısı yok. Son hakem telefon.
- `StaticLoop3.java` içindeki kapı / temizleme / atlama mantığı `CaptureService` ile **elle senkron** tutulan bir kopyadır: `CaptureService.processFrame` değişince buradaki akış da güncellenmeli.
- Disk dizisi uzunluğu (`Detector.DISC`) ve alanları değişince `StaticLoop3` ile `CaptureService` aynı anda güncellenmeli.
