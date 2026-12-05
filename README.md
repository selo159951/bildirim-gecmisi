# Bildirim Geçmişi

Android için kişisel bildirim geçmişi uygulaması (`com.flaxon.bildirim`). Gelen bildirimleri telefonda saklar,
uygulama ve kişi/grup sohbetlerine ayırır, arar ve filtreler. Bildirimler hiçbir yere gönderilmez; internet
yalnızca güncelleme denetimi içindir.

- **Sohbetler:** bildirimler başlığa göre (WhatsApp'ta kişi/grup) gruplanır, mesaj balonları ve gün ayraçlarıyla gösterilir.
- **Arama ve filtre:** uygulama, tarih aralığı, favori, sıralama; sonuçlar kişi başına tek satır.
- **Yedek:** Notification History Log `.nhl` yedeğini içe aktarır, aynı biçimde dışa aktarır, CSV verir.
- **Otomatik güncelleme:** `https://selimoguz.com.tr/notification/surum.json`; APK SHA-256 ve boyutla doğrulanır.
- **Pil:** olay tabanlı dinleyici; sürekli güncellenen (müzik, navigasyon, indirme) bildirimler yazılmaz.

<img src="docs/ekran-ana.jpg" width="300" alt="Ana ekran: uygulamalar, son bildirim zamanı ve bildirim sayısı (mesaj önizlemeleri bulanıklaştırıldı)">

## Derleme

```bash
bash derle.sh                       # testler + debug APK (Türkçe yol nedeniyle ASCII klasörde derler)
bash yayinla.sh <kod> <ad> "notlar" # testler + imzalı release + site/notification/surum.json
```

Release imza anahtarı depoda değildir (`C:\Users\seloo\dev\anahtarlar\`). Anahtar kaybolursa kurulu uygulama güncellenemez.

Kotlin, Jetpack Compose (Material 3), SQLite, NotificationListenerService. Testler: JUnit + Robolectric.
