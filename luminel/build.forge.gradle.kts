// Builds one Forge node (versions/<minecraft>-forge).
plugins {
    `java-library`
    `maven-publish`
    id("net.neoforged.moddev.legacyforge")
}

// This node's own properties; Gradle 10 no longer looks them up through parent projects.
fun prop(name: String) = property(name).toString()

val modId = parent!!.property("mod_id").toString()
val treeDir = parent!!.projectDir

// Only these game hooks are loader-independent. Bring them in from the processed trees without
// opening the Forge classpath to Fabric entry points, events or newly added mixins.
val hooks = listOf("ClientChunkCacheMixin", "ClientLevelMixin", "LoadingOverlayMixin", "TextureManagerMixin",
    "HandDrawMixin", "HandLightmapMixin", "RenderSectionMixin", "RenderChunkInfoMixin", "SteadyLightmapMixin")
extra["sharedHooks"] = hooks.map { "dev/luminel/platform/fabric/mixin/$it.java" }.toSet() +
    "dev/luminel/platform/neoforge/LoadingMeter.java"
apply(from = treeDir.resolve("common.gradle.kts"))
@Suppress("UNCHECKED_CAST")
val modMetadata = extra["modMetadata"] as Map<String, String>

// The play tests' commands, and Blockpilot in the client run when asked for.
apply(from = treeDir.resolve("playtest.gradle.kts"))
val playtest = sourceSets["playtest"]
extra["blockpilotConfiguration"] = "modRuntimeOnly"
apply(from = treeDir.resolve("blockpilot.gradle.kts"))

legacyForge {
    version = "${prop("minecraft_version")}-${prop("forge_version")}"

    // Parameter names for the obfuscated releases up to 1.21.x.
    if (hasProperty("parchment_mappings_version")) {
        parchment {
            minecraftVersion = prop("parchment_minecraft_version")
            mappingsVersion = prop("parchment_mappings_version")
        }
    }

    runs {
        register("client") {
            client()
            sourceSet = playtest
        }
        // A dedicated server, which loads none of the client-only library.
        register("server") {
            server()
        }
    }

    mods {
        register(modId) {
            sourceSet(sourceSets.main.get())
            sourceSet(playtest)
        }
    }
}

// The unit tests take the registry's JOML from the game, without starting it.
legacyForge.addModdingDependenciesTo(sourceSets.test.get())
legacyForge.addModdingDependenciesTo(playtest)

val generateModMetadata = tasks.register<ProcessResources>("generateModMetadata") {
    val properties = modMetadata + mapOf(
        "loader_version_range" to prop("loader_version_range"),
        "forge_version_range" to prop("forge_version_range"),
        "minecraft_version_range" to prop("minecraft_version_range"),
        "java_version" to prop("java_version"),
    )
    inputs.properties(properties)
    expand(properties)
    // The metadata, Forge's mixin config, for the client level's changes no Forge event gives, and the version
    // LuminelApi.version() reads.
    from(treeDir.resolve("src/main/templates")) {
        include("META-INF/mods.toml", "$modId.forge.mixins.json", "dev/luminel/api/version.txt", "pack.mcmeta")
    }
    into(layout.buildDirectory.dir("generated/sources/modMetadata"))
}

sourceSets.main {
    resources.srcDir(generateModMetadata)
}
legacyForge.ideSyncTask(generateModMetadata)

// Forge discovers the config in the manifest and uses its refmap in the reobfuscated player jar.
mixin {
    add(sourceSets.main.get(), "$modId.refmap.json")
    config("$modId.forge.mixins.json")
}
dependencies {
    annotationProcessor("org.spongepowered:mixin:${prop("mixin_version")}:processor")
}
tasks.jar {
    archiveClassifier = "dev"
    manifest.attributes("MixinConfigs" to "$modId.forge.mixins.json")
}
tasks.named<Jar>("reobfJar") {
    archiveClassifier = ""
    destinationDirectory = rootProject.layout.buildDirectory.dir("libs")
}
