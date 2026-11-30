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
