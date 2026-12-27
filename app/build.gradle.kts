plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.asterlywin.navora"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.asterlywin.navora"
        minSdk = 29
        targetSdk = 36
        versionCode = 7
        versionName = "0.7.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Pin debug signing to ONE keystore. Gradle runs whose user.home differs
    // (e.g. /root) otherwise auto-create a fresh debug.keystore and the APK
    // cannot install over the previous build (signature conflict, seen
    // 0.2.0 -> 0.3.0). NAVORA_DEBUG_KEYSTORE overrides the location.
    signingConfigs {
        getByName("debug") {
            val pinned = System.getenv("NAVORA_DEBUG_KEYSTORE")
                ?.takeIf { it.isNotBlank() }
                ?.let { file(it) }
                ?: file("${System.getenv("HOME")}/.android/debug.keystore")
            if (pinned.isFile) {
                storeFile = pinned
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:json"))
    implementation(project(":core:lyrics"))
    implementation(project(":core:domain"))
    implementation(project(":core:playlist-format"))
    implementation(project(":core:database"))
    implementation(project(":core:media"))
    implementation(project(":core:settings-schema"))
    implementation(project(":core:ui"))
    implementation(project(":player:api"))
    implementation(project(":player:service"))
    implementation(project(":sources:api"))
    implementation(project(":sources:local"))
    implementation(project(":sources:network"))
    implementation(project(":feature:library"))
    implementation(project(":feature:nowplaying"))
    implementation(project(":feature:playlists"))
    implementation(project(":feature:dsp"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:files"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.media3.session)
    implementation(libs.media3.common)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.room.runtime)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// ABI splits (Aster approved): arm64-v8a + armeabi-v7a + universal
// (x86 only inside universal). Same versionName/versionCode and
// signer for every output; naming Navora-<version>-<abi>.apk and
// Navora-<version>-universal.apk. Config only — APKs are built
// only on Aster's explicit order.
android {
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
        }
    }
}

androidComponents {
    onVariants(selector().all()) { variant ->
        variant.outputs.forEach { output ->
            val abi = output.filters
                .firstOrNull {
                    it.filterType ==
                        com.android.build.api.variant.FilterConfiguration
                            .FilterType.ABI
                }?.identifier ?: "universal"
            output.outputFileName.set(
                "Navora-${variant.outputs.first().versionName.get()}-$abi.apk",
            )
        }
    }
}
