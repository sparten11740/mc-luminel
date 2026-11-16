// Blockpilot in the dev client only, never in the jar: -Pluminel.blockpilot=<version> takes its release jar on a node
// whose gradle.properties marks `blockpilot=true`, -Pluminel.blockpilotJar=<path> a local build on the node its name
// ends with (blockpilot-<version>+<node>.jar). Applied after the loader's build sets extra["blockpilotConfiguration"].
val localJar = providers.gradleProperty("luminel.blockpilotJar").orNull?.let { file(it) }
    ?.takeIf { it.nameWithoutExtension.endsWith("+$name") }
val blockpilotVersion = providers.gradleProperty("luminel.blockpilot").orNull
    ?.takeIf { localJar == null && findProperty("blockpilot")?.toString() == "true" }
val minecraft = property("minecraft_version").toString()
val loader = name.substringAfterLast('-')

if (blockpilotVersion != null) {
    repositories {
        exclusiveContent {
            forRepository {
                ivy {
                    name = "Blockpilot releases"
                    url = uri("https://github.com/sparten11740/mc-blockpilot/releases/download")
                    patternLayout { artifact("v[revision]/[module]-[revision]+[classifier].[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("dev.blockpilot", "blockpilot") }
        }
    }
}

// A local jar is served from its own folder as a module.
if (localJar != null) {
    repositories {
        exclusiveContent {
            forRepository {
                flatDir {
                    name = "Local Blockpilot"
                    dirs(localJar.parentFile)
                }
            }
            filter { includeGroup("dev.blockpilot.local") }
        }
    }
}

val blockpilot = localJar?.let { "dev.blockpilot.local:${it.nameWithoutExtension}:local" }
    ?: blockpilotVersion?.let { "dev.blockpilot:blockpilot:$it:$minecraft-$loader@jar" }
if (blockpilot != null) {
    // Fabric up to 1.21.x remaps it to development names; NeoForge, and Fabric from 26.1, run it as it is.
    val configuration = extra["blockpilotConfiguration"].toString()
    if (configuration == "runtimeClasspath") {
        val blockpilotJar = configurations.create("blockpilotJar") { isTransitive = false }
        dependencies { blockpilotJar(blockpilot) }
        configurations.named("runtimeClasspath") { extendsFrom(blockpilotJar) }
        configurations.named("playtestRuntimeClasspath") { extendsFrom(blockpilotJar) }
    } else {
        dependencies { add(configuration, blockpilot) }
    }
}
