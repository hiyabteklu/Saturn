plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.kapt")
}

val saturnVersionCode = (project.findProperty("saturnVersionCode") as String?)?.toIntOrNull() ?: 2
val saturnVersionName = (project.findProperty("saturnVersionName") as String?) ?: "0.2.0"

// Release signing comes from environment variables (set by CI from GitHub Secrets).
// If they are missing, release falls back to the debug key so the APK still installs for testing.
val ksPath: String? = System.getenv("SATURN_KEYSTORE_PATH")
val ksPass: String? = System.getenv("SATURN_KEYSTORE_PASSWORD")
val ksAlias: String? = System.getenv("SATURN_KEY_ALIAS")
val ksKeyPass: String? = System.getenv("SATURN_KEY_PASSWORD")
val hasReleaseKey = !ksPath.isNullOrBlank() && file(ksPath).exists() &&
    !ksPass.isNullOrBlank() && !ksAlias.isNullOrBlank()

android {
    namespace = "com.saturn.player"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.saturn.player"
        minSdk = 26
        targetSdk = 34
        versionCode = saturnVersionCode
        versionName = saturnVersionName

        ndk { abiFilters += listOf("arm64-v8a") }
        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++17")
                arguments += listOf("-DANDROID_STL=c++_shared")
            }
        }
        javaCompileOptions {
            annotationProcessorOptions {
                arguments["room.incremental"] = "true"
            }
        }
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("saturnRelease") {
                storeFile = file(ksPath!!)
                storePassword = ksPass
                keyAlias = ksAlias
                keyPassword = if (ksKeyPass.isNullOrBlank()) ksPass else ksKeyPass
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseKey) {
                signingConfigs.getByName("saturnRelease")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    // Keep release builds fast and non-blocking on free CI; lint is not part of the APK.
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    // No dependency-metadata blob inside the APK.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    buildFeatures {
        prefab = true
        compose = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    packaging {
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/*.version",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json"
            )
        }
    }
}

dependencies {
    implementation("com.google.oboe:oboe:1.9.3")

    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    // Lifecycle 2.8.x needs Compose UI 1.7+ (LocalLifecycleOwner moved); BOM 2024.06 is UI 1.6.x, so stay on 2.7.0.
    val lifecycleVer = "2.7.0"
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:$lifecycleVer")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:$lifecycleVer")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:$lifecycleVer")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Media3 session + notification + AVRCP/headset integration
    implementation("androidx.media3:media3-session:1.3.1")
    implementation("androidx.media3:media3-common:1.3.1")

    // Room database (kapt bundled with Kotlin 1.9.24)
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")

    // Persistence & Album art
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("io.coil-kt:coil-compose:2.6.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.8.1")

    // JVM unit tests (no Android runtime required)
    testImplementation("junit:junit:4.13.2")
}

// Safely pick up optional owner-supplied brand PNGs from the repo root.
// If any PNG is absent, the fallback vector drawables in src/main/res/drawable/ remain active.
val generatedBrandResDir = layout.buildDirectory.dir("generated/brandRes")
val copyBrandAssets = tasks.register<Copy>("copyBrandAssets") {
    from(rootProject.projectDir) {
        include(
            "saturn_planet.png",
            "ic_launcher_foreground.png",
            "ic_launcher_monochrome.png"
        )
    }
    into(generatedBrandResDir.map { it.dir("drawable-nodpi") })
}

android.sourceSets.getByName("main").res.srcDir(generatedBrandResDir)
tasks.named("preBuild").configure {
    dependsOn(copyBrandAssets)
}
