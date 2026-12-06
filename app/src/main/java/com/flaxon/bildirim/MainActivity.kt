package com.flaxon.bildirim

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed interface Ekran {
    data object Ana : Ekran
    data class Uygulama(val paket: String) : Ekran
    data class Sohbet(val paket: String, val baslik: String) : Ekran
    data object Arama : Ekran
    data object Favoriler : Ekran
    data object Ayarlar : Ekran
}

class MainActivity : AppCompatActivity() {

    private var kilitAcik by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kilitAcik = !Ayar.kilit(this)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    if (kilitAcik) AnaUygulama() else KilitEkrani { kilitAc() }
                }
            }
        }
        if (!kilitAcik) kilitAc()
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        lifecycleScope.launch(Dispatchers.IO) { Guncelleme.denetle(applicationContext) }
    }

    private fun kilitAc() {
        BiometricPrompt(this, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { kilitAcik = true }
        }).authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Bildirim Geçmişi kilitli")
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                .build()
        )
    }

    fun arkaPlanda(mesajlar: Pair<String, String>, is_: () -> Int) {
        lifecycleScope.launch {
            Toast.makeText(this@MainActivity, mesajlar.first, Toast.LENGTH_SHORT).show()
            val sonuc = runCatching { withContext(Dispatchers.IO) { is_() } }
            Toast.makeText(this@MainActivity,
                sonuc.fold({ mesajlar.second.format(it) }, { "Hata: ${it.message}" }), Toast.LENGTH_LONG).show()
        }
    }

    /** Yeni sürümü indirir, doğrular ve kurar. */
    fun guncelle(s: Guncelleme.Surum) {
        if (!packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "Bu uygulamaya \"bilinmeyen uygulamaları yükleme\" izni verip tekrar Güncelle'ye basın", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        if (Guncelleme.ilerleme.value != null) return
        Guncelleme.ilerleme.value = 0f
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val apk = Guncelleme.indir(applicationContext, s) { Guncelleme.ilerleme.value = it }
                    Guncelleme.kur(applicationContext, apk)
                }
            }.onFailure {
                Guncelleme.ilerleme.value = null
                Toast.makeText(this@MainActivity, "Güncelleme başarısız: ${it.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
}

object Ayar {
    private fun p(c: Context) = c.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)
    fun kilit(c: Context) = p(c).getBoolean("kilit", false)
    fun kilitAyarla(c: Context, v: Boolean) = p(c).edit().putBoolean("kilit", v).apply()
    /** Ana listede başa sabitlenen uygulamalar. */
    fun sabitler(c: Context): Set<String> = p(c).getStringSet("sabit", null)?.toSet() ?: emptySet()
    fun sabitlerAyarla(c: Context, s: Set<String>) = p(c).edit().putStringSet("sabit", s).apply()
}

// ---------- yardımcılar ----------

private val etiketOnbellek = HashMap<String, String>()
fun Context.etiket(paket: String): String = etiketOnbellek.getOrPut(paket) {
    runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(paket, 0)).toString() }.getOrDefault(paket)
}

private val ikonOnbellek = HashMap<String, ImageBitmap?>()
@Composable
fun UygulamaIkonu(paket: String, boyut: Int = 40) {
    val ctx = LocalContext.current
    val ikon by produceState(ikonOnbellek[paket], paket) {
        if (!ikonOnbellek.containsKey(paket)) value = withContext(Dispatchers.IO) {
            runCatching { ctx.packageManager.getApplicationIcon(paket).toBitmap(96, 96).asImageBitmap() }.getOrNull()
                .also { ikonOnbellek[paket] = it }
        }
    }
    val m = Modifier.size(boyut.dp).clip(CircleShape)
    ikon?.let { Image(it, null, m) } ?: Icon(Icons.Default.Notifications, null, m)
}

