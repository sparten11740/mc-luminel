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
}

tasks.named<Test>("test") {
    useJUnitPlatform()
    // The API starts once in a game, and its tests start it, so each test class runs in a JVM of its own.
    forkEvery = 1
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
