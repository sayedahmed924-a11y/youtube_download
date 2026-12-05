plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.chaquo.python")
}

android {
    namespace = "com.mediadownloader"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mediadownloader"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("dev.ffmpegkit-maintained:ffmpeg-kit-full:8.1.9")
}

chaquopy {
    defaultConfig {
        version = "3.10"
        pip {
            install("yt-dlp")
            install("yt-dlp-ejs")
        }
    }
}
