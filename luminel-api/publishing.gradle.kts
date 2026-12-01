// The POM Central asks for and the signing of luminel-api's and luminel-api-testkit's publications, applied by both
// after setting extra["pomName"] and extra["pomDescription"]. Each build sets the upload itself, as only it sees the
// Maven Central plugin's types.
val pomName = extra["pomName"].toString()
val pomDescription = extra["pomDescription"].toString()
val publications = the<PublishingExtension>().publications

publications.withType<MavenPublication>().configureEach {
    pom {
        name = pomName
        description = pomDescription
        url = "https://luminel.dev"
        inceptionYear = "2026"
        licenses {
            license {
                name = "Apache-2.0"
                url = "https://www.apache.org/licenses/LICENSE-2.0.txt"
            }
            license {
                name = "MIT"
                url = "https://opensource.org/license/mit"
            }
        }
        developers {
            developer {
                id = "sparten11740"
                name = "sparten11740"
                url = "https://github.com/sparten11740"
            }
        }
        // The repository is private, which Central accepts.
        scm {
            url = "https://github.com/sparten11740/mc-luminel"
            connection = "scm:git:https://github.com/sparten11740/mc-luminel.git"
            developerConnection = "scm:git:ssh://git@github.com/sparten11740/mc-luminel.git"
        }
    }
}

// Signed only given a key, as the publish workflow passes, so builds without one still publish locally, unsigned.
val signingKey = providers.gradleProperty("signingInMemoryKey")
if (signingKey.isPresent) {
    apply(plugin = "signing")
    configure<SigningExtension> {
        useInMemoryPgpKeys(providers.gradleProperty("signingInMemoryKeyId").orNull, signingKey.get(),
            providers.gradleProperty("signingInMemoryKeyPassword").orElse("").get())
        sign(publications)
    }
} else {
    // Central refuses unsigned files, so without a key the upload fails here, before anything is sent.
    tasks.withType<PublishToMavenRepository>().matching { it.name.endsWith("ToMavenCentralRepository") }.configureEach {
        doFirst {
            throw GradleException("Publishing to Maven Central needs a signing key in signingInMemoryKey "
                + "(docs/releasing.md).")
        }
    }
}
