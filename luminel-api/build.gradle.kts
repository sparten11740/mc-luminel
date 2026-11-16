import java.io.ByteArrayOutputStream
import java.util.Properties
import javax.inject.Inject

// The public API alone, dev.luminel.api from the library's sources, for mods to compile against and never bundle. It
// names nothing of Minecraft's or a loader's, so one jar serves every node; it compiles for Java 17 so older nodes
// can take it later.
plugins {
    `java-library`
    `maven-publish`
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

sourceSets.main {
    java.setSrcDirs(listOf(treeDir.resolve("src/main/java")))
    java.include("dev/luminel/api/**")
}

repositories {
    mavenCentral()
}

dependencies {
    // PoseSource hands over a JOML matrix; every Minecraft version Luminel serves ships JOML, so the API takes it.
    compileOnly("org.joml:joml:1.10.5")
    testImplementation("org.joml:joml:1.10.5")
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

// The API's compatibility gate: api/luminel-api.api holds its public and protected signatures as javap reads them,
// sorted, so no change to the API goes unseen. The dump names its version, and both tasks refuse signatures changed
// from HEAD's dump under that dump's version, and a compile-time constant, which a mod would compile into itself.
abstract class ApiSignatures : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classes: ConfigurableFileCollection

    /** The toolchain's javap, so the text never changes with the JDK running Gradle. */
    @get:Input
    abstract val javap: Property<String>

    /** Where git is asked for the dump at HEAD. */
    @get:Internal
    abstract val projectDirectory: DirectoryProperty

    /** The mod's version, which the dump names. */
    @get:Input
    abstract val apiVersion: Property<String>

    @get:Inject
    abstract val exec: ExecOperations

    /** The API's signatures as the dump holds them: each public class, then its members, sorted. */
    protected fun signatures(): String {
        val files = classes.asFileTree.matching { include("dev/luminel/api/**/*.class") }.files.map { it.path }.sorted()
        val output = ByteArrayOutputStream()
        exec.exec {
            commandLine(listOf(javap.get(), "-v", "-protected", "-constants") + files)
            standardOutput = output
        }
        val blocks = output.toString(Charsets.UTF_8).split(Regex("(?m)^Classfile ")).drop(1)
        val public = blocks.map { classOf(it.lines()) }
            .filter { (header, _) -> header.startsWith("public ") || header.startsWith("protected ") }
        return text(public.associateTo(sortedMapOf()) { it })
    }

    /**
     * One class's header and sorted members from javap's verbose text, which alone says what a sealed class permits
     * and what is deprecated; the header reads as the source would.
     */
    private fun classOf(lines: List<String>): Pair<String, List<String>> {
        var header = lines.drop(1).first { it.isNotEmpty() && !it.startsWith(" ") }
        val open = lines.indexOf("{")
        val close = lines.indexOf("}")
        val members = mutableListOf<String>()
        for (line in if (open < 0) emptyList() else lines.subList(open + 1, close)) {
            when {
                line.length > 2 && line.startsWith("  ") && line[2] != ' ' -> members += line.trim()
                line == "    Deprecated: true" -> members[members.lastIndex] = "@Deprecated " + members.last()
            }
        }
        val attributes = lines.drop(close + 1)
        val permits = attributes.dropWhile { it != "PermittedSubclasses:" }.drop(1).takeWhile { it.startsWith("  ") }
            .map { it.trim().replace('/', '.') }
        if (permits.isNotEmpty()) {
            header = header.replaceFirst(Regex(" (class|interface) "), " sealed $1 ") + " permits " +
                permits.joinToString(", ")
        }
        if ("Deprecated: true" in attributes) {
            header = "@Deprecated $header"
        }
        return header to members.sorted()
    }

    /** The dump's text; a missing dump is refused, as apiDump only ever updates it. */
    protected fun read(file: File): String {
        if (!file.exists()) {
            throw GradleException("luminel-api/api/luminel-api.api is missing: restore it from git "
                + "(`git checkout -- luminel-api/api/luminel-api.api`), then run apiDump if the API has changed.")
        }
        return file.readText()
    }

    /** The dump at git's HEAD, or null without git or a committed dump. */
    protected fun headDump(): String? {
        val output = ByteArrayOutputStream()
        val result = try {
            exec.exec {
                commandLine("git", "show", "HEAD:./api/luminel-api.api")
                workingDir = projectDirectory.get().asFile
                standardOutput = output
                errorOutput = ByteArrayOutputStream()
                isIgnoreExitValue = true
            }
        } catch (noGit: Exception) {
            return null
        }
        return if (result.exitValue == 0) output.toString(Charsets.UTF_8) else null
    }

    /** Refuses a compile-time constant, which javap prints with its value. */
    protected fun refuseConstants(signatures: String) {
        val constant = Regex("\\bstatic final [^=]* = ")
        val found = signatures.lines().filter { constant.containsMatchIn(it) }.map { it.trim() }
        if (found.isNotEmpty()) {
            throw GradleException("The API holds no compile-time constant, which a mod would compile into itself "
                + "(docs/plan.md section 4); set it through a call instead:\n  " + found.joinToString("\n  "))
        }
    }

    /** The dump's signatures, without its version line. */
    protected fun dumpSignatures(text: String): String =
        if (text.startsWith("version ")) text.substringAfter("\n") else text

    protected fun dumpVersion(text: String): String? =
        if (text.startsWith("version ")) text.substringBefore("\n").removePrefix("version ").trim() else null

    /** Each class's header and members in the dump's text. */
    protected fun parse(text: String): Map<String, List<String>> {
        val found = sortedMapOf<String, List<String>>()
        var header = ""
        val members = mutableListOf<String>()
        for (line in text.lines()) {
            when {
                line.endsWith("{") -> header = line.removeSuffix("{").trim().also { members.clear() }
                line == "}" && (header.startsWith("public ") || header.startsWith("protected ")) ->
                    found[header] = members.sorted()
                line.startsWith("  ") -> members += line.trim()
            }
        }
        return found
    }

    private fun text(signatures: Map<String, List<String>>): String =
        signatures.entries.joinToString("\n") { (header, members) ->
            "$header {\n" + members.joinToString("") { "  $it\n" } + "}\n"
        }
}

/**
 * Fails when the API's signatures differ from the dump or hold a constant, and when they differ from the dump at
 * git's HEAD while the dump names that dump's version or not the mod's own.
 */
abstract class CheckApiDump : ApiSignatures() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dump: RegularFileProperty

    @TaskAction
    fun check() {
        val now = signatures()
        val text = read(dump.get().asFile)
        val was = dumpSignatures(text)
        if (now != was) {
            val before = flat(parse(was))
            val after = flat(parse(now))
            val changes = (before - after).map { "- $it" } + (after - before).map { "+ $it" }
            throw GradleException("The API differs from luminel-api/api/luminel-api.api:\n  "
                + changes.joinToString("\n  ") + "\nIf the change is meant, as docs/plan.md section 4 allows, raise "
                + "mod_version in luminel/gradle.properties, run `./gradlew :luminel-api:apiDump` and commit both.")
        }
        refuseConstants(now)
        val head = headDump() ?: return
        val named = dumpVersion(text)
        if (dumpSignatures(head) != was && (named == dumpVersion(head) || named != apiVersion.get())) {
            throw GradleException("The API has changed since the dump at HEAD, which names ${dumpVersion(head)}, but "
                + "the dump names $named and mod_version is ${apiVersion.get()}: raise mod_version in "
                + "luminel/gradle.properties (the alpha number, while in alphas) and run `./gradlew "
                + ":luminel-api:apiDump`.")
        }
    }

    private fun flat(signatures: Map<String, List<String>>): Set<String> =
        signatures.flatMap { (header, members) -> listOf(header) + members.map { "$header: $it" } }.toSet()
}

