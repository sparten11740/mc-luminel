import java.util.Properties

// The public API alone, dev.luminel.api from the library's sources, for mods to compile against and never bundle. It
// names nothing of Minecraft's or a loader's, so one jar serves every node; it compiles for Java 17 so older nodes
// can take it later.
plugins {
    `java-library`
    `maven-publish`
    id("com.vanniktech.maven.publish.base")
}

val treeDir = rootProject.file("luminel")
// The library's id, version and group.
val treeProperties = Properties().apply { treeDir.resolve("gradle.properties").reader().use { load(it) } }
val apiId = "${treeProperties.getProperty("mod_id")}-api"

group = treeProperties.getProperty("mod_group_id")
version = treeProperties.getProperty("mod_version")

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
    // For a mod's IDE.
    withSourcesJar()
    withJavadocJar()
}

// The version LuminelApi.version() reads, from the template the mod's jars take theirs from.
val apiVersionFile = tasks.register<ProcessResources>("apiVersionFile") {
    val properties = mapOf("mod_version" to version.toString())
    inputs.properties(properties)
    expand(properties)
    from(treeDir.resolve("src/main/templates")) {
        include("dev/luminel/api/version.txt")
    }
    into(layout.buildDirectory.dir("generated/apiVersion"))
}

sourceSets.main {
    java.setSrcDirs(listOf(treeDir.resolve("src/main/java")))
    java.include("dev/luminel/api/**")
    resources.setSrcDirs(listOf(apiVersionFile))
}

repositories {
    mavenCentral()
}

dependencies {
    // PoseSource hands over a JOML matrix. The game ships JOML; the POM names it too, for a test without the game.
    api("org.joml:joml:1.10.5")
    // The test kit without the API's jar it brings, so the API is tested from its own classes.
    testImplementation(project(":luminel-api-testkit")) { exclude(group = "dev.luminel", module = "luminel-api") }
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

extra["testSources"] = file("src/test/java")
apply(from = treeDir.resolve("unit-tests.gradle.kts"))

tasks.withType<Test>().configureEach {
    // The library's version, which LuminelApi.atLeast's own must match.
    systemProperty("luminel.version", version.toString())
    // The README's and guide's Java examples are held verbatim in dev.luminel.examples, read as text too, so their
    // sources are inputs beside their classes.
    val readme = rootProject.file("README.md")
    val guide = rootProject.file("docs/guide.md")
    val examples = file("src/test/java/dev/luminel/examples")
    inputs.files(readme, guide).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(examples).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("luminel.readme", readme.absolutePath)
    systemProperty("luminel.guide", guide.absolutePath)
    systemProperty("luminel.examples", examples.absolutePath)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 17
}

// The API's javadoc is prose without @param and @return tags, so doclint skips that check; bad links still fail.
tasks.javadoc {
    val javadoc = options as StandardJavadocDocletOptions
    javadoc.encoding = "UTF-8"
    javadoc.addStringOption("-release", "17")
    javadoc.addBooleanOption("Xdoclint:all,-missing", true)
    javadoc.windowTitle = "Luminel API $version"
}

// The API is the same on every node, so no Minecraft, loader or Stonecutter names.
val checkApiSources = tasks.register("checkApiSources") {
    group = "verification"
    description = "Refuses Minecraft, loader and Stonecutter names in the API's sources."
    val forbidden = listOf("net.minecraft", "com.mojang", "net.neoforged", "net.minecraftforge", "net.fabricmc",
        "org.quiltmc", "//?", "/*?")
    inputs.files(sourceSets.main.get().java)
    doLast {
        val found = inputs.files.files.sorted().flatMap { file ->
            file.readLines().withIndex().filter { line -> forbidden.any { it in line.value } }
                .map { "${file.name}:${it.index + 1}: ${it.value.trim()}" }
        }
        if (found.isNotEmpty()) {
            throw GradleException("The API must hold nothing of Minecraft's, a loader's or Stonecutter's:\n  "
                + found.joinToString("\n  "))
        }
    }
}

// The API's compatibility gate: api/luminel-api.api holds its public and protected signatures.
extra["dumpedPackage"] = "dev/luminel/api"
apply(from = "api-dump.gradle.kts")

tasks.named("check") {
    dependsOn(checkApiSources)
}

// Both licenses in every jar published.
tasks.withType<Jar>().configureEach {
    from(rootProject.files("LICENSE-APACHE", "LICENSE-MIT")) { rename { "${it}_$apiId" } }
}

publishing {
    publications {
        register<MavenPublication>("api") {
            artifactId = apiId
            from(components["java"])
        }
    }
}

// Uploaded to Maven Central's portal by publishToMavenCentral, where the deployment waits for the owner to publish it
// (docs/releasing.md); publishing.gradle.kts adds the POM and the signing.
mavenPublishing {
    publishToMavenCentral(automaticRelease = false)
}
extra["pomName"] = "Luminel API"
extra["pomDescription"] =
    "Colored light for Minecraft mods: the client API a mod places point, strip and spot lights through."
apply(from = "publishing.gradle.kts")
