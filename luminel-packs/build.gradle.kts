// Luminel for Shader Packs: the optional jar that brings Luminel's lights into shader packs that do not draw them
// yet. On the player's machine it writes a patched copy of each pack it knows beside the original, for the player to
// pick in Iris's list (docs/shader-packs.md). It touches no class of Minecraft's (the patcher reads and writes files,
// and reaches Iris by reflection), and each loader's half only starts it, so one jar per loader serves every
// Minecraft version Luminel runs on. src/main is the shared code; src/neoforge and src/fabric are the loaders' halves,
// each compiled against only its own loader. The jars land in the root build/libs as
// luminel-packs-<version>+<loader>.jar, each with the shared code, its own half and its own metadata.
plugins {
    java
}

fun prop(name: String) = property(name).toString()

val modId = prop("mod_id")
val loaders = listOf("neoforge", "fabric")

group = prop("mod_group_id")
version = prop("mod_version")

java.toolchain.languageVersion = JavaLanguageVersion.of(prop("java_version").toInt())

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

repositories {
    mavenCentral()
    maven("https://maven.neoforged.net/releases/") {
        name = "NeoForged"
        content { includeGroupByRegex("net\\.neoforged.*") }
    }
    maven("https://maven.fabricmc.net/") {
        name = "Fabric"
        content { includeGroup("net.fabricmc") }
    }
}

// Each loader's half, compiled against the shared code and its own loader only.
val halves = loaders.associateWith { loader ->
    sourceSets.create(loader) {
        compileClasspath += sourceSets.main.get().output
    }
}

dependencies {
    // The game's log, which both loaders ship.
    compileOnly("org.slf4j:slf4j-api:${prop("slf4j_version")}")
    // The oldest NeoForge's mod loader, events and side marker the library's nodes run on, the same API on every
    // later one: the entry point, the paths, the mod list and the client's setup.
    "neoforgeCompileOnly"("net.neoforged.fancymodloader:loader:${prop("fml_version")}") { isTransitive = false }
    "neoforgeCompileOnly"("net.neoforged:bus:${prop("eventbus_version")}") { isTransitive = false }
    "neoforgeCompileOnly"("net.neoforged:mergetool:${prop("mergetool_version")}:api") { isTransitive = false }
    "fabricCompileOnly"("net.fabricmc:fabric-loader:${prop("fabric_loader_version")}") { isTransitive = false }
    testImplementation("org.slf4j:slf4j-api:${prop("slf4j_version")}")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Luminel's shader-pack include, carried as Luminel's own resources have it, so the copies take the include of the
// contract this jar was built with and no copy of it can drift.
tasks.processResources {
    from(rootProject.file("luminel/src/main/resources/assets/luminel/shaderpack/luminel.glsl")) {
        into("dev/luminel/packs")
    }
}

tasks.test {
    useJUnitPlatform()
    // Where tools/renderers.mjs keeps the shader packs it has downloaded, whose real releases the shipped patches are
    // tried on when they are there; under -Pluminel.packs.fetched, which CI passes after fetching them, they must be.
    val renderers = rootProject.layout.buildDirectory.dir("renderers").get().asFile
    inputs.files(fileTree(renderers) { include("*/*.zip") }).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("luminel.packs.renderers", renderers.path)
    systemProperty("luminel.packs.fetched", providers.gradleProperty("luminel.packs.fetched").isPresent)
}

// The jar there would hold only the shared code; each loader's jar holds it instead.
tasks.jar {
    enabled = false
}

loaders.forEach { loader ->
    val metadata = tasks.register<Copy>("${loader}Metadata") {
        val properties = mapOf(
            "mod_id" to modId,
            "mod_name" to prop("mod_name"),
            "mod_version" to prop("mod_version"),
            "mod_license" to rootProject.property("mod_license").toString(),
            "minecraft_version_range" to prop("minecraft_version_range_$loader"),
            "neo_version_range" to prop("neo_version_range"),
            "fabric_loader_version" to prop("fabric_loader_version"),
            "java_version" to prop("java_version"),
        )
        inputs.properties(properties)
        from("src/main/templates") {
            include(if (loader == "neoforge") "META-INF/neoforge.mods.toml" else "fabric.mod.json")
        }
        expand(properties)
        into(layout.buildDirectory.dir("metadata/$loader"))
    }
    val jar = tasks.register<Jar>("${loader}Jar") {
        group = "build"
        description = "The jar for $loader."
        archiveBaseName = project.name
        archiveVersion = "${project.version}+$loader"
        destinationDirectory = rootProject.layout.buildDirectory.dir("libs")
        from(sourceSets.main.get().output, halves.getValue(loader).output, metadata)
        from(rootProject.files("LICENSE-APACHE", "LICENSE-MIT")) { rename { "${it}_$modId" } }
    }
    tasks.assemble {
        dependsOn(jar)
    }
}
