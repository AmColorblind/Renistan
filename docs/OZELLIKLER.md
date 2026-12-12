# Yeni özellikler: ne yapar, nasıl kapatılır, nasıl silinir

Son güncelleme: 12 Aralık 2026.

Her yeni özelliğin bir **anahtarı** var: `app/src/main/java/com/renkayirt/oyun/Ozellik.java`.

- **Kapatmak (kolay):** anahtarı `true` yerine `false` yap, yeniden derle. Özellik ekranda görünmez ve hiç çalışmaz.
  Uygulama, özellik hiç yokmuş gibi davranır.
- **Tamamen silmek:** aşağıda her özelliğin altındaki listeyi uygula, en son anahtarı `Ozellik.java`'dan sil.
  Satırları bulmak için dosyada anahtarın adını ara (örneğin `Ozellik.SESLI_SOYLE`). Satır numaraları zamanla kayar;
  buradaki numaralar 12 Aralık 2026 hâlidir.

Her özellik kendi dosyasında durur; ana koda yalnız kısa `if (Ozellik.X)` satırlarıyla bağlanır.

---

## 1. Sorun bildir — `SORUN_BILDIR`

**Ne yapar:** Ayarlar → Hakkında kartında "Sorun bildir" düğmesi. Tarayıcıda GitHub'ın yeni bildirim sayfası açılır;
sürüm, Android sürümü ve telefon modeli önceden yazılıdır. Uygulamanın internet izni yoktur: gönderen tarayıcıdır,
göndermek kullanıcının kararıdır.

**Tamamen silmek:**
- Dosyayı sil: `SorunBildir.java`
- `MainActivity.java`: Hakkında kartındaki `if (Ozellik.SORUN_BILDIR) { ... }` bloğu (şimdi 986–997. satırlar)
- `PRIVACY.md`: "Sorun bildir (isteğe bağlı)" ve "Report a problem (optional)" maddeleri
- `Ozellik.java`: `SORUN_BILDIR` satırı

---

## 2. Rengi sesli söyle — `SESLI_SOYLE`

**Ne yapar:** Kullanıcı tek bir rengi sorduğunda rengin adını telefon sesli söyler (ör. "Somon, açık kırmızı"):
- Kamera modu: noktaya dokunup parmağını kaldırınca. "Işık" açıkken lambanın rengi ("kırmızı ışık").
- Resim modu: resimde bir yere dokununca.
- Nişangâh: artıyı sürükleyip parmağını kaldırınca (yeni okuma gelince, en geç 0,7 saniye sonra).

Telefonun kendi konuşma (metin okuma) motoru kullanılır: izin gerekmez, internet gerekmez. Dil uygulamanın diline
uyar (Türkçe / İngilizce). Telefonda Türkçe ses yüklü değilse motorun kendi dili kullanılır; motor hiç yoksa ses
çıkmaz, uygulama çökmez. Aynı ad 1,5 saniyede bir kereden sık söylenmez. Ayar: Araçlar kartında
**"Rengi sesli söyle"** kutusu (açık başlar; ayar anahtarı `sesli`).

**Tamamen silmek:**
- Dosyayı sil: `Seslendir.java`
- `MainActivity.java`: Araçlar kartında `if (Ozellik.SESLI_SOYLE) { ... }` bloğu (kutu + not, şimdi 693–697)
- `KameraActivity.java`: `ses` alanı (97), `onCreate` içindeki satır (109), `onDestroy` metodunun tamamı (362–366),
  `ProbeView.onTouchEvent` içindeki `if (Ozellik.SESLI_SOYLE ...) { ... }` bloğu (698–700)
- `ResimActivity.java`: `ses` alanı (67), `onCreate` içindeki satır (82), `onDestroy` içindeki satır (114),
  `onSingleTapConfirmed` içindeki satır (516)
- `NisanView.java`: `ses` alanı (52), kurucudaki satır (60), `onDetachedFromWindow` metodunun tamamı (63–67),
  `setData` içindeki satır (115), `ACTION_UP` içindeki `else if (...) ses.parmakKalkti();` satırı (243)
- `AndroidManifest.xml`: `<queries>` bloğu ve üstündeki yorum (14–19). Android 11 ve üstünde konuşma motorunu
  görebilmek için gerekir; izin değildir.
