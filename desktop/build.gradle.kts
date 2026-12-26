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

// ---- Windows packaging (jpackage, JDK 17+) ----
// `packageWindowsExe` / `packageWindowsMsi` wrap the installDist output in
// a native Windows installer with a bundled runtime. jpackage can only
// build for the OS it runs on, so these tasks must run on Windows (CI:
// windows-latest) — on other OSes they fail with a clear message instead
// of producing a broken artifact. MSI additionally needs WiX 3.x on PATH.
// Version: -PnavoraVersion=x.y.z (default matches the Android versionName).
val navoraVersion: String =
    (project.findProperty("navoraVersion") as String?) ?: "0.4.0"

fun registerJpackageTask(name: String, type: String) {
    tasks.register<Exec>(name) {
        group = "distribution"
        description = "Builds the Windows $type installer via jpackage (Windows only)."
        dependsOn(tasks.named("installDist"))
        val installDir = layout.buildDirectory.dir("install/desktop")
        val outDir = layout.buildDirectory.dir("jpackage")
        inputs.dir(installDir)
        outputs.dir(outDir)
        doFirst {
            val os = System.getProperty("os.name").lowercase()
            check(os.contains("win")) {
                "jpackage $type must run on Windows (current OS: $os). " +
                    "Use the windows-latest CI job; see docs/DESKTOP-BATCH-B-fa.md."
            }
            outDir.get().asFile.mkdirs()
        }
        val jpackage = File(
            System.getProperty("java.home"),
            "bin/jpackage.exe",
        ).absolutePath
        commandLine(
            jpackage,
            "--type", type,
            "--name", "Navora",
            "--app-version", navoraVersion,
            "--vendor", "AsterLywin",
            "--description", "Navora — classic, professional music player",
            "--input", installDir.get().dir("lib").asFile.absolutePath,
            "--main-jar", "desktop.jar",
            "--main-class", "io.github.asterlywin.navora.desktop.MainKt",
            "--java-options", "-Xms32m",
            "--java-options", "-Xmx256m",
            "--java-options", "-Dfile.encoding=UTF-8",
            "--win-menu",
            "--win-shortcut",
            "--win-dir-chooser",
            "--dest", outDir.get().asFile.absolutePath,
        )
    }
}

registerJpackageTask("packageWindowsExe", "exe")
registerJpackageTask("packageWindowsMsi", "msi")
