plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    // Placeholder package name, to be fixed before the first release (see CLAUDE.md).
    namespace = "de.senpai234.tvwall"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.senpai234.tvwall"
        minSdk = 26
        targetSdk = 36
        // CI can override these with -PversionCode=… -PversionName=…
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("versionName") as String?) ?: "0.1.0"
    }

    buildTypes {
        release {
            // No signingConfig here: CI signs with the keystore from GitHub Secrets.
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.tv.material)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)

    // Images (slideshow, thumbnails on the TV).
    implementation(libs.coil.compose)
    // LAN upload portal: tiny embedded HTTP server and the QR code for its address.
    implementation(libs.nanohttpd)
    implementation(libs.zxing.core)
}
