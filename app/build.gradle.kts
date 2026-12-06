plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.banshpal.voxlocal"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.banshpal.voxlocal"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        ndk {
            // Almost every phone from the last 6+ years is arm64. Add "armeabi-v7a" here
            // (and its .so files in jniLibs) only if you need very old 32-bit phones.
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        // Fixed key committed in the repo so every CI build can update the previous install.
        // Generate your own private key before publishing on Play Store.
        create("shared") {
            storeFile = file("voxlocal.keystore")
            storePassword = "voxlocal"
            keyAlias = "voxlocal"
            keyPassword = "voxlocal"
        }
    }

    buildTypes {
        release {
            // No R8: sherpa-onnx JNI reads Kotlin config fields by name.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("shared")
        }
        debug {
            signingConfig = signingConfigs.getByName("shared")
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
    }
    packaging {
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/DEPENDENCIES",
            )
        }
        jniLibs {
            // Extract native libs at install time (simplest, works everywhere).
            useLegacyPackaging = true
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui-tooling-preview")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // .tar.bz2 extraction for sherpa-onnx voice packs
    implementation("org.apache.commons:commons-compress:1.27.1")
}
