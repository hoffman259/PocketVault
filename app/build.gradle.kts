import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

val localProps = Properties().apply {
  val f = rootProject.file("local.properties")
  if (f.exists()) f.inputStream().use { load(it) }
}

fun signingProp(envKey: String, localKey: String): String? =
  System.getenv(envKey)?.takeIf { it.isNotBlank() }
    ?: localProps.getProperty(localKey)?.takeIf { it.isNotBlank() }

android {
  namespace = "com.pocketvault.app"
  compileSdk = 36
  defaultConfig {
    applicationId = "com.pocketvault.app"
    minSdk = 26
    targetSdk = 36
    versionCode = (project.findProperty("versionCode") as? String)?.toIntOrNull() ?: 46
    versionName = "1.3.38"
  }

  signingConfigs {
    val ksPath = signingProp("POCKETVAULT_KEYSTORE_PATH", "pocketvault.keystore.path")
    if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
      create("persistent") {
        storeFile = file(ksPath)
        storePassword = signingProp("POCKETVAULT_KEYSTORE_PASSWORD", "pocketvault.keystore.password") ?: ""
        keyAlias = signingProp("POCKETVAULT_KEY_ALIAS", "pocketvault.key.alias") ?: "pocketvault"
        keyPassword = signingProp("POCKETVAULT_KEY_PASSWORD", "pocketvault.key.password") ?: ""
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

  // On-device PDF text extraction & offline screenshot OCR (ML Kit)
  implementation(libs.pdfbox.android)
  implementation("com.google.mlkit:text-recognition:16.0.1")

  // Biometric unlock & optional background sync
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.fragment.ktx)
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
