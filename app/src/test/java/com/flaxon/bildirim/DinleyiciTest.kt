package com.flaxon.bildirim

import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DinleyiciTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @After fun kapat() = Veritabani.kapat()

    @Suppress("DEPRECATION")
    private fun sbn(paket: String, n: Notification) =
        StatusBarNotification(paket, paket, 1, null, 0, 0, 0, n, Process.myUserHandle(), System.currentTimeMillis())

    private fun bildirim(metin: String, ayar: Notification.Builder.() -> Unit = {}) =
        Notification.Builder(ctx, "k").setContentTitle("Başlık").setContentText(metin).apply(ayar).build()

    @Test fun surekliVeIlerlemeBildirimleriKaydedilmez() {
        val s = Robolectric.setupService(DinleyiciServis::class.java)
        Veritabani.al(ctx).hepsiniSil()
        s.onNotificationPosted(sbn("com.whatsapp", bildirim("merhaba")))
        s.onNotificationPosted(sbn("com.whatsapp", bildirim("merhaba"))) // aynısı tekrar: yazılmaz
        s.onNotificationPosted(sbn("com.spotify", bildirim("şarkı") { setOngoing(true) }))
        s.onNotificationPosted(sbn("com.indir", bildirim("%45") { setProgress(100, 45, false) }))
        assertEquals(listOf("com.whatsapp"), Veritabani.al(ctx).uygulamalar().map { it.paket })
        assertEquals(1, Veritabani.al(ctx).toplam())
    }
}
