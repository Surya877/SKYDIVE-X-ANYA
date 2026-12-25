import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import org.gradle.api.GradleException

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(37) { minorApiLevel = 0 } }

  defaultConfig {
    applicationId = "com.aistudio.skydiveanya.kxmpzq"
    minSdk = 24
    targetSdk = 37
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

val sherpaOnnxAarFile = file("libs/sherpa-onnx-2.0.4.aar")
val sherpaOnnxExpectedSize = 58117176L
val sherpaOnnxExpectedSha256 = "1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc"
val sherpaOnnxDownloadUrl =
  "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar"

fun ensureSherpaOnnxAar(): File {
  if (sherpaOnnxAarFile.exists() && sherpaOnnxAarFile.length() == sherpaOnnxExpectedSize) {
    return sherpaOnnxAarFile
  }
  sherpaOnnxAarFile.parentFile?.mkdirs()
  val tempFile = file("libs/sherpa-onnx-2.0.4.aar.part")
  tempFile.delete()
  logger.lifecycle("Downloading missing sherpa-onnx-2.0.4.aar from official GitHub release...")
  var currentUrl = sherpaOnnxDownloadUrl
  var redirects = 0
  while (true) {
    val conn = URI(currentUrl).toURL().openConnection() as HttpURLConnection
    conn.instanceFollowRedirects = false
    conn.connectTimeout = 20_000
    conn.readTimeout = 60_000
    conn.connect()
    val code = conn.responseCode
    if (code in listOf(301, 302, 303, 307, 308)) {
      if (++redirects > 8) {
        conn.disconnect()
        throw GradleException("Too many redirects while downloading $sherpaOnnxDownloadUrl")
      }
      val location = conn.getHeaderField("Location")
        ?: throw GradleException("Redirect missing Location header for $currentUrl")
      conn.disconnect()
      currentUrl = location
      continue
    }
    if (code !in 200..299) {
      conn.disconnect()
      throw GradleException("Failed to download sherpa-onnx-2.0.4.aar (HTTP $code) from $currentUrl")
    }
    conn.inputStream.use { input ->
      tempFile.outputStream().use { output -> input.copyTo(output) }
    }
    conn.disconnect()
    break
  }
  val actualSha256 = MessageDigest.getInstance("SHA-256").let { digest ->
    tempFile.inputStream().use { input ->
      val buf = ByteArray(64 * 1024)
      while (true) {
        val read = input.read(buf)
        if (read <= 0) break
        digest.update(buf, 0, read)
      }
    }
    digest.digest().joinToString("") { "%02x".format(it) }
  }
  if (tempFile.length() != sherpaOnnxExpectedSize || actualSha256 != sherpaOnnxExpectedSha256) {
    tempFile.delete()
    throw GradleException(
      "Downloaded sherpa-onnx-2.0.4.aar failed integrity check (sha256=$actualSha256)."
    )
  }
  if (sherpaOnnxAarFile.exists()) sherpaOnnxAarFile.delete()
  if (!tempFile.renameTo(sherpaOnnxAarFile)) {
    tempFile.copyTo(sherpaOnnxAarFile, overwrite = true)
    tempFile.delete()
  }
  return sherpaOnnxAarFile
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(files(ensureSherpaOnnxAar()))
  implementation(libs.androidx.biometric)
  implementation(libs.commons.compress)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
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
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
