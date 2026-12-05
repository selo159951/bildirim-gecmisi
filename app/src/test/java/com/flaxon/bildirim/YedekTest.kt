package com.flaxon.bildirim

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YedekTest {
    private val db get() = Veritabani.al(ApplicationProvider.getApplicationContext())

    @After fun kapat() = Veritabani.kapat()

    @Test fun disaAktarIceAktarAyniKayitlariVerir() {
        db.hepsiniSil()
        db.ekle("com.whatsapp", "Ali", "Merhaba \"dünya\" 🧡\nikinci satır", 1_700_000_000_000, "7")
        db.ekle("com.getir", "Sipariş", "Yolda", 1_700_000_100_000, null)
        val id = db.bildirimler("com.getir").single().id
        db.favoriDegistir(id, true)

        val yedek = ByteArrayOutputStream().also { assertEquals(2, Yedek.disaAktar(it, db)) }.toByteArray()
        db.hepsiniSil()
        assertEquals(2, Yedek.iceAktar(ByteArrayInputStream(yedek), db))
        assertEquals(0, Yedek.iceAktar(ByteArrayInputStream(yedek), db)) // ikinci kez çift kayıt yok

        val w = db.bildirimler("com.whatsapp").single()
        assertEquals("Merhaba \"dünya\" 🧡\nikinci satır", w.metin)
        assertTrue(db.bildirimler("com.getir").single().favori)
        assertEquals(1, db.bildirimler(null, "dünya").size)
    }

    /** Gerçek .nhl yedeği (NHL_YEDEK ortam değişkeniyle verilir) uçtan uca açılır ve aynen geri yazılır. */
    @Test fun gercekYedek() {
        val yol = System.getProperty("nhl.yedek").orEmpty()
        assumeTrue("NHL_YEDEK verilmedi", yol.isNotEmpty() && File(yol).exists())
        val beklenen = File(yol).name.substringAfterLast('#').substringBefore('.').toInt()
        db.hepsiniSil()
        val eklenen = File(yol).inputStream().use { Yedek.iceAktar(it, db) }
        println("içe aktarılan: $eklenen / $beklenen, uygulama sayısı: ${db.uygulamalar().size}")
        assertEquals(beklenen, eklenen)

        val yeni = ByteArrayOutputStream().also { Yedek.disaAktar(it, db) }.toByteArray()
        db.hepsiniSil()
        assertEquals(beklenen, Yedek.iceAktar(ByteArrayInputStream(yeni), db))
    }
}
