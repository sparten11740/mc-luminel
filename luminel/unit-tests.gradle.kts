// The unit tests of the library's nodes and of luminel-api. The API starts once a JVM, so the tests share one start,
// and the classes tagged startsApi, which start it themselves, run apart, a JVM a class. Gradle forks before JUnit
// reads tags, so those classes are found by name in the checked-in test sources, extra["testSources"].
// Applied by common.gradle.kts and luminel-api's build.
val testSources = file(extra["testSources"]!!)
val startsApi = testSources.walk().filter { it.extension == "java" && "@Tag(\"startsApi\")" in it.readText() }
    .map { it.relativeTo(testSources).path.removeSuffix(".java").replace(File.separatorChar, '.') }.toList()
val testSet = the<SourceSetContainer>()["test"]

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

tasks.named<Test>("test") {
    useJUnitPlatform()
    filter { startsApi.forEach { excludeTestsMatching(it) } }
    dependsOn(startsApiTest)
}
