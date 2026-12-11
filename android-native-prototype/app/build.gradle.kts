plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.tifloacosta.nativeprototype"
    compileSdk = 36
    ndkVersion = "28.2.13676358"
    externalNativeBuild {
        cmake {
            path = file("../chromaprint/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    defaultConfig {
        // Never use the installed Google Play application's identifier.
        applicationId = when {
            project.findProperty("tifloReadingNavigationTest") == "true" ->
                "com.tifloacosta.nativeprototype.readingnavigation"
            project.findProperty("tifloGestureTest") == "true" ->
                "com.tifloacosta.nativeprototype.gestures"
            project.findProperty("tifloAudioFocusTest") == "true" ->
                "com.tifloacosta.nativeprototype.audiofocus"
            project.findProperty("tifloScreenLockTest") == "true" ->
                "com.tifloacosta.nativeprototype.screenlock"
            else -> "com.tifloacosta.nativeprototype"
        }
        val acoustIdClient = providers.environmentVariable("TIFLO_ACOUSTID_CLIENT").orElse("").get().trim()
        require(acoustIdClient.matches(Regex("[A-Za-z0-9_-]*")))
        resValue("string", "tiflo_acoustid_client", "\"$acoustIdClient\"")
        val cinemaDriveKey = providers.environmentVariable("TIFLO_ANDROID_CINEMA_DRIVE_KEY").orElse("").get().trim()
        require(cinemaDriveKey.isEmpty() || cinemaDriveKey.matches(Regex("AIza[A-Za-z0-9_-]{26,196}")))
        resValue("string", "tiflo_cinema_drive_key", "\"$cinemaDriveKey\"")
        for (region in listOf("ES", "LATINO")) {
            val root = providers.environmentVariable("TIFLO_ANDROID_CINEMA_ROOT_$region").orElse("").get().trim()
            require(root.isEmpty() || root.matches(Regex("[A-Za-z0-9_-]{10,200}")))
            resValue("string", "tiflo_cinema_root_${region.lowercase()}", "\"$root\"")
        }
        minSdk = 26
        targetSdk = 35
        versionCode = if (project.findProperty("tifloReadingNavigationTest") == "true") 25 else 21
        versionName = if (project.findProperty("tifloReadingNavigationTest") == "true")
            "0.25-biblioteca-daisy" else "0.21-pantalla-bloqueada"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["prototypeLabel"] = when {
            project.findProperty("tifloReadingNavigationTest") == "true" ->
                "TifloAcosta Prueba Lectura"
            project.findProperty("tifloGestureTest") == "true" ->
                "TifloAcosta Prueba Gestos"
            project.findProperty("tifloAudioFocusTest") == "true" ->
                "TifloAcosta Prueba Audio"
            project.findProperty("tifloScreenLockTest") == "true" ->
                "TifloAcosta Prueba Bloqueo"
            else -> "TifloAcosta Nativa Pruebas"
        }
        // Only the separate test APK may be restricted to Pixel arm64.
        if (project.findProperty("tifloArm64Only") == "true") {
            ndk { abiFilters.add("arm64-v8a") }
        }
    }

    sourceSets.getByName("test").java.srcDir("../chromaprint/tests")

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.08.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.12.1")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("org.jsoup:jsoup:1.18.3")
    // Pure Java LAME MP3 encoder (LGPL). License obligations must be reviewed before distribution.
    implementation("co.ntbl:lame:1.0.0")
    // Official Phonon CPU Kotlin binding uses JNA to call libptts_ffi.so.
    // The native shared objects are built separately, never fetched unverified at runtime.
    implementation("net.java.dev.jna:jna:5.17.0@aar")
    implementation("androidx.core:core:1.16.0")
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    // Legacy OLE2 Office: HSSF (.xls) + HWPF (.doc) + HSLF (.ppt/.pps).
    // API24 compatibility candidate, not production-approved: the
    // historic POI 4.1.2 HMEF/TNEF parser has CVE-2022-26336.
    // Only DOC/XLS/PPT/PPS OLE2 are permitted in NativeReaderLegacyOffice.
    implementation("org.apache.poi:poi:4.1.2") {
        exclude(group = "log4j", module = "log4j")
    }
    implementation("org.apache.poi:poi-scratchpad:4.1.2") {
        exclude(group = "log4j", module = "log4j")
    }
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation("org.tukaani:xz:1.10")
    implementation("com.github.junrar:junrar:8.1.2")
    // Bundled Latin OCR works offline without a first-run model download.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.android.gms:play-services-tasks:18.2.0")
    // Query Play eligibility only; installation remains a user action in Google Play.
    implementation("com.google.android.play:app-update:2.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
    // JVM-only implementation of Android org.json for native catalog parser tests.
    testImplementation("org.json:json:20240303")
}

apply(from = "../shazam/gradle.gradle")

apply(from = "../neural-runtime-candidate/gradle.gradle")
