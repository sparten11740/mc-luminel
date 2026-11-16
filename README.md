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

[docs/guide.md](docs/guide.md) is the guide for mod authors, a task a section: depending on Luminel, a lamp, a strip,
a flashlight, a light following an entity, flashes, your own fallback, shadows, moving things, shader packs and what
Luminel guarantees, each with an example the build compiles. What follows is the short form.

### Depending on Luminel

Compile against `dev.luminel:luminel-api`: the API alone, for Java 17, holding nothing of Minecraft's or a loader's,
so one jar serves every Minecraft version and loader. Never bundle or shade it, as Luminel's own jar carries the same
classes and whichever copy loads first serves every mod (Luminel warns in the log, naming the jars, when it finds a
second copy), and declare Luminel optional:

```kotlin
dependencies { compileOnly("dev.luminel:luminel-api:0.1.0-alpha.1") }
```

```toml
# neoforge.mods.toml
[[dependencies.mymod]]
modId = "luminel"
type = "optional"
versionRange = "[0.1.0-alpha.1,0.2-alpha)"
ordering = "NONE"
side = "CLIENT"
```

```json
"suggests": { "luminel": ">=0.1.0-alpha.1 <0.2.0-" }, "breaks": { "luminel": ">=0.2.0-" }
```

While Luminel is 0.x a minor version may still change the API, so pin the range to the minor you compiled against, as
above for 0.1; from 1.0, to the major (`[1.0.0-alpha,2-alpha)`, `>=1.0.0- <2.0.0-`). Each bound sits below its
version's first alpha, as Maven and Fabric both put `0.2.0-alpha.0` before `0.2.0`. Within the range, a Luminel older
than the API you compiled against lacks what came after it, so raise the lower bound to that version, or accept older
ones and ask `LuminelApi.atLeast(major, minor)` before calling what is newer.

### Placing lights

Luminel's classes are there only when it is installed, so the calls go in a class of their own, touched only once the
loader says `luminel` is loaded. A lamp's light belongs to its block entity: set from the block entity's client tick,
which runs whether the lamp is on screen or not, and taken away with it.

```java
/** A lamp's real light, through Luminel: a group of its own, set from the lamp's client tick. */
final class LampLight {
    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);  // gone a second after the last set

    /** Each client tick of the lamp's block entity, on screen or not: says where the light is and keeps it alive. */
    void tick(double x, double y, double z) {
        light.set(List.of(PointLight.at(x, y, z).colour(0xFFAA33).reach(Light.reachOfLevel(14))));  // 0xRRGGBB, blocks
    }

    /** As the block entity is removed: the light goes at once, not when the lease runs out. */
    void removed() {
        light.clear();
    }

    /** Whether real light is drawn on this client; the lamp draws its own halo when it is not. */
    static boolean drawing() {
        return LuminelApi.drawing();
    }
}
```

Call `tick` from the block entity's client ticker and `removed` from its `setRemoved()`; should neither come, as when
its chunk unloads, the lease takes the light a second after the last tick. The lamp's renderer draws its own halo while
`!luminelLoaded || !LampLight.drawing()`, or, light by light, at `1 - handle.shown()`, so that it fades out as
Luminel's light fades in.

- Set and renew lights from a client tick, never from a renderer: it is the one rule. The game culls a block entity's
  renderer by the block's own box, so a lamp just out of view would stop renewing while its light still falls on what
  is in view.
- Give lights every tick, as they change: `set` is a map write, and a light recoloured or dimmed keeps its place, its
  fade and its shadow, so there is nothing to compare first. Luminel eases each light's colour and intensity between
  ticks, frame by frame, at most a tick behind, so a lamp breathing or shifting colour a step a tick glides;
  `group.smooth(false)` draws each step as set from the next frame, for a chase or a strobe.
- Place lights only from the block entities and entities of the client's own level (`level ==
  Minecraft.getInstance().level`). A copy of the world drawn elsewhere, as a moving Create contraption or a Ponder
  scene draws one, ticks and draws copies of your block entities, whose lights would land where the copy's
  coordinates say.

### Lights that move

A light that follows an entity, a contraption or anything else moving between ticks is given in the thing's own
coordinates, and its group follows a pose that Luminel asks once a frame, just before the lights are drawn, so the
light keeps up with the thing wherever the frame falls between two ticks:

```java
/** A glow over an entity, following it smoothly between ticks, set from the entity's client tick. */
final class EntityGlow implements PoseSource {
    /** The glow in the entity's own coordinates: a block over its feet. */
    private static final List<Light> GLOW = List.of(PointLight.at(0, 1, 0).colour(0x66CCFF).reach(10));

    private final Entity entity;
    private final LightGroup glow = LuminelApi.owner("mymod").group().lease(40);

    EntityGlow(Entity entity) {
        this.entity = entity;
        glow.follow(this);
    }

    /** Each client tick of the entity, seen or not. */
    void tick() {
        glow.set(GLOW);
    }

