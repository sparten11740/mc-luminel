// Each node applies what it needs; the plugin versions are pinned once here.
plugins {
    id("net.neoforged.moddev") version "2.0.148" apply false
    id("net.neoforged.moddev.legacyforge") version "2.0.148" apply false
    // The remapping Loom for the obfuscated 1.21.x, the plain one for 26.1 on; loom-back-compat picks per node.
    id("net.fabricmc.fabric-loom-remap") version "1.19.7" apply false
    id("net.fabricmc.fabric-loom") version "1.19.7" apply false
    id("dev.kikugie.loom-back-compat") version "0.4.3" apply false
    // Uploads the API and its test kit to Maven Central's portal.
    id("com.vanniktech.maven.publish.base") version "0.37.0" apply false
}

tasks.named<Wrapper>("wrapper") {
    distributionType = Wrapper.DistributionType.BIN
}

// The repository's git hooks (.githooks): its checks on what is staged and on each message, its build and audit before
// a push. Turned on for the clone as Gradle first runs in it, where git is there to; a hooks path of its own is kept.
if (file(".git").exists() && file(".githooks").isDirectory) {
    runCatching {
        val hooksPath = providers.exec {
            commandLine("git", "config", "--get", "core.hooksPath")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim()
        if (hooksPath.isEmpty()) {
            providers.exec { commandLine("git", "config", "core.hooksPath", ".githooks") }.result.get()
        } else if (hooksPath != ".githooks") {
            logger.warn("Git's core.hooksPath is $hooksPath, so the repository's hooks in .githooks do not run.")
        }
    }
}
