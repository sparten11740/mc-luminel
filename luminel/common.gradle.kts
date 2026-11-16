// What every node's build does alike: its identity, Java, licence files, unit tests, the loader halves it leaves out
// and its version tree. The loader's own build script applies this and keeps what only that loader needs.
val modId = parent!!.property("mod_id").toString()
val modVersion = parent!!.property("mod_version").toString()
val minecraft = property("minecraft_version").toString()
val loader = name.substringAfterLast('-')

version = "$modVersion+$minecraft-$loader"
group = parent!!.property("mod_group_id").toString()

the<BasePluginExtension>().archivesName = modId

the<JavaPluginExtension>().toolchain.languageVersion =
    JavaLanguageVersion.of(property("java_version").toString().toInt())

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

// Both licences, named so they can't clash with another jar's.
tasks.named<Jar>("jar") {
    from(rootProject.files("LICENSE-APACHE", "LICENSE-MIT")) { rename { "${it}_$modId" } }
}

dependencies {
    "testImplementation"(platform("org.junit:junit-bom:5.11.4"))
    "testImplementation"("org.junit.jupiter:junit-jupiter")
    "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    // The test kit, which a test holds to the registry it stands in for, on the node's own API and the game's JOML.
    "testImplementation"(project(":luminel-api-testkit")) {
        exclude(group = "dev.luminel", module = "luminel-api")
        exclude(group = "org.joml")
    }
}

extra["testSources"] = parent!!.projectDir.resolve("src/test/java")
apply(from = parent!!.projectDir.resolve("unit-tests.gradle.kts"))

// The shader-pack include's copies beside the jar's, as tools/include.mjs writes them, which a unit test holds to it.
val includeCopies = rootProject.files("docs/luminel.glsl", "testpacks/luminel-test/shaders/lib/luminel.glsl")
tasks.withType<Test>().configureEach {
    inputs.files(includeCopies).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("luminel.includeCopies", includeCopies.joinToString(File.pathSeparator) { it.absolutePath })
}

// The halves of dev/luminel/platform each loader's build takes: its own. The other loader's half (its entry point
// and event wiring) is left out of the node's build.
val loaders = setOf("fabric", "neoforge")
val otherLoaders = (loaders - loader).map { "dev/luminel/platform/$it/**" }
val treeDir = parent!!.projectDir
val sourceSets = the<SourceSetContainer>()
sourceSets.named("main") {
    java.exclude(otherLoaders)
}
// What only this node's range of Minecraft versions has: one tree per range.
apply(from = treeDir.resolve("version-sources.gradle.kts"))

repositories {
    mavenCentral()
}

// The library's own properties, which every loader's metadata template takes beside its loader's own.
extra["modMetadata"] = mapOf(
    "mod_id" to modId,
    "mod_name" to parent!!.property("mod_name").toString(),
    "mod_version" to modVersion,
    "mod_license" to rootProject.property("mod_license").toString(),
)

// mavenLocal() coordinates for other mods' dev environments: dev.luminel:luminel-<loader>:<version>+<minecraft>.
pluginManager.withPlugin("maven-publish") {
    configure<PublishingExtension> {
        publications {
            register<MavenPublication>("mod") {
                artifactId = "$modId-$loader"
                version = "$modVersion+$minecraft"
                from(components["java"])
            }
        }
    }
}
