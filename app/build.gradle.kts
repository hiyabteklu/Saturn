plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.kapt")
}

val saturnVersionCode = (project.findProperty("saturnVersionCode") as String?)?.toIntOrNull() ?: 2
val saturnVersionName = (project.findProperty("saturnVersionName") as String?) ?: "0.2.0"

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

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Placeholder debug signing for CI builds until real keystore secrets are wired (see docs/RELEASE.md)
            signingConfig = signingConfigs.getByName("debug")
        }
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
            excludes += listOf("/META-INF/{AL2.0,LGPL2.1}")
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
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")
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

