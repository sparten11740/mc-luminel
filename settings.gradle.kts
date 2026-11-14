pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://maven.neoforged.net/releases/") { name = "NeoForged" }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "luminel-monorepo"

// The spike builds one node, Minecraft 1.21.11 on NeoForge, from the luminel/ tree. When more versions come, the
// tree is built once per node by Stonecutter, as SignMod's is, and this include becomes the stonecutter block.
include("luminel")
