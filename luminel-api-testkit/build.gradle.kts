import java.util.Properties

// The test kit: TestLuminel, which a mod's unit test starts the API with in Luminel's place, so its Luminel code runs
// without the game. Java 17, against the API alone, naming no test framework; the API's dump does not hold it.
plugins {
    `java-library`
    `maven-publish`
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
    // The game brings JOML in a mod, but a test without the game needs it too.
    api("org.joml:joml:1.10.5")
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
