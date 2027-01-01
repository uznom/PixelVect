import java.io.StringReader
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.secrets)
}

val versionPropsText = providers
    .fileContents(rootProject.layout.projectDirectory.file("version.properties"))
    .asText
    .orElse("")
    .get()
val versionProps = Properties().apply {
  if (versionPropsText.isNotBlank()) {
    load(StringReader(versionPropsText))
  }
}

val baseVersionMajor = versionProps.getProperty("VERSION_MAJOR", "1").trim()
val baseVersionMinor = versionProps.getProperty("VERSION_MINOR", "0").trim()
val baseVersionPatch = versionProps.getProperty("VERSION_PATCH", "0").trim()
val baseVersionCode = versionProps.getProperty("VERSION_CODE", "1").trim().toIntOrNull() ?: 1
val baseVersionName = "$baseVersionMajor.$baseVersionMinor.$baseVersionPatch"

val resolvedVersionName = providers.gradleProperty("appVersionName")
    .orElse(providers.environmentVariable("APP_VERSION_NAME"))
    .orElse(baseVersionName)
    .get()
    .trim()
    .ifEmpty { baseVersionName }

val resolvedVersionCode = providers.gradleProperty("appVersionCode")
    .orElse(providers.environmentVariable("APP_VERSION_CODE"))
    .orNull
    ?.trim()
    ?.toIntOrNull()
    ?.coerceAtLeast(1)
    ?: baseVersionCode

val resolvedGitSha = providers.gradleProperty("gitSha")
    .orElse(providers.environmentVariable("GITHUB_SHA"))
    .orElse("local")
    .get()
    .trim()
    .take(7)
    .ifEmpty { "local" }

val resolvedBuildTimeUtc = providers.gradleProperty("buildTimeUtc")
    .orElse(providers.environmentVariable("BUILD_TIME_UTC"))
    .orElse("dev")
    .get()
    .trim()
    .ifEmpty { "dev" }

android {
  namespace = "com.example"
  compileSdk = 37

  defaultConfig {
    applicationId = "com.uznom.pixelvect"
    minSdk = 24
    targetSdk = 36
    versionCode = resolvedVersionCode
    versionName = resolvedVersionName

    buildConfigField("String", "GIT_SHA", "\"$resolvedGitSha\"")
    buildConfigField("String", "BUILD_TIME_UTC", "\"$resolvedBuildTimeUtc\"")

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "pixelvect"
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
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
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
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.systemProperty(
            "robolectric.dependency.repo.url",
            "https://maven-central.storage-download.googleapis.com/maven2"
        )
      }
    }
  }
  lint {
    checkTestSources = false
    abortOnError = false
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.icons.lucide.android)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material3.adaptive)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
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
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

class KspAwtExceptionFilter : Thread.UncaughtExceptionHandler {
  private val delegate: Thread.UncaughtExceptionHandler? =
      Thread.getDefaultUncaughtExceptionHandler()

  override fun uncaughtException(thread: Thread, throwable: Throwable) {
    val isHarmlessKspAwtPostDispose =
        thread.name.startsWith("AWT-EventQueue") &&
            throwable is NullPointerException &&
            (throwable.message?.contains("ksp.com.intellij.openapi.application.Application") == true ||
                throwable.stackTrace.any { it.className.startsWith("ksp.com.intellij.") })
    if (!isHarmlessKspAwtPostDispose) {
      if (delegate != null) {
        delegate.uncaughtException(thread, throwable)
      } else {
        System.err.print("Exception in thread \"${thread.name}\" ")
        throwable.printStackTrace(System.err)
      }
    }
  }

  companion object {
    fun install() {
      val current = Thread.getDefaultUncaughtExceptionHandler()
      if (current !is KspAwtExceptionFilter) {
        Thread.setDefaultUncaughtExceptionHandler(KspAwtExceptionFilter())
      }
    }
  }
}

class InstallKspAwtFilterAction : org.gradle.api.Action<org.gradle.api.Task> {
  override fun execute(task: org.gradle.api.Task) {
    KspAwtExceptionFilter.install()
  }
}

KspAwtExceptionFilter.install()

tasks.matching { it.name.startsWith("ksp") }.configureEach {
  if (name.contains("UnitTest") || name.contains("AndroidTest")) {
    enabled = false
  }
  doFirst(InstallKspAwtFilterAction())
}


