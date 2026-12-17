plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.netscholar.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.netscholar.app"
        minSdk = 26
        targetSdk = 35
        // Every CI build gets a higher number, so phones can tell when a newer build exists.
        val runNo = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = runNo
        versionName = "1.0.$runNo"
        // owner/repo of the GitHub repository that publishes releases (empty on local builds = no update check)
        buildConfigField("String", "UPDATE_REPO", "\"${System.getenv("GITHUB_REPOSITORY") ?: ""}\"")
    }

    // Stable SHA-1: if the workflow restored debug.keystore from the secret, sign debug builds with it.
    // If the file is missing, Android's default debug key is used (build never fails).
    val ciKeystore = rootProject.file("debug.keystore")
    if (ciKeystore.exists()) {
        signingConfigs.getByName("debug") {
            storeFile = ciKeystore
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// Firebase config is applied only when google-services.json exists, so the very first build never fails.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

dependencies {
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons.core)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.appcheck)
    implementation(libs.credentials.core)
    implementation(libs.credentials.play.auth)
    implementation(libs.google.id)
    implementation(libs.play.services.auth)
    implementation(libs.coil.compose)
    implementation(libs.exifinterface)
    implementation(libs.coroutines.play)
}
