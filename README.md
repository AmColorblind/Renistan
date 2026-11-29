# RenkAyırt Oyun

Renk körlüğü için: ekrandaki renklerin üstüne küçük şekil, harf, sayı veya 3 harfli renk kısaltması (BEY, SAR, MAV...) çizen Android uygulaması.

- APK: GitHub'da **Actions** sekmesi → son çalışma → **RenkAyirt-APK**.
- Kod: `app/src/main/java/com/renkayirt/oyun/`
- Renk tanıma: `Detector.java` (Basit mod), `PhotoDetector.java` (Fotoğraf modu), semboller: `SymbolPainter.java`

## Modlar (Ayarlar ekranından seçilir)

- **Basit**: oyun, düğme ve sade ekranlar için. Sık tarar.
- **Fotoğraf / karmaşık ekran**: fotoğraf, video, galeri için. Büyük renk alanlarının ortasına simge koyar,
  3 kat seyrek tarar. Beyaz, gri ve siyah yerlere simge konmaz.
  Ekranın 2/3'ünden fazlasını tek renk kaplarsa o renk sağ üst köşedeki kutuda gösterilir.
  Simge yoğunluğu: Az (en büyük alanların 8'de biri, en fazla 12), Orta (yarısı, en fazla 40), Çok (hepsi, en fazla 120; ısınabilir).
- Daire (dokununca o yerin rengini söyler) ve otomatik mod sonra eklenecek.
