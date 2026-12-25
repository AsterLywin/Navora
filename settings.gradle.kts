pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "Navora"

include(":app")
// Shared Kotlin core (no Android dependency) — the future Windows version reuses these.
include(":core:model")
include(":core:json")
include(":core:domain")
include(":core:dsp-math")
include(":core:playlist-format")
include(":core:lyrics")
include(":core:settings-schema")
include(":player:api")
include(":sources:api")
include(":desktop")
// Android layer.
include(":core:database")
include(":core:media")
include(":core:ui")
include(":player:service")
include(":sources:local")
include(":sources:network")
include(":feature:library")
include(":feature:nowplaying")
include(":feature:playlists")
include(":feature:dsp")
include(":feature:settings")
include(":feature:files")
