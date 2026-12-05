package com.flaxon.bildirim

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Kendi kendini güncelleme. Akış: surum.json → (yeniyse) APK indir → boyut + SHA-256 doğrula → PackageInstaller.
 * Android ayrıca imzayı denetler: farklı anahtarla imzalı bir APK mevcut uygulamanın üzerine kurulamaz.
 */
object Guncelleme {
    data class Surum(val kod: Int, val ad: String, val apk: String, val sha256: String, val boyut: Long, val notlar: String)

    /** Bulunan yeni sürüm (yoksa null). Arayüz bunu izler. */
    val yeni = MutableStateFlow<Surum?>(null)
    /** İndirme ilerlemesi 0..1; indirme yoksa null. */
    val ilerleme = MutableStateFlow<Float?>(null)

    private const val KANAL = "guncelleme"
    private const val ACILIS_ARALIK = 6 * 3600_000L
    private const val SERVIS_ARALIK = 24 * 3600_000L
    private const val JSON_SINIR = 64 * 1024
    private const val APK_SINIR = 200L * 1024 * 1024

    /** APK yalnızca surum.json'un bulunduğu klasörden indirilebilir (başka sunucuya yönlendirilemez). */
    val izinliKok get() = BuildConfig.GUNCELLEME_URL.substringBeforeLast('/') + "/"

    /** surum.json'u ayrıştırır ve doğrular; bozuksa hata fırlatır. */
    fun ayristir(json: String, kok: String = izinliKok): Surum {
        val o = JSONObject(json)
        val s = Surum(
            kod = o.getInt("versionCode"),
            ad = o.getString("versionName"),
            apk = o.getString("apk"),
            sha256 = o.getString("sha256").lowercase(),
            boyut = o.getLong("boyut"),
            notlar = o.optString("notlar"),
        )
        require(s.kod > 0) { "Geçersiz sürüm kodu" }
        require(s.apk.startsWith(kok) && !s.apk.contains("..")) { "APK adresi izinli klasörde değil" }
        require(Regex("[0-9a-f]{64}").matches(s.sha256)) { "Geçersiz SHA-256" }
        require(s.boyut in 1..APK_SINIR) { "Geçersiz boyut" }
        return s
    }

    private fun prefs(c: Context) = c.getSharedPreferences("guncelleme", Context.MODE_PRIVATE)

    /**
     * Sunucuya sorar (ağ işlemi: ana iş parçacığında çağırma). [aralik] geçmediyse sormaz.
     * Yeni sürüm varsa [yeni]'yi doldurur ve döner. Ağ/biçim hatasında sessizce null döner.
     */
    fun denetle(c: Context, aralik: Long = ACILIS_ARALIK): Surum? {
        if (System.currentTimeMillis() - prefs(c).getLong("son", 0) < aralik) return yeni.value
        return runCatching { simdiDenetle(c) }.getOrNull()
    }

    /** Aralığı yok sayar, hatayı yukarı iletir (Ayarlar > Denetle). */
    fun simdiDenetle(c: Context): Surum? {
        val simdi = System.currentTimeMillis()
        val s = ayristir(oku(BuildConfig.GUNCELLEME_URL + "?t=$simdi"))
        prefs(c).edit().putLong("son", simdi).apply()
        return s.takeIf { it.kod > BuildConfig.VERSION_CODE }.also { yeni.value = it }
    }

    /** Dinleyici servisten (zaten uyanıkken) günde en fazla bir kez; yeni sürüm varsa bir kez bildirim gösterir. */
    fun servistenDenetle(c: Context) {
        if (System.currentTimeMillis() - prefs(c).getLong("son", 0) < SERVIS_ARALIK) return
        Thread {
            val s = denetle(c, SERVIS_ARALIK) ?: return@Thread
            if (prefs(c).getInt("bildirilen", 0) == s.kod) return@Thread
            bildirimGoster(c, s)
            prefs(c).edit().putInt("bildirilen", s.kod).apply()
        }.start()
    }

    private fun baglan(adres: String): HttpURLConnection {
        val b = URL(adres).openConnection() as HttpURLConnection
        b.connectTimeout = 15_000; b.readTimeout = 30_000
        b.instanceFollowRedirects = false // yönlendirmeyle başka sunucuya gidilmesin
        b.useCaches = false
        b.setRequestProperty("Cache-Control", "no-cache")
        if (b.responseCode != 200) { b.disconnect(); throw IOException("Sunucu yanıtı ${b.responseCode}") }
        return b
    }

