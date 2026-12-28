import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val handModelUrl =
    "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task"
val handModelFile = layout.projectDirectory.file("src/main/assets/hand_landmarker.task").asFile

tasks.register("downloadHandModel") {
    description = "Downloads the official Apache 2.0 MediaPipe hand_landmarker.task model into assets if absent."
    group = "setup"
    outputs.file(handModelFile)
    doLast {
        if (!handModelFile.exists() || handModelFile.length() < 100_000L) {
            handModelFile.parentFile.mkdirs()
            logger.lifecycle("Downloading MediaPipe hand_landmarker.task...")
            try {
                URI(handModelUrl).toURL().openStream().use { input ->
                    handModelFile.outputStream().use { output -> input.copyTo(output) }
                }
                logger.lifecycle("Downloaded hand_landmarker.task (${handModelFile.length() / 1024} KB)")
            } catch (e: Exception) {
                logger.warn("Could not download hand_landmarker.task automatically: ${e.message}. App will run with graceful fallback until model is present.")
            }
        }
    }
}

android {
    namespace = "com.handboardvr.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.handboardvr.app"
        minSdk = 26
        targetSdk = 35
        versionCode = (project.findProperty("APP_VERSION_CODE") as String?)?.toIntOrNull() ?: 100
        versionName = (project.findProperty("APP_VERSION_NAME") as String?) ?: "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        val ksPath = System.getenv("KEYSTORE_PATH")
        if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    splits {
        abi {
            isEnable = (project.findProperty("ENABLE_ABI_SPLITS") as String?)?.toBoolean() ?: true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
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
        viewBinding = true
        buildConfig = true
    }

    androidResources {
        noCompress += listOf("task", "tflite")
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

tasks.named("preBuild") {
    dependsOn("downloadHandModel")
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // CameraX for back-camera passthrough, optical flow head tracking, and hand tracking
    val cameraXVersion = "1.3.4"
    implementation("androidx.camera:camera-core:$cameraXVersion")
    implementation("androidx.camera:camera-camera2:$cameraXVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraXVersion")

    // Google MediaPipe Hand Landmarker (Apache 2.0)
    implementation("com.google.mediapipe:tasks-vision:0.10.14")

    // Google ML Kit On-Device Text Recognition
    implementation("com.google.mlkit:text-recognition:16.0.1")

    // Unit testing
    testImplementation("junit:junit:4.13.2")
}
