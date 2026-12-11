import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Single source of truth for Semantic Versioning + Play Store monotonic versionCode
val versionPropsFile = rootProject.file("version.properties")
val versionProps = Properties().apply {
    require(versionPropsFile.exists()) { "Missing version.properties at project root." }
    versionPropsFile.inputStream().use { load(it) }
}
val versionMajor = versionProps.getProperty("VERSION_MAJOR").toInt()
val versionMinor = versionProps.getProperty("VERSION_MINOR").toInt()
val versionPatch = versionProps.getProperty("VERSION_PATCH").toInt()
val versionBuild = (project.findProperty("sahfeeVersionBuild")?.toString()
    ?: System.getenv("SAHFEE_VERSION_BUILD")
    ?: versionProps.getProperty("VERSION_BUILD")).toInt()

require(versionMajor in 0..2099) { "VERSION_MAJOR must be between 0 and 2099" }
require(versionMinor in 0..99) { "VERSION_MINOR must be between 0 and 99" }
require(versionPatch in 0..99) { "VERSION_PATCH must be between 0 and 99" }
require(versionBuild in 0..99) { "VERSION_BUILD must be between 0 and 99" }

val computedVersionName = "$versionMajor.$versionMinor.$versionPatch"
val computedVersionCode =
    versionMajor * 1_000_000 + versionMinor * 10_000 + versionPatch * 100 + versionBuild
require(computedVersionCode >= 1) { "Computed versionCode must be >= 1" }

// Optional Play Store upload keystore (from local gitignored keystore.properties or CI env vars)
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}
val releaseStoreFilePath =
    keystoreProps.getProperty("storeFile") ?: System.getenv("SAHFEE_KEYSTORE_PATH")
val releaseStorePassword =
    keystoreProps.getProperty("storePassword") ?: System.getenv("SAHFEE_KEYSTORE_PASSWORD")
val releaseKeyAlias =
    keystoreProps.getProperty("keyAlias") ?: System.getenv("SAHFEE_KEY_ALIAS")
val releaseKeyPassword =
    keystoreProps.getProperty("keyPassword") ?: System.getenv("SAHFEE_KEY_PASSWORD")
val hasReleaseSigning = !releaseStoreFilePath.isNullOrBlank() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank() &&
    file(releaseStoreFilePath).exists()

android {
    namespace = "tech.sahfee.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "tech.sahfee.android"
        minSdk = 26
        targetSdk = 36
        versionCode = computedVersionCode
        versionName = computedVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        // Default Sahfee verification API origin (override in Settings inside the app)
        buildConfigField("String", "DEFAULT_SAHFEE_API_URL", "\"https://app.sahfee.tech\"")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Networking & JSON matching Sahfee REST API v1
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // BouncyCastle lightweight Ed25519 provider for API 26-32 compatibility (Android 13+ also has native Ed25519)
    implementation("org.bouncycastle:bcprov-jdk18on:1.79")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
