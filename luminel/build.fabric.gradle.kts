// Builds one Fabric node (versions/<minecraft>-fabric).
plugins {
    `java-library`
    `maven-publish`
    // Fabric Loom, remapping up to 1.21.x, plain for the unobfuscated 26.x.
    id("dev.kikugie.loom-back-compat")
}

// This node's own properties; Gradle 10 no longer looks them up through parent projects.
fun prop(name: String) = property(name).toString()

val minecraft = prop("minecraft_version")
val treeDir = parent!!.projectDir

apply(from = treeDir.resolve("common.gradle.kts"))
@Suppress("UNCHECKED_CAST")
val modMetadata = extra["modMetadata"] as Map<String, String>
val modId = modMetadata.getValue("mod_id")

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
    maven("https://maven.terraformersmc.com/releases") {
        content { includeGroup("com.terraformersmc") }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$minecraft")
    // Releases before 26.1 are mapped to Mojang's names, with Parchment's parameter names.
    if (!project.loomx.isUnobfuscated) {
        mappings(loom.layered {
            officialMojangMappings()
            val parchment = "${prop("parchment_minecraft_version")}:${prop("parchment_mappings_version")}"
            parchment("org.parchmentmc.data:parchment-$parchment@zip")
        })
    }
    modImplementation("net.fabricmc:fabric-loader:${prop("fabric_loader_version")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${prop("fabric_api_version")}")
    // Mod Menu, for its settings button: compiled against alone, so players may go without it.
    modCompileOnly("com.terraformersmc:modmenu:${prop("modmenu_version")}") { isTransitive = false }
    // @Nullable, which NeoForge brings along and Fabric does not.
    compileOnly("com.google.code.findbugs:jsr305:3.0.2")
}

// The play tests' commands, and Blockpilot in the client run when asked for.
apply(from = treeDir.resolve("playtest.gradle.kts"))
val playtest = sourceSets["playtest"]
extra["blockpilotConfiguration"] = if (loomx.isUnobfuscated) "localRuntime" else "modLocalRuntime"
apply(from = treeDir.resolve("blockpilot.gradle.kts"))

loom {
    // The library and the play tests' commands are one mod in development runs.
    mods {
        register(modId) {
            sourceSet(sourceSets.main.get())
            sourceSet(playtest)
        }
    }
    runs {
        named("client") {
            runDirectory = layout.projectDirectory.dir("run")
            source(playtest)
        }
        // A dedicated server, which loads none of the client-only library.
        named("server") {
            runDirectory = layout.projectDirectory.dir("run-server")
        }
    }
}

val generateModMetadata = tasks.register<ProcessResources>("generateModMetadata") {
    val properties = modMetadata + mapOf(
        "fabric_loader_min_version" to prop("fabric_loader_min_version"),
        "fabric_api_version" to (findProperty("fabric_api_min_version")?.toString()
            ?: prop("fabric_api_version").substringBefore('+')),
        "minecraft_version_range" to prop("minecraft_version_range"),
        "java_version" to prop("java_version"),
    )
    inputs.properties(properties)
    expand(properties)
    // The metadata, Fabric's mixin config, for what reaches no Fabric event, and the version LuminelApi.version()
    // reads.
    from(treeDir.resolve("src/main/templates")) {
        include("fabric.mod.json", "$modId.fabric.mixins.json", "dev/luminel/api/version.txt")
    }
    into(layout.buildDirectory.dir("generated/sources/modMetadata"))
}

sourceSets.main {
    resources.srcDir(generateModMetadata)
}