    private fun oku(adres: String): String {
        val b = baglan(adres)
        try {
            val veri = b.inputStream.use { it.enFazla(JSON_SINIR + 1) }
            if (veri.size > JSON_SINIR) throw IOException("surum.json çok büyük")
            return String(veri, Charsets.UTF_8)
        } finally { b.disconnect() }
    }

    private fun InputStream.enFazla(n: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val tampon = ByteArray(8192)
        while (out.size() < n) {
            val r = read(tampon, 0, minOf(tampon.size, n - out.size()))
            if (r < 0) break
            out.write(tampon, 0, r)
        }
        return out.toByteArray()
    }

    /** İndirir ve doğrular. Doğrulanmış dosyayı döner; tutmazsa dosyayı siler ve hata fırlatır. */
    fun indir(c: Context, s: Surum, ilerle: (Float) -> Unit = {}): File {
        val klasor = File(c.cacheDir, "guncelleme").apply { deleteRecursively(); mkdirs() }
        val dosya = File(klasor, "BildirimGecmisi-${s.kod}.apk")
        try {
            val b = baglan(s.apk)
            try { dosyayaYaz(b.inputStream, dosya, s, ilerle) } finally { b.disconnect() }
            return dosya
        } catch (e: Exception) {
            dosya.delete(); throw e
        }
    }

    /** Akışı dosyaya yazar; boyut ve SHA-256 tutmazsa hata fırlatır. (Ağsız test edilebilsin diye ayrı.) */
    fun dosyayaYaz(girdi: InputStream, dosya: File, s: Surum, ilerle: (Float) -> Unit = {}) {
        val ozet = MessageDigest.getInstance("SHA-256")
        var toplam = 0L
        girdi.use { g ->
            dosya.outputStream().use { cikti ->
                val tampon = ByteArray(64 * 1024)
                while (true) {
                    val r = g.read(tampon)
                    if (r < 0) break
                    toplam += r
                    if (toplam > s.boyut) throw IOException("Dosya beklenenden büyük")
                    ozet.update(tampon, 0, r)
                    cikti.write(tampon, 0, r)
                    ilerle(toplam.toFloat() / s.boyut)
                }
            }
        }
        if (toplam != s.boyut) throw IOException("İndirme eksik ($toplam / ${s.boyut} bayt)")
        val hex = ozet.digest().joinToString("") { "%02x".format(it) }
        if (hex != s.sha256) throw IOException("Dosya doğrulanamadı (SHA-256 tutmuyor)")
    }

    /** Doğrulanmış APK'yı kurar. Android'in onay penceresini [KurulumAlici] açar. */
    fun kur(c: Context, apk: File) {
        val yukleyici = c.packageManager.packageInstaller
        val ayar = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(c.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = yukleyici.createSession(ayar)
        yukleyici.openSession(id).use { oturum ->
            oturum.openWrite("base.apk", 0, apk.length()).use { cikti ->
                apk.inputStream().use { it.copyTo(cikti) }
                oturum.fsync(cikti)
            }
            val bayrak = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(c, id, Intent(c, KurulumAlici::class.java), bayrak)
            oturum.commit(pi.intentSender)
        }
    }

    private fun bildirimGoster(c: Context, s: Surum) {
        if (Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(KANAL, "Güncellemeler", NotificationManager.IMPORTANCE_DEFAULT))
        val ac = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(1, android.app.Notification.Builder(c, KANAL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Bildirim Geçmişi ${s.ad} hazır")
            .setContentText("Güncellemek için dokunun")
            .setContentIntent(ac).setAutoCancel(true).build())
    }
}

/** PackageInstaller sonucu: onay gerekiyorsa Android'in kurulum penceresini açar, hata varsa söyler. */
class KurulumAlici : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (val durum = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val onay = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                c.startActivity(onay.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Guncelleme.ilerleme.value = null
            else -> {
                Guncelleme.ilerleme.value = null
                val mesaj = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "kod $durum"
                Toast.makeText(c, "Güncelleme kurulamadı: $mesaj", Toast.LENGTH_LONG).show()
            }
        }
    }
}
