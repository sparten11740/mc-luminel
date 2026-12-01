# Releasing the API

Two jars go to Maven Central, each with its sources, javadoc and POM, all signed: `dev.luminel:luminel-api`, the API
mods compile against, and `dev.luminel:luminel-api-testkit`, the test kit for their unit tests. Luminel's own mod jars
don't go there.

A release on Central is permanent. Once published, a version can't be changed, replaced or deleted, only followed by
a newer one.

## Secrets

The publish workflow reads four repository secrets, set in Settings, Secrets and variables, Actions:

- `MAVEN_CENTRAL_USERNAME` and `MAVEN_CENTRAL_PASSWORD`: a user token from central.sonatype.com (View Account,
  Generate User Token), not the login.
- `SIGNING_KEY`: the signing key's private half, armored: `gpg --armor --export-secret-keys <key id>`.
- `SIGNING_KEY_PASSWORD`: its passphrase.

Central checks the signatures against public keyservers, so send the public half there once:
`gpg --keyserver keyserver.ubuntu.com --send-keys <key id>`.

Central gives the `dev.luminel` group only to the owner of luminel.dev. Verify it once in central.sonatype.com
(Namespaces, `dev.luminel`, Verify) while the domain's DNS holds the TXT record Central names; a deployment under an
unverified namespace fails validation.

## A release

1. Set the version. Both jars go out at `mod_version` in `luminel/gradle.properties`, and Central takes each version
   once, so raise the alpha number (`0.1.0-alpha.25` to `0.1.0-alpha.26`) if Central holds it already. A changed API
   or kit raises it anyway, with `./gradlew apiDump` ([plan.md](plan.md#4-stability-and-versioning) section 4).
   Commit and push to main.
2. Run the workflow on main, the only branch it uploads from: Actions, publish, Run workflow, or
   `gh workflow run publish.yml`. It builds and tests both jars, then uploads them as one deployment. It doesn't
   publish them.
3. Open the deployment at <https://central.sonatype.com/publishing/deployments>. Wait until it says Validated, then
   look over its files and version.
4. Press Publish. The jars reach Maven Central within the hour; its search can take longer. If anything looks wrong,
   press Drop instead, fix it and start again.

The same upload runs from a terminal with the four secrets as `ORG_GRADLE_PROJECT_mavenCentralUsername`,
`ORG_GRADLE_PROJECT_mavenCentralPassword`, `ORG_GRADLE_PROJECT_signingInMemoryKey` and
`ORG_GRADLE_PROJECT_signingInMemoryKeyPassword`:
`./gradlew :luminel-api:publishToMavenCentral :luminel-api-testkit:publishToMavenCentral`. Steps 3 and 4 stay the same.
