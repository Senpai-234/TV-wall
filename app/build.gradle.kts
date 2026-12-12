plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    // Code package stays de.senpai234.tvwall; the app ID changed in v0.7.1 so Fire TV drops its cached old icon.
    namespace = "de.senpai234.tvwall"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.senpai234.tvwallapp"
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
    // Icons of the side menu (search, add, settings, list).
    implementation(libs.androidx.compose.material.icons.core)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)

    // Images (slideshow, thumbnails on the TV).
    implementation(libs.coil.compose)
    // Search result previews come from the internet.
    implementation(libs.coil.network.okhttp)
    // Web search (Pixabay API) and downloads by URL.
    implementation(libs.okhttp)
    // LAN upload portal: tiny embedded HTTP server and the QR code for its address.
    implementation(libs.nanohttpd)
    implementation(libs.zxing.core)
}
