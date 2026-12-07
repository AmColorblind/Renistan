# Google Play'e yayın rehberi (RenkAyırt)

Hazırlayan: Claude, 7 Aralık 2026. Kurallar değişebilir; yayından önce Play Console'daki güncel metinlere bakın.

## Hazır olanlar (depoda)
| Konu | Durum | Yer |
|---|---|---|
| Hedef API 36 (Play: 31 Ağustos 2026'dan beri yeni uygulamalar için şart) | Hazır | `app/build.gradle` (AGP 8.13.2, Gradle 8.13) |
| Android 15+ kenardan kenara çizim | Hazır (ayar ekranı, ölçüm görüntüsü) | `MainActivity.fitSystemBars` |
| Play sürümü: erişilebilirlik kaynağı (izin bir kez, etiket kendini ölçmez) | Hazır, emülatörde test ediliyor (U8) | `tools/play/` |
| GitHub sürümü: erişilebilirlik yok (Play Protect engeline takılmaz) | Hazır | ana `app/` |
| Özgün simge | Hazır | `app/src/main/res/`, `fastlane/.../images/icon.png` |
| Öne çıkan görsel 1024x500 (TR, EN) | Hazır | `fastlane/metadata/android/*/images/featureGraphic.png` |
| Mağaza metinleri (TR, EN) | Hazır | `fastlane/metadata/android/*/` |
| Gizlilik politikası (TR, EN) | Hazır | `PRIVACY.md` → bağlantı: https://github.com/AmColorblind/Renistan/blob/main/PRIVACY.md (main'e birleşince) |
| İmzalı AAB iş akışı | Hazır, anahtar bekliyor | `.github/workflows/play-aab.yml` |

## Senin yapman gerekenler (sırayla)
1. **Play Console hesabı:** play.google.com/console → kişisel hesap. Tek seferlik **25 ABD doları** (Play'in tek ücreti; uygulama ücretsiz kalır). Kimlik doğrulaması istenir.
2. **Kapalı test (yeni kişisel hesaplar için zorunlu):** en az **12 test kullanıcısı**, **14 gün kesintisiz** kayıtlı kalmalı; sonra "üretim erişimi" istenir. Test kullanıcıları Gmail adresiyle eklenir, uygulamayı Play'den kurar (Play'den kurulduğu için erişilebilirlik engeli yok).
3. **İmza anahtarı (bir kez):** Claude bir yükleme anahtarı üretip sana gönderir; sen GitHub'da Settings → Secrets and variables → Actions'a 4 değer eklersin (`RA_KEYSTORE_B64`, `RA_KEYSTORE_PASS`, `RA_KEY_ALIAS`, `RA_KEY_PASS`). Anahtar dosyasını güvenli bir yerde sakla. Play App Signing açık olacağı için asıl imza anahtarını Google saklar; yükleme anahtarı kaybolursa Play destekten sıfırlatılabilir.
4. **AAB:** GitHub → Actions → "Play AAB" → Run workflow → çıkan `RenkAyirt-Play-AAB` dosyasını Play Console'a yükle.
5. **Ekran görüntüleri:** telefondan en az 2 (öneri 4): oyunda etiketler, fotoğrafta etiketler, Renk avcısı, ayar ekranı.

## Play Console formlarının cevapları
- **Uygulama erişimi:** Tüm işlevler giriş gerektirmeden kullanılabilir.
- **Reklamlar:** Hayır.
- **İçerik derecelendirmesi:** Yardımcı program; şiddet, cinsellik, kumar, kullanıcı etkileşimi yok.
- **Hedef kitle:** 13 yaş ve üstü (öneri; çocuklara yönelik değil).
- **Veri güvenliği:** Veri toplanmıyor, paylaşılmıyor. İnternet izni yok. (Test kaydı ve ölçüm resmi yalnız kullanıcının kendi telefonuna, kendi isteğiyle yazılır.)
- **Erişilebilirlik API beyanı:** Uygulama bir erişilebilirlik aracıdır (`isAccessibilityTool="true"`). Engellilik türü: görme (renk görme eksikliği / renk körlüğü). Temel özellik: ön plandaki uygulamanın görüntüsünü okuyup renkli alanların üstüne renk adı etiketi koymak. Kişisel veri okunmaz, kaydedilmez, gönderilmez; kullanıcı adına işlem yapılmaz.
- **Ön plan hizmeti (mediaProjection):** "Ekran yakalama ile başlat (hızlı)" seçeneği için. Kullanıcı başlatır, bildirimde görünür, bildirime dokununca durur. İstenirse kısa bir tanıtım videosu (ekran kaydı: başlat → etiketler → durdur).
- **Gizlilik politikası bağlantısı:** yukarıdaki `PRIVACY.md` bağlantısı.

## Karar bekleyen (yayından önce, sonra değiştirilemez)
- **Paket adı:** şimdi `com.renkayirt.oyun`. Play'de kalıcıdır ve bağlantıda görünür ("oyun"). İlk yüklemeden önce değiştirmek ücretsizdir (ör. `com.renkayirt.app`); sonra değiştirilemez.

## Bilinmeyenler / riskler
- Erişilebilirlik görüntüsü saniyede en fazla ~3 (Android sınırı); hızlı video için ekran yakalama seçeneği duruyor.
- Bazı uygulamalar (banka, Netflix gibi korumalı pencereler) görüntü vermez: o ekranda etiket çıkmaz.
- Google 2026'da internetten kurulan uygulamalar için geliştirici doğrulaması getiriyor: GitHub APK'si için de Play hesabıyla doğrulanmış geliştirici olmak gerekebilir.
- Play incelemesi erişilebilirlik kullanımını sorgulayabilir; cevaplar yukarıda.
