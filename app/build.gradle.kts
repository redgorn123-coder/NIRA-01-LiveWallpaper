plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val hasGoogleServicesJson = file("google-services.json").exists()
if (hasGoogleServicesJson) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

val ksPath = System.getenv("NIRA_KEYSTORE_PATH")?.trim().orEmpty()
val ksPassword = System.getenv("NIRA_KEYSTORE_PASSWORD")?.trim().orEmpty()
val ksAlias = System.getenv("NIRA_KEY_ALIAS")?.trim().orEmpty()
val ksKeyPassword = System.getenv("NIRA_KEY_PASSWORD")?.trim().orEmpty()
val hasFixedReleaseSigning = ksPath.isNotEmpty() && ksPassword.isNotEmpty() && ksAlias.isNotEmpty() && ksKeyPassword.isNotEmpty()

val filamentVersion = "1.56.0"
val media3Version = "1.5.1"

android {
    namespace = "com.nira.livewallpaper"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.nira.livewallpaper"
        minSdk = 26
        targetSdk = 36
        versionCode = 38
        versionName = "3.7.2"
        buildConfigField("String", "FEEDBACK_PROXY_URL", "\"\"")

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    flavorDimensions += "engine"
    productFlavors {
        create("everyday25d") {
            dimension = "engine"
            isDefault = true
            buildConfigField("boolean", "HAS_FILAMENT_3D", "false")
            buildConfigField("String", "ENGINE_FLAVOR", "\"everyday25d\"")
        }
        create("lab3d") {
            dimension = "engine"
            buildConfigField("boolean", "HAS_FILAMENT_3D", "true")
            buildConfigField("String", "ENGINE_FLAVOR", "\"lab3d\"")
        }
    }

    signingConfigs {
        if (hasFixedReleaseSigning) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = ksPassword
                keyAlias = ksAlias
                keyPassword = ksKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasFixedReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    packaging {
        jniLibs {
            // Mandatory 16 KB Memory Page Size alignment for Android 15/16 Play Store compliance
            useLegacyPackaging = false
        }
        resources {
            excludes += listOf(
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/*.kotlin_module"
            )
        }
    }

    androidResources {
        noCompress += listOf("png", "webp", "json", "glsl", "glb", "ktx2", "ktx", "m4a", "filamat")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // First-party AndroidX Core (Edge-to-Edge WindowInsetsCompat, AtomicFile & API 33+ RECEIVER_NOT_EXPORTED)
    implementation("androidx.core:core-ktx:1.13.1")

    // Media3 ExoPlayer Core + Queue 4B Video Studio Transformer/Effect (0 FFmpeg, 0 .so, 16 KB page size safe)
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-transformer:$media3Version")
    implementation("androidx.media3:media3-effect:$media3Version")

    // Google Play In-App Updates API (Flexible Update + Graceful Sideload No-Op)
    implementation("com.google.android.play:app-update-ktx:2.1.0")

    // Google Play In-App Review API (Zero Review Gating, 0 .so, 16 KB ELF Safe, Silent Sideload No-Op)
    implementation("com.google.android.play:review-ktx:2.0.2")

    // Google Play Billing Library 8.3.0+ (Option A: Client-Acknowledged + Pluggable PurchaseVerifier)
    implementation("com.android.billingclient:billing-ktx:8.3.0")

    // AndroidX WorkManager (Periodic Zero-GPS Live Weather Sync 1-3h, CONNECTED + BatteryNotLow)
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    // Firebase Authentication, Cloud Firestore (10-Slot Vault) & Zero-PII Crashlytics (MainActivity Only)
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.firebase:firebase-firestore-ktx")
    implementation("com.google.firebase:firebase-crashlytics-ktx")
    implementation("com.google.android.gms:play-services-auth:21.2.0")

    // Queue 4A Photo Studio Zero-Cost AI Pack (0 bundled .so, 100% 16 KB Page-Size Safe)
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    implementation("androidx.palette:palette-ktx:1.0.0")

    // Google Filament 3D PBR Engine strictly isolated to R&D lab3d flavor (everyday25d ships 0 Filament .so!)
    "lab3dImplementation"("com.google.android.filament:filament-android:$filamentVersion")
    "lab3dImplementation"("com.google.android.filament:gltfio-android:$filamentVersion")
    "lab3dImplementation"("com.google.android.filament:filament-utils-android:$filamentVersion")

    // Pure-JVM Unit Tests for Dual-Blackbox V2 PoC Gates (test classpath only: 0 APK bytes, 0 .so)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
// EOF_VERIFIED: app/build.gradle.kts
