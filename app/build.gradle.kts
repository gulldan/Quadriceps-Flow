plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// The upload key for Google Play stays outside the repository. See docs/google-play.md.
val uploadKeystore: String? = System.getenv("UPLOAD_KEYSTORE")

android {
    namespace = "com.gigaflow.voice"
    buildToolsVersion = "37.0.0"
    ndkVersion = "30.0.16248370"
    externalNativeBuild.ndkBuild.path = file("src/main/cpp/Android.mk")
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.gigaflow.voice"
        minSdk = 29
        targetSdk = 37
        versionCode = 5
        versionName = "1.3.0"

        ndk {
            // The distribution targets ARM64 phones and the ARM64 emulator.
            //noinspection ChromeOsAbiSupport
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        if (uploadKeystore != null) {
            create("upload") {
                storeFile = file(uploadKeystore)
                storePassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("UPLOAD_KEY_ALIAS")
                keyPassword = System.getenv("UPLOAD_KEY_PASSWORD") ?: storePassword
            }
        }
    }

    buildTypes {
        debug {
            // Installs next to the release build, so tests never touch real history.
            applicationIdSuffix = ".debug"
        }
        release {
            // R8 full mode is the AGP 9 default; minify shrinks/optimizes code,
            // shrinkResources strips unused resources (model assets are untouched).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Without an upload key the build is signed for local installation only.
            signingConfig = signingConfigs.getByName(if (uploadKeystore != null) "upload" else "debug")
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
        // The recognizer memory-maps both graphs directly from the APK.
        noCompress += "onnx"
        generateLocaleConfig = true
        localeFilters += listOf("en", "ru")
    }

    // The app works offline, so both languages must be installed from the start.
    bundle.language.enableSplit = false
}

val checkModelWeights = tasks.register("checkModelWeights") {
    val models = layout.projectDirectory.dir("src/main/assets/gigaam-v4-ctc")
    val ctc = models.file("ctc.int8.onnx")
    val vad = models.file("vad.onnx")
    inputs.file(ctc)
    inputs.file(vad)
    doLast {
        check(ctc.asFile.length() == 241_419_690L) {
            "GigaAM v4 weights are missing or incomplete. Run git lfs pull before building."
        }
        check(vad.asFile.length() == 1_725_803L) {
            "Expected the 8-bit GigaAM VAD. Rebuild it with uv run scripts/export-gigaam-vad.py."
        }
    }
}
tasks.named("preBuild") { dependsOn(checkModelWeights) }
tasks.withType<Test>().configureEach { useJUnitPlatform() }

// With built-in Kotlin, jvmTarget is inherited from android.compileOptions.targetCompatibility (17).

dependencies {
    implementation(libs.onnxruntime.android)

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

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
