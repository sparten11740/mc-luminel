# Support

## Minecraft versions and loaders

Luminel is built for Minecraft 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3, each on NeoForge and Fabric. All ten come
from one set of sources, so each release covers them all and a fix reaches every version at once. Only the latest
release is supported; older ones get no fixes of their own.

New Minecraft versions are added as NeoForge and Fabric reach them. A version is dropped only with a new minor
version of Luminel, and the release before it says so. Forge and versions older than 1.21.1 are not supported; open
an issue if you need them.

## The API's version

The API's version is Luminel's major and minor version, and every change to the API raises Luminel's version, the
alpha number while Luminel is in alphas. So a mod that requires the version it compiled against never meets a Luminel
without what it calls.

- While Luminel is 0.x, a minor version may change the API, so a mod's dependency stops before the next minor, as
  the [guide](guide.md) shows: `0.2-alpha` on NeoForge, `<0.2.0-` on Fabric, for 0.1.
- From 1.0, nothing public is removed or changed within a major version. Classes may gain methods, but `PoseSource`,
  the one interface you implement, never gains one you must write. A deprecation names its replacement and stays at
  least a minor version, and a real break goes into a new package, `dev.luminel.api.v2`, with the old one kept. The
  range then stops before the next major: `2-alpha` on NeoForge, `<2.0.0-` on Fabric.
- `LuminelApi.atLeast(major, minor)` says whether the Luminel running has at least that version, for a mod that calls
  something newer than its lower bound.
- `LightEngine` is Luminel's own side and may change in any version. Never call or implement it.

Luminel stays at 0.x until a second mod has proved the API, and then becomes 1.0.

## Reporting a problem

Open an issue at [github.com/sparten11740/mc-luminel](https://github.com/sparten11740/mc-luminel/issues) with:

- what you did, what you expected and what you saw, with a screenshot if it is about how the light looks;
- the Minecraft version, the loader, Luminel's version and the mod placing the lights, with any renderer, shader pack
  or Veil you run;
- what `/luminel status` prints in the world where it happens: the backend, whether it draws, the shader pack,
  shadows and what the pass costs;
- `logs/latest.log` from that session, or the file from `crash-reports` after a crash.

If a mod's light doesn't show, `/luminel lights <modid>` and `/luminel debug on` say why
([guide](guide.md#12-when-a-light-does-not-show)).
