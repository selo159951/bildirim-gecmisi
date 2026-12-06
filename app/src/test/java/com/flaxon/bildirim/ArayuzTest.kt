package com.flaxon.bildirim

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Ekranlar veriyle açılıyor ve gezinme çökmeden çalışıyor mu? */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArayuzTest {
    @get:Rule val kural = createAndroidComposeRule<MainActivity>()

    @After fun kapat() = Veritabani.kapat()

    @Test fun ekranlarArasindaGezinme() {
        val db = Veritabani.al(kural.activity)
        db.ekle("com.whatsapp", "Ayşe", "Akşam görüşelim mi?", System.currentTimeMillis() - 60_000, "1")
        db.ekle("com.whatsapp", "Ayşe", "Tamam", System.currentTimeMillis(), "2")
        db.ekle("com.getir", "Sipariş", "Kuryen yola çıktı", 1_700_000_000_000, null)

        kural.onNodeWithText("Bildirim Geçmişi").assertIsDisplayed()
        kural.onNodeWithText("Bildirim erişimi kapalı").assertIsDisplayed()

        fun bekle(t: String) = kural.waitUntil(3000) { kural.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() }

        // Uygulama sayfası → sohbet listesi (paket etiketi bulunamayınca paket adı görünür)
        bekle("com.whatsapp")
        kural.onNodeWithText("com.whatsapp").performClick()
        bekle("1 sohbet · 2 bildirim")
        kural.onNodeWithText("Ayşe").performClick()
        // Sohbet ekranı: balonlar ve gün ayracı
        bekle("Akşam görüşelim mi?")
        kural.onNodeWithText("Bugün").assertIsDisplayed()
        kural.onNodeWithText("Akşam görüşelim mi?").performClick()
        kural.onNodeWithText("Kopyala").assertIsDisplayed().performClick()
        kural.onNodeWithContentDescription("Geri").performClick()
        kural.onNodeWithContentDescription("Geri").performClick()

        // Genel arama
        kural.onNodeWithContentDescription("Ara").performClick()
        kural.onNode(hasSetTextAction()).performTextInput("kurye")
        bekle("Kuryen yola çıktı")
        kural.onNodeWithText("Favoriler").performClick() // filtre: sadece favoriler → sonuç yok
        bekle("0 sohbet · 0 bildirim")
        kural.onNodeWithContentDescription("Geri").performClick()

        // Ayarlar
        kural.onNodeWithContentDescription("Ayarlar").performClick()
        bekle("3") // toplam arka planda yüklenir
        kural.onNodeWithText("Güncellemeleri denetle").assertIsDisplayed()
        kural.onNode(hasScrollAction()).performScrollToNode(hasText("Yedeği içe aktar"))
        kural.onNodeWithText("Yedeği içe aktar").assertIsDisplayed()
    }

    @Config(qualifiers = "w411dp-h891dp") // tüm uygulamalar ekrana sığsın
    @Test fun topluIslemlerVeSabitleme() {
        val db = Veritabani.al(kural.activity)
        val simdi = System.currentTimeMillis()
        db.ekle("com.whatsapp", "Ayşe", "Bir", simdi - 3000, "1")
        db.ekle("com.whatsapp", "Ayşe", "İki", simdi - 2000, "2")
        db.ekle("com.whatsapp", "Mert", "Selam", simdi - 1000, "3")
        db.ekle("com.getir", "Sipariş", "Kurye", simdi - 86_400_000, null)
        db.ekle("com.eski", "X", "Y", simdi - 2 * 86_400_000, null)

        fun bekle(t: String) = kural.waitUntil(3000) { kural.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() }
        fun yok(t: String) = kural.waitUntil(3000) { kural.onAllNodesWithText(t).fetchSemanticsNodes().isEmpty() }
        fun ust(t: String) = kural.onNodeWithText(t).fetchSemanticsNode().boundsInRoot.top

        // Sabitleme: en eski uygulama başa geçer
        bekle("com.eski")
        assert(ust("com.whatsapp") < ust("com.eski"))
        kural.onNodeWithText("com.eski").performTouchInput { longClick() }
        bekle("1 seçili")
        kural.onNodeWithContentDescription("Başa sabitle").performClick()
        kural.waitUntil(3000) { ust("com.eski") < ust("com.whatsapp") }
        assert(Ayar.sabitler(kural.activity) == setOf("com.eski"))

        // Uygulama olarak silme (onaylı)
        kural.onNodeWithText("com.getir").performTouchInput { longClick() }
        kural.onNodeWithContentDescription("Uygulamaları sil").performClick()
        kural.onNodeWithText("1 uygulama silinsin mi?").assertIsDisplayed()
        kural.onNodeWithText("Sil").performClick()
        yok("com.getir")
        assert(db.uygulamalar().none { it.paket == "com.getir" })

        // Sohbet içinde toplu seçim: favori, sonra sil
        kural.onNodeWithText("com.whatsapp").performClick()
        bekle("Ayşe")
        kural.onNodeWithText("Ayşe").performClick()
        bekle("Bir")
        kural.onNodeWithText("Bir").performTouchInput { longClick() }
        kural.onNodeWithContentDescription("Tümünü seç").performClick()
        bekle("2 seçili")
        kural.onNodeWithContentDescription("Favorilere ekle").performClick()
        kural.waitUntil(3000) { db.ara(Filtre(sadeceFavori = true)).size == 2 }
        kural.onNodeWithText("İki").performTouchInput { longClick() }
        kural.onNodeWithContentDescription("Seçilenleri sil").performClick()
        kural.onNodeWithText("Sil").performClick()
        yok("İki")
        assert(db.ara(Filtre(baslik = "Ayşe")).map { it.metin } == listOf("Bir"))
        kural.onNodeWithContentDescription("Geri").performClick()

        // Sohbet listesinde toplu silme
        bekle("Mert")
        kural.onNodeWithText("Mert").performTouchInput { longClick() }
        kural.onNodeWithContentDescription("Seçilen sohbetleri sil").performClick()
        kural.onNodeWithText("Sil").performClick()
        yok("Mert")
        assert(db.sohbetler("com.whatsapp").map { it.baslik } == listOf("Ayşe"))
    }
}
