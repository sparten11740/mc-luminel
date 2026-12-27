# Releasing Luminel

Pushing a version tag starts the [mod release](#the-mod-on-curseforge-modrinth-and-github). Publishing the
[API and test kit to Maven Central](#the-api-and-test-kit-on-maven-central) is a separate, manual step.

## Prepare the release

1. Choose an unused version under the [versioning rules](plan.md#api-and-versioning). Set `mod_version` in
   [luminel/gradle.properties](../luminel/gradle.properties). Run `./gradlew apiDump` and review both dumps.
2. Update the version in the README and integration guide. In the [changelog](../CHANGELOG.md), give the
   release a heading of the form `## <version> (YYYY-MM-DD)`. Replace `unreleased` with the release date.
   The workflow uses the text up to the next level-two heading as the release notes. Use `###` for
   sections within the notes.
3. If the shaders' arithmetic changed, run `node tools/slips.mjs`, as the [plan](plan.md) says.
4. Commit the changes and push to `main`. Check the build and get the owner's approval before publishing.

## The mod on CurseForge, Modrinth and GitHub

Configure **Settings → Environments → release** in GitHub.

| Platform | Secret | Variable |
| --- | --- | --- |
| CurseForge | `CURSEFORGE_TOKEN` | `CURSEFORGE_PROJECT_ID` (numeric) |
| Modrinth | `MODRINTH_TOKEN` | `MODRINTH_PROJECT_ID` (eight-character project ID) |

Give the Modrinth token `VERSION_CREATE`, `VERSION_READ`, `PROJECT_READ` and `PROJECT_WRITE` for uploads,
duplicate checks on private projects and page updates. Set the token first. Setting the project ID enables
automatic uploads and page sync. While the ID is unset, tag releases continue to CurseForge and GitHub.

Tag the release commit with `v` followed by the exact value of `mod_version`. For 1.0.0, run
`git tag v1.0.0` on that commit, then `git push origin v1.0.0`. Use three numeric components.
An optional `-alpha` or `-beta` suffix can include a number, as in `v1.2.5-beta.2` or `v1.2.5-beta2`.

The [release workflow](../.github/workflows/release.yml) checks the tag and looks for nonempty release notes.
It then [builds and tests](../.github/workflows/build.yml) all Minecraft and loader combinations, audits
the jars and boots a dedicated server for each combination.

| Version suffix | CurseForge and configured Modrinth | GitHub |
| --- | --- | --- |
| `-alpha` | No upload | Pre-release |
| `-beta` | Beta | Pre-release |
| Neither | Release | Release |

For betas and full releases, GitHub waits for all platform uploads to succeed. Each Modrinth version
has a unique number such as `1.2.4+26.4-fabric`. Fabric builds require Fabric API on both platforms.
Every GitHub release includes those jars and both builds of [Luminel for Shader Packs](../luminel-packs/README.md).

The two `26.1.2` builds cover Minecraft 26.1, 26.1.1 and 26.1.2. Each loader publishes one jar.
The `26.4-neoforge` build covers Minecraft 26.4 and 26.4.1. Fabric has a build for each.
The extra `fabric_api_version.<minecraft>` and `neo_version.<minecraft>` entries in the build's
`gradle.properties` supply the additional game versions for both platforms and the corresponding
dependencies for each server boot. Keep them in sync with the jar's Minecraft and dependency ranges.

### Retry a failed upload or add an existing release to one platform

If a tag release is still missing from GitHub, fix the cause and choose
[**Re-run failed jobs**](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/re-run-workflows-and-jobs)
on the original run. Each platform and jar has its own job, so successful uploads stay in place.

For a published GitHub release, open **Actions → Upload release jars → Run workflow** on `main`.
Choose one platform, enter the release tag and specify one build such as `26.4-fabric` or type `all`.
For example, to add all of 1.2.4 to Modrinth, run

```sh
gh workflow run upload.yml --ref main -f platform=modrinth -f tag=v1.2.4 -f node=all
```

The [upload workflow](../.github/workflows/upload.yml) accepts manual runs only on `main`. It reuses the
original GitHub jars and notes, including builds since retired from `main`. It reads each build's properties
from the release tag. An unrecognized Luminel jar or missing build metadata stops the run before any upload.
The other platform, GitHub release, shader-pack add-on and Maven Central stay unchanged.

Uploads for the same platform, tag and build run one at a time. Modrinth skips an existing version with
matching loaders and game versions. **CurseForge can upload duplicates.** Select only missing builds there.

### Update the Modrinth project page

Changes under [docs/modrinth](modrinth/) on `main` sync the project text and gallery independently of releases.
To run the [page workflow](../.github/workflows/modrinth.yml) by hand, choose **Actions → Sync Modrinth page**
on `main` and select `project`, `gallery` or `both`. Page updates queue so a gallery request preserves a
pending text update.

- Edit `description.md` for the Markdown page and `summary.txt` for the short listing.
- List images and captions in `gallery/gallery.toml` in display order. The first image is featured.
  Keep paths stable for caption edits. To replace an image, give it a new path and title.
  The workflow leaves unlisted images in place. Remove obsolete images manually on Modrinth.

## Colored Lights for Simply Light on CurseForge

The [resource pack for Simply Light](../light-packs/simply-light/README.md) has its own version, changelog and tag.
It uses the `CURSEFORGE_TOKEN` above and the variable `SIMPLY_LIGHT_CURSEFORGE_PROJECT_ID`.

Add a section headed `## <version> (YYYY-MM-DD)` to its [changelog](../light-packs/simply-light/CHANGELOG.md) and
push to `main`. Then tag that commit, for example `git tag simply-light-v1.0.1`, and push the tag. The
[workflow](../.github/workflows/simply-light.yml) zips the pack and uploads it. **Running it again uploads the file
again.** The Minecraft versions are listed in the workflow.

## The API and test kit on Maven Central

The [publish workflow](../.github/workflows/publish.yml) uploads two signed artifacts to the Central
Portal in one deployment. **The owner publishes them by hand after inspecting the deployment.**
Once published, a version is permanent. A correction requires a new version.

Skip this part when a mod release leaves the API and test kit as they are. The workflow compares both API
dumps with the latest version on Central and stops if they match. If you fixed something the dumps don't
show, such as a bug in the test kit, tick **anyway** when you run it.

If the API changed, publish on the day of the mod release. The guide on `main` already tells mods to compile against
the new version.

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
