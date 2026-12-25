plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

application {
    mainClass.set("io.github.asterlywin.navora.desktop.MainKt")
    // Light by construction: Swing/AWT ship inside the JDK, so the Windows
    // build carries no native UI library (no Skiko) and needs no GPU/AVX.
    // The heap cap keeps Navora modest on an 8 GB machine.
    applicationDefaultJvmArgs = listOf("-Xms32m", "-Xmx256m", "-Dfile.encoding=UTF-8")
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:domain"))
    implementation(project(":core:dsp-math"))
    implementation(project(":core:playlist-format"))
    implementation(project(":core:settings-schema"))
    implementation(project(":core:json"))
    implementation(project(":core:lyrics"))
    implementation(project(":player:api"))
    implementation(libs.kotlinx.coroutines.core)
    // Pure-Java MP3 decoder (LGPL-2.1, credited in NOTICE). No native code,
    // so it runs on a Core 2 Duo without AVX.
    implementation(libs.jlayer)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    // Swing tests must not need a display.
    systemProperty("java.awt.headless", "true")
}
