plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  id("com.google.gms.google-services")
}

android {
    namespace = "com.example.mikayala"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.mikayla.app"
        minSdk = 23
        targetSdk = 36
        // Base 2001 : garantit une version supérieure aux anciens builds (100+N / 2000) que ce soit
        // depuis GitHub Actions (GITHUB_RUN_NUMBER) ou un export direct, pour installer PAR-DESSUS.
        val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0
        versionCode = 2001 + runNumber
        versionName = "1.3.$runNumber"

        val supabaseUrl = System.getenv("SUPABASE_URL") ?: "https://xyzcompany.supabase.co"
        val supabaseAnonKey = System.getenv("SUPABASE_ANON_KEY") ?: "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.dummykey"

        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
        buildConfigField("String", "BUILD_MARKER", "\"MIKAYALA_CURRENT_BUILD_2026\"")
    }

    // Signature stable : la clé n'est JAMAIS dans le dépôt. La CI la décode depuis les secrets GitHub
    // (ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS, ANDROID_KEY_PASSWORD).
    // Sans ces variables, Gradle utilise la clé debug par défaut (différente à chaque machine).
    val stableKeystorePath = System.getenv("MIKAYALA_KEYSTORE_PATH")
    val hasStableSigning = !stableKeystorePath.isNullOrBlank() && file(stableKeystorePath).exists()
    signingConfigs {
        if (hasStableSigning) {
            create("stable") {
                storeFile = file(stableKeystorePath!!)
                storePassword = System.getenv("MIKAYALA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("MIKAYALA_KEY_ALIAS")
                keyPassword = System.getenv("MIKAYALA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (hasStableSigning) signingConfig = signingConfigs.getByName("stable")
            // APK distribué : non « débogable » (sinon, avec un ordinateur, on pouvait copier les
            // données de l'appli : messages, clés). Ne change rien à l'installation par-dessus.
            isDebuggable = false
        }
        release {
            signingConfig = signingConfigs.getByName(if (hasStableSigning) "stable" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
      resources {
        excludes += "/META-INF/{AL2.0,LGPL2.1}"
      }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.work.runtime)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.appcompat)
  implementation(libs.androidx.fragment)
  // Police Noto Color Emoji embarquée : rendu identique sur Android 7 et 10 (licence SIL OFL 1.1)
  implementation(libs.androidx.emoji2.bundled)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.coil.compose)
  implementation(libs.coil.gif)
  // Décodeur WebP animé pur Java pour animer les stickers WhatsApp sur Android 7 et 8 (API < 28)
  implementation(libs.awebp)
  implementation(libs.androidx.exifinterface)
  // Media3 ExoPlayer for robust video playback
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.transformer)
  implementation(libs.androidx.media3.effect)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Firebase (FCM uniquement pour les notifications push)
  implementation(platform(libs.firebase.bom))
  implementation(libs.firebase.messaging)

  // Supabase
  implementation(platform(libs.supabase.bom))
  implementation(libs.supabase.auth)
  implementation(libs.supabase.postgrest)
  implementation(libs.supabase.realtime)
  implementation(libs.supabase.storage)

  // Appels audio/vidéo réels (WebRTC, binaires officiels empaquetés par Stream, licence BSD)
  implementation(libs.stream.webrtc.android)

  // QR Code Generation
  implementation(libs.zxing.core)

  // QR Code Scanning (ML Kit + CameraX)
  implementation(libs.mlkit.barcode.scanning)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.camera.video)
  implementation(libs.guava)

  // Liaison directe sans Internet (Google Nearby Connections)
  implementation(libs.play.services.nearby)
  
  // Ktor Engine (Required for Supabase 3.x)
  implementation(libs.ktor.client.core)
  implementation(libs.ktor.client.okhttp)
  implementation(libs.ktor.client.android)
  implementation(libs.ktor.client.content.negotiation)
  implementation(libs.ktor.serialization.kotlinx.json)
}
