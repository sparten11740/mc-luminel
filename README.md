# Luminel

Coloured light for Minecraft mods. A mod adds, moves and removes lights through one small client API, and Luminel
draws them, or tells the mod plainly that nothing on this client can, so the mod keeps its own fallback. It runs on
Minecraft 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3, on NeoForge and Fabric, with the same API everywhere.

Luminel runs on the client only: a server with it installed runs as if it were not there.

## For players

Install Luminel beside a mod that uses it. It works with Sodium and Embeddium.

`config/luminel.json`, written the first time the game starts, holds the settings:

- `"backend": "auto"` draws with Luminel's own renderer on every version. On 1.21.1, with Veil 4.3 or newer (before
  5) installed and Iris not installed, `"veil"` hands the lights to Veil's renderer instead.
- `"drawUnderShaderPacks": false` draws no light while an Iris shader pack draws the world. Luminel could only lay its
  light over the pack's finished picture, untouched by the pack's grading, bloom and fog, so it stands down and mods
  show their own fallback. `true` draws the light over the pack's picture all the same. A pack that declares
  Luminel's contract draws the light itself, inside its own lighting, fog and bloom, whatever this says.
- `"shadows": true` lets solid blocks stop light, so a lamp behind a wall leaves the room in front of it dark.
  `false` lets light pass walls to its reach, which spares the frame what shadows cost. Shadows are drawn on every
  version Luminel runs on; under Veil's lights on 1.21.1 they are Veil's own, which a light set inside a block does
  without. With Sable on 1.21.1, the blocks of its ships stop light too, Luminel's own lights' (not Veil's): a lamp in
  a ship's cabin stays inside it, and a ship passing over a lamp on the ground throws its shadow as it goes.

Shader packs that do not draw the light themselves yet can be given it: install Luminel for Shader Packs beside
Luminel and Iris, put Photon v1.4 or MakeUp Ultra Fast 9.6 from Modrinth in your `shaderpacks` folder and start the
game, then pick its "+ Luminel" copy in Iris's list; the pack you downloaded stays as it was.

Shader pack authors: [docs/shader-packs.md](docs/shader-packs.md) is the contract, one properties line, one include
([docs/luminel.glsl](docs/luminel.glsl), CC0) and one call on the block-light line.

In game, `/luminel status` says which backend draws, what its pass costs, whether a shader pack is in use and whether
shadows are drawn. `/luminel backend <id>` holds the pick to one backend and `/luminel backend auto` lets it go;
`/luminel shaderpacks draw|skip` draws or leaves out the light under a shader pack, and `/luminel shadows on|off`
turns shadows on or off, until the game restarts. To see light without another
mod, `/luminel light <colour> [reach] [intensity]` puts a light where you look (a name such as `red` or `warm`, or
`rrggbb`), `/luminel segment <colour> [length] [reach]` lays a strip of light on the face you look at, `/luminel grid
<count>` puts many round you and `/luminel clear` takes them away.

## For mod developers

### Depending on Luminel

Compile against `dev.luminel:luminel-api`: the API alone, for Java 17, holding nothing of Minecraft's or a loader's,
so one jar serves every Minecraft version and loader. Never bundle or shade it, as Luminel's own jar carries the same
classes and whichever copy loads first serves every mod (Luminel warns in the log, naming the jars, when it finds a
second copy), and declare Luminel optional:

```kotlin
dependencies { compileOnly("dev.luminel:luminel-api:0.1.0") }
```

```toml
# neoforge.mods.toml
[[dependencies.mymod]]
modId = "luminel"
type = "optional"
versionRange = "[0.1,1)"
ordering = "NONE"
side = "CLIENT"
```

```json
"suggests": { "luminel": ">=0.1.0" }, "breaks": { "luminel": ">=1.0.0" }
```

### Placing lights

Luminel's classes are there only when it is installed, so the calls go in a class of their own, touched only once the
loader says `luminel` is loaded:

```java
/** The lamp's real light, through Luminel. */
final class LampLight {
    private final LightGroup lamps = LuminelApi.owner("mymod").group().lease(20);  // gone a second after the last renew
    private LightHandle lamp;

    /** Each frame the lamp is drawn: keeps the lease and places or moves the light. */
    void drawn(double x, double y, double z) {
        lamps.renew();
        Light light = PointLight.at(x, y, z).colour(0xFFAA33).reach(Light.reachOfLevel(14));  // 0xRRGGBB, blocks
        if (lamp == null || lamp.removed()) {
            lamp = lamps.add(light);
        } else {
            lamp.set(light);
        }
    }

    static boolean drawing() {
        return LuminelApi.drawing();
    }
}

// Each frame, in the lamp's renderer:
if (!luminelLoaded || !LampLight.drawing()) { drawHalo(); }  // nothing on this client draws real light
```

- Positions are world coordinates in doubles; colours are `0xRRGGBB` as they look on a block; intensity runs
  from 0 to 1 apart from the colour, so dimming keeps the hue; reach is in blocks, at most 32.
- `SegmentLight.between(...)` is a straight run lit from its nearest point, so a row of lamps is one light, and
  `facing(nx, ny, nz)` keeps a light off what lies behind it, as a strip on a wall leaves the room behind dark.
- `SpotLight.at(x, y, z).aim(dx, dy, dz).cone(inner, outer)` shines in a cone round its aim, for flashlights,
  headlights and searchlights: full strength within `inner` degrees of the aim, fading to nothing at `outer`, at most
  90. `LuminelApi.status().draws(SpotLight.class)` says whether spot lights are drawn: a shader pack lighting its world
  with Luminel's lights itself draws none yet, so keep your own fallback for them there.
- A light at a block of a Sable ship, given that block's position in the ship's plot as a block entity aboard has it,
  is drawn where the ship shows the block, moving and turning with it, with no pose to write. The ship's blocks stop
  it as the world's do, and stop the lights round the ship too, wherever the ship goes.
- `group.set(lights)` makes a group's lights exactly those given, matched by position, so a mod need keep nothing but
  the group: a light moved, recoloured or dimmed keeps its place without fading out and in, and only lights added or
  dropped fade. It is a map write, cheap enough to give the whole list each tick, and it renews the group's lease.
  `handle.light()` gives back the light a handle draws.
- `handle.drawn()`, or `group.drawn(position)` for lights given at once, says whether a light was drawn in the last
  frame: false past the cap, while it waits for its first shadow, or where nothing draws, so a mod can show its own
  fallback for just the lights missing.
- `group.flash(light, ticks)` lights a light for a moment, with no handle to keep: drawn at full strength at once,
  it fades out by itself after that many ticks, for a muzzle flash, a spark or a spell's impact.
- `group.follow(pose)` moves a group's lights with a ship or contraption, the lights given in its own coordinates;
  `group.priority(...)` says which lights stay when there are more than the backend draws, and within a priority the
  brightest near the camera stay, by the colour's own brightness times intensity, so give a light its true colour;
  `group.lease(ticks)` takes a group's lights away when its owner stops renewing it, so lights never outlive what drew
  them.
- Solid blocks stop a group's lights, as walls stop the game's own light: a full opaque block between a light and a
  surface keeps the light off it, its shadow's edge soft over about a block, as the game's smooth lighting is. A
  light's own block never shadows it, so a light set inside a lamp block lights round the lamp, and a strip lying on a
  wall lights the wall. `group.shadows(false)` lets a group's light pass walls
  to its reach; `LuminelApi.status().shadows()` says whether shadows are drawn at all on this client.
- Lights are placed, and groups given settings, on the client's main thread; owners and groups may be made on any
  thread, as in a field set as a class loads. Calls made before Luminel starts are kept until it does, up to 4096
  lights. Leaving a level takes every light away, which is why a removed handle's light is added again. A mod has at
  most 4096 lights placed at once; past that a light is not placed and its handle comes back removed.
- `LuminelApi.drawing()` is cheap enough to ask every frame; `LuminelApi.status()` says more: which backend draws, how
  many lights it takes, which kinds of light it draws, whether a shader pack is in use and whether shadows are drawn.

### Stability

The API follows semantic versioning. Within a major version nothing public is removed or changed: the types Luminel
implements may gain methods, and `PoseSource`, the one interface a mod implements, never gains abstract ones. A
deprecation names its replacement and stays for at least a minor version. Before 1.0, a minor version may still
change the API. `LuminelApi.atLeast(major, minor)` says whether the Luminel installed carries at least that version
of the API, so a mod that supports older ones asks before calling what came later.

## Licence

Luminel is available under the Apache License 2.0 or the MIT Licence, at your choice: see `LICENSE-APACHE` and
`LICENSE-MIT`.