private val avatarRenk = listOf(0xFF1E88E5, 0xFF43A047, 0xFFE53935, 0xFF8E24AA, 0xFFFB8C00, 0xFF00897B, 0xFF6D4C41, 0xFF3949AB)
@Composable
fun Avatar(ad: String, boyut: Int = 44) {
    Box(Modifier.size(boyut.dp).clip(CircleShape).background(Color(avatarRenk[Math.floorMod(ad.hashCode(), avatarRenk.size)])),
        contentAlignment = Alignment.Center) {
        Text(ad.trim().firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
    }
}

private val tamTarih = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr"))
private val saat = SimpleDateFormat("HH:mm", Locale("tr"))
private val gunAdi = SimpleDateFormat("d MMMM yyyy, EEEE", Locale("tr"))
fun zamanYazi(z: Long): String =
    if (System.currentTimeMillis() - z < DateUtils.DAY_IN_MILLIS)
        DateUtils.getRelativeTimeSpanString(z, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
    else tamTarih.format(Date(z))

fun gunBasi(z: Long, geri: Int = 0): Long = Calendar.getInstance().apply {
    timeInMillis = z; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    add(Calendar.DAY_OF_YEAR, -geri)
}.timeInMillis

fun gunYazi(z: Long): String {
    val bugun = gunBasi(System.currentTimeMillis())
    return when (gunBasi(z)) { bugun -> "Bugün"; gunBasi(bugun, 1) -> "Dün"; else -> gunAdi.format(Date(z)) }
}

fun Context.erisimVar(): Boolean {
    val ad = ComponentName(this, DinleyiciServis::class.java).flattenToString()
    return Settings.Secure.getString(contentResolver, "enabled_notification_listeners")?.contains(ad) == true
}

fun Context.kopyala(metin: String) {
    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("bildirim", metin))
    Toast.makeText(this, "Kopyalandı", Toast.LENGTH_SHORT).show()
}

/** Veritabanı her değiştiğinde [yukle]'yi IO'da yeniden çalıştırır. */
@Composable
fun <T> veri(vararg anahtar: Any?, baslangic: T, yukle: (Veritabani) -> T): T {
    val ctx = LocalContext.current
    val surum by Veritabani.surum.collectAsState()
    val s by produceState(baslangic, surum, *anahtar) {
        value = withContext(Dispatchers.IO) { yukle(Veritabani.al(ctx)) }
    }
    return s
}

private fun CoroutineScope.io(is_: () -> Unit) = launch(Dispatchers.IO) { is_() }

/** Toplu seçim modundaki üst çubuk. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecimCubugu(adet: Int, kapat: () -> Unit, hepsiniSec: () -> Unit, eylemler: @Composable RowScope.() -> Unit) {
    BackHandler(onBack = kapat)
    TopAppBar(title = { Text("$adet seçili") },
        navigationIcon = { IconButton(kapat) { Icon(Icons.Default.Close, "Seçimi kapat") } },
        actions = { IconButton(hepsiniSec) { Icon(Icons.Default.SelectAll, "Tümünü seç") }; eylemler() },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer))
}

@Composable
fun secimRengi(secili: Boolean) =
    ListItemDefaults.colors(containerColor = if (secili) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)

@Composable
fun SilOnayi(baslik: String, metin: String, kapat: () -> Unit, sil: () -> Unit) =
    AlertDialog(onDismissRequest = kapat, title = { Text(baslik) }, text = { Text(metin) },
        confirmButton = { TextButton({ sil(); kapat() }) { Text("Sil", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(kapat) { Text("Vazgeç") } })

/** Seçim varken dokunma seçimi değiştirir, yoksa [ac]'ı çalıştırır; uzun basma seçimi başlatır. */
@OptIn(ExperimentalFoundationApi::class)
fun <T> Modifier.secilebilir(oge: T, secim: Set<T>, degis: (Set<T>) -> Unit, ac: () -> Unit) = combinedClickable(
    onClick = { if (secim.isEmpty()) ac() else degis(if (oge in secim) secim - oge else secim + oge) },
    onLongClick = { degis(if (oge in secim) secim - oge else secim + oge) })

// ---------- ekranlar ----------

@Composable
fun KilitEkrani(ac: () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.Lock, null, Modifier.size(64.dp))
        Spacer(Modifier.height(16.dp))
        Button(onClick = ac) { Text("Kilidi aç") }
    }
}

@Composable
fun AnaUygulama() {
    var yigin by remember { mutableStateOf(listOf<Ekran>(Ekran.Ana)) }
    val git: (Ekran) -> Unit = { yigin = yigin + it }
    val geri: () -> Unit = { yigin = yigin.dropLast(1) }
    BackHandler(yigin.size > 1, geri)
    when (val e = yigin.last()) {
        Ekran.Ana -> AnaEkran(git)
        is Ekran.Uygulama -> SohbetListesi(e.paket, git, geri)
        is Ekran.Sohbet -> SohbetEkrani(e.paket, e.baslik, geri)
        Ekran.Arama -> AramaEkrani(git, geri)
        Ekran.Favoriler -> AramaEkrani(git, geri, favoriler = true)
        Ekran.Ayarlar -> AyarlarEkrani(geri)
    }
}

