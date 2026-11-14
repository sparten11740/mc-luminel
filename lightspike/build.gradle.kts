// Builds the one node of the spike, Minecraft 1.21.11 on NeoForge, from this tree: src/main (the code the same on every
// version) and src/<version_sources> (what only this version needs: the renderer and the loader's wiring). The node's
// versions are in versions/<node>/gradle.properties, where a Stonecutter build would read them from too.
import java.util.Properties

plugins {
    `java-library`
    id("net.neoforged.moddev")
}

val node = "1.21.11-neoforge"
val loader = node.substringAfterLast('-')
val nodeProperties = Properties().apply {
    file("versions/$node/gradle.properties").inputStream().use(::load)
}

/** A property of this node, from its versions file. */
fun prop(name: String): String =
    nodeProperties.getProperty(name) ?: error("versions/$node/gradle.properties has no $name")

val modId = property("mod_id").toString()
val modVersion = property("mod_version").toString()
val minecraft = prop("minecraft_version")

version = "$modVersion+$minecraft-$loader"
group = property("mod_group_id").toString()
base.archivesName = modId

java.toolchain.languageVersion = JavaLanguageVersion.of(prop("java_version").toInt())

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

// Every jar lands in the root build/libs.
tasks.jar {
    destinationDirectory = rootProject.layout.buildDirectory.dir("libs")
}

// The version tree compiles as part of main: the two depend on each other.
val versionTree = prop("version_sources")
sourceSets.main {
    java.srcDir("src/$versionTree/java")
    resources.srcDir("src/$versionTree/resources")
}

// Blockpilot in the client run, for screenshots and in-game checks, when asked for with
// -Plightspike.blockpilot=<version>.
extra["blockpilotNode"] = node
extra["blockpilotReleased"] = prop("blockpilot") == "true"
apply(from = "blockpilot.gradle.kts")

repositories {
    mavenCentral()
}

neoForge {
    version = prop("neo_version")

    parchment {
        minecraftVersion = prop("parchment_minecraft_version")
        mappingsVersion = prop("parchment_mappings_version")
    }

    runs {
        register("client") {
            client()
        }
    }

    mods {
        register(modId) {
            sourceSet(sourceSets.main.get())
        }
    }
}

val generateModMetadata = tasks.register<ProcessResources>("generateModMetadata") {
    val properties = mapOf(
        "mod_id" to modId,
        "mod_name" to project.property("mod_name").toString(),
        "mod_version" to modVersion,
        "loader_version_range" to prop("loader_version_range"),
        "neo_version" to prop("neo_version"),
        "minecraft_version_range" to prop("minecraft_version_range"),
    )
    inputs.properties(properties)
    expand(properties)
    from("src/main/templates") {
        include("META-INF/neoforge.mods.toml")
    }
    into(layout.buildDirectory.dir("generated/sources/modMetadata"))
}

sourceSets.main {
    resources.srcDir(generateModMetadata)
}
neoForge.ideSyncTask(generateModMetadata)
