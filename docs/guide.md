# Luminel for mod authors

Luminel draws coloured light for your mod. You place lights through a small client API, and Luminel draws them on
Minecraft 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3, on NeoForge and Fabric, or says plainly that it cannot, so you keep
the glow your mod already has. Each section below is one task.

Every Java example here is compiled against `luminel-api` and run by Luminel's build, from
`luminel-api/src/test/java/dev/luminel/examples`, so it cannot drift from the API it shows. Imports are left out; the
few classes of Minecraft's an example names (`Entity`, `BlockEntity`, `BlockPos`, `Level`, `Minecraft`) are stand-ins
there, with the game's own names for the members used. The mod id is `mymod` throughout.

1. [Depending on Luminel](#1-depending-on-luminel)
2. [A lamp block](#2-a-lamp-block)
3. [A strip, or many lights from one block entity](#3-a-strip-or-many-lights-from-one-block-entity)
4. [A flashlight or a searchlight](#4-a-flashlight-or-a-searchlight)
5. [A light that follows an entity](#5-a-light-that-follows-an-entity)
6. [Short-lived light](#6-short-lived-light)
7. [Your own fallback](#7-your-own-fallback)
8. [Shadows](#8-shadows)
9. [Moving things](#9-moving-things)
10. [Shader packs](#10-shader-packs)
11. [What Luminel guarantees](#11-what-luminel-guarantees)
12. [Coloured lamps that give off game light](#12-coloured-lamps-that-give-off-game-light)

## 1. Depending on Luminel

Compile against `dev.luminel:luminel-api`, the API alone: Java 17, nothing of Minecraft's or a loader's, so one jar
serves every Minecraft version and loader. It is not a mod, so plain `compileOnly` is right on Loom and ModDevGradle
alike, and its one dependency, JOML, comes with the game.

```kotlin
repositories {
    mavenLocal() // until Luminel is published: `./gradlew :luminel-api:publishToMavenLocal` in Luminel's sources
}

dependencies {
    compileOnly("dev.luminel:luminel-api:0.1.0-alpha.1")
}
```

Never bundle or shade it. Luminel's own jar carries the same classes, and whichever copy loads first serves every mod;
Luminel warns in the log, naming the jars, when it finds a second. To see the light in your dev client, put Luminel's
jar for that Minecraft version and loader (`luminel-0.1.0-alpha.1+1.21.11-neoforge.jar`, say) in the run's `mods`
folder.

Declare Luminel optional, on the client only:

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

While Luminel is 0.x, a minor version may still change the API, so pin your range to the minor you compiled against:
0.1 here, `[0.2.0-alpha,0.3-alpha)` and `>=0.2.0- <0.3.0-` for a mod built against 0.2. From 1.0 nothing public changes
within a major version, and the range is the major: `[1.0.0-alpha,2-alpha)` and `>=1.0.0- <2.0.0-`. Each bound is
written below its version's first alpha, as Maven and Fabric both put a version's alphas before it: `[0.1.0-alpha,0.2)`
would take 0.2's alphas, whose API may differ. Within the range, a Luminel older than the API you compiled against
lacks what came after it, so the lower bound is the version you compiled against (`0.1.0-alpha.1` above): every change
to the API comes with a new version, an alpha number while Luminel is in alphas, so that bound never admits a jar
from before a change you use. Or keep it low and ask `LuminelApi.atLeast(major, minor)` before calling what is newer.

Luminel's classes exist only where it is installed. Ask the loader first (NeoForge's
`ModList.get().isLoaded("luminel")`, Fabric's `FabricLoader.getInstance().isModLoaded("luminel")`), keep every call to
Luminel in classes of your own that the game reaches only once the loader has said yes, and settle it once:

```java
/** Whether the mod lights anything through Luminel: settled once as the client starts, asked before every call. */
final class LuminelCheck {
    /** Whether Luminel is installed and carries the API this mod was built against, 0.1; false until then. */
    static volatile boolean active;

    private LuminelCheck() {
    }

    /**
     * As the client starts, given whether the loader has the mod "luminel". Luminel's classes are touched only once
     * the loader has said yes, so the mod runs without it.
     */
    static void clientStarted(boolean installed) {
        active = installed && LuminelApi.atLeast(0, 1);
    }

    /**
     * Whether what is in that level places lights: only in the client's own level, never in a copy of the world drawn
     * elsewhere, as a moving contraption or a Ponder scene draws one, whose positions are not where it is drawn.
     */
    static boolean lightsIn(Level level) {
        return active && level == Minecraft.getInstance().level;
    }
}
```

Call `clientStarted` from your client set-up (NeoForge's `FMLClientSetupEvent`, Fabric's `onInitializeClient`); any
thread may ask `atLeast`. `lightsIn` is the check every later example makes before it places a light (section 9 says
why the level matters). Whether light is actually drawn is another question, asked each frame (section 7).

## 2. A lamp block

A lamp's light belongs to its block entity: set from the block entity's client tick and taken away with it. The calls
to Luminel live in a class of their own:

```java
/** A lamp block's light through Luminel: made by its block entity on the client, set from its client tick. */
final class LuminelLamp {
    /** The lamp's own group, leased: its light goes a second after the lamp last ticks, should nothing clear it. */
    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);

    /** Each client tick of the lamp, seen or not: its light in the middle of its block, 0xRRGGBB, reach in blocks. */
    void tick(BlockPos pos) {
        light.set(List.of(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).colour(0xFFAA33)
            .reach(Light.reachOfLevel(14))));
    }

    /** As the lamp's block entity is removed: the light goes at once, not when the lease runs out. */
    void removed() {
        light.clear();
    }

    /** How strongly the lamp's light was drawn in the last frame, from 0 (not at all) to 1 (whole). */
    float shown() {
        return light.shown(0);
    }
}
```

The lamp's block entity makes it on the client and calls it from the block's client ticker (the `BlockEntityTicker`
its block's `getTicker` gives on the client) and from `setRemoved()`:

```java
    /** The lamp's light: made at its first client tick where Luminel is in use, so never on a server. */
    private LuminelLamp light;

    /** Each tick of the client's lamp, from the block's client ticker, seen or not. */
    void clientTick() {
        if (!LuminelCheck.lightsIn(getLevel())) {
            return;
        }
        if (light == null) {
            light = new LuminelLamp();
        }
        light.tick(getBlockPos());
    }

    /** As the lamp is broken or its chunk unloads: its light goes with it. */
    @Override
    public void setRemoved() {
        super.setRemoved();
        if (light != null) {
            light.removed();
        }
    }
```

- **Set and renew from the client tick, never the renderer.** It is the one rule. The client tick runs whether the lamp
  is on screen or not. The game skips a block entity's renderer whenever the block's own box is out of view, though its
  light still falls on what is in view: renewed from the renderer, a lamp just behind the camera would go dark on the
  wall in front of it.
- **Every tick.** `set` is a map write, so giving the same light again costs nothing (section 3), and it starts the
  group's lease over. Should the lamp stop ticking without `setRemoved()`, the lease takes its light a second later.
- **Animate from the tick too.** A lamp that breathes, flickers or shifts colour gives its new colour and intensity each
  tick, and Luminel eases them between ticks, frame by frame, at most a tick behind, as every group is smooth unless
  told otherwise (`smooth(false)`, section 3). There is nothing to gain from setting lights each frame.
- **Made at the first client tick, not in the constructor.** Only there is it known that Luminel is in use and that
  this is the client's own lamp (`lightsIn`), so the integrated server's copy of the block entity, and a copy drawn in a
  contraption, never make one. A group made off the main thread may still be given its settings there, as
  `group().lease(20)` in a field does, and cleared before its first light, but its lights are the main thread's.
- A lamp switched off gives `set(List.of())`: its light fades out, and fades in again as it is switched on.
- Colour is `0xRRGGBB` as it looks on a block, reach is in blocks (at most 32), and `Light.reachOfLevel(14)` reaches as
  far as a light level of 14 does.
- A lamp whose block gives off the game's own light shows a coloured light pale over that warm white, unless the light
  stands in for it (section 12).

## 3. A strip, or many lights from one block entity

`group.set(lights)` makes a group's lights exactly those given. Give the whole list every tick, from the block entity's
client tick as the lamp does:

```java
/** An LED strip's lights: a segment light for each straight run, set as a whole from its block entity's client tick. */
final class LuminelStrip {
    /** How far the strip's light reaches from its nearest point, in blocks. */
    private static final float REACH = 6;

    private final LightGroup strip = LuminelApi.owner("mymod").group().lease(20);

    /**
     * One straight run of the strip: its ends in world blocks, the colour it shows at full brightness, 0xRRGGBB, and
     * how bright it is set, from 0 to 1.
     */
    record Run(double x1, double y1, double z1, double x2, double y2, double z2, int colour, float brightness) {
    }

    /**
     * Each client tick, seen or not: the strip's lights are exactly these, one a run in the runs' order, each facing
     * out of the face the strip lies on, (nx, ny, nz), so the room behind it stays dark.
     */
    void tick(List<Run> runs, double nx, double ny, double nz) {
        List<Light> lights = new ArrayList<>(runs.size());
        for (Run run : runs) {
            lights.add(SegmentLight.between(run.x1(), run.y1(), run.z1(), run.x2(), run.y2(), run.z2())
                .colour(run.colour()).intensity(run.brightness()).reach(REACH).facing(nx, ny, nz));
        }
        strip.set(lights);
    }

    /** As the strip's block entity is removed. */
    void removed() {
        strip.clear();
    }

    /** Whether the light of the run at that place in the list was drawn in the last frame. */
    boolean drawn(int run) {
        return strip.drawn(run);
    }
}
```

- **Matched by position.** The first light given takes the place of the group's first, the second of its second, and
  so on. A light moved, recoloured or dimmed keeps its place without fading out and in: moved, it is drawn where it is
  now from the next frame, never swept across, and its colour and intensity are eased over the tick (below). Only
  places added at the end fade in, and those past the end fade out. Keep the order stable: one place for each run.
- **Cheap every tick.** `set` is a map write, and a light equal to the one before costs nothing on screen, so there is
  nothing to compare first and no threshold to add.
- **Smooth, or hard edges.** Every group is smooth: the colour and intensity set in a tick are eased from the tick
  before's over the frames between, so a strip fading or shifting colour a step a tick glides. A chase or a strobe that
  wants each step to land at once gives its group `.smooth(false)`, and each light is drawn exactly as set from the next
  frame. Either way the lights are ranked at the cap as set, and lights added or dropped fade in and out.
- **True colours.** Give each light the colour it has at full brightness and dim it with `intensity`, never with a
  darker colour. Colour and intensity are kept apart so that dimming keeps the hue; when there are more lights than
  can be drawn, the brightest near the camera stay, by the colour's own brightness times intensity; and a shader pack
  drawing the lights itself converts the colour to its own space before multiplying by intensity, so there `0x7F0000`
  is darker than `0xFF0000` at 0.5.
- **One light for a straight run.** A segment light reaches as far from its nearest point as a point light does and
  shines along its whole length, so forty strips in a row are one light, and a wall at its end is lit too. `facing`
  keeps the room behind the face it lies on dark; a strip flush in a corner faces diagonally out of it, the two
  surfaces' outward normals added, and lights both brightest along the edge. Put the line inside what glows, at or
  just above the surface it lies on: that surface is lit round it, a face over the line is not, so your own glowing
  model keeps the brightness you draw it with.
- The group's `shown(run)` and `drawn(run)` ask of a light by the same places (section 7).
- To place and change a single light on its own, `group.add(light)` gives a handle to `set`, `remove` and read back
  (`light()`). A handle is removed for good once its light goes, cleared, past its lease or with the level left, so a
  mod holding handles asks `removed()` and adds the light again; `set` on the group does all that for you. A group's
  lights placed by `add` and by `set` share one list of places, so give a group its lights one way or the other.
  `LuminelApi.owner("mymod").clear()` takes every light of the mod away at once.

## 4. A flashlight or a searchlight

`SpotLight` shines in a cone round its aim: full strength within the inner angle, fading to nothing at the outer, each
in degrees from the aim, the outer at most 90. A light the player carries is given in the view's own coordinates, and
its group follows a pose that places it each frame, just before the lights are drawn, so the beam turns with the
camera rather than a tick behind it:

```java
/** The player's flashlight: a spot light at their eyes, turned with their view each frame. */
final class Flashlight implements PoseSource {
    /** The beam in the view's own coordinates: at the eyes, aimed along +z, which the pose turns the way they look. */
    private static final List<Light> BEAM = List.of(SpotLight.at(0, 0, 0).aim(0, 0, 1).cone(12, 25)
        .colour(0xFFF4E0).reach(24));

    private final LightGroup beam = LuminelApi.owner("mymod").group().priority(LightPriority.HIGH).lease(10);

    Flashlight() {
        beam.follow(this);
    }

    /** Each client tick while the flashlight is on. */
    void tick() {
        beam.set(BEAM);
    }

    /** As the flashlight is switched off. */
    void off() {
        beam.clear();
    }

    /** The player's eyes and view this frame, partialTick of the way from their place last tick to their place now. */
    @Override
    public boolean pose(float partialTick, Matrix4d localToWorld) {
        Entity player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        localToWorld.translation(lerp(partialTick, player.xo, player.getX()),
                lerp(partialTick, player.yo, player.getY()) + player.getEyeHeight(),
                lerp(partialTick, player.zo, player.getZ()))
            .rotateY(Math.toRadians(-player.getViewYRot(partialTick)))
            .rotateX(Math.toRadians(player.getViewXRot(partialTick)));
        return true;
    }

    private static double lerp(float partialTick, double from, double to) {
        return from + (to - from) * partialTick;
    }
}
```

- Make it as the flashlight is switched on, call `tick` each client tick while it is on, and `off` as it goes off.
  `HIGH` priority keeps the player's own light when there are more lights than can be drawn.
- The pose reads `Minecraft.getInstance().player` each frame, since the game makes a new player as you respawn or
  change dimension. It turns +z the way the camera looks, by the camera's own angles: `rotateY` by the negated
  `getViewYRot`, then `rotateX` by `getViewXRot`. A pose saying false hides the beam, which fades out.
- A searchlight on a block is a spot light set from its block entity's tick with `aim(dx, dy, dz)`. To sweep it
  smoothly, give it a pose that turns it by partial tick, as the drawbridge in section 9 turns its lamps, rather than a
  new aim each tick.
- No spot light is drawn under a shader pack that draws Luminel's lights itself (section 10), and `drawn` says so:
  keep your own beam for that case.

## 5. A light that follows an entity

A light that follows anything moving between ticks is given in the thing's own coordinates, and its group follows a
pose. Luminel asks the pose once a frame, just before the lights are drawn, whether the entity's renderer is culled or
not, so the light keeps up with the entity as it is drawn:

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

- Make a glow as the entity joins a level `lightsIn` says yes to (NeoForge's `EntityJoinLevelEvent`, Fabric's
  `ClientEntityEvents.ENTITY_LOAD`), call `tick` from its client tick and `removed` as it leaves
  (`EntityLeaveLevelEvent`, `ClientEntityEvents.ENTITY_UNLOAD`). The lease, two seconds, catches whatever slips past.
- Chain a rotation after the translation to turn the lights with the entity, as the flashlight does.

## 6. Short-lived light

`group.flash(light, ticks)` lights a light for a moment, with no handle to keep and nothing to take away:

```java
/** A gun's muzzle flash: a light lit for a moment at the muzzle, with nothing to keep or take away. */
final class MuzzleFlash {
    /** How long a flash stays lit, in client ticks, before it fades out over three more. */
    private static final int FLASH_TICKS = 2;

    private final LightGroup flashes = LuminelApi.owner("mymod").group().priority(LightPriority.HIGH);

    /** As a shot is fired, on the client, at the muzzle, in world blocks. */
    void fired(double x, double y, double z) {
        flashes.flash(PointLight.at(x, y, z).colour(0xFFC46B).reach(12), FLASH_TICKS);
    }
}
```

- A flash does not fade in: it is drawn at full strength at once (with shadows, once its shadow is worked out, as
  section 8 says of every new light), stays that many ticks (twenty a second), counted from the first frame that draws
  it, so a short flash waiting for its shadow still shows its whole time, then fades out over three. A spell's impact
  might be `flash(PointLight.at(x, y, z).colour(0x9B5CFF).reach(16), 10)`.
- It belongs to its group: it moves with the group's pose and takes its priority and shadows, and clearing the group,
  its lease running out or leaving the level takes it sooner. It has no place among the group's lights, so `set`
  leaves it alone. It counts against the 4,096 lights a mod may have placed.
- A flash called before Luminel has started, when nothing could draw it, is let go.

## 7. Your own fallback

Luminel draws nothing on some clients, and there you keep the halo, glow texture or emissive model your mod already
has. Two questions cover every case:

- `LuminelApi.drawing()`: whether light is drawn at all. False where no backend can draw, under a shader pack that does
  not draw Luminel's lights itself (unless the player has asked for the lights over it), and before Luminel starts.
  Cheap enough to ask every frame.
- `handle.shown()`, or `group.shown(position)` for lights given with `set`: how strongly this light is drawn in this
  frame, by its fade, from 0 to 1, the fade Luminel draws it at later in the frame when your renderer asks. It reads 0
  whenever `drawing()` is false, and also past the cap (more lights placed than the backend draws), while a light with
  shadows waits for its first shadow (section 8), and for a kind the backend does not draw (spot lights under a shader
  pack, section 10); it rises to 1 as the light fades in over three ticks and falls as it fades out. `handle.drawn()`
  and `group.drawn(position)` are the short form, exactly `shown() > 0`.

So the lamp of section 2 cross-fades its halo with Luminel's light:

```java
    /**
     * How strongly the lamp's renderer draws its own halo this frame, from 0 to 1: whole wherever Luminel's light is
     * missing, and fading out as that light fades in, so that neither pops.
     */
    float haloStrength() {
        return light == null ? 1F : 1F - light.shown();
    }
```

Its renderer draws the halo at `haloStrength()`, its alpha or brightness times it: whole without Luminel, in a copy of
the world (no light is made there), wherever nothing draws, and for this lamp alone when it is left out, fading as
Luminel's light takes its place. A strip asks run by run with `shown(run)`.

Draw that halo after Luminel's pass, not before. Luminel reads each surface's colour off the picture as it stands when
its pass runs, so a glow already there reads as a brighter surface in the light's own colour, and the light fading in
over it shows stronger than it will once the glow has gone: a flash as the two cross. Drawn over the lit picture, the
glow only blends with it. A block entity renderer's or an entity's translucent layer does not do: on 1.21.11 and 26.3
it is drawn before the pass, and on 1.21.1 whenever another batch follows it. Draw the halo from a render event
instead, after Luminel's handler, which is registered at NeoForge's default priority and Fabric's default phase:

| | NeoForge | Fabric |
|---|---|---|
| 1.21.1 | `AFTER_BLOCK_ENTITIES` | `BEFORE_DEBUG_RENDER` |
| 1.21.11 | `AfterEntities` | `BEFORE_TRANSLUCENT` |
| 26.1, 26.2 | `AfterOpaqueFeatures` | `AFTER_SOLID_FEATURES` |
| 26.3 | `AfterLevel` | `END_MAIN` |

Any later moment of the level does as well, and the last one (NeoForge's `AfterLevel`, `AFTER_LEVEL` on 1.21.1) at a
lower priority is after the pass on every version, and under a shader pack the player has the lights drawn over too.

## 8. Shadows

Every group casts shadows unless told otherwise: a full opaque block between a light and a surface keeps the light off
it, so a lamp behind a wall leaves the room in front of the wall dark. The shadow's edge is soft over about a block,
like the game's smooth light. A light's own block never shadows it, so a light set inside a lamp block lights round the
lamp, and a strip lying on a wall lights the wall. There is nothing to write for this.

Turn them off for a group whose light should pass walls, or for many lights moving fast, whose shadows could not keep
up:

```java
/** The glow of a spell's bolt in flight, following it as an entity's light does, without shadows. */
final class BoltGlow implements PoseSource {
    private static final List<Light> GLOW = List.of(PointLight.at(0, 0, 0).colour(0xB04CFF).reach(6));

    private final Entity bolt;
    /** No shadows: a bolt crosses a block a tick, so each bolt's shadow would be worked out again every frame. */
    private final LightGroup glow = LuminelApi.owner("mymod").group().shadows(false).lease(10);

    BoltGlow(Entity bolt) {
        this.bolt = bolt;
        glow.follow(this);
    }

    /** Each client tick of the bolt. */
    void tick() {
        glow.set(GLOW);
    }

    /** As the bolt is removed. */
    void removed() {
        glow.clear();
    }

    /** Where the bolt is drawn this frame, partialTick of the way from its place last tick to its place now. */
    @Override
    public boolean pose(float partialTick, Matrix4d localToWorld) {
        localToWorld.translation(bolt.xo + (bolt.getX() - bolt.xo) * partialTick,
            bolt.yo + (bolt.getY() - bolt.yo) * partialTick, bolt.zo + (bolt.getZ() - bolt.zo) * partialTick);
        return !bolt.isRemoved();
    }
}
```

What shadows cost, as measured on one Mac (docs/plan.md section 5):

- **On the CPU**, each light's shadow is worked out from the blocks round it, once, and again only as the light moves
  an eighth of a block or a block within its reach changes: 0.12 to 0.16 ms for a point light of reach 8, 0.35 to 0.39
  ms for a segment six blocks long. A still scene costs about 0.01 ms a frame, one light moving every frame 0.25 ms.
  The work is held to a millisecond a frame; past that, lights take turns (sixteen moving lights are each worked out
  again every few frames), and their shadows lag behind them.
- **Large reaches** cost with the cube of the reach: a point light of reach 32 takes about 17 ms, spread over some 17
  frames. A new light with shadows is not drawn until its shadow is ready, so it never shines through a wall
  meanwhile, and `drawn()` is false until then.
- **On the GPU**, a closed room lit by sixteen strip lights drew at most 0.8 ms slower at 1080p with shadows than
  without, often far less.
- Shadows fade out from 40 to 48 blocks from the camera; beyond that, light passes walls.

`LuminelApi.status().shadows()` says whether shadows are drawn at all: false where the backend draws none (a shader
pack drawing the lights itself) or the player has turned them off (`"shadows": false`, or `/luminel shadows off`), and
then every light passes walls to its reach.

## 9. Moving things

**Sable's ships** (1.21.1, where Sable runs). A light at a block of a ship, given at that block's position in the
ship's plot, which is the position a block entity aboard has as its own, is drawn where the ship shows the block,
moving and turning with it. The ship's blocks shadow it, and shadow lights in the world round the ship. So the lamp of
section 2 works aboard unchanged. Give such a group no pose: a group following a pose is placed by its pose alone,
though a light it gives at a block of a ship's plot, its pose in the plot's coordinates, is still aboard that ship and
shadowed by it. Once no ship holds the place, the light fades out.

**Things your mod moves itself.** Give the lights in the thing's own coordinates and follow a pose made from its
transform, interpolated by partial tick:

```java
/** Lamps on a drawbridge the mod swings itself: given in the bridge's own blocks, turned with it each frame. */
final class BridgeLamps implements PoseSource {
    private final LightGroup lamps = LuminelApi.owner("mymod").group().lease(20);
    /** The bridge's hinge in world blocks; its deck runs along +x from it when lowered. */
    private final double hingeX;
    private final double hingeY;
    private final double hingeZ;
    /** How far the bridge is raised about its hinge, in degrees: last tick, and now. */
    private float angleO;
    private float angle;

    BridgeLamps(double hingeX, double hingeY, double hingeZ) {
        this.hingeX = hingeX;
        this.hingeY = hingeY;
        this.hingeZ = hingeZ;
        lamps.follow(this);
    }

    /** Each client tick of the bridge: how far it is raised now, and its lamps in blocks from its hinge. */
    void tick(float raised, List<Light> lampsOnDeck) {
        angleO = angle;
        angle = raised;
        lamps.set(lampsOnDeck);
    }

    /** As the bridge is taken down. */
    void removed() {
        lamps.clear();
    }

    /** The hinge, and the deck raised partialTick of the way from last tick's angle to this one's. */
    @Override
    public boolean pose(float partialTick, Matrix4d localToWorld) {
        localToWorld.translation(hingeX, hingeY, hingeZ)
            .rotateZ(Math.toRadians(angleO + (angle - angleO) * partialTick));
        return true;
    }
}
```

A contraption of another mod is the same: a pose built from the transform it is drawn by.

**Copies of the world.** A moving Create contraption or a Ponder scene builds a level of its own, and ticks and draws
copies of your block entities in it. A copy's position is where the block sits in the copy, not where the copy is
drawn, so its light would land somewhere else entirely. Place lights only for the client's own level, as `lightsIn`
does in section 1; the copies keep their own halo (section 7).

## 10. Shader packs

Under an Iris shader pack:

- **A pack that declares Luminel's contract** lights its world with Luminel's lights itself, inside its own lighting,
  fog and bloom. `drawing()` is true, the backend is `shaderpack` and `status().shaderPack()` is true. It draws point
  and segment lights, no spot lights yet, and no shadows. Players give Photon and MakeUp Ultra Fast the contract with
  Luminel for Shader Packs, an optional jar beside Luminel.
- **Any other pack**: by default Luminel draws nothing, as it could only lay its light over the pack's finished picture,
  untouched by the pack's grading, bloom and fog. `drawing()` is false and `status().shaderPack()` true, so your
  fallback shows. A player who sets `"drawUnderShaderPacks": true` gets the light over the picture, and `drawing()` is
  true again.

Section 7's fallback covers both without a word about shader packs. To decide before placing whether a spot light will
be drawn at all:

```java
/** Whether the flashlight's beam is Luminel's on this client, or the mod's own cone of light. */
final class ShaderPackCheck {
    private ShaderPackCheck() {
    }

    /** Whether spot lights are drawn: not where nothing draws, nor under a shader pack drawing the lights itself. */
    static boolean spotsDrawn() {
        LightStatus status = LuminelApi.status();
        return status.drawing() && status.draws(SpotLight.class);
    }
}
```

The contract itself, for shader pack authors, is [docs/shader-packs.md](shader-packs.md).

## 11. What Luminel guarantees

**Stability.** The API follows semantic versioning. Within a major version nothing public is removed or changed: the
types Luminel implements (final classes, and the sealed `Light`) may gain methods, and `PoseSource`, the one interface
you implement, never gains one you must write. A deprecation names its replacement and stays at least a minor version; a
real break goes into `dev.luminel.api.v2`, with the old package kept beside it. Before 1.0 a minor version may still
change the API, so during 0.x a mod pins its range to the minor it compiled against, and from 1.0 to the major (section
1). Every change to the API's signatures is recorded in `luminel-api/api/luminel-api.api`, which the build holds the API
to. `LuminelApi.atLeast` tells you which version is installed. `LightEngine` is Luminel's own side of the API: never
call or implement it. Every Minecraft version and loader carries the same API, which Luminel's audit of its jars checks.

**Threads.** Whatever places, changes, reads back or takes away lights runs on the client's main thread, which is also
the render thread, and so does giving a group its settings once it has had a light. Making an owner or a group, giving a
group its settings before its first light, and reading the status may happen on any thread at any time, as in a field
holding `owner.group().lease(20)` set as an object is made. Before Luminel starts, on the client's first tick, calls
from any thread are kept and handed over (up to 4,096 lights); after that, a call from another thread throws
`IllegalStateException`, the integrated server's thread among them. Hand work from other threads over, as a packet
handler running off the main thread must:

```java
/** Flares the server asks for in packets, handed from the network thread to the client's main thread to be lit. */
final class ServerLights {
    /** How long a flare stays lit, in client ticks: five seconds. */
    private static final int FLARE_TICKS = 100;

    private final LightGroup flares = LuminelApi.owner("mymod").group();

    /** As the packet arrives, on the network thread: Luminel takes lights on the client's main thread alone. */
    void received(double x, double y, double z, int colour) {
        Minecraft.getInstance().execute(() -> flares.flash(PointLight.at(x, y, z).colour(colour).reach(16),
            FLARE_TICKS));
    }
}
```

**Levels and pauses.** Leaving a level takes every light away and leaves every handle removed; owners and groups keep
their settings, and `set` places the lights again at the next call. Leases, fades, flashes and the easing between ticks
stand still while a single-player game is paused. On a dedicated server Luminel never starts: calls made there are kept,
at most 4,096 lights, and never drawn, so do not make them.

**Limits.**

- A mod has at most 4,096 lights placed at once. Past that a light is not placed and its handle comes back removed;
  nothing is thrown, and the log names the mod once.
- At most 256 lights are drawn in a frame, on every backend. Past that, the lights in view come first, then those of
  higher priority (a group's `priority`, `LOW`, `NORMAL` or `HIGH`), then those adding most (the colour's brightness
  times intensity, by reach and distance), and lights fade in and out over three ticks, so nothing pops at the cap.
- Reach is at most 32 blocks, a hard edge: a longer one is cut to 32. A spot light's outer angle is above 0 and at
  most 90 degrees from its aim, its inner from 0 to the outer.
- Positions are world blocks as doubles and must be finite; intensity is held to 0 to 1; leases and flashes last at
  least a tick.

**What each backend draws.** `LuminelApi.status()` names the backend (`backend()`), the kinds of light it draws
(`kinds()`, `draws(SpotLight.class)`) and whether it draws shadows (`shadows()`).

| Backend | When | Kinds | Shadows |
|---|---|---|---|
| `depth`, Luminel's renderer | every version and loader, by default | point, segment, spot | yes, with Sable's ships |
| `veil`, Veil's lights | 1.21.1, Veil 4.3 to 5, no Iris, if the player picks it | all three, nearly | Veil's own |
| `shaderpack` | a shader pack declaring the contract | point, segment | no |
| `none` | nothing can draw | none | no |

Veil draws a segment as points half its reach apart and a spot as an area light no wider than a point, and its
shadows, its own, leave out a light set inside a block. `none` is the backend under a shader pack without the
contract, unless the player asks for the lights over it, and wherever the player has held the pick to none.

Luminel's own renderer adds each light only into the headroom a surface has left up to white, so overlapping lights
brighten towards white without clipping, and takes on each surface's own colour where the game's light shows it: a
light is dim on a dark wall but within about a block of its source, where an LED strip lights the wall it lies on in
its colour, and keeps its own colour in a room too dark for colours to show. Veil shades its own way, and a shader
pack within its own lighting.

## 12. Coloured lamps that give off game light

A lamp block gives off the game's own light, as it must: mobs do not spawn round it, crops grow by it, and the world
is lit where Luminel draws nothing. That light is warm white, and a coloured light laid over it comes out pale: a
light-blue strip beside white concrete reads pale cyan. Tell the light to stand in for its block's game light, and it
shows in its own colour:

```java
/** A neon lamp's light: its block gives off game light, and the lamp's own colour stands in for that light. */
final class NeonLamp {
    /** The light level the lamp's block gives off, as the block's properties say. */
    static final int LIGHT_LEVEL = 12;

    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);

    /** Each client tick of the lamp: its light in the middle of its block, reaching as far as the block's own. */
    void tick(BlockPos pos, int colour) {
        light.set(List.of(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).colour(colour)
            .reach(Light.reachOfLevel(LIGHT_LEVEL)).standingIn(true)));
    }

    /** As the lamp's block entity is removed. */
    void removed() {
        light.clear();
    }
}
```

- **Which blocks.** The light stands in for the light-emitting blocks that hold its point or that its stretch passes
  through, a block it only touches included, so a machine's light on its front face counts for the machine. Their
  light level is read from the world; a block giving off none is passed over. A light that lies in no such block
  stands in for nothing and is drawn as any other: `/luminel status` says how many lights stand in, for how many
  blocks, and how many of them for none.
- **What changes.** Only the picture. Where the light itself falls as strong as its block's game light, that game light
  is taken out, so the surface shows the light's own colour; what is left of it, round corners, behind the lamp and
  past the light's shadow, is turned to the light's hue at the brightness it had. Nothing is left darker than the game
  drew it in its brightest channel. The world's light, mob spawning and what other mods read stay as the block gives
  them.
- **Warm white.** A light about the colour of the game's own block light (`0xFFE2B0`, say) keeps the warmth that
  light had on each surface, under a moonlit sky too, where the game's light reads warmer than any colour laid over
  the night's blue would; the further a light's hue from it, the more it shows in its own colour, wholly from about a
  third of a channel's range off.
- **Reach.** Give the light the reach of the block's light level, `Light.reachOfLevel(level)`: past the light's reach
  the game's light keeps its own warm colour.
- **Cost.** Changing a stand-in light's colour or intensity costs nothing more than any light's, every tick if you
  like. Moving it to other blocks has the game's light round them worked out again, spread over frames, so a light
  moved from block to block more than once a second stands in for nothing until it rests. At most 256 blocks are
  stood in for at once, the nearest the camera first.
- **Where it does nothing.** Under another backend than Luminel's own renderer or a shader pack
  (`LuminelApi.status().standIns()` says), in a group that follows a pose, aboard one of Sable's ships, and for a
  flash, the game's light is drawn as it was, and the light over it as any other. It is off unless a light asks, and
  will be throughout a major version.
