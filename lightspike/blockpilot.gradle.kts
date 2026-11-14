// Blockpilot in development runs, for screenshots and in-game checks: ./gradlew runClient
// -Plightspike.blockpilot=<version> puts Blockpilot's release jar for this node, from its GitHub releases, on the
// client's runtime classpath only, never in the mod's jar or its metadata. Blockpilot releases jars for every node
// since 1.3.0, each node marked `blockpilot=true` in its versions file; a node without the mark leaves it out.
// -Plightspike.blockpilotJar=<path> takes a Blockpilot jar built locally instead, to try one not yet released, on the
// one node its name ends with (blockpilot-<version>+<node>.jar). Applied by the node's build, after it sets
// extra["blockpilotNode"] and extra["blockpilotReleased"].
val node = extra["blockpilotNode"].toString()
val released = extra["blockpilotReleased"] == true
val localJar = providers.gradleProperty("lightspike.blockpilotJar").orNull?.let { file(it) }
    ?.takeIf { it.nameWithoutExtension.endsWith("+$node") }
val blockpilotVersion = providers.gradleProperty("lightspike.blockpilot").orNull
    ?.takeIf { localJar == null && released }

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
            filter { includeGroup("dev.blockpilot") }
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
    ?: blockpilotVersion?.let { "dev.blockpilot:blockpilot:$it:$node@jar" }
if (blockpilot != null) {
    val blockpilotJar = configurations.create("blockpilotJar") { isTransitive = false }
    dependencies { blockpilotJar(blockpilot) }
    configurations.named("runtimeClasspath") { extendsFrom(blockpilotJar) }
}
