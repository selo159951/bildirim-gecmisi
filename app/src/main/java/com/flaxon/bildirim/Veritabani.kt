package com.flaxon.bildirim

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow

data class Bildirim(
    val id: Long,
    val paket: String,
    val baslik: String,
    val metin: String,
    val zaman: Long,
    val favori: Boolean,
)

data class UygulamaOzet(val paket: String, val adet: Int, val sonZaman: Long, val sonMetin: String)

/** Bir uygulamadaki tek sohbet (aynı başlıklı bildirimler: WhatsApp'ta kişi ya da grup). */
data class Sohbet(val baslik: String, val adet: Int, val sonZaman: Long, val sonMetin: String)

/** Arama sonucunda bir sohbet: kaç bildirim eşleşti, en yenisi ne. */
data class SohbetSonuc(val paket: String, val baslik: String, val adet: Int, val sonZaman: Long, val sonMetin: String)

enum class Sira(val ad: String, val sql: String) {
    YENI("Önce yeni", "zaman DESC"),
    ESKI("Önce eski", "zaman ASC"),
    AZ("Başlık A → Z", "baslik COLLATE NOCASE ASC, zaman DESC"),
    ZA("Başlık Z → A", "baslik COLLATE NOCASE DESC, zaman DESC"),
}

/** Genel arama/filtre. Boş alanlar filtre uygulamaz. */
data class Filtre(
    val arama: String = "",
    val paketler: Set<String> = emptySet(),
    val baslik: String? = null,
    val bas: Long? = null,
    val bit: Long? = null,
    val sadeceFavori: Boolean = false,
    val sira: Sira = Sira.YENI,
    val limit: Int = 20000,
)

/** Orijinal yedekte grup mesajları "<strong>Gönderen</strong>: metin" biçimindedir. */
object Metin {
    private val gonderenRe = Regex("^<strong>(.*?)</strong>:\\s*", RegexOption.DOT_MATCHES_ALL)
    private val adetEkiRe = Regex("\\s*\\(\\d+\\s+(yeni\\s+)?(mesaj|ileti|new\\s+messages?|messages?)\\)\\s*$", RegexOption.IGNORE_CASE)

    /** (gönderen, düz metin). Gönderen yoksa ilki null. */
    fun ayristir(metin: String): Pair<String?, String> {
        val m = gonderenRe.find(metin) ?: return null to metin
        return html(m.groupValues[1]) to html(metin.substring(m.range.last + 1))
    }

    fun duz(metin: String): String = ayristir(metin).let { (g, t) -> if (g != null) "$g: $t" else t }

    private fun html(s: String): String =
        if ('<' in s || '&' in s) android.text.Html.fromHtml(s, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim() else s

    /** WhatsApp'ın "Kuzenler (3 mesaj)" gibi eklerini atar ki aynı sohbet tek yerde toplansın. */
    fun baslikTemizle(baslik: String): String = baslik.replace(adetEkiRe, "")

    /** Dinleyicinin yazdığı grup mesajı orijinal biçimle aynı olsun. */
    fun grupMesaji(gonderen: String, metin: String): String =
        "<strong>${android.text.TextUtils.htmlEncode(gonderen)}</strong>: ${android.text.TextUtils.htmlEncode(metin)}"
}

class Veritabani private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "bildirim.db", null, 2) {

