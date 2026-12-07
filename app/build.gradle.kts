plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Play upload key comes from CI secrets (or env vars locally). Never committed.
val uploadStore: String? = System.getenv("VOX_UPLOAD_STORE_FILE")
val hasUploadKey = !uploadStore.isNullOrBlank() && file(uploadStore).exists()

android {
    namespace = "com.banshpallabs.voxlocal"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.banshpallabs.voxlocal"
        minSdk = 29
        targetSdk = 36
        versionCode = (System.getenv("VOX_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("VOX_VERSION_NAME") ?: "1.0.0"
        ndk {
            // Almost every phone from the last 6+ years is arm64.
            abiFilters += listOf("arm64-v8a")
        }
        manifestPlaceholders["admobAppId"] = "ca-app-pub-4835398145264970~7566586986"
    }

    signingConfigs {
        // Public key, only for test builds shared on GitHub so they install over each other.
        create("shared") {
            storeFile = file("voxlocal.keystore")
            storePassword = "voxlocal"
            keyAlias = "voxlocal"
            keyPassword = "voxlocal"
        }
        if (hasUploadKey) {
            create("upload") {
                storeFile = file(uploadStore!!)
                storePassword = System.getenv("VOX_UPLOAD_STORE_PASSWORD")
                keyAlias = System.getenv("VOX_UPLOAD_KEY_ALIAS")
                keyPassword = System.getenv("VOX_UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // Play Store build: real ad units, signed with the private upload key.
        release {
            // No R8: sherpa-onnx JNI reads Kotlin config fields by name.
            isMinifyEnabled = false
            signingConfig = if (hasUploadKey) signingConfigs.getByName("upload") else null
            buildConfigField("String", "AD_APP_OPEN", "\"ca-app-pub-4835398145264970/4213665331\"")
            buildConfigField("String", "AD_INTERSTITIAL", "\"ca-app-pub-4835398145264970/2867639126\"")
            buildConfigField("String", "AD_REWARDED", "\"ca-app-pub-4835398145264970/2676067439\"")
            buildConfigField("String", "AD_BANNER", "\"ca-app-pub-4835398145264970/7852372498\"")
        }
        // Test build: Google's sample ad units, installs next to the Play version.
        debug {
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
            signingConfig = signingConfigs.getByName("shared")
            resValue("string", "app_name", "VoxLocal Test")
            buildConfigField("String", "AD_APP_OPEN", "\"ca-app-pub-3940256099942544/9257395921\"")
            buildConfigField("String", "AD_INTERSTITIAL", "\"ca-app-pub-3940256099942544/1033173712\"")
            buildConfigField("String", "AD_REWARDED", "\"ca-app-pub-3940256099942544/5224354917\"")
            buildConfigField("String", "AD_BANNER", "\"ca-app-pub-3940256099942544/9214589741\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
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

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui-tooling-preview")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-process:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Ads + consent (GDPR/UK/US states)
    implementation("com.google.android.gms:play-services-ads:25.5.0")
    implementation("com.google.android.ump:user-messaging-platform:3.2.0")

    // .tar.bz2 extraction for sherpa-onnx voice packs
    implementation("org.apache.commons:commons-compress:1.27.1")
}
