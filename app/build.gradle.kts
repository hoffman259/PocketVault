plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

android {
  namespace = "com.pocketvault.app"
  compileSdk = 36
  defaultConfig {
    applicationId = "com.pocketvault.app"
    minSdk = 26
    targetSdk = 36
    versionCode = 2
    versionName = "1.1.0"
  }

  signingConfigs {
    val ksPath = System.getenv("POCKETVAULT_KEYSTORE_PATH")
    if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
      create("persistent") {
        storeFile = file(ksPath)
        storePassword = System.getenv("POCKETVAULT_KEYSTORE_PASSWORD") ?: ""
        keyAlias = System.getenv("POCKETVAULT_KEY_ALIAS") ?: "pocketvault"
        keyPassword = System.getenv("POCKETVAULT_KEY_PASSWORD") ?: ""
      }
    }
  }

  buildTypes {
    debug {
      signingConfigs.findByName("persistent")?.let { signingConfig = it }
    }
    release {
      signingConfigs.findByName("persistent")?.let { signingConfig = it }
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = true
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  jvmToolchain(21)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose & Material 3
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  debugImplementation(libs.androidx.compose.ui.tooling)

  // Encrypted local SQLite (SQLCipher)
  implementation(libs.sqlcipher.android)
  implementation(libs.androidx.sqlite.ktx)

  // Networking & JSON (SimpleFIN Bridge + optional LAN Ollama)
  implementation(libs.okhttp)
  implementation(libs.kotlinx.serialization.json)

  // On-device PDF text extraction
  implementation(libs.pdfbox.android)

  // Biometric unlock & optional background sync
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.work.runtime.ktx)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  // Local unit tests
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
}
