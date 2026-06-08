plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.quadricepsflow.voice"
    // compileSdk 37 is required by androidx.core 1.19+ (the Android 17 SDK is finalized).
    // targetSdk stays at 36: runtime behavior targets the current stable Android release.
    compileSdk = 37

    defaultConfig {
        applicationId = "com.quadricepsflow.voice"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        // Ship arm64-v8a only (target phone + arm64 emulator). The sherpa-onnx AAR also
        // bundles armeabi-v7a/x86/x86_64 — dropping them saves ~35 MB of APK.
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildTypes {
        release {
            // R8 full mode is the AGP 9 default; minify shrinks/optimizes code,
            // shrinkResources strips unused resources (model assets are untouched).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Signed with the debug key so release builds can be installed directly.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        // ONNX models must stay uncompressed in the APK: faster reads and lower peak RAM at load.
        noCompress += "onnx"
        // The server-side Silero VAD is not used here.
        ignoreAssetsPatterns += "!silero_vad.onnx"
    }

    sourceSets {
        getByName("main") {
            // GigaAM v3 model lives under the project's models/ directory:
            // models/sherpa-onnx-nemo-transducer-punct-giga-am-v3-russian-2025-12-16/{encoder.int8.onnx,decoder.onnx,joiner.onnx,tokens.txt}
            assets.srcDir(rootProject.layout.projectDirectory.dir("models"))
        }
    }
}

// With built-in Kotlin, jvmTarget is inherited from android.compileOptions.targetCompatibility (17).

dependencies {
    // ASR engine: the official sherpa-onnx Android AAR (JNI + Kotlin API).
    implementation(files("libs/sherpa-onnx-1.13.2.aar"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // A Compose overlay outside an Activity needs ViewTree* owners.
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.savedstate)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
