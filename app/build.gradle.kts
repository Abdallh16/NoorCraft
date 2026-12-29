import java.util.Properties
plugins {
  id("com.android.application")
  id("org.jetbrains.kotlin.android")
  id("org.jetbrains.kotlin.plugin.compose")
  id("org.jetbrains.kotlin.plugin.serialization")
}
val abisProp = (project.findProperty("abis") as String?)?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }

android {
  namespace = "studio.noorcut.app"
  compileSdk = 34
  defaultConfig {
    applicationId = "studio.noorcut.app"
    minSdk = 24
    targetSdk = 34
    versionCode = 35
    versionName = "0.6.0"
    vectorDrawables { useSupportLibrary = true }
    ndk { abiFilters += (abisProp ?: listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")) }
  }
  signingConfigs {
    // One key for NoorCraft, kept OUT of version control and never regenerated: every build
    // installs over the last one, so the user's designs survive an update. The path comes from
    // NOORCRAFT_KEYSTORE, else keystore.properties (both untracked), else ~/.noorcraft.
    val ksProps = Properties().apply {
      val f = rootProject.file("keystore.properties")
      if (f.exists()) f.inputStream().use { load(it) }
    }
    val ksPath = System.getenv("NOORCRAFT_KEYSTORE")
      ?: ksProps.getProperty("storeFile")
      ?: "${System.getProperty("user.home")}/.noorcraft/noorcraft.jks"
    val ksFile = file(ksPath)
    create("noorcraft") {
      if (ksFile.exists()) {
        storeFile = ksFile
        storePassword = System.getenv("NOORCRAFT_STORE_PASS") ?: ksProps.getProperty("storePassword") ?: "android"
        keyAlias = System.getenv("NOORCRAFT_KEY_ALIAS") ?: ksProps.getProperty("keyAlias") ?: "androiddebugkey"
        keyPassword = System.getenv("NOORCRAFT_KEY_PASS") ?: ksProps.getProperty("keyPassword") ?: "android"
      }
    }
  }
  buildTypes {
    debug { signingConfig = signingConfigs.getByName("noorcraft") }
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      signingConfig = signingConfigs.getByName("noorcraft")
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
    }
  }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  kotlinOptions { jvmTarget = "17" }
  buildFeatures { compose = true }
  flavorDimensions += "engine"
  productFlavors {
    create("full") { dimension = "engine" }
    create("lite") { dimension = "engine" }
  }
  packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
dependencies {
  implementation(platform("androidx.compose:compose-bom:2024.09.03"))
  implementation("androidx.compose.ui:ui")
  implementation("androidx.compose.ui:ui-graphics")
  implementation("androidx.compose.material3:material3")
  implementation("androidx.compose.material:material-icons-extended")
  implementation("androidx.compose.ui:ui-tooling-preview")
  implementation("androidx.activity:activity-compose:1.9.2")
  implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
  implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
  "fullImplementation"("com.microsoft.onnxruntime:onnxruntime-android:1.17.1")
  debugImplementation("androidx.compose.ui:ui-tooling")
}
