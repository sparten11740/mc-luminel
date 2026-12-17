// Adds the node's version tree, src/<version_sources>/, to its main source set. It is a source set of its own only so
// Stonecutter processes it like src/main; its classes compile as part of main, as the two depend on each other.
val sourceSets = the<SourceSetContainer>()
val tree = property("version_sources").toString()

val sources = sourceSets.create(tree)
sourceSets["main"].java.srcDir(sources.java.sourceDirectories)
sourceSets["main"].resources.srcDir(sources.resources.sourceDirectories)
// Small adapters for an older game sharing a renderer. Keep optional backends off the classpath without their API.
if (findProperty("veil_version") == null) {
    sourceSets["main"].java.exclude("dev/luminel/render/VeilLights.java", "dev/luminel/render/VeilBackend.java")
}
findProperty("adapter_sources")?.let { adapter ->
    sourceSets["main"].java.srcDir(parent!!.projectDir.resolve("src/$adapter/java"))
}

tasks.named(sources.compileJavaTaskName) {
    enabled = false
}
// Switching the active node writes its sources back to src/, but a tree is not on every node: switching to 1.21.1 and
// back would leave src/1.21.1/ as 1.21.1 had it. So trees are never merged back; every build reads them as checked in.
tasks.matching { it.name == "stonecutterMerge${tree.replaceFirstChar(Char::uppercase)}" }.configureEach {
    enabled = false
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
