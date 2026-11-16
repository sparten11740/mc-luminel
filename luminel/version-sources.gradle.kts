// Adds the node's version tree, src/<version_sources>/, to its main source set. It is a source set of its own only so
// Stonecutter processes it like src/main; its classes compile as part of main, as the two depend on each other.
val sourceSets = the<SourceSetContainer>()
val tree = property("version_sources").toString()

val sources = sourceSets.create(tree)
sourceSets["main"].java.srcDir(sources.java.sourceDirectories)
sourceSets["main"].resources.srcDir(sources.resources.sourceDirectories)
tasks.named(sources.compileJavaTaskName) {
    enabled = false
}
// Switching the active node writes its sources back to src/, but a tree is not on every node: switching to 1.21.1 and
// back would leave src/1.21.1/ as 1.21.1 had it. So trees are never merged back; every build reads them as checked in.
tasks.matching { it.name == "stonecutterMerge${tree.replaceFirstChar(Char::uppercase)}" }.configureEach {
    enabled = false
}
