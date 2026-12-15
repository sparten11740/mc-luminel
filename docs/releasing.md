# Releasing the API

The [publish workflow](../.github/workflows/publish.yml) uploads two signed artifacts to the Central
Portal in one deployment. **The owner publishes them by hand after inspecting the deployment.**
Once published, a version is permanent. A correction requires a new version.

| Maven coordinates | What consumers use it for |
| --- | --- |
| `dev.luminel:luminel-api` | Compiling a mod against Luminel |
| `dev.luminel:luminel-api-testkit` | Testing the mod without Minecraft |

Each artifact includes the jar, sources, Javadoc and POM, all signed. The Minecraft mod jars ship separately.

## Secrets

For the first release, open **Namespaces → dev.luminel → Verify** in the [Central Portal](https://central.sonatype.com).
Add the requested TXT record to luminel.dev's DNS and complete verification. The namespace must be verified
for a deployment to pass validation.

In GitHub, open **Settings → Environments → maven-central** and add these four environment secrets.

| Secret | Value |
| --- | --- |
| `MAVEN_CENTRAL_USERNAME` | Username from **View Account → Generate User Token** in the Central Portal |
| `MAVEN_CENTRAL_PASSWORD` | Password from the same token |
| `SIGNING_KEY` | Armored private key from `gpg --armor --export-secret-keys <key id>` |
| `SIGNING_KEY_PASSWORD` | The key's passphrase |

Make the public key available for signature checks once per signing key with
`gpg --keyserver keyserver.ubuntu.com --send-keys <key id>`.

## A release

1. **Choose an unused version.** Both artifacts use `mod_version` in `luminel/gradle.properties`.
   Follow the [versioning rules](plan.md#api-and-versioning), run `./gradlew apiDump` and review both
   dumps. Check that the README and guide use the new version. Commit and push to `main`.
2. **Upload from `main`.** Choose **Actions → publish → Run workflow** or run `gh workflow run publish.yml`.
   The workflow builds and tests both artifacts, then uploads them. The upload job skips other branches.
3. **Inspect the deployment.** Open [Deployments](https://central.sonatype.com/publishing/deployments)
   and wait for **Validated**. Check both artifact names, versions, files and signatures.
4. **Publish or drop.** If anything looks wrong, choose **Drop**, fix the problem and repeat the upload.
   Otherwise the owner selects **Publish**. Allow time for the files to reach Central and appear in search.

### Uploading from a terminal

To do step 2 locally, provide the same four secrets through the environment, in the order shown above.

- `ORG_GRADLE_PROJECT_mavenCentralUsername`
- `ORG_GRADLE_PROJECT_mavenCentralPassword`
- `ORG_GRADLE_PROJECT_signingInMemoryKey`
- `ORG_GRADLE_PROJECT_signingInMemoryKeyPassword`

```sh
./gradlew :luminel-api:build :luminel-api-testkit:build
./gradlew :luminel-api:publishToMavenCentral :luminel-api-testkit:publishToMavenCentral
```

Continue with steps 3 and 4 in the portal.
