// Adds the node's version tree, src/<version_sources>/, to its main source set. It is a source set of its own only so
// Stonecutter processes it like src/main; its classes compile as part of main, as the two depend on each other.
val sourceSets = the<SourceSetContainer>()
val tree = property("version_sources").toString()

// A renderer and its optional adapters both go through Stonecutter. Neither tree belongs to
// every node, so switching the IDE's active version must never merge generated files back into them.
fun attachTree(name: String) {
    val sources = sourceSets.create(name)
    sourceSets["main"].java.srcDir(sources.java.sourceDirectories)
    sourceSets["main"].resources.srcDir(sources.resources.sourceDirectories)
    tasks.named(sources.compileJavaTaskName) { enabled = false }
    tasks.matching { it.name == "stonecutterMerge${name.replaceFirstChar(Char::uppercase)}" }.configureEach {
        enabled = false
    }
}
attachTree(tree)
findProperty("adapter_sources")?.let { attachTree(it.toString()) }

// Keep optional backends off the classpath without their API.
if (findProperty("veil_version") == null) {
    sourceSets["main"].java.exclude("dev/luminel/render/VeilLights.java", "dev/luminel/render/VeilBackend.java")
}

// Only the original 1.21.1 shaders can share their fill programs. A pack may replace even a single import.
if (tree == "1.21.1") {
    tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
        doLast {
            val root = destinationDir.resolve("assets/luminel")
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            val shaders = root.resolve("shaders").walkTopDown().filter { it.isFile }.map { file ->
                val hash = java.util.HexFormat.of().formatHex(digest.digest(file.readBytes()))
                file.relativeTo(root).invariantSeparatorsPath + "=" + hash
            }
            val manifest = destinationDir.resolve("dev/luminel/render/shaders.properties")
            manifest.parentFile.mkdirs()
            manifest.writeText(shaders.sorted().joinToString("\n", postfix = "\n"))
        }
    }
}
