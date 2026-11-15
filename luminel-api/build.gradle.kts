import java.util.Properties

// The public API alone, for other mods to compile against: dev.luminel.api from the library's own sources, as
// dev.luminel:luminel-api at the library's version. It holds no type of Minecraft's or of any loader's, so this one
// jar serves every Minecraft version and loader, and it compiles for Java 17 so that older nodes can take it later.
// Mods compile against it and never bundle it: the library's jars carry the same classes, which tools/audit.mjs
// compares. `./gradlew :luminel-api:publishToMavenLocal` puts it in the local Maven repository.
plugins {
    `java-library`
    `maven-publish`
}

val treeDir = rootProject.file("luminel")
// The library's id, version and group, from the tree's own properties, which this project shares.
val treeProperties = Properties().apply { treeDir.resolve("gradle.properties").reader().use { load(it) } }
val apiId = "${treeProperties.getProperty("mod_id")}-api"

group = treeProperties.getProperty("mod_group_id")
version = treeProperties.getProperty("mod_version")

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
    withSourcesJar()
}

sourceSets.main {
    java.setSrcDirs(listOf(treeDir.resolve("src/main/java")))
    java.include("dev/luminel/api/**")
}

repositories {
    mavenCentral()
}

dependencies {
    // PoseSource hands over a JOML matrix. Every Minecraft version Luminel serves ships JOML, 1.21.1 the oldest of
    // them, so mods have it already and the API takes it from the game.
    compileOnly("org.joml:joml:1.10.5")
    testImplementation("org.joml:joml:1.10.5")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    // The API starts once in a game, and its tests start it, so each test class runs in a JVM of its own.
    forkEvery = 1
    // The library's version, which the version LuminelApi.atLeast answers by must match.
    systemProperty("luminel.version", version.toString())
    // The README, whose Java examples the tests find held verbatim in src/test's dev.luminel.examples.
    val readme = rootProject.file("README.md")
    inputs.file(readme)
    systemProperty("luminel.readme", readme.absolutePath)
    systemProperty("luminel.examples", file("src/test/java/dev/luminel/examples").absolutePath)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 17
}

// The API is the same on every node, so its sources name nothing of Minecraft's or of a loader's, and hold no
// Stonecutter condition, which would make them differ between nodes.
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

tasks.named("check") {
    dependsOn(checkApiSources)
}

tasks.jar {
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
