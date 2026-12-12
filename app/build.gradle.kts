plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.mcqmarker.app"
    compileSdk = 35

    // Split only for release APKs: debug wants one universal APK, and an AAB (bundle*) is split
    // per device by Play itself.
    val splitAbis = gradle.startParameter.taskNames.let { names ->
        names.any { it.contains("elease") } && names.none { it.contains("ebug") || it.contains("bundle", true) }
    }

    defaultConfig {
        applicationId = "com.mcqmarker.omr"
        minSdk = 24
        targetSdk = 35
        // Play needs a higher versionCode on every upload; CI supplies its run number.
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionName = "1.0"
        vectorDrawables { useSupportLibrary = true }
        // Keep the same three ABIs whether or not the per-ABI split is active (OpenCV also ships
        // 32-bit x86, which nothing current needs and which would bloat the universal debug APK).
        // AGP rejects ndk.abiFilters alongside an active ABI split, so set it only when unsplit.
        if (!splitAbis) ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    // Upload key comes from CI secrets; without them (local builds) release is left unsigned.
    val keystore = System.getenv("SIGNING_KEYSTORE_PATH")
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("SIGNING_STORE_PASSWORD")
            keyAlias = System.getenv("SIGNING_KEY_ALIAS")
            keyPassword = System.getenv("SIGNING_STORE_PASSWORD")
        }
    }

    buildTypes {
        debug {
            // Explicit so it's obvious this variant is for testing: debuggable, and its version
            // name is suffixed so a test build is easy to tell apart on-device / in About.
            isDebuggable = true
            isMinifyEnabled = false
            versionNameSuffix = "-debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = false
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
    }
    // OpenCV ships native libs for every ABI, which alone makes a universal APK ~90-150 MB.
    // Splitting per ABI cuts the installable artifact to ~30-70 MB. x86_64 is kept for emulators
    // and Windows Subsystem for Android; x86 is dropped (nothing current needs 32-bit x86).
    //
    // Debug-only builds skip the split and emit ONE universal `app-debug.apk` that contains every
    // ABI, so a single file installs on any emulator, phone, or WSA instance without picking the
    // right architecture. Release keeps the split to stay small.
    splits {
        abi {
            isEnable = splitAbis
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true // one APK that installs on any phone, beside the per-ABI ones
        }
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

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("com.google.android.play:app-update-ktx:2.1.0")
    // app-update pulls an old Fragment; registerForActivityResult needs >= 1.3 (lintVitalRelease).
    implementation("androidx.fragment:fragment-ktx:1.8.5")

    // Compose
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.5")

    // CameraX
    val cameraxVersion = "1.4.1"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")

    // Room
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // OpenCV (bundles native libs for all ABIs)
    implementation("org.opencv:opencv:4.11.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
