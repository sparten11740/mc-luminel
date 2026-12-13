# Luminel

Library mod for adding colored light to Minecraft.

- Point, strip and spot lights in any color
- Up to 256 lights at once
- Soft shadows behind solid blocks, slabs, stairs and closed doors
- Light through stained glass takes the glass's color
- Water, glass, ice, particles and the player's hand are affected
- Lights can move with entities, Sable ships and Create contraptions
- Colored torches, lanterns and other vanilla lights from a built-in resource pack
- Compile against one API jar, whatever Minecraft version or loader you target
- Test your lights in plain unit tests with the test kit

![A room of birch planks lit by a magenta and a cyan light](docs/images/room.jpg)
*A magenta and a cyan light in a closed room at night. Each pillar casts a shadow from both.*

Luminel is client-side only. It runs on Minecraft 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3, on NeoForge or Fabric.

## For players

Mod settings can be found in `config/luminel.json`:

- `backend`: `auto` (the default) uses Luminel's own renderer, `none` turns it off. On 1.21.1 without Iris, `veil`
  hands the lights to Veil 4.3 or a later 4.x.
- `shadows`: setting it to `false` will improve your FPS, but make light pass through objects
- `translucents`: `false` leaves water, glass and ice unlit for improved FPS
- `drawUnderShaderPacks`: `false` by default, so with an Iris shader pack on, Luminel draws nothing and mods show their
  own fallback. Set it to `true` and Luminel paints the lights over the pack's finished picture, minus its fog and
  bloom.
- `maxLights`: `auto` draws as many lights as the backend can handle, 256 with Luminel's renderer. You might want fewer
  on a slow machine.
- `halfResolution`: above about two million pixels (1920 by 1080 and up), `auto` works out the light for every other
  pixel only. It's cheaper and looks the same. `on` forces it, `off` turns it off. F3 tells you when it's active.
- `fullBright`: some mods mark art that should stay as drawn, like a sign's glowing face, and by default Luminel leaves
  it unlit. `false` lights it like everything else.

In-game commands:

| Command                                              | What it does                                        |
|------------------------------------------------------|-----------------------------------------------------|
| `/luminel status`                                    | Shows which backend is drawing and what it costs    |
| `/luminel light <color> [reach] [intensity] [count]` | Drops a test light where you're looking, e.g. `red` |
| `/luminel segment <color> [length] [reach]`          | Lays a test strip on the face you're looking at     |
| `/luminel clear`                                     | Removes the test lights                             |
| `/luminel backend <id>`                              | Switches the backend                                |
| `/luminel shadows on\|off`                           | Turns shadows on or off                             |
| `/luminel translucents on\|off`                      | Toggle lights for water, glass and ice              |
| `/luminel halfres auto\|on\|off`                     | Toggle half resolution rendering                    |
| `/luminel shaderpacks draw\|skip`                    | Toggle drawing over a shader pack                   |
| `/luminel fullbright on\|off`                        | Toggle leaving mods' full-bright art unlit          |

The last six override your settings until you restart.

### Colored vanilla lights

Luminel comes with a resource pack, "Luminel: colored vanilla lights". It makes torches, lanterns, froglights and the
rest of vanilla's glowing blocks shine in their own color. A torch in your hand, a blaze, a glow squid or a dropped
lantern lights up the area around it too. Turn it on under Options, Resource Packs. Any pack can do the same for any
block, item or entity: see [docs/light-files.md](docs/light-files.md).

![Vanilla's glowing blocks lighting a white floor at night](docs/images/block-lights.jpg)
*Torches, lanterns, froglights and other glowing blocks with the pack on.*

### Shader packs

If a pack supports Luminel, it draws the lights itself, as part of its own lighting. For Photon v1.4 and MakeUp Ultra
Fast 9.6, install the optional Luminel for Shader Packs jar along with Luminel and Iris. Drop the pack's zip into
`shaderpacks` and pick the "+ Luminel" copy in Iris's list. If you make a pack, adding support takes one line,
one include and one call: see [docs/shader-packs.md](docs/shader-packs.md).

## For mod developers

![A corridor lit by orange and cyan strips](docs/images/strips.jpg)
*Four strips along a corridor's edges, each one segment light.*

Compile against the API jar from Maven Central. It's the same jar for every version and loader
([guide, section 1](docs/guide.md#1-depending-on-luminel)).

```kotlin
dependencies { compileOnly("dev.luminel:luminel-api:1.0.0-alpha.11") }
```

List Luminel as a required dependency on your CurseForge project, so it gets installed with your mod. In your mod's
own metadata, keep it an optional client dependency: Luminel doesn't load on servers, and without it your mod keeps
its own glow. The [guide](docs/guide.md) has the metadata and a section for each task. Coming from Veil's lights or
LambDynamicLights? Read [docs/migrating.md](docs/migrating.md).

Here's a lamp's light, set from its block entity's client tick:

```java
/** A lamp's light through Luminel, set from the lamp's client tick. */
final class LampLight {
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);  // gone 1s after the last set

    /** Each client tick of the lamp's block entity, on screen or not. */
    void tick(double x, double y, double z) {
        light.set(PointLight.at(x, y, z).color(0xFFAA33).reach(14));  // 0xRRGGBB, blocks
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

A few things that trip people up:

- Set lights from a client tick, never from a renderer. The game skips the renderer for a block just out of view, but
  its light still lands on what you can see.
- Give each group a lease, so its lights go away once your code stops calling, say when a chunk unloads. Every
  `set` renews it.
- Don't touch Luminel's classes until the loader says `luminel` is loaded, and place lights on the client's main
  thread.
- Keep your own glow for when `drawing()` is false. `group.visibility(index)` tells you how visible a light is, 1 when
  drawn whole and 0 when not, so you can fade your glow out as Luminel's fades in.

## Building

`./gradlew build` builds every version and loader and runs the tests and the repo's own checks. `node tools/audit.mjs`
audits the jars, and `.githooks/checker RepoChecks --rules` lists what the checks look for. Gradle turns on the git
hooks in `.githooks`, so every commit gets checked and every push builds first. Run `.githooks/gate` to build and audit
the commit you've checked out and record it, so pushing it afterwards doesn't redo any of that.
The tests compile every shader with glslang (`brew install glslang`); without it they skip those, and CI installs it.

To check a renderer change in a live client, [compare depth frame times and screenshots](docs/depth-benchmarks.md).

## License

Apache License 2.0 or MIT License, your pick: see `LICENSE-APACHE` and `LICENSE-MIT`.
