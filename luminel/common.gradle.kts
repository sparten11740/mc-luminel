// What every node's build does alike; each loader's build script applies it.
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

// Both licenses, named so they can't clash with another jar's.
tasks.named<Jar>("jar") {
    from(rootProject.files("LICENSE-APACHE", "LICENSE-MIT")) { rename { "${it}_$modId" } }
}

dependencies {
    "testImplementation"(platform("org.junit:junit-bom:5.11.4"))
    "testImplementation"("org.junit.jupiter:junit-jupiter")
    "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    // The test kit, held to the registry it stands in for, on the node's own API and the game's JOML.
    "testImplementation"(project(":luminel-api-testkit")) {
        exclude(group = "dev.luminel", module = "luminel-api")
        exclude(group = "org.joml")
    }
}

extra["testSources"] = parent!!.projectDir.resolve("src/test/java")
apply(from = parent!!.projectDir.resolve("unit-tests.gradle.kts"))

// The shader-pack include's copies, which a unit test holds to the jar's.
val includeCopies = rootProject.files("docs/luminel.glsl", "testpacks/luminel-test/shaders/lib/luminel.glsl")
tasks.withType<Test>().configureEach {
    inputs.files(includeCopies).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("luminel.includeCopies", includeCopies.joinToString(File.pathSeparator) { it.absolutePath })
}

// Each loader builds only its own platform classes, plus any explicitly shared hooks.
val loaders = setOf("fabric", "neoforge", "forge")
val otherLoaders = (loaders - loader).map { "dev/luminel/platform/$it/" }
val treeDir = parent!!.projectDir
val sourceSets = the<SourceSetContainer>()
val sharedHooks = (findProperty("sharedHooks") as? Set<*>).orEmpty()
sourceSets.named("main") {
    java.exclude {
        val path = it.path
        !it.isDirectory && path !in sharedHooks && otherLoaders.any { prefix -> path.startsWith(prefix) }
    }
}
apply(from = treeDir.resolve("version-sources.gradle.kts"))

repositories {
    mavenCentral()
}

// The mixins only this node's version tree has (`tree_mixins`, comma-separated), as a mixin config lists them after
// the shared ones.
val treeMixins = (findProperty("tree_mixins")?.toString() ?: "").split(',').filter { it.isNotBlank() }
    .joinToString("") { ",\n    \"${it.trim()}\"" }

// The library's properties for every loader's metadata template.
extra["modMetadata"] = mapOf(
    "mod_id" to modId,
    "mod_name" to parent!!.property("mod_name").toString(),
    "mod_version" to modVersion,
    "mod_license" to rootProject.property("mod_license").toString(),
    "tree_mixins" to treeMixins,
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
