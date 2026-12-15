# Releasing Luminel

Pushing a version tag starts the [mod release](#the-mod-on-curseforge-and-github). Publishing the
[API and test kit to Maven Central](#the-api-and-test-kit-on-maven-central) is a separate, manual step.

## Prepare the release

1. Choose an unused version under the [versioning rules](plan.md#api-and-versioning). Set `mod_version` in
   [luminel/gradle.properties](../luminel/gradle.properties). Run `./gradlew apiDump` and review both dumps.
2. Update the version in the README and integration guide. In the [changelog](../CHANGELOG.md), give the
   release a heading of the form `## <version> (YYYY-MM-DD)`. Replace `unreleased` with the release date.
   The workflow uses the text up to the next level-two heading as the release notes. Use `###` for
   sections within the notes.
3. Commit the changes and push to `main`. Check the build and get the owner's approval before publishing.

## The mod on CurseForge and GitHub

Under **Settings → Environments → release** in GitHub, set `CURSEFORGE_TOKEN` as a secret and
`CURSEFORGE_PROJECT_ID` as a variable.

Tag the release commit with `v` followed by the exact value of `mod_version`. For 1.0.0, run
`git tag v1.0.0` on that commit, then `git push origin v1.0.0`.

The [release workflow](../.github/workflows/release.yml) checks the tag and looks for nonempty release notes.
It then [builds and tests](../.github/workflows/build.yml) all ten Minecraft and loader combinations, audits
the jars and boots a dedicated server for each combination.

| Version contains | CurseForge | GitHub |
| --- | --- | --- |
| `-alpha` | No upload | Pre-release |
| `-beta` | Beta | Pre-release |
| Neither | Release | Release |

For betas and full releases, the workflow uploads the ten Luminel jars to CurseForge first.
Every GitHub release includes those ten jars and both builds of [Luminel for Shader Packs](../luminel-packs/README.md).

If a CurseForge upload fails, fix the cause and choose
[**Re-run failed jobs**](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/re-run-workflows-and-jobs)
on the original run. Successful uploads stay in place. GitHub creates the release once the remaining uploads succeed.

## The API and test kit on Maven Central

The [publish workflow](../.github/workflows/publish.yml) uploads two signed artifacts to the Central
Portal in one deployment. **The owner publishes them by hand after inspecting the deployment.**
Once published, a version is permanent. A correction requires a new version.

| Maven coordinates | What consumers use it for |
| --- | --- |
| `dev.luminel:luminel-api` | Compiling a mod against Luminel |
| `dev.luminel:luminel-api-testkit` | Testing the mod without Minecraft |

Each artifact includes the jar, sources, Javadoc and POM, all signed. The Minecraft mod jars ship separately.

### Secrets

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

### Publish from GitHub

1. **Check the commit.** Confirm that `main` still points to the release commit. Both artifacts use
   the same `mod_version` as the mod.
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