@Composable
fun GuncellemeKarti() {
    val ctx = LocalContext.current
    val s = Guncelleme.yeni.collectAsState().value ?: return
    val ilerleme = Guncelleme.ilerleme.collectAsState().value
    Card(Modifier.fillMaxWidth().padding(12.dp), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text("Yeni sürüm: ${s.ad}", fontWeight = FontWeight.Bold)
            if (s.notlar.isNotBlank()) Text(s.notlar, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            if (ilerleme != null) {
                LinearProgressIndicator({ ilerleme }, Modifier.fillMaxWidth())
                Text(if (ilerleme >= 1f) "Kuruluyor…" else "İndiriliyor %${(ilerleme * 100).toInt()}", style = MaterialTheme.typography.labelSmall)
            } else Button({ (ctx as MainActivity).guncelle(s) }) { Text("Güncelle") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnaEkran(git: (Ekran) -> Unit) {
    val ctx = LocalContext.current
    val uygulamalar = veri(baslangic = emptyList<UygulamaOzet>()) { it.uygulamalar() }
    val bugun = veri(baslangic = 0) { it.sayi(gunBasi(System.currentTimeMillis())) }
    var erisim by remember { mutableStateOf(ctx.erisimVar()) }
    LaunchedEffect(Veritabani.surum.collectAsState().value) { erisim = ctx.erisimVar() }
    var sabit by remember { mutableStateOf(Ayar.sabitler(ctx)) }
    var secim by remember { mutableStateOf(emptySet<String>()) }
    var silOnay by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Sabitlenenler başta; kendi içlerinde yine en yeni bildirime göre (kararlı sıralama).
    val sirali = remember(uygulamalar, sabit) { uygulamalar.sortedByDescending { it.paket in sabit } }

    Scaffold(topBar = {
        if (secim.isNotEmpty()) SecimCubugu(secim.size, { secim = emptySet() }, { secim = uygulamalar.map { it.paket }.toSet() }) {
            val hepsiSabit = secim.all { it in sabit }
            IconButton({
                sabit = if (hepsiSabit) sabit - secim else sabit + secim
                Ayar.sabitlerAyarla(ctx, sabit); secim = emptySet()
            }) { Icon(Icons.Default.PushPin, if (hepsiSabit) "Sabitlemeyi kaldır" else "Başa sabitle") }
            IconButton({ silOnay = true }) { Icon(Icons.Default.Delete, "Uygulamaları sil") }
        }
        else TopAppBar(title = { Text("Bildirim Geçmişi") }, actions = {
            IconButton({ git(Ekran.Arama) }) { Icon(Icons.Default.Search, "Ara") }
            IconButton({ git(Ekran.Favoriler) }) { Icon(Icons.Default.Star, "Favoriler") }
            IconButton({ git(Ekran.Ayarlar) }) { Icon(Icons.Default.Settings, "Ayarlar") }
        })
    }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item { GuncellemeKarti() }
            if (!erisim) item {
                Card(Modifier.fillMaxWidth().padding(12.dp), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Bildirim erişimi kapalı", fontWeight = FontWeight.Bold)
                        Text("Yeni bildirimlerin kaydedilmesi için izin verin.")
                        TextButton({ ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("İzin ver") }
                    }
                }
            }
            if (uygulamalar.isEmpty()) item {
                Text("Henüz bildirim yok. Ayarlar'dan eski yedeği (.nhl) içe aktarabilirsiniz.", Modifier.padding(24.dp))
            } else item {
                Text("Bugün $bugun bildirim aldınız · ${uygulamalar.size} uygulama",
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary)
            }
            items(sirali, key = { it.paket }) { u ->
                ListItem(
                    modifier = Modifier.secilebilir(u.paket, secim, { secim = it }) { git(Ekran.Uygulama(u.paket)) },
                    colors = secimRengi(u.paket in secim),
                    leadingContent = { if (u.paket in secim) Icon(Icons.Default.CheckCircle, "Seçili", Modifier.size(40.dp)) else UygulamaIkonu(u.paket) },
                    headlineContent = { Text(ctx.etiket(u.paket), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(Metin.duz(u.sonMetin), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = {
                        Column(horizontalAlignment = Alignment.End) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (u.paket in sabit) Icon(Icons.Default.PushPin, "Sabitlendi", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(zamanYazi(u.sonZaman), style = MaterialTheme.typography.labelSmall)
                            }
                            Badge { Text(u.adet.toString()) }
                        }
                    },
                )
                HorizontalDivider()
            }
        }
    }
    if (silOnay) {
        val adet = uygulamalar.filter { it.paket in secim }.sumOf { it.adet }
        SilOnayi("${secim.size} uygulama silinsin mi?",
            "${secim.joinToString { ctx.etiket(it) }} uygulamalarının tüm kayıtları ($adet bildirim) silinecek. Geri alınamaz.",
            { silOnay = false }) {
            val sil = secim
            scope.io { Veritabani.al(ctx).uygulamalariSil(sil) }
            sabit = sabit - sil; Ayar.sabitlerAyarla(ctx, sabit); secim = emptySet()
        }
    }
}

@Composable
fun AramaKutusu(arama: String, degis: (String) -> Unit, ipucu: String) =
    OutlinedTextField(arama, degis, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        placeholder = { Text(ipucu) }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true,
        trailingIcon = { if (arama.isNotEmpty()) IconButton({ degis("") }) { Icon(Icons.Default.Close, "Temizle") } })

/** Bir uygulamanın sohbetleri (kişi/grup başına bir satır). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SohbetListesi(paket: String, git: (Ekran) -> Unit, geri: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { Veritabani.al(ctx) }
    var arama by remember { mutableStateOf("") }
    val sohbetler = veri(paket, arama, baslangic = emptyList<Sohbet>()) { it.sohbetler(paket, arama) }
    val engelli = veri(paket, baslangic = false) { paket in it.karaliste() }
    var silOnay by remember { mutableStateOf(false) }
    var secim by remember { mutableStateOf(emptySet<String>()) }
    var secimSil by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Scaffold(topBar = {
        if (secim.isNotEmpty()) SecimCubugu(secim.size, { secim = emptySet() }, { secim = sohbetler.map { it.baslik }.toSet() }) {
            IconButton({ secimSil = true }) { Icon(Icons.Default.Delete, "Seçilen sohbetleri sil") }
        }
        else TopAppBar(
            title = { Text(ctx.etiket(paket), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(geri) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
            actions = {
                IconButton({ scope.io { db.karalisteAyarla(paket, !engelli) } }) {
                    Icon(if (engelli) Icons.Default.Block else Icons.Default.NotificationsActive,
                        if (engelli) "Kaydetmeye başla" else "Bu uygulamayı kaydetme")
                }
                IconButton({ silOnay = true }) { Icon(Icons.Default.Delete, "Geçmişi sil") }
            })
    }) { pad ->
        Column(Modifier.padding(pad)) {
            AramaKutusu(arama, { arama = it }, "Sohbet veya mesaj ara")
            if (engelli) Text("Bu uygulamanın bildirimleri kaydedilmiyor.", Modifier.padding(horizontal = 12.dp),
                color = MaterialTheme.colorScheme.error)
            Text("${sohbetler.size} sohbet · ${sohbetler.sumOf { it.adet }} bildirim", Modifier.padding(horizontal = 12.dp),
                style = MaterialTheme.typography.labelMedium)
            LazyColumn {
                items(sohbetler, key = { it.baslik }) { s ->
                    ListItem(
                        modifier = Modifier.secilebilir(s.baslik, secim, { secim = it }) { git(Ekran.Sohbet(paket, s.baslik)) },
                        colors = secimRengi(s.baslik in secim),
                        leadingContent = {
                            if (s.baslik in secim) Icon(Icons.Default.CheckCircle, "Seçili", Modifier.size(44.dp)) else Avatar(s.baslik.ifBlank { "?" })
                        },
                        headlineContent = { Text(s.baslik.ifBlank { "(başlıksız)" }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text(Metin.duz(s.sonMetin), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingContent = {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(zamanYazi(s.sonZaman), style = MaterialTheme.typography.labelSmall)
                                Badge { Text(s.adet.toString()) }
                            }
                        },
                    )
                }
            }
        }
    }
    if (silOnay) AlertDialog(onDismissRequest = { silOnay = false },
        title = { Text("Geçmiş silinsin mi?") },
        text = { Text("${ctx.etiket(paket)} uygulamasının tüm kayıtları silinecek. Geri alınamaz.") },
        confirmButton = { TextButton({ scope.io { db.uygulamayiSil(paket) }; silOnay = false; geri() }) { Text("Sil") } },
        dismissButton = { TextButton({ silOnay = false }) { Text("Vazgeç") } })
    if (secimSil) {
        val adet = sohbetler.filter { it.baslik in secim }.sumOf { it.adet }
        SilOnayi("${secim.size} sohbet silinsin mi?", "Seçilen sohbetlerdeki $adet bildirim silinecek. Geri alınamaz.", { secimSil = false }) {
            val sil = secim.map { paket to it }
            scope.io { db.sohbetleriSil(sil) }; secim = emptySet()
        }
    }
}

/** Bir sohbetin mesajları, balonlar halinde; en yeni altta. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SohbetEkrani(paket: String, baslik: String, geri: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { Veritabani.al(ctx) }
    var arama by remember { mutableStateOf("") }
    var aramaAcik by remember { mutableStateOf(false) }
    val mesajlar = veri(paket, baslik, arama, baslangic = emptyList<Bildirim>()) {
        it.ara(Filtre(arama, setOf(paket), baslik = baslik))
    }
    var secili by remember { mutableStateOf<Bildirim?>(null) }
    var silOnay by remember { mutableStateOf(false) }
    var secim by remember { mutableStateOf(emptySet<Long>()) }
    var secimSil by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val secilenler = mesajlar.filter { it.id in secim }

    Scaffold(topBar = {
        if (secim.isNotEmpty()) SecimCubugu(secim.size, { secim = emptySet() }, { secim = mesajlar.map { it.id }.toSet() }) {
            val hepsiFavori = secilenler.all { it.favori }
            IconButton({ val ids = secim; scope.io { db.favoriDegistir(ids, !hepsiFavori) }; secim = emptySet() }) {
                Icon(if (hepsiFavori) Icons.Outlined.StarBorder else Icons.Default.Star, if (hepsiFavori) "Favoriden çıkar" else "Favorilere ekle")
            }
            IconButton({
                ctx.kopyala(secilenler.sortedBy { it.zaman }.joinToString("\n") { "[${tamTarih.format(Date(it.zaman))}] ${Metin.duz(it.metin)}" })
                secim = emptySet()
            }) { Icon(Icons.Default.ContentCopy, "Kopyala") }
            IconButton({ secimSil = true }) { Icon(Icons.Default.Delete, "Seçilenleri sil") }
        }
        else TopAppBar(
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(baslik.ifBlank { "?" }, 36)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(baslik.ifBlank { "(başlıksız)" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${ctx.etiket(paket)} · ${mesajlar.size} mesaj", style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            navigationIcon = { IconButton(geri) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
            actions = {
                IconButton({ aramaAcik = !aramaAcik; if (!aramaAcik) arama = "" }) { Icon(Icons.Default.Search, "Sohbette ara") }
                IconButton({ silOnay = true }) { Icon(Icons.Default.Delete, "Sohbeti sil") }
            })
    }) { pad ->
        Column(Modifier.padding(pad)) {
            if (aramaAcik) AramaKutusu(arama, { arama = it }, "Bu sohbette ara")
            LazyColumn(Modifier.fillMaxSize(), reverseLayout = true, contentPadding = PaddingValues(8.dp)) {
                itemsIndexed(mesajlar, key = { _, b -> b.id }) { i, b ->
                    Balon(b, b.id in secim, Modifier.secilebilir(b.id, secim, { secim = it }) { secili = b })
                    // reverseLayout: sonra eklenen öğe üstte görünür → gün ayracı o günün ilk mesajının üstüne
                    val sonraki = mesajlar.getOrNull(i + 1)
                    if (sonraki == null || gunBasi(sonraki.zaman) != gunBasi(b.zaman)) GunAyraci(gunYazi(b.zaman))
                }
            }
        }
    }

    secili?.let { b ->
        val (gonderen, yazi) = Metin.ayristir(b.metin)
        AlertDialog(onDismissRequest = { secili = null },
            title = { Text(gonderen ?: b.baslik.ifBlank { ctx.etiket(b.paket) }) },
            text = { Text("${tamTarih.format(Date(b.zaman))}\n\n$yazi") },
            confirmButton = {
                Row {
                    TextButton({ scope.io { db.favoriDegistir(b.id, !b.favori) }; secili = null }) {
                        Text(if (b.favori) "Favoriden çıkar" else "Favori")
                    }
                    TextButton({ ctx.kopyala(yazi); secili = null }) { Text("Kopyala") }
                }
            },
            dismissButton = { TextButton({ scope.io { db.sil(b.id) }; secili = null }) { Text("Sil") } })
    }
    if (silOnay) AlertDialog(onDismissRequest = { silOnay = false },
        title = { Text("Sohbet silinsin mi?") },
        text = { Text("\"$baslik\" sohbetindeki tüm bildirimler silinecek. Geri alınamaz.") },
        confirmButton = { TextButton({ scope.io { db.sohbetiSil(paket, baslik) }; silOnay = false; geri() }) { Text("Sil") } },
        dismissButton = { TextButton({ silOnay = false }) { Text("Vazgeç") } })
    if (secimSil) SilOnayi("${secim.size} bildirim silinsin mi?", "Seçilen bildirimler silinecek. Geri alınamaz.", { secimSil = false }) {
        val ids = secim; scope.io { db.sil(ids) }; secim = emptySet()
    }
}

@Composable
private fun GunAyraci(yazi: String) =
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Text(yazi, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
        }
    }

@Composable
private fun Balon(b: Bildirim, secili: Boolean, modifier: Modifier) {
    val (gonderen, yazi) = Metin.ayristir(b.metin)
    Row(Modifier.fillMaxWidth().background(if (secili) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent)
        .padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        if (secili) Icon(Icons.Default.CheckCircle, "Seçili", Modifier.padding(end = 6.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Surface(modifier.widthIn(max = 320.dp), shape = RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp),
            color = MaterialTheme.colorScheme.secondaryContainer) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (gonderen != null) Text(gonderen, color = Color(avatarRenk[Math.floorMod(gonderen.hashCode(), avatarRenk.size)]),
                    fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                Text(yazi.ifBlank { "(boş)" })
                Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    if (b.favori) Icon(Icons.Default.Star, "Favori", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(saat.format(Date(b.zaman)), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** Genel arama ve filtreleme (uygulama, tarih, favori, sıralama). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AramaEkrani(git: (Ekran) -> Unit, geri: () -> Unit, favoriler: Boolean = false) {
    val ctx = LocalContext.current
    var arama by remember { mutableStateOf("") }
    var paketler by remember { mutableStateOf(emptySet<String>()) }
    var aralik by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var aralikAdi by remember { mutableStateOf("Tarih") }
    var sadeceFavori by remember { mutableStateOf(favoriler) }
    var sira by remember { mutableStateOf(Sira.YENI) }
    var pencere by remember { mutableStateOf("") } // "uygulama" | "tarih" | "ozel" | "sira"

    val filtre = Filtre(arama.trim(), paketler, bas = aralik?.first, bit = aralik?.second, sadeceFavori = sadeceFavori, sira = sira, limit = 1000)
    val etkin = arama.trim().length >= 2 || paketler.isNotEmpty() || aralik != null || sadeceFavori
    // Aynı kişi/sohbetin sonuçları tek satırda toplanır.
    val sonuc = veri(filtre, baslangic = emptyList<SohbetSonuc>()) { if (etkin) it.araSohbetler(filtre) else emptyList() }
    val uygulamalar = veri(baslangic = emptyList<UygulamaOzet>()) { db ->
        db.uygulamalar().sortedBy { ctx.etiket(it.paket).lowercase(Locale("tr")) }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text(if (favoriler) "Favoriler" else "Ara ve filtrele") },
            navigationIcon = { IconButton(geri) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } })
    }) { pad ->
        Column(Modifier.padding(pad)) {
            AramaKutusu(arama, { arama = it }, "Tüm bildirimlerde ara")
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(paketler.isNotEmpty(), { pencere = "uygulama" },
                    { Text(if (paketler.isEmpty()) "Uygulama" else if (paketler.size == 1) ctx.etiket(paketler.first()) else "${paketler.size} uygulama") },
                    leadingIcon = { Icon(Icons.Default.Apps, null, Modifier.size(18.dp)) })
                FilterChip(aralik != null, { pencere = "tarih" }, { Text(aralikAdi) },
                    leadingIcon = { Icon(Icons.Default.DateRange, null, Modifier.size(18.dp)) })
                FilterChip(sadeceFavori, { sadeceFavori = !sadeceFavori }, { Text("Favoriler") },
                    leadingIcon = { Icon(Icons.Default.Star, null, Modifier.size(18.dp)) })
                FilterChip(sira != Sira.YENI, { pencere = "sira" }, { Text(sira.ad) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp)) })
            }
            Text(if (etkin) "${sonuc.size}${if (sonuc.size == filtre.limit) "+" else ""} sohbet · ${sonuc.sumOf { it.adet }} bildirim"
                else "Aramak için en az 2 harf yazın ya da bir filtre seçin",
                Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
            LazyColumn {
                items(sonuc, key = { it.paket + "\u0000" + it.baslik }) { s ->
                    ListItem(
                        modifier = Modifier.clickable { git(Ekran.Sohbet(s.paket, s.baslik)) },
                        leadingContent = {
                            Box {
                                Avatar(s.baslik.ifBlank { "?" })
                                Box(Modifier.align(Alignment.BottomEnd)) { UygulamaIkonu(s.paket, 18) }
                            }
                        },
                        overlineContent = { Text(ctx.etiket(s.paket)) },
                        headlineContent = { Text(s.baslik.ifBlank { "(başlıksız)" }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(Metin.duz(s.sonMetin), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        trailingContent = {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(zamanYazi(s.sonZaman), style = MaterialTheme.typography.labelSmall)
                                Badge { Text(s.adet.toString()) }
                            }
                        },
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    when (pencere) {
        "uygulama" -> {
            var secim by remember { mutableStateOf(paketler) }
            AlertDialog(onDismissRequest = { pencere = "" }, title = { Text("Uygulamalar") },
                text = {
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(uygulamalar, key = { it.paket }) { u ->
                            Row(Modifier.fillMaxWidth().clickable { secim = if (u.paket in secim) secim - u.paket else secim + u.paket }
                                .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(u.paket in secim, null)
                                UygulamaIkonu(u.paket, 28)
                                Spacer(Modifier.width(8.dp))
                                Text(ctx.etiket(u.paket), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${u.adet}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                },
                confirmButton = { TextButton({ paketler = secim; pencere = "" }) { Text("Uygula") } },
                dismissButton = { TextButton({ paketler = emptySet(); pencere = "" }) { Text("Temizle") } })
        }
        "tarih" -> {
            val bugun = gunBasi(System.currentTimeMillis())
            val yarin = gunBasi(bugun, -1)
            val secenek = listOf(
                "Bugün" to (bugun to yarin), "Dün" to (gunBasi(bugun, 1) to bugun),
                "Son 7 gün" to (gunBasi(bugun, 6) to yarin), "Son 30 gün" to (gunBasi(bugun, 29) to yarin),
            )
            AlertDialog(onDismissRequest = { pencere = "" }, title = { Text("Tarih") },
                text = {
                    Column {
                        secenek.forEach { (ad, a) ->
                            Text(ad, Modifier.fillMaxWidth().clickable { aralik = a; aralikAdi = ad; pencere = "" }.padding(12.dp))
                        }
                        Text("Özel aralık…", Modifier.fillMaxWidth().clickable { pencere = "ozel" }.padding(12.dp))
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton({ aralik = null; aralikAdi = "Tarih"; pencere = "" }) { Text("Temizle") } })
        }
        "ozel" -> {
            val durum = rememberDateRangePickerState()
            DatePickerDialog(onDismissRequest = { pencere = "" },
                confirmButton = {
                    TextButton({
                        val b = durum.selectedStartDateMillis
                        if (b != null) {
                            // Seçici UTC gece yarısı verir; yerel güne çevir, bitiş günü dahil.
                            val yerel = { utc: Long -> gunBasi(utc + 12 * 3600_000L) }
                            val bit = durum.selectedEndDateMillis ?: b
                            aralik = yerel(b) to gunBasi(yerel(bit), -1)
                            aralikAdi = SimpleDateFormat("d MMM", Locale("tr")).let { f -> f.format(Date(yerel(b))) + " – " + f.format(Date(yerel(bit))) }
                        }
                        pencere = ""
                    }) { Text("Uygula") }
                },
                dismissButton = { TextButton({ pencere = "" }) { Text("Vazgeç") } }) {
                DateRangePicker(durum, Modifier.heightIn(max = 520.dp))
            }
        }
        "sira" -> AlertDialog(onDismissRequest = { pencere = "" }, title = { Text("Sırala") },
            text = {
                Column {
                    Sira.entries.forEach { s ->
                        Row(Modifier.fillMaxWidth().clickable { sira = s; pencere = "" }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(sira == s, null); Spacer(Modifier.width(8.dp)); Text(s.ad)
                        }
                    }
                }
            }, confirmButton = {})
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AyarlarEkrani(geri: () -> Unit) {
    val ctx = LocalContext.current
    val akt = ctx as MainActivity
    val db = remember { Veritabani.al(ctx) }
    val toplam = veri(baslangic = 0) { it.toplam() }
    val karaliste = veri(baslangic = emptySet<String>()) { it.karaliste() }
    var kilit by remember { mutableStateOf(Ayar.kilit(ctx)) }
    var hepsiniSilOnay by remember { mutableStateOf(false) }
    var denetleniyor by remember { mutableStateOf(false) }
    val gun = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())

    val iceAl = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        akt.arkaPlanda("Yedek içe aktarılıyor…" to "%d yeni bildirim eklendi") {
            ctx.contentResolver.openInputStream(uri)!!.use { Yedek.iceAktar(it, db) }
        }
    }
    val nhlYaz = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        akt.arkaPlanda("Yedek hazırlanıyor…" to "%d bildirim yedeklendi") {
            ctx.contentResolver.openOutputStream(uri)!!.use { Yedek.disaAktar(it, db) }
        }
    }
    val csvYaz = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        akt.arkaPlanda("CSV hazırlanıyor…" to "%d bildirim CSV'ye yazıldı") {
            ctx.contentResolver.openOutputStream(uri)!!.use { Yedek.csvAktar(it, db) { p -> ctx.etiket(p) } }
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Ayarlar") }, navigationIcon = { IconButton(geri) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad)) {
            item { ListItem(headlineContent = { Text("Kayıtlı bildirim") }, trailingContent = { Text("$toplam") }) }
            item { Baslik("Güncelleme") }
            item { GuncellemeKarti() }
            item {
                ListItem(modifier = Modifier.clickable(enabled = !denetleniyor) {
                    denetleniyor = true
                    akt.lifecycleScope.launch {
                        val r = runCatching { withContext(Dispatchers.IO) { Guncelleme.simdiDenetle(ctx.applicationContext) } }
                        denetleniyor = false
                        Toast.makeText(ctx, r.fold({ if (it == null) "En güncel sürümü kullanıyorsunuz" else "Yeni sürüm: ${it.ad}" },
                            { "Denetlenemedi: ${it.message}" }), Toast.LENGTH_LONG).show()
                    }
                },
                    leadingContent = { Icon(Icons.Default.SystemUpdate, null) },
                    headlineContent = { Text("Güncellemeleri denetle") },
                    supportingContent = { Text("Sürüm ${BuildConfig.VERSION_NAME} · otomatik denetlenir") },
                    trailingContent = { if (denetleniyor) CircularProgressIndicator(Modifier.size(20.dp)) })
            }
            item { Baslik("Yedekleme") }
            item {
                ListItem(modifier = Modifier.clickable { iceAl.launch(arrayOf("*/*")) },
                    leadingContent = { Icon(Icons.Default.Restore, null) },
                    headlineContent = { Text("Yedeği içe aktar") },
                    supportingContent = { Text("Notification History Log (.nhl) ya da bu uygulamanın yedeği. Aynı kayıtlar iki kez eklenmez.") })
            }
            item {
                ListItem(modifier = Modifier.clickable { nhlYaz.launch("backup__$gun.nhl") },
                    leadingContent = { Icon(Icons.Default.Backup, null) },
                    headlineContent = { Text("Yedek oluştur (.nhl)") },
                    supportingContent = { Text("Orijinal uygulamanın da açabileceği biçimde") })
            }
            item {
                ListItem(modifier = Modifier.clickable { csvYaz.launch("bildirimler_$gun.csv") },
                    leadingContent = { Icon(Icons.Default.TableChart, null) },
                    headlineContent = { Text("Excel'e aktar (CSV)") })
            }
            item { Baslik("Gizlilik") }
            item {
                ListItem(leadingContent = { Icon(Icons.Default.Fingerprint, null) },
                    headlineContent = { Text("Uygulama kilidi") },
                    supportingContent = { Text("Açılışta parmak izi / ekran kilidi ister") },
                    trailingContent = { Switch(kilit, { kilit = it; Ayar.kilitAyarla(ctx, it) }) })
            }
            item {
                ListItem(modifier = Modifier.clickable { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                    leadingContent = { Icon(Icons.Default.NotificationsActive, null) },
                    headlineContent = { Text("Bildirim erişimi") },
                    supportingContent = { Text(if (ctx.erisimVar()) "Açık" else "Kapalı — dokunup açın") })
            }
            item { Baslik("Kaydedilmeyen uygulamalar") }
            if (karaliste.isEmpty()) item { Text("Yok. Bir uygulamanın sayfasındaki zil simgesiyle ekleyebilirsiniz.", Modifier.padding(16.dp)) }
            items(karaliste.toList()) { p ->
                ListItem(leadingContent = { UygulamaIkonu(p, 32) }, headlineContent = { Text(ctx.etiket(p)) },
                    trailingContent = { TextButton({ akt.lifecycleScope.launch(Dispatchers.IO) { db.karalisteAyarla(p, false) } }) { Text("Kaldır") } })
            }
            item { Baslik("Tehlikeli bölge") }
            item {
                ListItem(modifier = Modifier.clickable { hepsiniSilOnay = true },
                    leadingContent = { Icon(Icons.Default.DeleteForever, null, tint = MaterialTheme.colorScheme.error) },
                    headlineContent = { Text("Tüm geçmişi sil", color = MaterialTheme.colorScheme.error) })
            }
        }
    }
    if (hepsiniSilOnay) AlertDialog(onDismissRequest = { hepsiniSilOnay = false },
        title = { Text("Tüm geçmiş silinsin mi?") },
        text = { Text("$toplam bildirim kalıcı olarak silinecek. Önce yedek almanız önerilir.") },
        confirmButton = { TextButton({ akt.lifecycleScope.launch(Dispatchers.IO) { db.hepsiniSil() }; hepsiniSilOnay = false }) { Text("Sil") } },
        dismissButton = { TextButton({ hepsiniSilOnay = false }) { Text("Vazgeç") } })
}

@Composable
private fun Baslik(t: String) =
    Text(t, Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp), color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall)
