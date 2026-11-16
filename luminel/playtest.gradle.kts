// The play tests' commands (src/playtest): Luminel's own commands for Blockpilot, luminel:status, luminel:light and the
// rest, which tools/playtest.mjs places lights and reads the backend with. They are a source set of their own, never in
// the library's jar, compiled against Blockpilot's API from the GitHub release it is attached to (both pinned in
// luminel/gradle.properties); each loader's build runs its client with them as part of the mod, and compat/PlayTests
// hands them the client when Blockpilot is loaded. Every build compiles them, so a change to the library they no longer
// fit fails it. Applied by every loader's build before blockpilot.gradle.kts, which puts Blockpilot itself in the
// client run when asked for.
val blockpilotRelease = parent!!.property("blockpilot_release").toString()
val blockpilotApi = parent!!.property("blockpilot_api").toString()

repositories {
    exclusiveContent {
        forRepository {
            ivy {
                name = "Blockpilot API"
                url = uri("https://github.com/sparten11740/mc-blockpilot/releases/download")
                patternLayout { artifact("v$blockpilotRelease/[module]-[revision].[ext]") }
                metadataSources { artifact() }
            }
        }
        filter { includeModule("dev.blockpilot", "blockpilot-api") }
    }
}

val sourceSets = the<SourceSetContainer>()
val main = sourceSets["main"]
val playtest = sourceSets.create("playtest") {
    compileClasspath += main.output + main.compileClasspath
    runtimeClasspath += main.output + main.runtimeClasspath
}
dependencies {
    add(playtest.compileOnlyConfigurationName, "dev.blockpilot:blockpilot-api:$blockpilotApi")
}
tasks.named("check") {
    dependsOn(playtest.classesTaskName)
}
