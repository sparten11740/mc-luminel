# Luminel

Coloured light for Minecraft mods. A mod places point, strip and spot lights through a small client API, and Luminel
draws them, with soft shadows behind solid blocks. When nothing on the client can draw them, the API says so and the
mod keeps its own glow.

![A room of birch planks lit by a magenta and a cyan light](docs/images/room.jpg)
*A magenta and a cyan light in a closed room at night. Each pillar casts a shadow from both.*

Luminel runs on the client only, on Minecraft 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3, with NeoForge or Fabric.

## For players

Install it alongside a mod that uses it. It works with Sodium and Embeddium.

Settings are in `config/luminel.json`, written the first time the game starts:

- `backend`: `auto` draws with Luminel's own renderer. On 1.21.1 with Veil 4.3 or later (but not 5) and no Iris,
  `veil` hands the lights to Veil instead. Spot lights get their full cone from Veil 4.4. `none` draws nothing.
- `shadows`: when `true` (the default), solid blocks stop light. `false` lets it through walls and costs less.
- `drawUnderShaderPacks`: `false` (the default) draws nothing under an Iris shader pack, because Luminel could only
  paint over the pack's finished picture, untouched by its fog and bloom. Mods then show their own fallback. `true`
  draws over the pack anyway.
- `maxLights`: `auto` (the default) draws as many lights at once as the backend can, 256 with Luminel's renderer. A
  smaller number draws fewer, for a slower machine.

`/luminel status` shows which backend is drawing and what it costs, and `/luminel lights`, `/luminel owners` and
`/luminel debug on` show why a light does not ([guide](docs/guide.md#12-when-a-light-does-not-show)).
`/luminel backend`, `/luminel shadows` and `/luminel shaderpacks` override the settings until you restart. To try it
without another mod, `/luminel light red` puts a light where you look, `/luminel segment cyan` lays a strip on the face
you look at, and `/luminel clear` removes them.

### Coloured vanilla lights

Luminel's jar carries a resource pack, "Luminel: coloured vanilla lights", that gives torches, soul lanterns,
froglights, end rods and vanilla's other glowing blocks light in their own colour. It is off by default: turn it on
under Options, Resource Packs. Any resource pack can do the same for any block, a mod's included;
[docs/block-lights.md](docs/block-lights.md) has the file format.

### Shader packs

A pack that supports Luminel draws the lights itself, inside its own lighting, whatever the setting above says. For
Photon v1.4 and MakeUp Ultra Fast 9.6 there is Luminel for Shader Packs, an optional jar: install it with Luminel and
Iris, put the pack's zip from Modrinth in `shaderpacks`, start the game and pick the "+ Luminel" copy in Iris's list.
The zip itself is left alone.

If you make a shader pack, [docs/shader-packs.md](docs/shader-packs.md) explains how to support Luminel: one line in
`shaders.properties`, one include and one function call.

## For mod developers

Compile against the API jar. It holds no Minecraft or loader classes, so one jar works for every version and loader:

```kotlin
dependencies { compileOnly("dev.luminel:luminel-api:0.1.0-alpha.4") }
```

Don't bundle or shade it, since Luminel's own jar carries the same classes. Declare Luminel as an optional client
dependency, limited to the minor version you built against while it is 0.x. The [guide](docs/guide.md) has the
metadata for both loaders and more on each task.

A lamp's light, set from its block entity's client tick:

```java
/** A lamp's light through Luminel, set from the lamp's client tick. */
final class LampLight {
    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);  // gone a second after the last set

    /** Each client tick of the lamp's block entity, on screen or not. */
    void tick(double x, double y, double z) {
        light.set(List.of(PointLight.at(x, y, z).colour(0xFFAA33).reach(Light.reachOfLevel(14))));  // 0xRRGGBB, blocks
    }

    /** As the block entity is removed: the light goes at once. */
    void removed() {
        light.clear();
    }

    /** Whether light is drawn on this client; the lamp draws its own halo when it is not. */
    static boolean drawing() {
        return LuminelApi.drawing();
    }
}
```

The rules that catch people out:

- Set lights from a client tick, never from a renderer. The game skips the renderer of a block just out of view, but
  its light still falls on what you can see.
- Give each group a lease, so its lights go away when your code stops calling, as when a chunk unloads.
- Touch Luminel's classes only once the loader says `luminel` is loaded, and place lights on the client's main thread.
- Keep your own glow for when `drawing()` is false. `group.shown(index)` says how strongly a light is drawn this frame,
  from 0 to 1, so your glow can fade out as Luminel's fades in.

## Licence

Luminel is available under the Apache License 2.0 or the MIT Licence, at your choice: see `LICENSE-APACHE` and
`LICENSE-MIT`.
