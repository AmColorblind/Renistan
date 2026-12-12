# RenkAyırt

Renk körlüğü için: ekrandaki renklerin üstüne 3 harfli renk kısaltması (KRM, YEŞ, MAV...) ya da sayı koyan Android uygulaması.
Ücretsiz ve açık kaynak (GPL-3.0); kullanılan her şey (şekiller, adlar, kodlar, yazı tipi) telifsizdir.

*For colour blindness: an Android app that puts 3-letter colour codes (RED, GRN, BLU...) on the colours of your screen.
Free and open source (GPL-3.0). English and Turkish, follows the phone language.*

## Sürüm 1.1 (hazırlanıyor) — iki APK

- **İndir:** GitHub'da **Releases** → **v1.1** → `RenkAyirt-1.1.apk` (normal) ya da `RenkAyirt-Erisim-1.1.apk` (erişilebilirlik). Ayrıntı: `docs/surum-notlari/v1.1.md`.
- **Normal:** ekran yakalama ile çalışır, erişilebilirlik izni istemez. **Erişim:** Android 11 ve üstünde erişilebilirlik ile çalışır (Android 10 ve altında ekran yakalama ile); Play Protect kurulumda uyarabilir.
- Yenilikler: Kamera ve Resim modu, Desen (taralı alan), rengi sesli söyleme, Karıştırdığım renkler (her rengin yanında kutu, kendin seçersin), Otomatik mod, kendi kısaltmalar, ilk açılış tanıtımı, Sorun bildir; Erişim'de uygulamaya göre ayar ve "Bu uygulamada kapalı".
- Her yeni özellik `app/src/main/java/com/renkayirt/oyun/Ozellik.java` içindeki bir anahtarla kapatılabilir; nasıl kaldırılacağı `docs/OZELLIKLER.md`.
- Testler: `tools/zorlama` (zorlama: rastgele dokunuş, döndürme, büyük yazı, kilit, uzun koşu, başka uygulamanın ekran kaydı / üst katmanı / güvenli ekran), `tools/ui-test` (arayüz), `tools/offline-test` (telefonsuz), Android Lint, `tools/apk-incele` (teslim edilen APK'nın içi). Gerçek telefon testi isteğe bağlı: `docs/FIREBASE.md`.

## Sürüm 1.0 (8 Aralık 2026) — erişilebilirlik izni gerektirmez

- **İndir:** GitHub'da **Releases** → **v1.0** → `RenkAyirt-1.0.apk`. Eski sürüm kuruluysa önce onu kaldır.
- Bitmiş sürüm, ama henüz başka kullanıcılarda denenmedi (yalnız geliştiricinin telefonunda ve emülatörde). Sorunları **Issues**'a yazın.
- Ekran yakalama ile çalışır (her başlatmada sistem izin sorar); erişilebilirlik izni istemez.
- **Basit** (düz renkler) ve **Karmaşık** (fotoğraf, video) mod; 30 renk; Renk avcısı (tek renk ailesi).
- **Nişangâh:** sürüklenebilir artı + büyüteç; etiket sığmayan küçük bir yerin rengini söyler.
- **Ölçüm görüntüsü:** yüzen düğmeye uzun bas → her etiketin ölçtüğü alan (yumuşak sarı çizgi).
- Dikey ve yatay ekran; Türkçe ve İngilizce (telefonun diline göre, ayardan da seçilir).
- Test araçları gizli: ayarların en altındaki sürüm yazısına 5 kez dokun.
- Erişilebilirlikli sürüm (Play için) ayrı geliştiriliyor: `tools/play`, dal `erisim-gelistirme`. Dallar: `docs/DALLAR.md`.

- Kod: `app/src/main/java/com/renkayirt/oyun/`
- Renk tanıma: `Detector.java` (Basit mod), `PhotoDetector.java` (Karmaşık mod), semboller: `SymbolPainter.java`

## Modlar (Ayarlar ekranından seçilir)

- **Basit**: net, düz renkler için (bulmaca, düğme, sade ekran). Hızı sabittir (saniyede ≈ 6 tarama); hız ve yoğunluk menüsü yoktur.
- **Karmaşık**: iç içe renkler için (fotoğraf, video, galeri). Büyük renk alanlarının ortasına simge koyar.
  Hız (yalnız bu modda): **Normal** (≈ 6 tarama/sn) ya da **Aşırı** (≈ 12 tarama/sn; telefon ısınabilir, pil çabuk biter, uyarı gösterilir).
  Telefon ısınırsa ya da pil azsa uygulama kendiliğinden yavaşlar; ekran değişmiyorsa tarama zaten atlanır.
  Çok hızlı kayan görüntüde (liste kaydırma) simgeler geç gelebilir ya da bir süre eski yerde kalabilir (bilinen sınır, kabul edildi).
  Beyaz, gri ve siyah da adlandırılır (BEY, GRİ, SYH); büyük siyah bir alanda SYH görmek uygulamanın çalıştığını gösterir.
  Bu üç renk sadece geniş alanlara yazılır (küçük lekelere yazılmaz); siyah ve gri için ekranda en fazla ikişer etiket olur (ekran kalabalıklaşmasın).
  Etiket yerinde kalır: önceki taramadaki yer aynı alanın hâlâ derinindeyse simge oradan oynamaz; top geçince ya da alan değişince yeni yere taşınır.
  Aynı renkteki nesne biraz kayarsa (sayfa kaydı, simge yer değiştirdi) etiket de hemen onunla gider; eski yerde hayalet etiket kalmaz.
  Gölgeli koyu bölgeler (kahverengi, zeytin, koyu yeşil/turkuaz/mor/fuşya, lacivert) yumuşak geçişle bağlı oldukları
  daha açık komşuya katılır: kırmızı topun koyu kenarı da Kırmızı olur. Keskin kenarla ayrılan ya da tek duran koyu renkler adını korur.
  Ekranın 2/3'ünden fazlasını tek renk kaplarsa o renk sağ üst köşedeki kutuda gösterilir.
  Kendi yüzen düğmemiz ve ölçüm yazısı taranmaz (siyah diye etiketlenmesin).
  Simge yoğunluğu (yalnız Karmaşık'ta): Az (en büyük alanların 8'de biri, en fazla 12), Orta (yarısı, en fazla 40), Çok (hepsi, en fazla 120; ısınabilir).
- Küçük bir yerin rengi için Nişangâh var; otomatik mod sonra konuşulacak.

## Pil ve sabit ekran

- Ekran değişmediyse ve simgeler oturduysa tarama yapılmaz (pil ve ısınma için). Altındaki ekran değişmediyse simge silinmez ya da taşınmaz, yeni simge de eklenmez (kanıt yoksa değişiklik yok); böylece sabit ekranda yanıp sönme olmaz.

## Ayarlar

- **Simge stili**: 3 harf (renk kısaltması; varsayılan) ya da Sayılar.
- **Simge zemini**: Çerçeve (açık simge, siyah kenarlık; varsayılan) ya da Sarı plaka (sarı zemine siyah simge; açık ve koyu her renkte okunur).
- Açıklamalar tek satırdır; "daha fazla"ya dokununca tamamı açılır.
- **Simge listesi** (en altta): renkler ailelere göre gruplu (Kırmızılar, Turuncular, Sarılar, Yeşiller, Turkuazlar, Maviler, Morlar, Pembeler, Kahveler, Beyaz-gri-siyah),
  her ailede açıktan koyuya sıralı. Satırda renk adı, 3 harfli kod ve sayı yazar; dairenin içinde seçili stildeki simge görünür. Stil ya da zemin değişince yeniden çizilir; tarama yapmaz.
  (Eskiden ekranın üstünde sabit bir önizleme vardı; listeyle aynı işi gördüğü için kaldırıldı. Simge boyutu artık listede görünmez.)
- Uygulamayı son uygulamalar listesinden kaydırarak kapatırsan servis, simgeler ve ON/OFF düğmesi de kapanır.
- Simgeler ekranın gerçek boyuna göre çizilir. 3 tuşlu gezinme çubuğu açıkken simge katmanı ekrandan çubuk kadar (≈48 dp) kısa kalır; konum buna göre düzeltilir
  (düzeltilmeseydi etiketler ekranın altına doğru gittikçe daha çok yukarı kayardı). Ölçüm yazısında katman kısaysa `kısa138` gibi bir not görünür.
- İzinler (1.0): ekran yakalama, üstte gösterme, bildirim. Erişilebilirlik servisi ve internet izni yoktur. 1.1 normal sürüme kamera izni eklendi (yalnız Kamera modu için); internet izni yine yoktur.

## Renk adları (30)

Her renk tek kelimelik farklı bir ad alır; 3 harfli kod adın kısaltmasıdır. Siyah ve Gri sadece Karmaşık modunda kullanılır.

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

## Lisans ve telif

Telif hakkı © 2026 AmColorblind. Bu proje **GNU GPL-3.0** lisansıyla herkese ücretsiz verilir (bkz. `LICENSE`).
Kullanabilir, kopyalayabilir, değiştirebilirsin. Değiştirip başkalarına dağıtırsan kendi sürümünün kaynak kodunu da GPL-3.0 ile
açık ve ücretsiz vermek, telif satırını ve bu lisansı korumak zorundasın; kapalı (gizli kaynaklı) bir ürüne çeviremezsin.
Uygulama ve kod yazılımı "olduğu gibi" verilir, garanti yoktur.
