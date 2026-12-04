# Luminel

Coloured light for Minecraft mods. A mod places point, strip and spot lights through a small client API, and Luminel
draws them in the game's own fog, with soft shadows behind solid blocks. They light water, glass, particles and the
player's hand too. At night a strong light owns what it lights, the moonlight there giving way to it as your eyes
would. Where nothing can draw them, the API says so and the mod keeps its own glow.

![A room of birch planks lit by a magenta and a cyan light](docs/images/room.jpg)
*A magenta and a cyan light in a closed room at night. Each pillar casts a shadow from both.*

Luminel runs on the client only, on Minecraft 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3, with NeoForge or Fabric.

## For players

Install it with a mod that uses it. It works with Sodium and Embeddium.

Settings are in `config/luminel.json`:

- `backend`: `auto` (the default) draws with Luminel's own renderer and `none` draws nothing. On 1.21.1 without Iris,
  `veil` hands the lights to Veil 4.3 or a later 4.x.
- `shadows`: `false` lets light through walls and costs less.
- `translucents`: `false` leaves water, glass and ice unlit and costs less.
- `drawUnderShaderPacks`: `false` by default, so under an Iris shader pack Luminel draws nothing and mods show their
  own fallback. `true` paints the lights over the pack's finished picture, without its fog and bloom.
- `maxLights`: `auto` draws as many lights as the backend can, 256 with Luminel's renderer; a slow machine may want
  fewer.
- `halfResolution`: `auto` works the light out for every other pixel past about two million pixels (1920 by 1080 and
  up), which costs less and looks the same; `on` always, `off` never. The F3 screen says when it's in use.

`/luminel status` shows which backend draws and what it costs. `/luminel light red` puts a test light where you look,
`/luminel segment cyan` lays a strip on the face you look at, and `/luminel clear` removes them. `/luminel backend`,
`shadows`, `translucents`, `halfres` and `shaderpacks` override the settings until you restart.

### Coloured vanilla lights

Luminel's jar carries a resource pack, "Luminel: coloured vanilla lights", that gives torches, lanterns, froglights
and vanilla's other glowing blocks light in their own colour, and lights the world round a torch in your hand, a
blaze, a glow squid or a dropped lantern. Turn it on under Options, Resource Packs. Any pack can do the same for any
block, item or entity: [docs/light-files.md](docs/light-files.md).

![Vanilla's glowing blocks lighting a white floor at night](docs/images/block-lights.jpg)
*Torches, lanterns, froglights and other glowing blocks with the pack on.*

### Shader packs

A pack that supports Luminel draws the lights itself, inside its own lighting. For Photon v1.4 and MakeUp Ultra Fast
9.6, install the optional Luminel for Shader Packs jar with Luminel and Iris, put the pack's zip from Modrinth in
`shaderpacks` and pick the "+ Luminel" copy in Iris's list. BSL v10.1.8 is ready too and waits on its author's
permission. Pack authors add support with one line, one include and one call:
[docs/shader-packs.md](docs/shader-packs.md).

## For mod developers

![A corridor lit by orange and cyan strips](docs/images/strips.jpg)
*Four strips along a corridor's edges, each one segment light.*

Compile against the API jar, the same for every version and loader. It isn't published yet: put it in your local
Maven repository with `./gradlew :luminel-api:publishToMavenLocal` in Luminel's sources, and add `mavenLocal()` to
your repositories ([guide, section 1](docs/guide.md#1-depending-on-luminel)).

```kotlin
dependencies { compileOnly("dev.luminel:luminel-api:0.1.0-alpha.12") }
```

Don't bundle or shade it: Luminel's jar carries the same classes. Declare Luminel an optional client dependency,
from the version you built against to the next minor while it is 0.x. The [guide](docs/guide.md) has the metadata and a
section for each task, and [docs/migrating.md](docs/migrating.md) helps mods leaving Veil's lights or LambDynamicLights.

A lamp's light, set from its block entity's client tick:

```java
/** A lamp's light through Luminel, set from the lamp's client tick. */
final class LampLight {
    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);  // gone a second after the last set

    /** Each client tick of the lamp's block entity, on screen or not. */
    void tick(double x, double y, double z) {
        light.set(List.of(PointLight.at(x, y, z).colour(0xFFAA33).reach(Light.reachOfLevel(14))));  // 0xRRGGBB, blocks
    }

    /** As the block entity is removed: the light fades out. */
    void removed() {
        light.clear();
    }

    /** Whether light is drawn on this client; the lamp draws its own halo when it is not. */
    static boolean drawing() {
        return LuminelApi.drawing();
    }
}
```

Rules that catch people out:

- Set lights from a client tick, never from a renderer. The game skips the renderer of a block just out of view, but
  its light still falls on what you can see.
- Give each group a lease, so its lights go when your code stops calling, as when a chunk unloads.
- Touch Luminel's classes only once the loader says `luminel` is loaded, and place lights on the client's main thread.
- Keep your own glow for when `drawing()` is false. `group.shown(index)` says how strongly a light is drawn, 0 to 1,
  so your glow can fade as Luminel's fades in.

## Building

`./gradlew build` builds every version and loader and runs the tests and the repository's own checks, and
`node tools/audit.mjs` audits the jars. `.githooks/checker RepoChecks --rules` lists what the checks hold. Gradle turns
on the git hooks in `.githooks`, so git checks each commit and builds before each push.
`.githooks/gate` builds and audits the commit checked out and records it, so that pushing it after runs nothing more.
The tests compile every shader with glslang (`brew install glslang`); without it they skip those, and CI installs it.

## Licence

Luminel is under the Apache License 2.0 or the MIT Licence, at your choice: see `LICENSE-APACHE` and `LICENSE-MIT`.
