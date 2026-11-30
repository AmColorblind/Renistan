# Emülatör testi

Ürün APK'sına hiçbir şey eklemez. GitHub Actions'ta ücretsiz bir Android emülatörü açar ve **eski** (8639e7c) ile **yeni** (bu sürüm) APK'yı aynı yapay sahnede dener. Eski/yeni sırası iki tur tekrarlanır (`REPEAT`), böylece ölçüm dalgalanması görülür.

- `sahne/` : ayrı küçük Android uygulaması (renkli kutular; istenirse hafif titreyen arka plan ya da alt satırlarda gezen parlak şerit). Ürünle ilgisi yok.
- `emutest.py` : testi yürütür, sonuçları yazı olarak iş günlüğüne basar (en sonda `KARSILASTIRMA` tablosu).
- `../../.github/workflows/emulator-test.yml` : iş akışı (elle başlatılır ya da bu klasör değişince).

Sahneler ve ölçülenler:
- **temiz-sabit**, **gurultulu-sabit** (canlı ama değişmeyen ekran), **hareketli-serit** (alt satırdaki küçük karelerin üstünden parlak şerit geçer): simge haritasının değişmesi (titreme), CPU, ürünün kendi ölçüm yazısı (tarama/sn, kare/sn, titreme D/T; ekrandan kırpılıp OCR ile okunur).
- **sahne-degisimi**: sahne 6 kez değiştirilir, simgelerin yeni haline oturma süresi ölçülür.

Notlar:
- Emülatör Xiaomi telefonun yerine geçmez. Sıcaklık, pil ve HyperOS bunda ölçülmez; mutlak süreler (ms) emülatöre özgüdür, eski/yeni karşılaştırması anlamlıdır.
- Ekran görüntüleri küçültülüp `IMG:` satırları olarak (base64) günlüğe yazılır.
