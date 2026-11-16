import java.io.DataInputStream
import java.util.zip.ZipFile

// Veil, compiled against where the node's Minecraft has it (1.21.1) and never bundled: the node's gradle.properties
// names the Veil release to compile against (`veil_version`, 4.4.0, the first with spot lights, which the backend asks
// for only where compat/Veil finds 4.4 on), and Luminel touches it only once compat/Veil has found it installed.
// checkVeilFloor, part of the node's check, holds every other call into Veil to 4.3.0, the first Luminel draws with.
// Veil's own Maven repository serves it, with the Molang compiler its framebuffer definitions name, which Veil's jar
// nests; the rest of what Veil depends on is left out. Applied by every loader's build, after it sets
// extra["veilConfiguration"].
val veilVersion = findProperty("veil_version")?.toString()
// The oldest Veil Luminel draws with, and the one class that asks a newer Veil for its spot lights.
val veilFloor = "4.3.0"
val spotsOnly = "dev/luminel/render/VeilLights\$Spots.class"
// The Molang compiler Veil 4.4.0 is built with, as its published POM names it.
val molangVersion = "3.1.1.19"
val minecraft = property("minecraft_version").toString()
val loader = name.substringAfterLast('-')

if (veilVersion != null) {
    val configuration = extra["veilConfiguration"].toString()
    repositories {
        exclusiveContent {
            forRepository {
                maven("https://maven.blamejared.com") { name = "Veil's releases" }
            }
            filter {
                includeGroup("foundry.veil")
                includeGroup("gg.moonflower")
            }
        }
    }
    dependencies {
        add(configuration, "foundry.veil:veil-$loader-$minecraft:$veilVersion") { isTransitive = false }
        add("compileOnly", "gg.moonflower:molang-compiler:$molangVersion") { isTransitive = false }
    }
    // NeoForge's jar on both loaders, as it names Minecraft's classes as Luminel's compiled classes do.
    val floorJar = configurations.create("veilFloor") { isTransitive = false }
    dependencies.add(floorJar.name, "foundry.veil:veil-neoforge-$minecraft:$veilFloor@jar")
    val compiled = the<SourceSetContainer>()["main"].output.classesDirs
    val checkVeilFloor = tasks.register<CheckVeilFloor>("checkVeilFloor") {
        group = "verification"
        description = "Fails when Luminel calls into Veil for anything Veil $veilFloor lacks, but for its spot lights."
        classes.from(compiled)
        floor.from(floorJar)
        libraries.from(configurations.named("compileClasspath"))
        leftOut.add(spotsOnly)
    }
    tasks.named("check") { dependsOn(checkVeilFloor) }
}

/**
 * Fails when Luminel's compiled classes, but those left out, name a class or member of Veil's that the floor's jar
 * lacks: each member is looked for in the class named and the types it extends, the game's and the JDK's among them.
 */
abstract class CheckVeilFloor : DefaultTask() {
    /** Luminel's compiled classes. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classes: ConfigurableFileCollection

    /** Veil's jar at the oldest version Luminel draws with. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val floor: ConfigurableFileCollection

    /** What the node compiles against, for the types Veil's extend; the newer Veil in it is never read. */
    @get:Classpath
    abstract val libraries: ConfigurableFileCollection

    /** Class files, as paths under the classes' folder, that only a newer Veil loads. */
    @get:Input
    abstract val leftOut: SetProperty<String>

    /** A class as its class file has it: members as name:descriptor, references as owner.name:descriptor. */
    private class ClassFile(val supertypes: List<String>, val members: Set<String>, val references: Set<String>,
        val classes: Set<String>)

    @TaskAction
    fun check() {
        val ours = classes.asFileTree.matching { include("**/*.class").exclude(leftOut.get()) }.files
            .map { it.name to read(it.readBytes()) }
        val jars = (floor.files + libraries.files.filter { it.name.endsWith(".jar") }).map(::ZipFile)
        val known = mutableMapOf<String, ClassFile?>()
        val lookUp = { type: String -> known.getOrPut(type) { find(type, if (veil(type)) jars.take(1) else jars) } }
        val lacking = try {
            ours.flatMap { (name, file) -> lacked(file, lookUp).map { "$name: $it" } }
        } finally {
            jars.forEach(ZipFile::close)
        }
        if (lacking.isNotEmpty()) {
            throw GradleException("Veil ${floor.singleFile.name} lacks what these classes name, which only a newer "
                + "Veil may be asked for, as VeilLights.Spots is:\n  " + lacking.joinToString("\n  "))
        }
    }