    companion object {
        @Volatile private var ornek: Veritabani? = null
        fun al(ctx: Context) = ornek ?: synchronized(this) {
            ornek ?: Veritabani(ctx.applicationContext).also { ornek = it }
        }

        /** Testler arasında bağlantıyı kapatmak için. */
        internal fun kapat() = synchronized(this) { ornek?.close(); ornek = null }

        /** Her yazmada artar; arayüz bunu izleyip listeyi yeniler. */
        val surum = MutableStateFlow(0L)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE bildirim(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                paket TEXT NOT NULL, baslik TEXT NOT NULL DEFAULT '', metin TEXT NOT NULL DEFAULT '',
                zaman INTEGER NOT NULL, nid TEXT, ikon TEXT, favori INTEGER NOT NULL DEFAULT 0)"""
        )
        // Aynı yedeği iki kez içe aktarmak çift kayıt üretmesin.
        db.execSQL("CREATE UNIQUE INDEX tekil ON bildirim(paket, zaman, baslik, metin)")
        db.execSQL("CREATE INDEX paket_zaman ON bildirim(paket, zaman)")
        db.execSQL("CREATE TABLE karaliste(paket TEXT PRIMARY KEY)")
        onUpgrade(db, 1, 2)
    }

    override fun onUpgrade(db: SQLiteDatabase, eski: Int, yeni: Int) {
        // v2: sohbet listesi ve sohbet ekranı için
        if (eski < 2) db.execSQL("CREATE INDEX IF NOT EXISTS sohbet ON bildirim(paket, baslik, zaman)")
    }

    private fun degisti() { surum.value = surum.value + 1 }

    private fun degerler(paket: String, baslik: String, metin: String, zaman: Long, nid: String?, ikon: String?, favori: Boolean) =
        ContentValues().apply {
            put("paket", paket); put("baslik", baslik); put("metin", metin); put("zaman", zaman)
            put("nid", nid); put("ikon", ikon); put("favori", if (favori) 1 else 0)
        }

    fun ekle(paket: String, baslik: String, metin: String, zaman: Long, nid: String?) {
        writableDatabase.insertWithOnConflict("bildirim", null, degerler(paket, baslik, metin, zaman, nid, null, false), SQLiteDatabase.CONFLICT_IGNORE)
        degisti()
    }

    /** Toplu ekleme (yedekten). Eklenen yeni kayıt sayısını döner. */
    fun topluEkle(kayitlar: Sequence<YedekKaydi>): Int {
        val db = writableDatabase
        var eklenen = 0
        db.beginTransaction()
        try {
            for (k in kayitlar) {
                val r = db.insertWithOnConflict("bildirim", null,
                    degerler(k.paket, k.baslik, k.metin, k.zaman, k.nid, k.ikon, k.favori), SQLiteDatabase.CONFLICT_IGNORE)
                if (r != -1L) eklenen++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        degisti()
        return eklenen
    }

    fun uygulamalar(): List<UygulamaOzet> = readableDatabase.rawQuery(
        """SELECT paket, COUNT(*), MAX(zaman),
             (SELECT CASE WHEN b2.metin != '' THEN b2.metin ELSE b2.baslik END FROM bildirim b2
              WHERE b2.paket = b.paket ORDER BY b2.zaman DESC LIMIT 1)
           FROM bildirim b GROUP BY paket ORDER BY MAX(zaman) DESC""", null
    ).use { c -> List(c.count) { c.moveToNext(); UygulamaOzet(c.getString(0), c.getInt(1), c.getLong(2), c.getString(3) ?: "") } }

    /** paket null ise tüm uygulamalarda arar. */
    fun bildirimler(paket: String?, arama: String = "", sadeceFavori: Boolean = false, limit: Int = 20000): List<Bildirim> =
        ara(Filtre(arama, setOfNotNull(paket), sadeceFavori = sadeceFavori, limit = limit))

    /** Bir uygulamanın sohbetleri (başlığa göre), son mesaja göre yeniden eskiye. */
    fun sohbetler(paket: String, arama: String = ""): List<Sohbet> {
        val arg = mutableListOf(paket)
        val ek = if (arama.isBlank()) "" else { arg += "%$arama%"; arg += "%$arama%"; "AND (baslik LIKE ? OR metin LIKE ?)" }
        return readableDatabase.rawQuery(
            """SELECT baslik, COUNT(*), MAX(zaman),
                 (SELECT b2.metin FROM bildirim b2 WHERE b2.paket = b.paket AND b2.baslik = b.baslik ORDER BY b2.zaman DESC LIMIT 1)
               FROM bildirim b WHERE paket = ? $ek GROUP BY baslik ORDER BY MAX(zaman) DESC""", arg.toTypedArray()
        ).use { c -> List(c.count) { c.moveToNext(); Sohbet(c.getString(0), c.getInt(1), c.getLong(2), c.getString(3) ?: "") } }
    }

    /** Aramada aynı kişi/sohbetin sonuçlarını tek satırda toplar (uygulama + başlık başına). */
    fun araSohbetler(f: Filtre): List<SohbetSonuc> {
        val (where, arg) = kosullar(f)
        val sira = when (f.sira) {
            Sira.YENI -> "MAX(zaman) DESC"; Sira.ESKI -> "MAX(zaman) ASC"
            Sira.AZ -> "baslik COLLATE NOCASE ASC"; Sira.ZA -> "baslik COLLATE NOCASE DESC"
        }
        // SQLite: MAX() ile gruplanan sorguda çıplak sütun (metin) en yeni satırdan gelir.
        return readableDatabase.rawQuery(
            "SELECT paket, baslik, COUNT(*), MAX(zaman), metin FROM bildirim $where GROUP BY paket, baslik ORDER BY $sira LIMIT ${f.limit}",
            arg.toTypedArray()
        ).use { c -> List(c.count) { c.moveToNext(); SohbetSonuc(c.getString(0), c.getString(1), c.getInt(2), c.getLong(3), c.getString(4) ?: "") } }
    }

    private fun kosullar(f: Filtre): Pair<String, List<String>> {
        val kosul = mutableListOf<String>()
        val arg = mutableListOf<String>()
        if (f.paketler.isNotEmpty()) { kosul += "paket IN (${f.paketler.joinToString { "?" }})"; arg += f.paketler }
        if (f.baslik != null) { kosul += "baslik = ?"; arg += f.baslik }
        if (f.arama.isNotBlank()) { kosul += "(baslik LIKE ? OR metin LIKE ?)"; arg += "%${f.arama}%"; arg += "%${f.arama}%" }
        if (f.bas != null) { kosul += "zaman >= ?"; arg += f.bas.toString() }
        if (f.bit != null) { kosul += "zaman < ?"; arg += f.bit.toString() }
        if (f.sadeceFavori) kosul += "favori = 1"
        return (if (kosul.isEmpty()) "" else "WHERE " + kosul.joinToString(" AND ")) to arg
    }

    fun ara(f: Filtre): List<Bildirim> {
        val (where, arg) = kosullar(f)
        return readableDatabase.rawQuery(
            "SELECT id, paket, baslik, metin, zaman, favori FROM bildirim $where ORDER BY ${f.sira.sql} LIMIT ${f.limit}",
            arg.toTypedArray()
        ).use { c ->
            List(c.count) {
                c.moveToNext()
                Bildirim(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4), c.getInt(5) == 1)
            }
        }
    }

    fun toplam(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM bildirim", null).use { it.moveToFirst(); it.getInt(0) }

    fun favoriDegistir(id: Long, favori: Boolean) {
        writableDatabase.execSQL("UPDATE bildirim SET favori = ? WHERE id = ?", arrayOf(if (favori) 1 else 0, id))
        degisti()
    }

    fun sil(id: Long) { writableDatabase.delete("bildirim", "id = ?", arrayOf(id.toString())); degisti() }
    fun sohbetiSil(paket: String, baslik: String) {
        writableDatabase.delete("bildirim", "paket = ? AND baslik = ?", arrayOf(paket, baslik)); degisti()
    }

    fun sayi(bas: Long): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM bildirim WHERE zaman >= ?", arrayOf(bas.toString())).use { it.moveToFirst(); it.getInt(0) }

    fun uygulamayiSil(paket: String) { writableDatabase.delete("bildirim", "paket = ?", arrayOf(paket)); degisti() }

    /** Toplu işlem: her öğe için [sql]'i tek işlemde çalıştırır. */
    private fun <T> toplu(ogeler: Collection<T>, sql: String, arg: (T) -> List<Any>) {
        if (ogeler.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val st = db.compileStatement(sql)
            for (o in ogeler) {
                st.clearBindings()
                arg(o).forEachIndexed { i, a -> if (a is Long) st.bindLong(i + 1, a) else st.bindString(i + 1, a.toString()) }
                st.executeUpdateDelete()
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        degisti()
    }

    fun sil(idler: Collection<Long>) = toplu(idler, "DELETE FROM bildirim WHERE id = ?") { listOf(it) }
    fun favoriDegistir(idler: Collection<Long>, favori: Boolean) =
        toplu(idler, "UPDATE bildirim SET favori = ${if (favori) 1 else 0} WHERE id = ?") { listOf(it) }
    fun sohbetleriSil(sohbetler: Collection<Pair<String, String>>) =
        toplu(sohbetler, "DELETE FROM bildirim WHERE paket = ? AND baslik = ?") { listOf(it.first, it.second) }
    fun uygulamalariSil(paketler: Collection<String>) = toplu(paketler, "DELETE FROM bildirim WHERE paket = ?") { listOf(it) }
    fun hepsiniSil() { writableDatabase.delete("bildirim", null, null); degisti() }

    fun karaliste(): Set<String> =
        readableDatabase.rawQuery("SELECT paket FROM karaliste", null).use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }

    fun karalisteAyarla(paket: String, engelli: Boolean) {
        if (engelli) writableDatabase.insertWithOnConflict("karaliste", null, ContentValues().apply { put("paket", paket) }, SQLiteDatabase.CONFLICT_IGNORE)
        else writableDatabase.delete("karaliste", "paket = ?", arrayOf(paket))
        degisti()
    }

    /** Yedek için tüm kayıtları eskiden yeniye gezer (bellek dostu). */
    fun hepsiniGez(islem: (YedekKaydi) -> Unit) {
        readableDatabase.rawQuery("SELECT id, paket, baslik, metin, zaman, nid, ikon, favori FROM bildirim ORDER BY zaman", null).use { c ->
            while (c.moveToNext()) islem(
                YedekKaydi(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4),
                    c.getString(5), c.getString(6), c.getInt(7) == 1)
            )
        }
    }
}
