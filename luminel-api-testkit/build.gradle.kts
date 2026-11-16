import java.util.Properties

// The test kit for mods: TestLuminel, which a mod's unit test starts the API with in Luminel's place, so that the mod's
// Luminel code runs without the game. It compiles for Java 17 against the API alone and names no test framework, as
// dev.luminel:luminel-api-testkit at the library's version; `./gradlew :luminel-api-testkit:publishToMavenLocal` puts
// it in the local Maven repository beside the API. It is not the API, so the API's dump does not hold it.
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
    // The API's matrices are JOML's, which the game brings in a mod but a test without the game needs too.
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

// Both licences in every jar published, the classes', the sources' and the javadoc's.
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