    /** What of Veil's a class names that the floor lacks, or whose supertypes could not be read to tell. */
    private fun lacked(file: ClassFile, lookUp: (String) -> ClassFile?): List<String> =
        file.classes.filter { veil(it) && lookUp(it) == null }.map { "class $it" } + file.references
            .filter { veil(it) && declares(it.substringBefore('.'), it.substringAfter('.'), lookUp) != true }

    private fun veil(name: String) = name.startsWith("foundry/veil/")

    /** Whether a type or one it extends declares a member; null where a type on the way cannot be read. */
    private fun declares(type: String, member: String, lookUp: (String) -> ClassFile?): Boolean? {
        val file = lookUp(type) ?: return null
        if (member in file.members) {
            return true
        }
        val found = file.supertypes.map { declares(it, member, lookUp) }
        return if (true in found) true else if (null in found) null else false
    }

    /** A type's class file from the first of the jars that has it, else the JDK's, or null when none has it. */
    private fun find(type: String, jars: List<ZipFile>): ClassFile? {
        val entry = "$type.class"
        val bytes = jars.firstNotNullOfOrNull { jar -> jar.getEntry(entry)?.let { jar.getInputStream(it).readBytes() } }
            ?: ClassLoader.getSystemResourceAsStream(entry)?.readBytes()
        return bytes?.let { read(it) }
    }

    /** Reads a class file's constant pool, supertypes and members. */
    private fun read(bytes: ByteArray): ClassFile {
        val data = DataInputStream(bytes.inputStream())
        data.skipNBytes(8)
        val size = data.readUnsignedShort()
        val tags = IntArray(size)
        val first = IntArray(size)
        val second = IntArray(size)
        val texts = arrayOfNulls<String>(size)
        var at = 1
        while (at < size) {
            tags[at] = data.readUnsignedByte()
            when (tags[at]) {
                UTF8 -> texts[at] = data.readUTF()
                INTEGER, FLOAT -> data.skipNBytes(4)
                LONG, DOUBLE -> {
                    data.skipNBytes(8)
                    at++
                }
                CLASS, STRING, METHOD_TYPE, MODULE, PACKAGE -> first[at] = data.readUnsignedShort()
                METHOD_HANDLE -> {
                    data.skipNBytes(1)
                    first[at] = data.readUnsignedShort()
                }
                else -> {
                    first[at] = data.readUnsignedShort()
                    second[at] = data.readUnsignedShort()
                }
            }
            at++
        }
        val className = { index: Int -> texts[first[index]]!!.trimStart('[').removePrefix("L").removeSuffix(";") }
        data.skipNBytes(4)
        val superclass = data.readUnsignedShort()
        val supertypes = listOfNotNull(if (superclass == 0) null else className(superclass)) +
            List(data.readUnsignedShort()) { className(data.readUnsignedShort()) }
        val members = mutableSetOf<String>()
        repeat(2) {
            repeat(data.readUnsignedShort()) {
                data.skipNBytes(2)
                members += texts[data.readUnsignedShort()] + ":" + texts[data.readUnsignedShort()]
                skipAttributes(data)
            }
        }
        val pool = 1 until size
        val references = pool.filter { tags[it] in FIELD..INTERFACE_METHOD }
            .map { className(first[it]) + "." + texts[first[second[it]]] + ":" + texts[second[second[it]]] }
        val named = pool.filter { tags[it] == CLASS }.map(className)
        return ClassFile(supertypes, members, references.toSet(), named.toSet())
    }

    /** Skips a field's or method's attributes. */
    private fun skipAttributes(data: DataInputStream) {
        repeat(data.readUnsignedShort()) {
            data.skipNBytes(2)
            data.skipNBytes(data.readInt().toLong())
        }
    }

    /** The tags of a class file's constants that this reads or skips by their size. */
    private companion object {
        const val UTF8 = 1
        const val INTEGER = 3
        const val FLOAT = 4
        const val LONG = 5
        const val DOUBLE = 6
        const val CLASS = 7
        const val STRING = 8
        const val FIELD = 9
        const val INTERFACE_METHOD = 11
        const val METHOD_HANDLE = 15
        const val METHOD_TYPE = 16
        const val MODULE = 19
        const val PACKAGE = 20
    }
}
