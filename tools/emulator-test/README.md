# Emülatör testi

Ürün APK'sına hiçbir şey eklemez. GitHub Actions'ta ücretsiz bir Android emülatörü açar ve **eski** (8639e7c) ile **yeni** (bu sürüm) APK'yı aynı yapay sahnede dener.

- `sahne/` : ayrı küçük Android uygulaması (renkli kutular, istenirse gürültü ya da hareketli top). Ürünle ilgisi yok.
- `emutest.py` : testi yürütür, sonuçları yazı olarak iş günlüğüne basar.
- `../../.github/workflows/emulator-test.yml` : iş akışı (elle başlatılır ya da bu klasör değişince).

Ölçülenler (günlükte `SONUC` satırları):
- sabit ekranda simge haritasının değişmesi (titreme),
- hareketli topta ve boşta CPU yüzdesi,
- sahne değişince simgelerin oturma süresi.

Notlar:
- Emülatör Xiaomi telefonun yerine geçmez. Sıcaklık, pil ve HyperOS bunda ölçülmez.
- Ekran görüntüleri küçültülüp `IMG:` satırları olarak (base64) günlüğe yazılır.
