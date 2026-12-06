plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.dungeon.descent"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        // The same app as the Capacitor one on Google Play, so it installs as an update.
        applicationId = "com.dungeon.descent"
        minSdk = 24          // Android 7 (the Capacitor app needs Android 9; Compose needs 7)
        targetSdk = 36
        versionCode = 100
        versionName = "12.5"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}


dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
}
