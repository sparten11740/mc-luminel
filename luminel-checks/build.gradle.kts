// The repository's own rules, held by machine: the code's layers and the mods it may name, its style, Stonecutter's
// blocks, the 1.21.1 shaders Veil rewrites, CI's trigger, and commit messages. The build runs RepoChecks on the
// repository (checkRepo); the hooks in .githooks run it on what is staged and CommitMessage on each message. Its tests
// prove every rule on planted mistakes. Plain Java on the JDK's own parser, so a hook compiles it with javac alone.
plugins {
    java
}

java.toolchain.languageVersion = JavaLanguageVersion.of(21)

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 21
}

// HooksTest runs the hooks in a repository of its own, made in the build folder from the hooks, the checks' sources
// and the root's .gitignore.
tasks.test {
    useJUnitPlatform()
    inputs.dir(rootProject.file(".githooks")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(rootProject.file(".gitignore")).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("luminel.root", rootDir.absolutePath)
    systemProperty("luminel.hooksWork", layout.buildDirectory.dir("hooks-test").get().asFile.absolutePath)
}

// Runs every time, as it reads every file git lists, untracked ones among them, which no declared input would follow;
// the gate (.githooks/gate) keeps a push of a commit built already from building again.
val checkRepo = tasks.register<JavaExec>("checkRepo") {
    group = "verification"
    description = "Holds the repository to its rules (RepoChecks --rules lists them)."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "dev.luminel.checks.RepoChecks"
    args(rootDir.absolutePath)
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
}

tasks.named("check") {
    dependsOn(checkRepo)
}
