import java.util.Properties

plugins {
    id("com.android.application")
}

fun props(name: String) = Properties().apply {
    val f = rootProject.file(name)
    if (f.exists()) f.inputStream().use { load(it) }
}

val local = props("secrets.properties")
val keystore = props("keystore.properties")

fun quoted(s: String) = "\"" + s + "\""

// Openbare instellingen. De geheime koppelcode zit NIET in de app: die vul je één keer in op je telefoon.
val supabaseUrl: String = local.getProperty("SUPABASE_URL", "https://crugqmnxvwzxdhypxkxv.supabase.co")
val supabaseKey: String = local.getProperty("SUPABASE_KEY", "sb_publishable_Hy2261ApvDNOCVw8T0ceAQ_8mS06tzH")

// Waar de app naar updates zoekt (GitHub "eigenaar/repo"). In GitHub Actions wordt dit automatisch ingevuld.
val updateRepo: String = System.getenv("GITHUB_REPOSITORY")
    ?: (findProperty("updateRepo") as String?)
    ?: "OWNER/slimme-wekker"

// Versie: GitHub Actions geeft hier het buildnummer mee. Lokaal is het 1 ("dev").
val appVersionCode: Int = (findProperty("versionCode") as String?)?.toInt() ?: 1
val appVersionName: String = (findProperty("versionName") as String?) ?: "dev"

android {
    namespace = "nl.slimmewekker"
    compileSdk {
        version = release(36) { minorApiLevel = 1 }
    }
    buildToolsVersion = "36.1.0"

    defaultConfig {
        applicationId = "nl.slimmewekker"
        minSdk = 29
        targetSdk = 34
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "SUPABASE_URL", quoted(supabaseUrl))
        buildConfigField("String", "SUPABASE_KEY", quoted(supabaseKey))
        buildConfigField("String", "UPDATE_REPO", quoted(updateRepo))
    }

    signingConfigs {
        create("release") {
            // Lokaal uit keystore.properties, in GitHub Actions uit geheime omgevingsvariabelen.
            val path = System.getenv("KEYSTORE_FILE") ?: keystore.getProperty("storeFile")
            if (path != null) {
                storeFile = rootProject.file(path)
                storePassword = System.getenv("KEYSTORE_PASSWORD") ?: keystore.getProperty("storePassword")
                keyAlias = System.getenv("KEY_ALIAS") ?: keystore.getProperty("keyAlias")
                keyPassword = System.getenv("KEY_PASSWORD") ?: keystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
        getByName("debug") {
            // Testversie staat los van de echte app en zit updates nooit in de weg.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-test"
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.13.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")

    // Alleen voor schermafbeeldingen in tests (komt niet in de app)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.7.0")
}
