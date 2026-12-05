package com.flaxon.bildirim

import android.util.JsonReader
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.CipherOutputStream

data class YedekKaydi(
    val id: Long,
    val paket: String,
    val baslik: String,
    val metin: String,
    val zaman: Long,
    val nid: String?,
    val ikon: String?,
    val favori: Boolean,
)

/**
 * .nhl biçimi (orijinal uygulamayla aynı):
 * {"notifications":[{"id":1,"notification_package_name":"...","notification_small_icon":"...",
 *   "notification_title":"...","notification_description":"...","notification_time_stamp":"1754738265003",
 *   "notification_id":"...","notification_seen_status":"notification_not_favourite"}, ...],
 *  "notifications_size":N}  -> AES ile şifrelenmiş.
 */
object Yedek {
    private const val FAVORI = "notification_favourite"
    private const val FAVORI_DEGIL = "notification_not_favourite"

    /** .nhl (şifreli) ya da düz JSON okur ve kayıtları veritabanına ekler. Eklenen yeni kayıt sayısını döner. */
    fun iceAktar(girdi: InputStream, db: Veritabani): Int {
        val ham = girdi.readBytes()
        val json = if (ham.firstOrNull() == '{'.code.toByte()) ham else {
            // AES blokları 16 bayttır; değilse dosya yanlış ya da yarım inmiş.
            require(ham.isNotEmpty() && ham.size % 16 == 0) { "Bu dosya bir .nhl yedeği değil ya da eksik (${ham.size} bayt)" }
            NhlSifre.coz(ham)
        }
        JsonReader(ByteArrayInputStream(json).reader(Charsets.UTF_8)).use { r ->
            var eklenen = 0
            r.beginObject()
            while (r.hasNext()) {
                if (r.nextName() == "notifications") {
                    r.beginArray()
                    eklenen += db.topluEkle(generateSequence { if (r.hasNext()) kayitOku(r) else null })
                    r.endArray()
                } else r.skipValue()
            }
            r.endObject()
            return eklenen
        }
    }

    private fun kayitOku(r: JsonReader): YedekKaydi {
        val m = HashMap<String, String?>()
        r.beginObject()
        while (r.hasNext()) {
            val ad = r.nextName()
            m[ad] = if (r.peek() == android.util.JsonToken.NULL) { r.nextNull(); null } else r.nextString()
        }
        r.endObject()
        return YedekKaydi(
            id = m["id"]?.toLongOrNull() ?: 0,
            paket = m["notification_package_name"] ?: "bilinmiyor",
            baslik = m["notification_title"] ?: "",
            metin = m["notification_description"] ?: "",
            zaman = m["notification_time_stamp"]?.toLongOrNull() ?: 0,
            nid = m["notification_id"],
            ikon = m["notification_small_icon"],
            favori = m["notification_seen_status"] == FAVORI,
        )
    }

    /** Orijinal uygulamanın da açabileceği şifreli .nhl yedeği yazar. */
    fun disaAktar(cikti: OutputStream, db: Veritabani): Int {
        val toplam = db.toplam()
        var no = 0
        OutputStreamWriter(CipherOutputStream(cikti, NhlSifre.sifreci(Cipher.ENCRYPT_MODE)), Charsets.UTF_8).use { w ->
            w.write("{\"notifications\":[\n")
            db.hepsiniGez { k ->
                if (no > 0) w.write(",\n")
                no++
                w.write("{\"id\":$no")
                alan(w, "notification_package_name", k.paket)
                alan(w, "notification_small_icon", k.ikon ?: "0")
                alan(w, "notification_title", k.baslik)
                alan(w, "notification_description", k.metin)
                alan(w, "notification_time_stamp", k.zaman.toString())
                alan(w, "notification_id", k.nid ?: "0")
                alan(w, "notification_seen_status", if (k.favori) FAVORI else FAVORI_DEGIL)
                w.write("}")
            }
            w.write("\n],\"notifications_size\":$toplam}")
        }
        return no
    }

    private fun alan(w: OutputStreamWriter, ad: String, deger: String) {
        w.write(",\"$ad\":"); w.write(JSONObject.quote(deger))
    }

    /** Excel'de açılan CSV (UTF-8 BOM, ; ayraçlı). */
    fun csvAktar(cikti: OutputStream, db: Veritabani, etiket: (String) -> String): Int {
        val bicim = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        var n = 0
        OutputStreamWriter(cikti, Charsets.UTF_8).use { w ->
            w.write("﻿Tarih;Uygulama;Paket;Başlık;Metin;Favori\n")
            db.hepsiniGez { k ->
                n++
                w.write(listOf(bicim.format(Date(k.zaman)), etiket(k.paket), k.paket, k.baslik, k.metin, if (k.favori) "evet" else "")
                    .joinToString(";") { "\"" + it.replace("\"", "\"\"") + "\"" })
                w.write("\n")
            }
        }
        return n
    }
}
