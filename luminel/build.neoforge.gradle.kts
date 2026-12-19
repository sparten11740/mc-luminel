// Builds one NeoForge node (versions/<minecraft>-neoforge).
plugins {
    `java-library`
    `maven-publish`
    id("net.neoforged.moddev")
}

// This node's own properties; Gradle 10 no longer looks them up through parent projects.
fun prop(name: String) = property(name).toString()

val modId = parent!!.property("mod_id").toString()
val treeDir = parent!!.projectDir

apply(from = treeDir.resolve("common.gradle.kts"))
@Suppress("UNCHECKED_CAST")
val modMetadata = extra["modMetadata"] as Map<String, String>

// Veil, compiled against where the node's Minecraft has it, never bundled.
extra["veilConfiguration"] = "compileOnly"
apply(from = treeDir.resolve("veil.gradle.kts"))

// Every jar lands in the root build/libs.
tasks.jar {
    destinationDirectory = rootProject.layout.buildDirectory.dir("libs")
}

// The play tests' commands, and Blockpilot in the client run when asked for.
apply(from = treeDir.resolve("playtest.gradle.kts"))
val playtest = sourceSets["playtest"]
extra["blockpilotConfiguration"] = "runtimeClasspath"
apply(from = treeDir.resolve("blockpilot.gradle.kts"))

neoForge {
    version = prop("neo_version")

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
neoForge.addModdingDependenciesTo(sourceSets.test.get())
neoForge.addModdingDependenciesTo(playtest)

val generateModMetadata = tasks.register<ProcessResources>("generateModMetadata") {
    val properties = modMetadata + mapOf(
        "loader_version_range" to prop("loader_version_range"),
        "neo_version" to (findProperty("neo_min_version")?.toString() ?: prop("neo_version")),
        "minecraft_version_range" to prop("minecraft_version_range"),
        "java_version" to prop("java_version"),
    )
    inputs.properties(properties)
    expand(properties)
    // The metadata, NeoForge's mixin config, for the client level's changes no NeoForge event gives, and the version
    // LuminelApi.version() reads.
    from(treeDir.resolve("src/main/templates")) {
        include("META-INF/neoforge.mods.toml", "$modId.neoforge.mixins.json", "dev/luminel/api/version.txt")
    }
    into(layout.buildDirectory.dir("generated/sources/modMetadata"))
}

sourceSets.main {
    resources.srcDir(generateModMetadata)
}
neoForge.ideSyncTask(generateModMetadata)
