import java.util.Properties

// The test kit: TestLuminel, which a mod's unit test starts the API with in Luminel's place, so its Luminel code runs
// without the game. Java 17, against the API alone, naming no test framework.
plugins {
    `java-library`
    `maven-publish`
    id("com.vanniktech.maven.publish.base")
}

val treeProperties = Properties().apply { rootProject.file("luminel/gradle.properties").reader().use { load(it) } }
val kitId = "${treeProperties.getProperty("mod_id")}-api-testkit"

group = treeProperties.getProperty("mod_group_id")
version = treeProperties.getProperty("mod_version")

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
    withSourcesJar()
    withJavadocJar()
}

repositories {
    mavenCentral()
}

dependencies {
    api(project(":luminel-api"))
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 17
}

tasks.javadoc {
    val javadoc = options as StandardJavadocDocletOptions
    javadoc.encoding = "UTF-8"
    javadoc.addStringOption("-release", "17")
    javadoc.addBooleanOption("Xdoclint:all,-missing", true)
    javadoc.windowTitle = "Luminel API test kit $version"
}

// The kit's own compatibility gate, as the API's: api/luminel-api-testkit.api holds its public signatures.
extra["dumpedPackage"] = "dev/luminel/testkit"
apply(from = rootProject.file("luminel-api/api-dump.gradle.kts"))

// The kit's tests share one JVM, as a mod's tests do with the kit.
tasks.test {
    useJUnitPlatform()
}

// Both licences in every jar published.
tasks.withType<Jar>().configureEach {
    from(rootProject.files("LICENSE-APACHE", "LICENSE-MIT")) { rename { "${it}_$kitId" } }
}

publishing {
    publications {
        register<MavenPublication>("testkit") {
            artifactId = kitId
            from(components["java"])
        }
    }
}

// Uploaded to Maven Central's portal by publishToMavenCentral, where the deployment waits for the owner to publish it
// (docs/releasing.md); publishing.gradle.kts adds the POM and the signing.
mavenPublishing {
    publishToMavenCentral(automaticRelease = false)
}
extra["pomName"] = "Luminel API test kit"
extra["pomDescription"] =
    "Coloured light for Minecraft mods: TestLuminel starts Luminel's API in a mod's unit tests, without the game."
apply(from = rootProject.file("luminel-api/publishing.gradle.kts"))
