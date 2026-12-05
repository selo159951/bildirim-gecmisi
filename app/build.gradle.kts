import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.flaxon.bildirim"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.flaxon.bildirim"
        minSdk = 26
        targetSdk = 35
        // Test için: -PsurumKodu=3 -PsurumAdi=1.2 ; yayın sürümü burada artırılır.
        versionCode = (findProperty("surumKodu") as String?)?.toInt() ?: 2
        versionName = (findProperty("surumAdi") as String?) ?: "1.1"
        // Güncelleme adresi kalıcıdır; yalnızca emülatör testinde -PguncellemeUrl=http://10.0.2.2:8765/surum.json verilir.
        val url = (findProperty("guncellemeUrl") as String?) ?: "https://selimoguz.com.tr/notification/surum.json"
        buildConfigField("String", "GUNCELLEME_URL", "\"$url\"")
        manifestPlaceholders["duzMetin"] = url.startsWith("http://").toString()
    }
    // Kalıcı imza anahtarı proje dışında durur; kaybolursa telefondaki uygulama bir daha güncellenemez.
    val imza = file("C:/Users/seloo/dev/anahtarlar/bildirim-imza.properties")
    signingConfigs {
        create("kalici") {
            if (imza.exists()) {
                val p = Properties().apply { imza.inputStream().use { load(it) } }
                storeFile = file(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = if (imza.exists()) signingConfigs.getByName("kalici")
                else throw GradleException("İmza anahtarı yok: $imza")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions.unitTests.all {
        // Gerçek yedekle uçtan uca test: NHL_YEDEK=<.nhl yolu> ./derle.sh
        it.systemProperty("nhl.yedek", System.getenv("NHL_YEDEK") ?: "")
        it.maxHeapSize = "2g"
        // Türkçe yerel ayarda "windows".lowercase() -> "wındows" olur ve Robolectric'in yerel kütüphanesi bulunamaz.
        it.jvmArgs("-Duser.language=en", "-Duser.country=US")
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
