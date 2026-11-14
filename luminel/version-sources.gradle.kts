// Adds the version tree beside src/main to a node's main source set: src/<version_sources>/, what only that range of
// Minecraft versions has (the renderer, the loaders' render hooks, the shader). It is a source set of its own only so
// that it goes through Stonecutter like src/main, with `//? if` and any renames; its classes compile as part of main,
// as the two depend on each other. Applied by every build.
val sourceSets = the<SourceSetContainer>()
val tree = property("version_sources").toString()

val sources = sourceSets.create(tree)
sourceSets["main"].java.srcDir(sources.java.sourceDirectories)
sourceSets["main"].resources.srcDir(sources.resources.sourceDirectories)
tasks.named(sources.compileJavaTaskName) {
    enabled = false
}
// Switching the active node writes its sources back to src/, but a tree isn't on every node: switching to 1.21.1
// and back to 1.21.11 would leave src/1.21.1/ as 1.21.1 had it. Every build reads the conditions as checked in.
// The task's name capitalises the tree's.
tasks.matching { it.name == "stonecutterMerge${tree.replaceFirstChar(Char::uppercase)}" }.configureEach {
    enabled = false
}
