plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("app.cash.paparazzi")
}

android {
    namespace = "com.nortch.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nortch.app"
        // Android 7.0 and newer: practically every phone in use.
        minSdk = 24
        targetSdk = 35
        versionCode = 23
        versionName = "3.1.1"
        vectorDrawables.useSupportLibrary = true
    }

    signingConfigs {
        create("release") {
            // The signing key comes from CI (a GitHub secret); local builds fall back to the debug key.
            val ks = System.getenv("NORTCH_KEYSTORE")
            if (ks != null && file(ks).exists()) {
                storeFile = file(ks)
                storePassword = System.getenv("NORTCH_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("NORTCH_KEY_ALIAS") ?: "nortch"
                keyPassword = System.getenv("NORTCH_KEY_PASSWORD") ?: System.getenv("NORTCH_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val rel = signingConfigs.getByName("release")
            signingConfig = if (rel.storeFile != null) rel else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.savedstate:savedstate-ktx:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Other scripts in English letters (lyrics).
    implementation("com.anyascii:anyascii:0.3.3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
