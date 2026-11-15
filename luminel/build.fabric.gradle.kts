// Builds one Fabric node of the Stonecutter tree (versions/<minecraft>-fabric); see stonecutter.gradle.kts.
plugins {
    `java-library`
    `maven-publish`
    // Applies Fabric Loom: the remapping variant up to 1.21.x, the plain one for the unobfuscated 26.x releases.
    id("dev.kikugie.loom-back-compat")
}

// This build's own properties (Minecraft and loader versions); the tree's and the repository's are read in
// common.gradle.kts. Gradle 10 drops looking them up through parent projects implicitly.
fun prop(name: String) = property(name).toString()

val minecraft = prop("minecraft_version")
val treeDir = parent!!.projectDir

apply(from = treeDir.resolve("common.gradle.kts"))
// The library's own metadata properties, which common.gradle.kts reads.
@Suppress("UNCHECKED_CAST")
val modMetadata = extra["modMetadata"] as Map<String, String>

// Veil, compiled against where the node's Minecraft has it, never bundled.
extra["veilConfiguration"] = "modCompileOnly"
apply(from = treeDir.resolve("veil.gradle.kts"))

// Every jar lands in the root build/libs.
loomx.modJar {
    destinationDirectory = rootProject.layout.buildDirectory.dir("libs")
}

repositories {
    maven("https://maven.parchmentmc.org") {
        content { includeGroup("org.parchmentmc.data") }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$minecraft")
    // Releases from 26.1 on ship with Mojang's names; older ones are mapped to them, with Parchment's parameter names.
    if (!project.loomx.isUnobfuscated) {
        mappings(loom.layered {
            officialMojangMappings()
            val parchment = "${prop("parchment_minecraft_version")}:${prop("parchment_mappings_version")}"
            parchment("org.parchmentmc.data:parchment-$parchment@zip")
        })
    }
    modImplementation("net.fabricmc:fabric-loader:${prop("fabric_loader_version")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${prop("fabric_api_version")}")
    // @Nullable, which NeoForge brings along and Fabric does not.
    compileOnly("com.google.code.findbugs:jsr305:3.0.2")
}

// The play tests' commands (src/playtest), never in the jar, which the client runs as part of the mod; and Blockpilot
// in the client run, for screenshots and in-game checks, when asked for with -Pluminel.blockpilot=<version>.
apply(from = treeDir.resolve("playtest.gradle.kts"))
val playtest = sourceSets["playtest"]
extra["blockpilotConfiguration"] = if (loomx.isUnobfuscated) "localRuntime" else "modLocalRuntime"
apply(from = treeDir.resolve("blockpilot.gradle.kts"))

loom {
    // The library and the play tests' commands are one mod in development runs, as fabric.mod.json is the library's.
    mods {
        register(modMetadata.getValue("mod_id")) {
            sourceSet(sourceSets.main.get())
            sourceSet(playtest)
        }
    }
    runs {
        named("client") {
            runDirectory = layout.projectDirectory.dir("run")
            source(playtest)
        }
        // A dedicated server with the library installed, which loads none of it: Luminel is client-only.
        named("server") {
            runDirectory = layout.projectDirectory.dir("run-server")
        }
    }
}

// The version tree's mixin config, where its render wiring needs one (src/<tree>/templates/luminel.mixins.json):
// Fabric's events do not hand over everything NeoForge's do. fabric.mod.json names it only where the tree has it.
val mixinConfig = "${modMetadata.getValue("mod_id")}.mixins.json"
val treeTemplates = treeDir.resolve("src/${prop("version_sources")}/templates")
val mixins = if (treeTemplates.resolve(mixinConfig).exists()) "\"$mixinConfig\"" else ""

val generateModMetadata = tasks.register<ProcessResources>("generateModMetadata") {
    val properties = modMetadata + mapOf(
        "fabric_loader_min_version" to prop("fabric_loader_min_version"),
        "fabric_api_version" to prop("fabric_api_version").substringBefore('+'),
        "minecraft_version_range" to prop("minecraft_version_range"),
        "java_version" to prop("java_version"),
        "mixins" to mixins,
    )
    inputs.properties(properties)
    expand(properties)
    from(treeDir.resolve("src/main/templates")) {
        include("fabric.mod.json")
    }
    from(treeTemplates) {
        include(mixinConfig)
    }
    into(layout.buildDirectory.dir("generated/sources/modMetadata"))
}

sourceSets.main {
    resources.srcDir(generateModMetadata)
}
