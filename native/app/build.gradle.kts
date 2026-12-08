plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.dungeon.descent"
    // The music, downloaded by Google Play with the app (music/build.gradle.kts).
    assetPacks += listOf(":music")
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    // Only the game's languages: Google Play refused the bundle over the libraries' Arabic texts
    // ("One or more of the languages are not supported for translation: ar").
    androidResources { localeFilters += listOf("en", "pt") }

    defaultConfig {
        // The same app as the Capacitor one on Google Play, so it installs as an update.
        applicationId = "com.dungeon.descent"
        minSdk = 24          // Android 7 (the Capacitor app needs Android 9; Compose needs 7)
        targetSdk = 36
        // Google Play needs a higher number every upload: the release workflow sets it.
        versionCode = (System.getenv("VERSION_CODE") ?: "100").toInt()
        versionName = "12.5"
    }
    // Signed with the same upload key as the Capacitor app (from the private
    // iOS-certificates repo, in the release workflow), so Google Play takes it as an update.
    signingConfigs {
        create("release") {
            System.getenv("CM_KEYSTORE_PATH")?.let { path ->
                storeFile = file(path)
                storePassword = System.getenv("CM_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("CM_KEY_ALIAS")
                keyPassword = System.getenv("CM_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            if (System.getenv("CM_KEYSTORE_PATH") != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    // The screen tests run on the JVM with Robolectric (no emulator needed).
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2") }
    }
}


dependencies {
    implementation(project(":core"))
    implementation(libs.kotlinx.serialization.json)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.work.runtime)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.database)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)
    implementation(libs.play.games)
    implementation(libs.credentials)
    implementation(libs.credentials.play)
    implementation(libs.googleid)
    // Play Games and sign-in ask for old Fragment versions; release lint needs 1.3+ for registerForActivityResult.
    implementation(libs.fragment)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.work.testing)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
