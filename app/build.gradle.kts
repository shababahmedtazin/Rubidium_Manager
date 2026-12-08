// import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.devtools.ksp)
}

android {
  namespace = "com.shabab.rubidium"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.shabab.rubidium"
    minSdk = 31
    targetSdk = 35
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Standard release/debug signing (no AI Studio managed config).
  // Debug uses AGP's default auto-generated debug keystore
  // (~/.android/debug.keystore) — no keystore file is committed to
  // this repo, so no custom debug signing config is defined here.
  signingConfigs {
    // W10.6 — release signing PLACEHOLDER. A real release keystore
    // lives on Shabab's PC, never in this repo: set the env vars
    // before running assembleRelease there, e.g.
    //   RUBIDIUM_RELEASE_KEYSTORE=$HOME/.keystores/rubidium.jks
    //   RUBIDIUM_RELEASE_KEYSTORE_PASSWORD=… RUBIDIUM_RELEASE_KEY_ALIAS=rubidium
    //   RUBIDIUM_RELEASE_KEY_PASSWORD=…
    // Until the keystore exists the release build stays unsigned
    // (no signingConfig is assigned to the release build type below);
    // do NOT point this at the debug keystore.
    create("release") {
      val keystorePath = System.getenv("RUBIDIUM_RELEASE_KEYSTORE")
      if (!keystorePath.isNullOrBlank()) {
        storeFile = file(keystorePath)
        storePassword = System.getenv("RUBIDIUM_RELEASE_KEYSTORE_PASSWORD")
        keyAlias = System.getenv("RUBIDIUM_RELEASE_KEY_ALIAS") ?: "rubidium"
        keyPassword = System.getenv("RUBIDIUM_RELEASE_KEY_PASSWORD")
      }
    }
  }

  // Release must NOT sign with the debug keystore (Slice 0). A real release
  // keystore is a W10.6 / release-readiness decision; until then release
  // builds are unsigned. Debug uses AGP's default debug signing config
  // (auto-generated ~/.android/debug.keystore), so no signingConfig is
  // assigned to the debug build type.
  buildTypes {
    release {
      isCrunchPngs = false
      // W10.6 — R8 on for release (keep rules in proguard-rules.pro).
      // shrinkResources stays OFF for now: Compose + the asset-driven
      // catalogs (devices.json / reference_specs.json / tac_db.csv)
      // have not had a resource-shrink proof run yet.
      isMinifyEnabled = true
      isShrinkResources = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
    // AGP 8+/9+ has the AIDL build feature OFF by default: without this,
    // src/main/aidl is ignored and the generated IPrivilegedShell stub
    // never exists, so Kotlin fails with "Unresolved reference
    // 'IPrivilegedShell'" (CI run #4). Must stay enabled.
    aidl = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.graphics.shapes)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  // W9.1: LifecycleService for the battery monitor foreground service.
  implementation(libs.androidx.lifecycle.service)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  ksp(libs.androidx.room.compiler)
  implementation(libs.androidx.work.runtime.ktx)
  // W10.3: Custom Tabs for the NEIR official-checker web method.
  implementation(libs.androidx.browser)
  // W11.1: Shizuku API 13.1.5 (docs/shizuku-notes.md) — Power mode.
  implementation(libs.dev.rikka.shizuku.api)
  implementation(libs.dev.rikka.shizuku.provider)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
