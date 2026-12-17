pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/") { name = "Fabric" }
        maven("https://maven.neoforged.net/releases/") { name = "NeoForged" }
        maven("https://maven.kikugie.dev/releases") { name = "KikuGie" }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("dev.kikugie.stonecutter") version "0.9.8"
}

rootProject.name = "luminel-monorepo"

// One node per Minecraft version and loader, named <minecraft>-<loader>, built by that loader's script.
stonecutter {
    create("luminel") {
        fun target(minecraft: String, vararg loaders: String) = loaders.forEach { loader ->
            version("$minecraft-$loader", minecraft).buildscript = "build.$loader.gradle.kts"
        }

        target("1.20.1", "forge", "fabric")
        target("1.21.1", "neoforge", "fabric")
        target("1.21.11", "neoforge", "fabric")
        target("26.1.2", "neoforge", "fabric")
        target("26.2", "neoforge", "fabric")
        target("26.3", "neoforge", "fabric")
        target("26.4", "neoforge", "fabric")
        target("26.4.1", "fabric")

        vcsVersion = "1.21.11-neoforge"
    }
}

// The public API alone, published for other mods to compile against.
include("luminel-api")
// The test kit mods start the API with in their unit tests.
include("luminel-api-testkit")
// The optional jar that writes patched copies of shader packs, one per loader.
include("luminel-packs")
// The repository's own rules, held by machine.
include("luminel-checks")