- `PRIVACY.md`: "Rengi sesli söyle (isteğe bağlı)" ve "Say the color aloud (optional)" maddeleri
- `tools/ui-test/ui_check.py`: `yenilikler_denemesi` içindeki U18 bölümü (silinmezse "atlandi" yazar, hata vermez)
- `Ozellik.java`: `SESLI_SOYLE` satırı

---

## 3. Mavi-sarı hazır seçim — `MAVI_SARI_HAZIR`

**Ne yapar:** "Karıştırdığım renkler" kartında **Renkleri seç** penceresinin üçüncü düğmesi **"Hazır seçim"** olur.
Küçük bir liste açar:
- **Kırmızı-yeşil:** eskisiyle aynı 10 renk, aynı davranış.
- **Mavi-sarı:** seyrek görülen mavi-sarı (tritan) renk körlüğünde sık karışan 13 renk:
  - mavi ile yeşil / turkuaz: Mavi, Gök, Yeşil, Turkuaz, Nane, Petrol
  - sarı ile pembe / mor / açık gri: Sarı, Pembe, Lavanta, Krem, Gri
  - koyu mavi ile siyah: Lacivert, Siyah

Liste `ColorGroups.BLUE_YELLOW` içindedir (açıklaması yanında). Anahtar `false` olunca üçüncü düğme yine doğrudan
"Kırmızı-yeşil" olur.

**Tamamen silmek:**
- Dosyayı sil: `HazirSecim.java`
- `ColorGroups.java`: `BLUE_YELLOW` dizisi ve üstündeki açıklama (36–43)
- `MainActivity.java`:
  - `pickConfused` içinde `setNeutralButton(Ozellik.MAVI_SARI_HAZIR ? ... : t("Kırmızı-yeşil", "Red-green"), ...)`
    satırını `setNeutralButton(t("Kırmızı-yeşil", "Red-green"), ...)` yap ve `if (Ozellik.MAVI_SARI_HAZIR) { ... }`
    bloğunu sil (1331–1343). `hazirUygula(...)` metodu kalabilir: Kırmızı-yeşil onu kullanır.
  - Karıştırdığım renkler kartında `if (Ozellik.MAVI_SARI_HAZIR) new Info(...)` satırı (884)
- `tools/ui-test/ui_check.py`: `MAVI_SARI` ve U19 bölümü (silinmezse "atlandi" yazar). U13'teki "Hazır seçim"
  satırları kalabilir (düğme yoksa çalışmaz).
- `Ozellik.java`: `MAVI_SARI_HAZIR` satırı

---

## 4. Uygulamaya göre kapalı — `UYGULAMAYA_GORE_KAPALI`

**Ne yapar:** Erişilebilirlik ile çalışırken (Play sürümü) ayar ekranında **"Bu uygulama: …"** kartında beşinci
seçenek: **"Kapalı (bu uygulamada etiket yok)"**. O uygulama öndeyken:
- etiketler silinir, ekran taranmaz (pil harcanmaz);
- servis erişilebilirlikten yalnız öndeki uygulamanın adını sorar (ekran görüntüsü alınmaz), saniyede 2 kez;
- başka bir uygulamaya geçince etiketler eskisi gibi gelir;
- Nişangâh orada da çalışır (kullanıcı kendisi açtı).

Ekran yakalama ile başlatılınca uygulama hangi uygulamada olduğunu bilmez: orada bu seçenek etki etmez (diğer
"Bu uygulama" ayarları gibi).

**Ayar nerede durur:** ayrı bir anahtar, `kapali@<paket>` = true. Eski `mod@<paket>` (0 Basit, 1 Karmaşık,
2 Otomatik) hiç değişmez. Böylece özellik silinirse ya da eski bir sürüm kurulursa o uygulama önceki moduyla çalışır.
(`mod@` içine 3 yazsaydık eski kod onu Basit sayardı, ayar ekranı Otomatik gösterirdi.)

**Tamamen silmek:**
- Dosyayı sil: `UygulamaKapali.java`
- `CaptureService.java`:
  - `kapali` alanı (128)
  - `erisimRun` içinde `if (Ozellik.UYGULAMAYA_GORE_KAPALI) { ... }` bloğu (338–350)
  - `openSettings` içinde `kapaliUyg` satırı (1176) ve koşuldaki `&& !kapaliUyg`
  - `processCommon` içinde yorum + `if (...) return;` satırı (1366–1367)
  - `onDestroy` içinde `kapali.bitir()` satırı (1688)
