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
    // Release signing (optional): credentials come only from the
    // environment or Gradle properties, never from the repo, and
    // there are no default passwords. When no keystore file is
    // configured (e.g. CI), the release build stays unsigned and
    // assembleRelease still works; it just cannot be installed
    // over a signed build. To sign a release:
    //   NAVORA_RELEASE_KEYSTORE=/path/release.keystore \
    //   NAVORA_RELEASE_KEYSTORE_PASSWORD=... \
    //   NAVORA_RELEASE_KEY_ALIAS=... \
    //   NAVORA_RELEASE_KEY_PASSWORD=... ./gradlew assembleRelease
    // or the same values as navora.release.keystore /
    // .keystorePassword / .keyAlias / .keyPassword in
    // ~/.gradle/gradle.properties (outside the repo).
    val releaseKeystorePath =
        System.getenv("NAVORA_RELEASE_KEYSTORE")?.takeIf { it.isNotBlank() }
            ?: providers.gradleProperty("navora.release.keystore").orNull
    val releaseKeystoreFile = releaseKeystorePath?.let { file(it) }
    val hasReleaseSigning = releaseKeystoreFile?.isFile == true

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = releaseKeystoreFile
                storePassword =
                    System.getenv("NAVORA_RELEASE_KEYSTORE_PASSWORD")
                        ?: System.getenv("NAVORA_RELEASE_PASSWORD")
                        ?: providers.gradleProperty(
                            "navora.release.keystorePassword",
                        ).orNull
                keyAlias =
                    System.getenv("NAVORA_RELEASE_KEY_ALIAS")
                        ?: providers.gradleProperty("navora.release.keyAlias").orNull
                keyPassword =
                    System.getenv("NAVORA_RELEASE_KEY_PASSWORD")
                        ?: providers.gradleProperty(
                            "navora.release.keyPassword",
                        ).orNull
            }
        }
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
            // Applied only when a keystore is configured (see above);
            // otherwise the release APK/AAB is left unsigned.
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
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
        checkReleaseBuilds = true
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
    // Baseline Profile: AOT-compile startup code at install time
    // (library profiles merged automatically; own rules in
    // src/main/baselineProfiles). First frames must not pay JIT.
    implementation(libs.androidx.profileinstaller)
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

// Robolectric android-all jars as Gradle dependencies (CI fix).
// Robolectric normally downloads android-all-instrumented from Maven
// inside the test JVM at class setup, with no retry: one transient
// network failure fails every Robolectric test at once (seen in CI:
// MavenArtifactFetcher IOException, 25 tests down, code untouched).
// Resolving the jars through Gradle instead gives caching and retry
// like any other dependency, and the test JVM runs fully offline.
// Versions must bump together with Robolectric (4.16.1):
// targetSdk 36 -> 16-robolectric-13921718-i7, @Config(sdk=[35])
// tests -> 15-robolectric-13954326-i7. Two configurations because
// the same module at two versions cannot live in one configuration.
val robolectricSdk36 = configurations.create("robolectricSdk36") {
    isTransitive = false
}
val robolectricSdk35 = configurations.create("robolectricSdk35") {
    isTransitive = false
}
dependencies {
    robolectricSdk36("org.robolectric:android-all-instrumented:16-robolectric-13921718-i7")
    robolectricSdk35("org.robolectric:android-all-instrumented:15-robolectric-13954326-i7")
}
val robolectricJarsDir = layout.buildDirectory.dir("robolectric-jars")
val copyRobolectricJars = tasks.register<Copy>("copyRobolectricJars") {
    from(robolectricSdk36, robolectricSdk35)
    into(robolectricJarsDir)
}
tasks.withType<Test>().configureEach {
    dependsOn(copyRobolectricJars)
    systemProperty("robolectric.offline", "true")
    systemProperty(
        "robolectric.dependency.dir",
        robolectricJarsDir.get().asFile.absolutePath,
    )
}
