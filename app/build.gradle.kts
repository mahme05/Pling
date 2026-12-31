plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.pling"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "app.pling"
        minSdk = 29
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
    }
    // The release workflow supplies the key. Without it, release builds are left unsigned.
    val keystore = System.getenv("PLING_KEYSTORE")
    if (keystore != null) signingConfigs.create("release") {
        storeFile = file(keystore)
        storePassword = System.getenv("PLING_KEYSTORE_PASSWORD")
        keyAlias = "pling"
        keyPassword = System.getenv("PLING_KEYSTORE_PASSWORD")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures { compose = true }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.20.0")
    // SonicAudioProcessor: offline pitch/tempo change.
    implementation("androidx.media3:media3-common:1.8.0")
    constraints {
        implementation("com.google.guava:guava:33.7.2-android") { because("media3 pulls in a version with CVE-2026-102554") }
    }
    testImplementation("junit:junit:4.13.2")
}
