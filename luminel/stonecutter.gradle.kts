plugins {
    id("dev.kikugie.stonecutter")
}

// The node the IDE shows and runs; switch with the "Set active project to ..." tasks, and back before committing.
stonecutter active "1.21.11-neoforge"

stonecutter parameters {
    // `//? if fabric` and `//? if neoforge` in the sources, from the loader half of the node's name. What differs
    // between Minecraft versions goes in `//? if <26.1` blocks, plain renames (replacements.string, as SignMod's), or
    // a version tree of its own.
    val loader = current.project.substringAfterLast('-')
    constants.match(loader, "fabric", "neoforge")
}
