// The API starts once a JVM, so test classes tagged startsApi, which start it themselves, run a JVM a class. Gradle
// forks before JUnit reads tags, so those classes are found by name in the test sources, extra["testSources"].
val testSources = file(extra["testSources"]!!)
val startsApi = testSources.walk().filter { it.extension == "java" && "@Tag(\"startsApi\")" in it.readText() }
    .map { it.relativeTo(testSources).path.removeSuffix(".java").replace(File.separatorChar, '.') }.toList()
val testSet = the<SourceSetContainer>()["test"]
// The 1.21.1 tree's sources, which DriverQuestionsTest reads as text on every node, as only that tree compiles them,
// and every tree's, which SceneReadTest reads.
val oldTree = rootProject.file("luminel/src/1.21.1/java")
val trees = rootProject.file("luminel/src")
tasks.withType<Test>().configureEach {
    systemProperty("luminel.oldTree", oldTree.absolutePath)
    systemProperty("luminel.sources", trees.absolutePath)
    inputs.dir(oldTree).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree(trees) { include("*/java/**/*.java") }).withPathSensitivity(PathSensitivity.RELATIVE)
}

val startsApiTest = tasks.register<Test>("startsApiTest") {
    description = "Runs the unit tests that start the API themselves, each class in a JVM of its own."
    group = "verification"
    testClassesDirs = testSet.output.classesDirs
    classpath = testSet.runtimeClasspath
    useJUnitPlatform()
    filter { startsApi.forEach { includeTestsMatching(it) } }
    forkEvery = 1
    enabled = startsApi.isNotEmpty()
}

// With --tests on this project's test task, it runs only what that names, each class in a JVM of its own.
val testsNamed = gradle.startParameter.taskRequests.any { request ->
    var task = ""
    request.args.any { arg ->
        if (!arg.startsWith("-")) {
            task = arg
        }
        arg.substringBefore('=') == "--tests" && (task == "test" || task == "$path:test")
    }
}

tasks.named<Test>("test") {
    useJUnitPlatform()
    if (testsNamed) {
        forkEvery = 1
    } else {
        filter { startsApi.forEach { excludeTestsMatching(it) } }
        dependsOn(startsApiTest)
    }
}
