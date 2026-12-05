package com.flaxon.bildirim

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

/** Gelen her bildirimi yerel veritabanına yazar. İnternet izni yoktur; veri telefondan çıkmaz. */
class DinleyiciServis : NotificationListenerService() {

    private val sonKayit = HashMap<String, String>()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        if (sbn.packageName == packageName) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        // Kalıcı/sürekli güncellenen bildirimler (müzik, navigasyon, indirme %, "çalışıyor") saniyede birkaç kez gelir: pil için yazma.
        if (n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0) return
        val e = n.extras ?: return
        if (e.getInt(Notification.EXTRA_PROGRESS_MAX) > 0 || e.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)) return
        var baslik = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        var metin = (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        // Mesajlaşma uygulamaları (WhatsApp vb.): sohbet adı başlık, son mesaj metin; grupta gönderen orijinal biçimde.
        NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)?.let { stil ->
            val son = stil.messages.lastOrNull() ?: return@let
            val sohbet = stil.conversationTitle?.toString()
            if (!sohbet.isNullOrBlank()) baslik = sohbet
            val yazi = son.text?.toString() ?: return@let
            val gonderen = son.person?.name?.toString()
            metin = if (stil.isGroupConversation && !gonderen.isNullOrBlank()) Metin.grupMesaji(gonderen, yazi) else yazi
        }
        baslik = Metin.baslikTemizle(baslik)
        if (baslik.isBlank() && metin.isBlank()) return
        Guncelleme.servistenDenetle(this)

        // İlerleme çubukları/medya gibi aynı bildirimin tekrar tekrar güncellenmesini tek kayıt say.
        val imza = "$baslik\u0000$metin"
        if (sonKayit[sbn.packageName] == imza) return

        val db = Veritabani.al(this)
        if (sbn.packageName in db.karaliste()) return
        sonKayit[sbn.packageName] = imza
        db.ekle(sbn.packageName, baslik, metin, sbn.postTime, sbn.id.toString())
    }
}