- `MainActivity.java` ("Bu uygulama" kartı): `if (Ozellik.UYGULAMAYA_GORE_KAPALI) { ... }` blokları (554–557 ve
  570–573) ve `note(perApp, UygulamaKapali.not())` satırı (579)
- `tools/play/RenkErisimService.java`: `shoot` başındaki `if (Ozellik.UYGULAMAYA_GORE_KAPALI ...) { ... }` bloğu (101–108)
- `tools/ui-test/ui_check.py`: `_kapali_denemesi` ve `play_denemesi` sonundaki çağrısı (U20; silinmezse "atlandi" yazar)
- `Ozellik.java`: `UYGULAMAYA_GORE_KAPALI` satırı
- Telefonlarda kalmış `kapali@...` ayarları zararsızdır (kimse okumaz).

## KILITTE_YENIDEN_BASLAT — Kilitlenince "yeniden başlat" bildirimi (12 Aralık 2026)

- **Ne yapar:** Android 15 (QPR1) ve Android 16, telefon kilitlenince ekran yakalamayı kendisi durdurur. Eskiden RenkAyırt sessizce kapanıyordu, kullanıcı neden etiket gelmediğini anlamıyordu. Şimdi sessiz bir bildirim kalır: "Ekran yakalama durdu … Yeniden başlatmak için dokun." Dokununca ayar ekranı açılır ve ekran yakalama izni hemen sorulur (yalnız "Şimdi başlat" demek yeter).
- **Anahtar:** `Ozellik.KILITTE_YENIDEN_BASLAT`
- **Silmek için:** `KilitBildirimi.java` dosyasını sil; `CaptureService.java` içinde `KilitBildirimi` geçen 3 satırı, `MainActivity.java` içinde `onResume` sonundaki "bildirimden gelindi" bloğunu ve `onNewIntent` metodunu sil; `Ozellik.java`'daki satırı sil.

## FD_BEKCISI — Dosya tanıtıcı bekçisi (12 Aralık 2026)

- **Ne yapar:** Zorlama testinde Android 16 emülatöründe etiket katmanı çizildikçe uygulamanın açık "dosya tanıtıcı" sayısı durmadan arttı (simgeler kapalıyken artmadı; Android 8–15'te hiç artmadı). Telefonda olup olmadığı bilinmiyor. Sınıra ulaşırsa uygulama çöker. Şimdilik VARSAYILAN KAPALI (etkisi kanıtlanmadı); ayar `fd_esik` > 0 verilirse her 15 saniyede bir sayar, başlangıçtan bu kadar fazla olunca etiket katmanı penceresini kaldırıp yeniden kurar (etiketler korunur, yüzen düğme üstte kalır). Sızıntı yoksa hiç çalışmaz.
- **Anahtar:** `Ozellik.FD_BEKCISI` (eşik ayarı `fd_esik`, yalnız test için)
- **Silmek için:** `FdBekcisi.java`'yı sil; `CaptureService.java`'da `fdBekci` alanını, `katmaniYenile()` metodunu ve `statsTick()` içindeki `FD_BEKCISI` bloğunu sil; `OverlayView.java`'da `devral()` metodunu sil; `Ozellik.java`'daki satırı sil.

## DESEN_NORMAL_SURUMDE — Normal sürümde Desen (kamera ve resimde) (12 Aralık 2026)

- **Ne yapar:** Erişimsiz (normal) sürümde de Ayarlar → Simge stili'nde "Desen (taralı alan, kamera ve resimde)" seçilebilir. Kamera ve Resim modunda etiket yerine her renk alanı kendi deseniyle taranır. Oyun ekranında bu sürümde 3 harf kalır (ekran yakalamada desen ölçümü bozar). "Karıştırdığım renkler" açıksa yalnız o renkler taranır.
- **Anahtar:** `Ozellik.DESEN_NORMAL_SURUMDE`
- **Silmek için:** `MainActivity.java`'da `desenVar` değişkenini `playB` yap ve `if (!playB && desenVar)` bilgi bloğunu sil; `Ozellik.java`'daki satırı sil.
