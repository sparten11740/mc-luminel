// Luminel for Shader Packs: the optional jar writing patched copies of the shader packs it knows on the player's
// machine. It touches no class of Minecraft's, so one jar per loader (luminel-packs-<version>+<loader>.jar) serves
// every Minecraft version: src/main shared, src/neoforge and src/fabric each against only its own loader, and src/held
// the patches held from players, which only the dev jars carry.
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

// The patches held from players (PackPatch.HELD): only the tests and each loader's dev jar carry them.
val held = sourceSets.create("held")
sourceSets.test {
    runtimeClasspath += held.output
}

dependencies {
    // The game's log, which both loaders ship.
    compileOnly("org.slf4j:slf4j-api:${prop("slf4j_version")}")
    // The oldest NeoForge loader, event bus and side marker the library runs on, the same API on every later one.
    "neoforgeCompileOnly"("net.neoforged.fancymodloader:loader:${prop("fml_version")}") { isTransitive = false }
    "neoforgeCompileOnly"("net.neoforged:bus:${prop("eventbus_version")}") { isTransitive = false }
    "neoforgeCompileOnly"("net.neoforged:mergetool:${prop("mergetool_version")}:api") { isTransitive = false }
    "fabricCompileOnly"("net.fabricmc:fabric-loader:${prop("fabric_loader_version")}") { isTransitive = false }
    testImplementation("org.slf4j:slf4j-api:${prop("slf4j_version")}")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Luminel's own shader-pack include, so no copy of it can drift.
tasks.processResources {
    from(rootProject.file("luminel/src/main/resources/assets/luminel/shaderpack/luminel.glsl")) {
        into("dev/luminel/packs")
    }
}

tasks.test {
    useJUnitPlatform()
    // The shipped patches are tried on the packs tools/renderers.mjs downloaded, when there; under
    // -Pluminel.packs.fetched, which CI passes, they must be.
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
    // What both of the loader's jars hold.
    val contents = copySpec {
        from(sourceSets.main.get().output, halves.getValue(loader).output, metadata)
        from(rootProject.files("LICENSE-APACHE", "LICENSE-MIT")) { rename { "${it}_$modId" } }
    }
    val jar = tasks.register<Jar>("${loader}Jar") {
        group = "build"
        description = "The jar for $loader."
        archiveBaseName = project.name
        archiveVersion = "${project.version}+$loader"
        destinationDirectory = rootProject.layout.buildDirectory.dir("libs")
        with(contents)
    }
    // The same with the held patches, for Luminel's own play tests alone: outside build/libs, and named so that no
    // pattern for the release jars (luminel-packs-*.jar) takes it.
    val devJar = tasks.register<Jar>("${loader}DevJar") {
        group = "build"
        description = "The jar for $loader with the held patches, for Luminel's own play tests alone."
        archiveFileName = "dev-held-${project.name}-${project.version}+$loader.jar"
        destinationDirectory = rootProject.layout.buildDirectory.dir("devlibs")
        with(contents)
        from(held.output)
    }
    tasks.assemble {
        dependsOn(jar, devJar)
    }
}