    /** As the entity is removed. */
    void removed() {
        glow.clear();
    }

    /** Where the entity is drawn this frame: partialTick of the way from its place last tick to its place now. */
    @Override
    public boolean pose(float partialTick, Matrix4d localToWorld) {
        localToWorld.translation(lerp(partialTick, entity.xo, entity.getX()),
            lerp(partialTick, entity.yo, entity.getY()), lerp(partialTick, entity.zo, entity.getZ()));
        return !entity.isRemoved();
    }

    private static double lerp(float partialTick, double from, double to) {
        return from + (to - from) * partialTick;
    }
}
```

A contraption's pose is its own transform the same way. A Sable ship needs none (below).

### The rest of the API

- Positions are world coordinates in doubles; colours are `0xRRGGBB` as they look on a block; intensity runs
  from 0 to 1 apart from the colour, so dimming keeps the hue; reach is in blocks, at most 32.
- `SegmentLight.between(...)` is a straight run, reaching as far from its nearest point as a point light does and
  shining along its whole length, so a row of lamps is one light and the wall at its end is lit too;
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
  dropped fade; it renews the group's lease. `group.add(light)` places one light and gives its handle, to `set`,
  `remove` and read back (`handle.light()`) on its own. Both place lights in the same list of positions, so give a
  group its lights one way or the other.
- `handle.shown()`, or `group.shown(position)` for lights given at once, says how strongly a light is drawn in this
  frame, by its fade, from 0 to 1, asked from a renderer as well: 0 past the cap, while it waits for its first shadow,
  or where nothing draws, so a mod cross-fades its own fallback for just the lights missing. `handle.drawn()` is the
  short form, `shown() > 0`.
- `group.flash(light, ticks)` lights a light for a moment, with no handle to keep: drawn at full strength at once,
  it fades out by itself after that many ticks, for a muzzle flash, a spark or a spell's impact.
- `group.follow(pose)` moves a group's lights with a ship or contraption, the lights given in its own coordinates;
  `group.priority(...)` says which lights stay when there are more than the backend draws, and within a priority the
  brightest near the camera stay, by the colour's own brightness times intensity, so give a light its true colour;
  `group.lease(ticks)` takes a group's lights away when its owner stops setting or renewing it, so lights never
  outlive what holds them; a lease stands still while a single-player game is paused.
- Solid blocks stop a group's lights, as walls stop the game's own light: a full opaque block between a light and a
  surface keeps the light off it, its shadow's edge soft over about a block, as the game's smooth lighting is. A
  light's own block never shadows it, so a light set inside a lamp block lights round the lamp, and a strip lying on a
  wall lights the wall. `group.shadows(false)` lets a group's light pass walls
  to its reach; `LuminelApi.status().shadows()` says whether shadows are drawn at all on this client.
- A coloured lamp's block gives off the game's own light, which is warm white, and a coloured light over it comes out
  pale. `light.standingIn(true)` has the light stand in for the game light of the light-emitting blocks it lies in:
  where the light falls as strong as that game light, Luminel takes it out of the picture, and turns the rest of it to
  the light's hue, so a light-blue strip reads blue on the floor beside it; the warm light gives way as the light fades
  in and comes back as it fades out. Only the picture changes, never the world's light or mob spawning. Give such a
  light the reach of its block's light level, `Light.reachOfLevel(level)`. It is off unless asked for;
  `LuminelApi.status().standIns()` says whether it is drawn (under Luminel's own renderer), and `/luminel status` how
  many blocks the lights stand in for.
- Lights are placed on the client's main thread, and groups given settings there once they have had a light; owners and
  groups may be made, and groups given their settings before their first light, on any thread, as in a field holding
  `owner.group().lease(20)` set as an object is made. Calls made before Luminel starts are kept until it does, up to
  4096 lights. Leaving a level takes every light away, which is why a removed handle's light is added again. A mod has
  at most 4096 lights placed at once; past that a light is not placed and its handle comes back removed.
- `LuminelApi.drawing()` is cheap enough to ask every frame; `LuminelApi.status()` says more: which backend draws, how
  many lights it takes, which kinds of light it draws, whether a shader pack is in use, whether shadows are drawn and
  whether lights stand in for their blocks' game light.

### Stability

The API follows semantic versioning. Within a major version nothing public is removed or changed: the types Luminel
implements may gain methods, and `PoseSource`, the one interface a mod implements, never gains abstract ones. A
deprecation names its replacement and stays for at least a minor version. Before 1.0, a minor version may still change
the API, so a mod pins its range to the minor it compiled against, and every change to the API is recorded in
`luminel-api/api/luminel-api.api`, which the build holds the API to.
`LuminelApi.atLeast(major, minor)` says whether the Luminel installed carries at least that version of the API, so a mod
that supports older ones asks before calling what came later.

## Licence

Luminel is available under the Apache License 2.0 or the MIT Licence, at your choice: see `LICENSE-APACHE` and
`LICENSE-MIT`.
