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
}
