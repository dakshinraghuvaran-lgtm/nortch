import groovy.json.JsonSlurper

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/** Where the emulators are, if it's them (-PtestCloud for a phone on this computer, -PtestCloud=127.0.0.1 for the tests). */
val test = if (project.hasProperty("testCloud")) "${project.property("testCloud")}".ifEmpty { "10.0.2.2" } else ""
/** Which cloud: music/cloud/config.json, or the emulators on this computer (-PtestCloud). */
@Suppress("UNCHECKED_CAST")
val cloud = if (project.hasProperty("testCloud")) mapOf("apiKey" to "test", "projectId" to "demo-nortch", "appId" to "1:1:android:1", "files" to "http://$test:8791")
else JsonSlurper().parse(rootProject.file("../cloud/config.json")) as Map<String, String>

android {
    namespace = "com.nortch.music"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nortch.music"
        minSdk = 24
        targetSdk = 35
        versionCode = 10
        versionName = "1.6.0"
        cloud.forEach { (k, v) -> buildConfigField("String", k.uppercase(), "\"$v\"") }
        // (The test cloud on this computer has no https.)
        manifestPlaceholders["clear"] = "${project.hasProperty("testCloud")}"
        buildConfigField("String", "TEST_CLOUD", "\"$test\"")
    }

    signingConfigs {
        create("release") {
            // The signing key comes from CI; local builds fall back to the debug key.
            val ks = System.getenv("NORTCH_KEYSTORE")
            if (ks != null && file(ks).exists()) {
                storeFile = file(ks)
                storePassword = System.getenv("NORTCH_KEYSTORE_PASSWORD")
                keyAlias = "nortch"
                keyPassword = System.getenv("NORTCH_KEYSTORE_PASSWORD")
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
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1,DEPENDENCIES,INDEX.LIST}" }
    // (This one rule, about LiveData, which isn't used here, was written for a newer checker than the one that runs it, and crashes.)
    lint { disable += "NullSafeMutableLiveData" }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "2g"
            // Screen pictures are drawn only when SHOTS names a folder for them.
            val shots = System.getenv("SHOTS").orEmpty()
            if (shots.isEmpty()) it.exclude("**/Shots*") else it.maxParallelForks = 3
            it.systemProperty("shots", shots)
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
    }
}

// The lyrics finder is Nortch's own: the same files (what they need from it is in words/Shared.kt).
val shared = tasks.register<Sync>("sharedLyrics") {
    from("../../../android/app/src/main/java") { include(listOf("Lrc", "LyricFind", "Crowd", "Romanize", "Translit").map { "com/nortch/app/lyrics/$it.kt" }) }
    into(layout.buildDirectory.dir("shared/java"))
}
android.sourceSets["main"].java.srcDir(layout.buildDirectory.dir("shared/java").get().asFile)
tasks.named("preBuild") { dependsOn(shared) }
android.sourceSets["main"].resources.srcDir("../../../android/app/src/main/resources")

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    // (Firebase brings an old one.)
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    val media3 = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-datasource:$media3")
    implementation("androidx.media3:media3-database:$media3")
    implementation("androidx.media3:media3-transformer:$media3")
    implementation("com.anyascii:anyascii:0.3.3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
