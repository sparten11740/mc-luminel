// The play tests' commands for Blockpilot (src/playtest): a source set never in the jar, compiled against Blockpilot's
// API from its GitHub release and run in the dev client as part of the mod. Every build compiles them, so a library
// change they no longer fit fails it.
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

// The game can ignore the preference in options.txt. Request the graphics API on the test client's command line.
val requestedApis = listOf("vulkan", "opengl").filter { providers.gradleProperty("luminel.$it").isPresent }
require(requestedApis.size <= 1) { "Choose one graphics API for the test client" }
requestedApis.singleOrNull()?.let { api ->
    tasks.withType<JavaExec>().matching { it.name == "runClient" }.configureEach {
        // Append after the loader's own arguments. NeoForge takes its main class from the first one.
        argumentProviders.add(CommandLineArgumentProvider { listOf("--graphicsBackend", api) })
    }
}