/**
 * Writes the API's signatures under its version; refuses a missing dump, a constant, and an API changed from HEAD's
 * dump (the one on disk, without git) under that dump's version.
 */
abstract class WriteApiDump : ApiSignatures() {
    @get:OutputFile
    abstract val dump: RegularFileProperty

    @TaskAction
    fun write() {
        val now = signatures()
        val file = dump.get().asFile
        val was = read(file)
        refuseConstants(now)
        val base = headDump() ?: was
        if (dumpVersion(base) == apiVersion.get() && dumpSignatures(base) != now) {
            throw GradleException("The API has changed but the version is still ${apiVersion.get()}: raise "
                + "mod_version in luminel/gradle.properties (the alpha number, while in alphas) and run apiDump again.")
        }
        file.writeText("version " + apiVersion.get() + "\n" + now)
    }
}

val apiDumpFile = layout.projectDirectory.file("api/luminel-api.api")
val apiJavap = javaToolchains.launcherFor(java.toolchain).map {
    it.metadata.installationPath.file(if (System.getProperty("os.name").startsWith("Windows")) "bin/javap.exe"
        else "bin/javap").asFile.absolutePath
}

val checkApiDump = tasks.register<CheckApiDump>("checkApiDump") {
    group = "verification"
    description = "Fails when the API's signatures differ from api/luminel-api.api or changed under its version."
    classes.from(sourceSets.main.get().output.classesDirs)
    javap = apiJavap
    projectDirectory = layout.projectDirectory
    apiVersion = project.version.toString()
    dump = apiDumpFile
}

tasks.register<WriteApiDump>("apiDump") {
    group = "build"
    description = "Writes the API's signatures to api/luminel-api.api, for a change to the API that is meant."
    classes.from(sourceSets.main.get().output.classesDirs)
    javap = apiJavap
    projectDirectory = layout.projectDirectory
    apiVersion = project.version.toString()
    dump = apiDumpFile
}

tasks.named("check") {
    dependsOn(checkApiSources, checkApiDump)
}

// Both licences in every jar published.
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
