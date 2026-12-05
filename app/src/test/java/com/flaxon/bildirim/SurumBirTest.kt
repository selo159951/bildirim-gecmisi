package com.flaxon.bildirim

import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** 1.1: sohbetler, filtreler, grup mesajı biçimi ve güncelleme doğrulaması. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SurumBirTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db get() = Veritabani.al(ctx)

    @After fun kapat() = Veritabani.kapat()

    // ---- Metin ----

    @Test fun grupGondereniAyrisir() {
        assertEquals("Deniz" to "Akşam yemeği hazır", Metin.ayristir("<strong>Deniz</strong>: Akşam yemeği hazır"))
        assertEquals(null to "düz mesaj <b>", Metin.ayristir("düz mesaj <b>"))
        // Dinleyicinin yazdığı biçim geri aynen okunur, özel karakterler bozulmaz.
        val yazilan = Metin.grupMesaji("Ali & Veli", "a < b \"tamam\"")
        assertEquals("Ali & Veli" to "a < b \"tamam\"", Metin.ayristir(yazilan))
        assertEquals("Ali & Veli: a < b \"tamam\"", Metin.duz(yazilan))
    }

    @Test fun baslikEkiTemizlenir() {
        assertEquals("Kuzenler", Metin.baslikTemizle("Kuzenler (3 mesaj)"))
        assertEquals("Kuzenler", Metin.baslikTemizle("Kuzenler (12 yeni mesaj)"))
        assertEquals("Work", Metin.baslikTemizle("Work (2 messages)"))
        assertEquals("Can 1", Metin.baslikTemizle("Can 1"))
        assertEquals("Takım (2024)", Metin.baslikTemizle("Takım (2024)"))
    }

    // ---- Veritabanı: sohbetler ve filtre ----

    @Test fun sohbetlereAyrilirVeFiltrelenir() {
        db.hepsiniSil()
        val g = 1_700_000_000_000L
        db.ekle("com.whatsapp", "Mert", "selam", g, null)
        db.ekle("com.whatsapp", "Mert", "nasılsın", g + 1000, null)
        db.ekle("com.whatsapp", "Can", "maç var", g + 2000, null)
        db.ekle("com.whatsapp", "Can 1", "başka Can", g + 3000, null)
        db.ekle("com.getir", "Sipariş", "yolda", g + 4000, null)

        val s = db.sohbetler("com.whatsapp")
        assertEquals(listOf("Can 1", "Can", "Mert"), s.map { it.baslik })
        assertEquals(2, s.last().adet)
        assertEquals("nasılsın", s.last().sonMetin)
        assertEquals(listOf("Mert"), db.sohbetler("com.whatsapp", "nasıl").map { it.baslik })

        assertEquals(listOf("selam", "nasılsın"), db.ara(Filtre(paketler = setOf("com.whatsapp"), baslik = "Mert", sira = Sira.ESKI)).map { it.metin })
        assertEquals(5, db.ara(Filtre()).size)
        assertEquals(1, db.ara(Filtre(bas = g + 3500)).size)
        assertEquals(2, db.ara(Filtre(bas = g + 500, bit = g + 2500)).size)
        assertEquals(listOf("com.getir"), db.ara(Filtre(paketler = setOf("com.getir"))).map { it.paket })
        assertEquals(listOf("Can", "Can 1", "Mert", "Mert", "Sipariş"), db.ara(Filtre(sira = Sira.AZ)).map { it.baslik })
        // Genel arama: aynı kişinin sonuçları tek satır, en yeni mesajla
        val g1 = db.araSohbetler(Filtre(paketler = setOf("com.whatsapp")))
        assertEquals(listOf("Can 1" to 1, "Can" to 1, "Mert" to 2), g1.map { it.baslik to it.adet })
        assertEquals("nasılsın", g1.last().sonMetin)
        assertEquals(g + 1000, g1.last().sonZaman)
        assertEquals(listOf("Can", "Can 1", "Mert", "Sipariş"), db.araSohbetler(Filtre(sira = Sira.AZ)).map { it.baslik })
        assertEquals(1, db.araSohbetler(Filtre("selam")).single().adet) // yalnızca eşleşen mesaj sayılır
        db.sohbetiSil("com.whatsapp", "Mert")
        assertEquals(listOf("Can 1", "Can"), db.sohbetler("com.whatsapp").map { it.baslik })
        assertEquals(3, db.sayi(g))
    }

    // ---- Dinleyici: WhatsApp tarzı grup bildirimi ----

    @Suppress("DEPRECATION")
    private fun sbn(paket: String, n: Notification) =
        StatusBarNotification(paket, paket, 1, null, 0, 0, 0, n, Process.myUserHandle(), System.currentTimeMillis())

    @Test fun grupBildirimiSohbetAdiylaKaydedilir() {
        db.hepsiniSil()
        val s = Robolectric.setupService(DinleyiciServis::class.java)
        val ben = Person.Builder().setName("Ben").build()
        val stil = NotificationCompat.MessagingStyle(ben).setConversationTitle("Kuzenler").setGroupConversation(true)
            .addMessage("Akşam geliyor musun?", 1L, Person.Builder().setName("Deniz").build())
        val n = NotificationCompat.Builder(ctx, "k").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Kuzenler (2 mesaj): Deniz").setContentText("Akşam geliyor musun?").setStyle(stil).build()
        s.onNotificationPosted(sbn("com.whatsapp", n))

        val tek = NotificationCompat.Builder(ctx, "k").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Mert").setContentText("geldim").build()
        s.onNotificationPosted(sbn("com.whatsapp", tek))

        val kayit = db.ara(Filtre(sira = Sira.AZ))
        assertEquals(listOf("Kuzenler", "Mert"), kayit.map { it.baslik })
        assertEquals("Deniz" to "Akşam geliyor musun?", Metin.ayristir(kayit[0].metin))
        assertEquals("geldim", kayit[1].metin)
    }

    // ---- Güncelleme ----

    private val kok = "https://selimoguz.com.tr/notification/"
    private fun json(apk: String = kok + "BildirimGecmisi-1.2.apk", sha: String = "a".repeat(64), boyut: Long = 10) =
        """{"versionCode":3,"versionName":"1.2","apk":"$apk","sha256":"$sha","boyut":$boyut,"notlar":"x"}"""

    @Test fun surumJsonDogrulanir() {
        val s = Guncelleme.ayristir(json(), kok)
        assertEquals(3, s.kod); assertEquals("1.2", s.ad); assertEquals(10, s.boyut)
        // Başka sunucu, düz http, üst klasör, bozuk hash, saçma boyut, bozuk JSON reddedilir.
        for (bozuk in listOf(
            json(apk = "https://kotu.com/x.apk"), json(apk = "http://selimoguz.com.tr/notification/x.apk"),
            json(apk = "https://selimoguz.com.tr/notificationx/x.apk"),
            json(apk = kok + "../x.apk"), json(sha = "abc"), json(sha = "g".repeat(64)), json(boyut = 0), json(boyut = -5),
            "{}", "değil json",
        )) assertThrows(bozuk, Exception::class.java) { Guncelleme.ayristir(bozuk, kok) }
        // Yayın derlemesinin gerçek adresi
        assertEquals("https://selimoguz.com.tr/notification/", Guncelleme.izinliKok)
    }

    @Test fun indirilenDosyaDogrulanir() {
        val veri = "merhaba apk".toByteArray()
        val sha = MessageDigest.getInstance("SHA-256").digest(veri).joinToString("") { "%02x".format(it) }
        val dogru = Guncelleme.Surum(3, "1.2", kok + "a.apk", sha, veri.size.toLong(), "")
        val f = File.createTempFile("guncelleme", ".apk")
        var son = 0f
        Guncelleme.dosyayaYaz(ByteArrayInputStream(veri), f, dogru) { son = it }
        assertArrayEquals(veri, f.readBytes()); assertEquals(1f, son)

        assertThrows(IOException::class.java) { Guncelleme.dosyayaYaz(ByteArrayInputStream(veri), f, dogru.copy(sha256 = "0".repeat(64))) }
        assertThrows(IOException::class.java) { Guncelleme.dosyayaYaz(ByteArrayInputStream(veri), f, dogru.copy(boyut = veri.size + 1L)) }
        assertThrows(IOException::class.java) { Guncelleme.dosyayaYaz(ByteArrayInputStream(veri), f, dogru.copy(boyut = veri.size - 1L)) }
        f.delete()
    }
}
