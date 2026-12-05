# Bildirim Geçmişi 1.1 — plan (2026-12-05)

## 1. Sohbetler (kişi/grup bazında)
- Uygulama sayfası artık **sohbet listesi**: bildirim başlığına göre gruplanır (WhatsApp'ta "Mert", "Kuzenler" …).
  Her satırda baş harf avatarı, son mesaj, saat, adet. Üstte arama (sohbet adı veya mesajda).
- Sohbete dokununca **mesaj balonları**: eskiden yeniye, gün ayraçları (Bugün / Dün / tarih),
  grup mesajında gönderen adı kalın (`<strong>Ad</strong>: metin` biçimi orijinal yedekten gelir).
  Sohbet içi arama, uzun basınca Kopyala / Favori / Sil, menüde "Sohbeti sil".
- Dinleyici: grup sohbetinde `EXTRA_CONVERSATION_TITLE` başlık olur, gönderen metne `<strong>Ad</strong>: ` olarak yazılır
  (orijinal yedekle aynı biçim). Başlıktaki " (3 mesaj)" eki atılır.
- Veritabanı v2: `(paket, baslik, zaman)` indeksi.

## 2. Arama ve filtre (genel)
- Ana ekrandaki büyüteç: tüm bildirimlerde arama + filtreler: uygulama, tarih aralığı, sadece favoriler,
  sıralama (yeni→eski, eski→yeni, başlık A-Z, Z-A). Orijinaldeki "Bildirimleri Filtrele" ekranına denk.
- Ana ekranda "Bugün N bildirim" özeti.

## 3. Otomatik güncelleme
- Adres (değişmez): `https://selimoguz.com.tr/notification/surum.json`
  `{"versionCode":2,"versionName":"1.1","apk":"https://selimoguz.com.tr/notification/BildirimGecmisi-1.1.apk","sha256":"…","boyut":123,"notlar":"…"}`
- Uygulama açılışta (en fazla 6 saatte bir) ve dinleyici servis günde bir kez (gelen bildirimle uyanmışken; ekstra pil yok) kontrol eder.
  Yeni sürüm varsa: uygulamada kart + bildirim. "Güncelle" → APK indirilir, **SHA-256 ve boyut doğrulanır**, PackageInstaller ile kurulur.
  Android aynı imza değilse kurmaz (ikinci güvenlik). Android 11'de kurulum için "Yükle"ye basmak gerekir (Android sessiz kuruluma izin vermez).
- Sadece HTTPS, sabit adres; indirme yarım kalırsa / hash tutmazsa dosya silinir, kurulum yapılmaz.
- İmza: kalıcı release anahtarı `C:\Users\seloo\dev\anahtarlar\bildirim.jks` (yedeklenmeli!). Anahtar kaybolursa güncelleme imkânsız.
  Telefondaki 1.0 debug anahtarıyla imzalı → 1.1'e geçerken bir kez kaldırıp kurmak gerekir (içinde kayıt yok).
- İzinler: INTERNET (yalnızca güncelleme denetimi), REQUEST_INSTALL_PACKAGES, POST_NOTIFICATIONS.

## 4. Site
- `site/notification/`: index.html (indirme sayfası, kurulum adımları), surum.json, BildirimGecmisi-<sürüm>.apk.
- `yayinla.sh`: derle → APK'yı kopyala → sha256 → surum.json → FTP (önce APK, sonra surum.json).
- FTP: mevcut `sesdefteri@` hesabı yalnızca /ses-defteri klasörünü görüyor. cPanel'de `public_html/notification`
  klasörü için yeni FTP hesabı gerekir (kullanıcı adımı).

## 5. Test
- Birim + Robolectric: sohbet gruplama, HTML gönderen ayrıştırma, filtreler, surum.json ayrıştırma, hash doğrulama.
- Emülatör uçtan uca: 1.1 kur → yerel sunucuda 1.2 yayınla → uygulama bulur, indirir, doğrular, kurar; veriler kalır.
  Bozuk hash / 404 / eski sürüm senaryoları.
