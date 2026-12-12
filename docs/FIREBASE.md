# Firebase Test Lab — adım adım (Hasan için, ~15–20 dk, ücretsiz)

Ne işe yarar: Google'ın gerçek telefonlarında (eski modeller dahil) RenkAyırt'ı "Robo" aracı kendi kendine gezer, çökme olursa yakalar. Ücretsiz planda günde 5 gerçek telefon + 10 sanal telefon denemesi. Kredi kartı gerekmez.

Güvenlik: Bu iş için AYRI, boş bir Firebase projesi aç (başka hiçbir şey koyma). Anahtar yalnız bu projeye yetki verir.

## 1. Firebase projesi (5 dk)
1. Tarayıcıda console.firebase.google.com aç, Google hesabınla gir.
2. "Proje oluştur" → ad: `renkayirt-test` → Google Analytics: KAPALI → Oluştur.
3. Plan "Spark (ücretsiz)" olarak kalır. Ücretli plana geçme.

## 2. İki servisi aç (2 dk)
1. console.cloud.google.com → üstte proje olarak `renkayirt-test` seç.
2. Arama kutusuna "Cloud Testing API" yaz → Etkinleştir.
3. Arama kutusuna "Cloud Tool Results API" yaz → Etkinleştir.

## 3. Anahtar (hizmet hesabı) (5 dk)
1. console.cloud.google.com → IAM ve Yönetici → Hizmet hesapları → "Hizmet hesabı oluştur".
2. Ad: `github-test` → Oluştur ve devam et.
3. Rol: "Temel → Düzenleyici" (Editor). Firebase'in kendi belgesi gcloud ile test için bu rolü istiyor. Devam → Bitti.
4. Listede `github-test`e tıkla → "Anahtarlar" sekmesi → Anahtar ekle → Yeni anahtar → JSON → Oluştur. Bir .json dosyası iner. Bu dosyayı KİMSEYLE paylaşma, bana da gönderme.

## 4. Anahtarı GitHub'a koy (3 dk)
1. github.com/AmColorblind/Renistan → Settings → Secrets and variables → Actions → "New repository secret".
2. Name: `FIREBASE_ANAHTAR`  Secret: indirdiğin .json dosyasının TÜM içeriğini yapıştır → Add secret.
3. Bana yalnız "anahtar eklendi" yaz. Gerisini ben yaparım (iş akışı hazır bekleyecek).

## Vazgeçersen
GitHub'da secret'ı sil, Firebase'de projeyi sil. Hiçbir şey ücretlenmez.
