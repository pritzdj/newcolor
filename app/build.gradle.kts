plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.pritz.gnestock"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.pritz.gnestock"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "3.0.0"
    }

    signingConfigs {
        // A fixed key, so every new build installs as an update and keeps the data on the phone.
        create("release") {
            storeFile = file("gne-release.jks")
            storePassword = "gnestock2026"
            keyAlias = "gne"
            keyPassword = "gnestock2026"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets["main"].assets.srcDirs("src/main/assets", "../shared")
    androidResources { noCompress += listOf("woff2", "webp", "png") }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.webkit:webkit:1.14.0")
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
