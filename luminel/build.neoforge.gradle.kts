// Builds one NeoForge node of the Stonecutter tree (versions/<minecraft>-neoforge); see stonecutter.gradle.kts.
plugins {
    `java-library`
    `maven-publish`
    id("net.neoforged.moddev")
}

// This build's own properties (Minecraft and loader versions); the tree's and the repository's are read in
// common.gradle.kts. Gradle 10 drops looking them up through parent projects implicitly.
fun prop(name: String) = property(name).toString()

val modId = parent!!.property("mod_id").toString()
val treeDir = parent!!.projectDir

apply(from = treeDir.resolve("common.gradle.kts"))
// The library's own metadata properties, which common.gradle.kts reads.
@Suppress("UNCHECKED_CAST")
val modMetadata = extra["modMetadata"] as Map<String, String>

// Veil, compiled against where the node's Minecraft has it, never bundled.
extra["veilConfiguration"] = "compileOnly"
apply(from = treeDir.resolve("veil.gradle.kts"))

// Every jar lands in the root build/libs.
tasks.jar {
    destinationDirectory = rootProject.layout.buildDirectory.dir("libs")
}

// The play tests' commands (src/playtest), never in the jar, which the client runs as part of the mod; and Blockpilot
// in the client run, for screenshots and in-game checks, when asked for with -Pluminel.blockpilot=<version>.
apply(from = treeDir.resolve("playtest.gradle.kts"))
val playtest = sourceSets["playtest"]
extra["blockpilotConfiguration"] = "runtimeClasspath"
apply(from = treeDir.resolve("blockpilot.gradle.kts"))

neoForge {
    version = prop("neo_version")

    // Parameter names for the obfuscated releases up to 1.21.x; from 26.1 on the game ships with its own.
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
        // A dedicated server with the library installed, which loads none of it: Luminel is client-only.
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
// The play tests' commands, and the client run started from them, take the game as the library does.
neoForge.addModdingDependenciesTo(playtest)

val generateModMetadata = tasks.register<ProcessResources>("generateModMetadata") {
    val properties = modMetadata + mapOf(
        "loader_version_range" to prop("loader_version_range"),
        "neo_version" to prop("neo_version"),
        "minecraft_version_range" to prop("minecraft_version_range"),
        "java_version" to prop("java_version"),
    )
    inputs.properties(properties)
    expand(properties)
    // The metadata, and the mixin config of NeoForge's half, which the metadata names: the client level's block and
    // light changes reach no NeoForge event.
    from(treeDir.resolve("src/main/templates")) {
        include("META-INF/neoforge.mods.toml", "$modId.neoforge.mixins.json")
    }
    into(layout.buildDirectory.dir("generated/sources/modMetadata"))
}

sourceSets.main {
    resources.srcDir(generateModMetadata)
}
neoForge.ideSyncTask(generateModMetadata)
