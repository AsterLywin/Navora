plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.asterlywin.navora.player.service"
    compileSdk = 37

    defaultConfig {
        minSdk = 29
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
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
    api(project(":player:api"))
    implementation(project(":core:database"))
    // AIFF extractor registration (NavoraExtractorsFactory).
    implementation(project(":core:media"))
    implementation(project(":core:domain"))
    implementation(project(":sources:network"))
    implementation(libs.media3.common)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.session)
    implementation(libs.media3.datasource)
    // androidx.media.app.NotificationCompat.MediaStyle for the own
    // foreground notification. media3-session only carries androidx.media
    // as a runtime dependency, so it is not on this module's compile
    // classpath without declaring it; 1.7.0 is the version media3 1.11.1
    // itself requires.
    implementation("androidx.media:media:1.7.0")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.service)
    // The service reads persisted settings itself on a cold start
    // (widget/headset/Auto before any Activity); the DataStore
    // delegate lives here and :app writes through the same instance.
    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
}
