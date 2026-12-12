import java.io.ByteArrayOutputStream
import javax.inject.Inject

// A published jar's compatibility gate, applied by luminel-api and luminel-api-testkit: api/<project>.api holds the
// public and protected signatures of the classes under extra["dumpedPackage"] as javap reads them, sorted, so no
// change to them goes unseen. The dump names its version, and both tasks refuse signatures changed from the dump
// committed before under that dump's version, and a compile-time constant, which a mod would compile into itself.
abstract class ApiSignatures : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classes: ConfigurableFileCollection

    /** The package dumped, as a path: `dev/luminel/api`. */
    @get:Input
    abstract val dumpedPackage: Property<String>

    /** The toolchain's javap, so the text never changes with the JDK running Gradle. */
    @get:Input
    abstract val javap: Property<String>

    /** Where git is asked for the dump at HEAD. */
    @get:Internal
    abstract val projectDirectory: DirectoryProperty

    /** The dump's path from the repository's root and the task that writes it, for the messages. */
    @get:Internal
    abstract val dumpName: Property<String>

    @get:Internal
    abstract val dumpTask: Property<String>

    /** The mod's version, which the dump names. */
    @get:Input
    abstract val apiVersion: Property<String>

    @get:Inject
    abstract val exec: ExecOperations

    /** Deprecation decorates the signature without changing the class's access. */
    private fun visible(header: String): Boolean {
        val declaration = header.removePrefix("@Deprecated ")
        return declaration.startsWith("public ") || declaration.startsWith("protected ")
    }

    /** The signatures as the dump holds them: each public class, then its members, sorted. */
    protected fun signatures(): String {
        val files = classes.asFileTree.matching { include("${dumpedPackage.get()}/**/*.class") }.files.map { it.path }
            .sorted()
        val output = ByteArrayOutputStream()
        exec.exec {
            commandLine(listOf(javap.get(), "-v", "-protected", "-constants") + files)
            standardOutput = output
        }
        val blocks = output.toString(Charsets.UTF_8).split(Regex("(?m)^Classfile ")).drop(1)
        val public = blocks.map { classOf(it.lines()) }
            .filter { (header, _) -> visible(header) }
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
            throw GradleException("${dumpName.get()} is missing: restore it from git "
                + "(`git checkout -- ${dumpName.get()}`), then run apiDump if the signatures have changed.")
        }
        return file.readText()
    }

    /** The dump at git's HEAD, or null without git or a committed dump. */
    protected fun headDump(file: File): String? = git("show", "HEAD:./api/${file.name}")

    /**
     * The newest dump git holds that differs from {@code text}: HEAD's while the dump has changed since, else the one
     * before the commit that made it so; null without git, or without one in a clone holding too little history. A
     * built commit holds the dump it was built with, so HEAD's alone would never differ there.
     */
    protected fun dumpBefore(file: File, text: String): String? {
        if (git("rev-parse", "--is-shallow-repository")?.trim() == "true") {
            logger.warn("${dumpName.get()} is not checked against the dump committed before it: this clone is "
                + "shallow, holding too little history")
        }
        val commits = git("log", "--first-parent", "--format=%H", "--", "api/${file.name}") ?: return null
        for (commit in listOf("HEAD") + commits.lines().filter { it.isNotBlank() }) {
            val dump = git("show", "$commit:./api/${file.name}") ?: continue
            if (dump != text) {
                return dump
            }
        }
        return null
    }

    /** What git prints, asked in the project's folder, or null without git or where it fails. */
    private fun git(vararg arguments: String): String? {
        val output = ByteArrayOutputStream()
        val result = try {
            exec.exec {
                commandLine(listOf("git") + arguments)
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
            throw GradleException("${dumpName.get()} may hold no compile-time constant, which a mod would compile "
                + "into itself (docs/plan.md, API and versioning); set it through a call instead:\n  "
                + found.joinToString("\n  "))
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
                line == "}" && visible(header) ->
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
 * Fails when the signatures differ from the dump or hold a constant, and when they differ from the dump committed
 * before while the dump names that dump's version, or, changed since HEAD, not the mod's own.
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
            throw GradleException("The public signatures differ from ${dumpName.get()}:\n  "
                + changes.joinToString("\n  ") + "\nIf the change is meant, as docs/plan.md's API and versioning"
                + " allows, raise mod_version in luminel/gradle.properties, run `./gradlew ${dumpTask.get()}`"
                + " and commit both.")
        }
        refuseConstants(now)
        val before = dumpBefore(dump.get().asFile, text) ?: return
        val named = dumpVersion(text)
        val sinceHead = before == headDump(dump.get().asFile)
        if (dumpSignatures(before) != was && (named == dumpVersion(before) || sinceHead && named != apiVersion.get())) {
            throw GradleException("${dumpName.get()} has changed since the dump committed before it, which names "
                + "${dumpVersion(before)}, but it names $named and mod_version is ${apiVersion.get()}: raise "
                + "mod_version in luminel/gradle.properties (the alpha number while in alphas, else a minor for an "
                + "addition, a major for a break) and run `./gradlew ${dumpTask.get()}`.")
        }
    }

    private fun flat(signatures: Map<String, List<String>>): Set<String> =
        signatures.flatMap { (header, members) -> listOf(header) + members.map { "$header: $it" } }.toSet()
}

/**
 * Writes the signatures under the mod's version; refuses a missing dump, a constant, and signatures changed from
 * HEAD's dump (the one on disk, without git) under that dump's version.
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
        val base = headDump(file) ?: was
        if (dumpVersion(base) == apiVersion.get() && dumpSignatures(base) != now) {
            throw GradleException("The signatures have changed but the version is still ${apiVersion.get()}: raise "
                + "mod_version in luminel/gradle.properties (the alpha number while in alphas, else a minor for an "
                + "addition, a major for a break) and run apiDump again.")
        }
        file.writeText("version " + apiVersion.get() + "\n" + now)
    }
}

val dumpFile = layout.projectDirectory.file("api/${project.name}.api")
val toolchain = the<JavaPluginExtension>().toolchain
val dumpJavap = the<JavaToolchainService>().launcherFor(toolchain).map {
    it.metadata.installationPath.file(if (System.getProperty("os.name").startsWith("Windows")) "bin/javap.exe"
        else "bin/javap").asFile.absolutePath
}
val mainClasses = the<SourceSetContainer>()["main"].output.classesDirs
val packageDumped = extra["dumpedPackage"].toString()
val projectDir = layout.projectDirectory
val dumpPath = "${project.name}/api/${project.name}.api"
val writeTask = "${project.path}:apiDump"
val modVersion = project.version.toString()

/** What both tasks are told alike. */
fun ApiSignatures.dumping() {
    classes.from(mainClasses)
    dumpedPackage = packageDumped
    javap = dumpJavap
    projectDirectory = projectDir
    dumpName = dumpPath
    dumpTask = writeTask
    apiVersion = modVersion
}

val checkApiDump = tasks.register<CheckApiDump>("checkApiDump") {
    group = "verification"
    description = "Fails when the public signatures differ from api/${project.name}.api or changed under its version."
    dumping()
    dump = dumpFile
}

tasks.register<WriteApiDump>("apiDump") {
    group = "build"
    description = "Writes the public signatures to api/${project.name}.api, for a change to them that is meant."
    dumping()
    dump = dumpFile
}

tasks.named("check") {
    dependsOn(checkApiDump)
}
