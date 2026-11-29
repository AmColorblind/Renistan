# RenkAyırt Oyun

Renk körlüğü için: ekrandaki renklerin üstüne küçük şekil, harf, sayı veya 3 harfli renk kısaltması (BEY, SAR, MAV...) çizen Android uygulaması.
Ücretsiz ve açık kaynak; kullanılan her şey (şekiller, adlar, kodlar, yazı tipi) telifsizdir.

- APK: GitHub'da **Actions** sekmesi → son çalışma → **RenkAyirt-APK**. Yeni APK kurmadan önce eskisini kaldır.
- Kod: `app/src/main/java/com/renkayirt/oyun/`
- Renk tanıma: `Detector.java` (Basit mod), `PhotoDetector.java` (Fotoğraf modu), semboller: `SymbolPainter.java`

## Modlar (Ayarlar ekranından seçilir)

- **Basit**: oyun, düğme ve sade ekranlar için. Sık tarar.
- **Fotoğraf / karmaşık ekran**: fotoğraf, video, galeri için. Büyük renk alanlarının ortasına simge koyar,
  3 kat seyrek tarar. Beyaz, gri ve siyah da adlandırılır (BEY, GRİ, SYH); büyük siyah bir alanda SYH görmek uygulamanın çalıştığını gösterir.
  Bu üç renk sadece geniş alanlara yazılır (küçük lekelere yazılmaz); siyah ve gri için ekranda en fazla ikişer etiket olur (ekran kalabalıklaşmasın).
  Etiket yerinde kalır: önceki taramadaki yer aynı alanın hâlâ derinindeyse simge oradan oynamaz; top geçince ya da alan değişince yeni yere taşınır.
  Aynı renkteki nesne biraz kayarsa (sayfa kaydı, simge yer değiştirdi) etiket de hemen onunla gider; eski yerde hayalet etiket kalmaz.
  Gölgeli koyu bölgeler (kahverengi, zeytin, koyu yeşil/turkuaz/mor/fuşya, lacivert) yumuşak geçişle bağlı oldukları
  daha açık komşuya katılır: kırmızı topun koyu kenarı da Kırmızı olur. Keskin kenarla ayrılan ya da tek duran koyu renkler adını korur.
  Ekranın 2/3'ünden fazlasını tek renk kaplarsa o renk sağ üst köşedeki kutuda gösterilir.
  Kendi yüzen düğmemiz ve ölçüm yazısı taranmaz (siyah diye etiketlenmesin).
  Simge yoğunluğu: Az (en büyük alanların 8'de biri, en fazla 12), Orta (yarısı, en fazla 40), Çok (hepsi, en fazla 120; ısınabilir).
- Daire (dokununca o yerin rengini söyler) ve otomatik mod sonra eklenecek.

## Ayarlar

- **Simge stili**: Şekiller, Harfler, Sayılar, 3 harf (renk kısaltması).
- **Simge zemini**: Çerçeve (açık simge, siyah kenarlık; varsayılan) ya da Koyu plaka (koyu zemine beyaz simge; beyaz ve siyah zeminde de okunur).
- **Simge listesi** (en altta): renkler ailelere göre gruplu (Kırmızılar, Turuncular, Sarılar, Yeşiller, Turkuazlar, Maviler, Morlar, Pembeler, Kahveler, Beyaz-gri-siyah),
  her ailede açıktan koyuya sıralı. Satırda renk adı, 3 harfli kod ve sayı yazar; dairenin içinde seçili stildeki simge görünür. Stil ya da zemin değişince yeniden çizilir; tarama yapmaz.
  (Eskiden ekranın üstünde sabit bir önizleme vardı; listeyle aynı işi gördüğü için kaldırıldı. Simge boyutu artık listede görünmez.)
- Uygulamayı son uygulamalar listesinden kaydırarak kapatırsan servis, simgeler ve ON/OFF düğmesi de kapanır.
- Simgeler ekranın gerçek boyuna göre çizilir. 3 tuşlu gezinme çubuğu açıkken simge katmanı ekrandan çubuk kadar (≈48 dp) kısa kalır; konum buna göre düzeltilir
  (düzeltilmeseydi etiketler ekranın altına doğru gittikçe daha çok yukarı kayardı). Ölçüm yazısında katman kısaysa `kısa138` gibi bir not görünür.

## Deney: temiz ekran görüntüsü (erişilebilirlik, Android 14+)

Soru: erişilebilirlik servisi, uygulamanın kendi penceresinin görüntüsünü bizim simge katmanımız **olmadan** alabilir mi?
Alabilirse simgeler kendi kendini görmez (şimdi görüntüdeki eski simgeler maskelenerek idare ediliyor), tarama daha temiz olur.
Bu **kalıcı özellik değil**, sadece deney (`AccessProbeService.java`).

- Ayarlar ekranında "Deneyi başlat (erişilebilirlik)". İlk basışta erişilebilirlik ayarları açılır; listeden RenkAyırt (deney) açılır.
  Android 13+ yan yükleme uygulamalarında "Kısıtlı ayar" çıkabilir: Ayarlar → Uygulamalar → RenkAyırt → sağ üst ⋮ → Kısıtlı ayara izin ver (yol telefona göre değişir), sonra tekrar açılır.
- Servis açıkken düğmeye basınca 3 dakikalık tur başlar: her 2 sn'de bir, ekran açıksa, ön plandaki uygulama penceresinin görüntüsü istenir
  (`takeScreenshotOfWindow`), 360 piksel genişliğe küçültülür (tarayıcının gördüğü boyut) ve sol üstte küçük bir önizlemede gösterilir.
  Altında süre, boyut, pencere sahibi (paket adı), parlaklık, sayaçlar ve hata kodu yazar. Önizlemeye dokunmak turu bitirir; 3 dk sonra tur kendi biter.
- Yorum: simgeler açıkken önizlemede **simge yoksa** yöntem işe yarıyor; simge varsa katman görüntüye giriyor demektir. Siyah çıkarsa pencere korumalıdır.
- Hiçbir şey kaydedilmez ya da gönderilmez (uygulamada internet izni yok). Servis sadece pencere listesi ve ekran görüntüsü ister; iş bitince Ayarlar → Erişilebilirlik'ten kapatılabilir.
- Android 14 altında çalışmaz (`takeScreenshotOfWindow` Android 14 ile geldi).

## Renk adları (30)

Her renk tek kelimelik farklı bir ad alır; 3 harfli kod adın kısaltmasıdır. Siyah ve Gri sadece Fotoğraf modunda kullanılır.

| No | Ad | Kod | Şekil | Harf |
|----|----|-----|-------|------|
| 1 | Beyaz | BEY | halka | B |
| 2 | Sarı | SAR | yıldız | S |
| 3 | Turuncu | TUR | baklava | T |
| 4 | Somon (açık kırmızı) | SOM | kalp | O |
| 5 | Kırmızı | KRM | çarpı | K |
| 6 | Pembe | PEM | aşağı üçgen | P |
| 7 | Mor | MOR | artı | M |
| 8 | Mavi | MAV | dolu kare | V |
| 9 | Gök (açık mavi) | GÖK | boş kare | A |
| 10 | Çam (koyu yeşil) | ÇAM | dolu daire | D |
| 11 | Yeşil | YEŞ | yukarı üçgen | Y |
| 12 | Limon (açık yeşil) | LİM | iki çizgi | L |
| 13 | Turkuaz | TKZ | altıgen | Z |
| 14 | Fuşya (magenta) | FUŞ | hedef | F |
| 15 | Kahverengi | KAH | sağ üçgen | N |
| 16 | Lacivert | LCV | beşgen | C |
| 17 | Lavanta (açık mor) | LAV | yarım daire | H |
| 18 | Menekşe (soluk mavi-mor) | MEN | boş üçgen | R |
| 19 | Nane (soluk yeşil) | NNE | boş baklava | Π |
| 20 | Krem | KRE | yukarı ok | J |
| 21 | Şeftali | ŞFT | hilal | Θ |
| 22 | Gül (soluk kırmızı) | GÜL | üç nokta | W |
| 23 | Eflatun (soluk mor-pembe) | EFL | L harfi şekli | X |
| 24 | Zeytin (koyu sarı-yeşil) | ZYT | T harfi şekli | Ω |
| 25 | Patlıcan (koyu mor) | PTL | dört köşeli yıldız | Σ |
| 26 | Petrol (koyu turkuaz) | PET | zikzak | Δ |
| 27 | Erik (koyu fuşya) | ERK | kare ve nokta | Φ |
| 28 | Bej | BEJ | üç dikey çizgi | Ψ |
| 29 | Siyah | SYH | damla | İ |
| 30 | Gri | GRİ | kum saati | Ü |
