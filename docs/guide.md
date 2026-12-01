# Luminel for mod authors

Luminel's build compiles and runs every example. Imports are left out, `Entity`, `BlockPos` and the like are the
game's, and the mod id is `mymod`. Coming from Veil's lights, LambDynamicLights or an earlier alpha:
[migrating.md](migrating.md).

## 1. Depending on Luminel

Compile against `dev.luminel:luminel-api`, plain Java 17; its one dependency, JOML, ships with the game.

```kotlin
repositories {
    mavenLocal() // until Luminel is published: `./gradlew :luminel-api:publishToMavenLocal` in Luminel's sources
}

dependencies {
    compileOnly("dev.luminel:luminel-api:0.1.0-alpha.12")
}
```

Don't bundle or shade it: Luminel's jar carries the same classes. For your dev client, put Luminel's jar in the
run's `mods` folder (`./gradlew :luminel:<minecraft>-<loader>:build` until it is published). Declare it optional, on
the client only:

```toml
# neoforge.mods.toml
[[dependencies.mymod]]
modId = "luminel"
type = "optional"
versionRange = "[0.1.0-alpha.12,0.2-alpha)"
ordering = "NONE"
side = "CLIENT"
```

In `fabric.mod.json`:

```json
"suggests": { "luminel": ">=0.1.0-alpha.12 <0.2.0-" },
"breaks": { "luminel": ["<0.1.0-alpha.12", ">=0.2.0-"] }
```

Start the range at the version you compiled against: `LuminelApi.atLeast` can't tell alphas apart. End it before
0.2, which may change the API. On NeoForge that bound is `0.2-alpha`, as `0.2.0-alpha.1` sorts before `0.2`. Fabric
never enforces `suggests`, so `breaks` holds both bounds.

Luminel's classes exist only where it is installed, so ask the loader first (`ModList.get().isLoaded("luminel")` or
`FabricLoader.getInstance().isModLoaded("luminel")`) and keep every call to Luminel in classes reached only after that:

```java
/** Whether this mod lights anything through Luminel. */
final class LuminelCheck {
    /** Luminel is installed and has the API this mod was built against, 0.1. */
    static volatile boolean active;

    private LuminelCheck() {
    }

    /** Called once as the client starts, with whether the loader has the mod "luminel". */
    static void clientStarted(boolean installed) {
        active = installed && LuminelApi.atLeast(0, 1);
    }

    /** Lights belong to the client's own level, never to a copy of the world drawn elsewhere. */
    static boolean lightsIn(Level level) {
        return active && level == Minecraft.getInstance().level;
    }
}
```

## 2. A lamp block

The lamp's block entity keeps its calls to Luminel in a class of their own:

```java
/** A lamp block's light, made by its block entity on the client. */
final class LuminelLamp {
    /** Leased: the light goes a second after the lamp last ticks, if nothing clears it first. */
    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);

    /** Each client tick, on screen or not: a light in the middle of the block, standing in for its game light. */
    void tick(BlockPos pos) {
        light.set(List.of(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).colour(0xFFAA33)
            .standingInFor(14)));
    }

    /** As the block entity is removed: the light fades out. */
    void removed() {
        light.clear();
    }

    /** How strongly the light was drawn this frame, from 0 to 1. */
    float shown() {
        return light.shown(0);
    }
}
```

The block entity makes one at its first client tick where `LuminelCheck.lightsIn(getLevel())`, calls
`tick(getBlockPos())` from its client ticker and `removed()` from `setRemoved()`.

- Set lights every client tick, never from a renderer: the game skips renderers out of view, but their light still
  falls in view. `set` renews the lease; Luminel eases colour and intensity between ticks, so animate from the tick.
- `set(List.of())` switches the lamp off. `Light.reachOfLevel(0)` throws, so check a level read from the block state.
- Colour is `0xRRGGBB`, reach in blocks up to 32. Luminel draws a light at 60% of its colour, so several meet short of
  white, and it fades fast: halfway to its reach it keeps about a tenth of its strength, so a wall takes the colour of
  the light nearest it. `standingInFor(14)` replaces the block's own game light of level 14, which would turn the
  light pale (section 9), and reaches as far; for a block that gives none, give `reach(...)` instead.
- A light standing in takes its brightness from the level, so give it the lamp's full colour: one darkened to match a
  dim lamp is dimmed twice.

### Block entities you don't own

From 0.1.0-alpha.17, Luminel keeps a group for each object you key it by, so lights on another mod's block entities,
or vanilla's, need no map of your own. `groupFor(key, level)` gives the same group for the same object, told apart by
identity, as long as the object lives:

```java
/** Lights on block entities this mod does not own, a group each, which Luminel keeps for them. */
final class ForeignLamps {
    private static final LightOwner OWNER = LuminelApi.owner("mymod");

    /** Each client tick of a lit block entity, on screen or not. */
    static void tick(BlockEntity lamp, int rgb) {
        BlockPos pos = lamp.getBlockPos();
        OWNER.groupFor(lamp, lamp.getLevel()).lease(10)
            .set(List.of(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).colour(rgb).reach(8)));
    }

    /** As the block entity is removed: its light goes at once. */
    static void removed(BlockEntity lamp) {
        OWNER.forget(lamp);
    }

    /** How strongly its light is drawn this frame, for a halo drawn at 1 - shown(); 0 once it is removed. */
    static float shown(BlockEntity lamp) {
        LightGroup light = OWNER.keptGroup(lamp);
        return light == null ? 0 : light.shown(0);
    }
}
```

- Give the lease every tick if that's simpler: it renews, never stacks, and leaves other settings alone.
- `forget(key)` takes the lights at once. `keptGroup(key)` looks a group up without making one, so a renderer can ask
  each frame and hears none after `forget`.
- A group whose key the game drops is cleared on a later call of any of the three, so lease it to have it go
  promptly.
- Asked with another level, `groupFor` clears the old group and makes one for the new level.
- A pose (`follow`) that holds the key keeps it alive: forget the key or let the lease end the group.

## 3. Strips and other groups of lights

`group.set(lights)` makes a group's lights exactly the ones given. A strip passes one segment light per straight run:

```java
/** A light strip: one segment light for each straight run. */
final class LuminelStrip {
    /** How far the light reaches from the strip, in blocks. */
    private static final float REACH = 6;

    private final LightGroup strip;

    /** The strip's lights belong to its level: Luminel clears them as the player leaves it, for good. */
    LuminelStrip(Level level) {
        strip = LuminelApi.owner("mymod").group(level).lease(20);
    }

    /** One straight run: its ends, its colour at each end at full brightness, and its brightness from 0 to 1. */
    record Run(double x1, double y1, double z1, double x2, double y2, double z2, int startColour, int endColour,
        float brightness) {
    }

    /** Each client tick: one light per run, facing out of the surface the strip lies on. */
    void tick(List<Run> runs, double nx, double ny, double nz) {
        List<Light> lights = new ArrayList<>(runs.size());
        for (Run run : runs) {
            lights.add(SegmentLight.between(run.x1(), run.y1(), run.z1(), run.x2(), run.y2(), run.z2())
                .colours(run.startColour(), run.endColour()).intensity(run.brightness()).reach(REACH)
                .facing(nx, ny, nz));
        }
        strip.set(lights);
    }

    /** As the block entity is removed. */
    void removed() {
        strip.clear();
    }

    /** Whether the run at that index was drawn this frame. */
    boolean drawn(int run) {
        return strip.drawn(run);
    }
}
```

![A corridor lit by orange and cyan strips](images/strips.jpg)
*Four segment lights, each a quarter block out of its corner.*

- A run's colour runs from its first end's to its second's, each place taking the colour of the run's point nearest
  it; `colour(rgb)` gives a run one. Cut a rainbow or a chase into short runs, each with the colours at its own two
  ends, and no step shows between them. Veil draws a run facing one way in its middle's colour.
- `group(level)` ties the strip to its level, `getLevel()` of its block entity: leaving the level clears it, and a
  last tick from the old level lights nothing in the next.
- Lights are matched by index: keep the order stable and one that moves or changes colour won't fade. Where lights
  come and go mid-list or pass between groups, keep them by key instead (below).
- Put the line at or just over the surface; `facing` keeps light off what lies behind it. In a corner, face it along
  the sum of the two normals, a quarter block out that way.
- Dim with `intensity`, not colour: the brightest are kept when there are too many.
- `group.smooth(false)` turns off the easing, for a chase or a strobe.
- `group.add(light)` returns a handle to one light, dead once it is gone (`removed()`). Don't mix `add` and `set` in
  one group.
- Groups need no disposing of: once you drop a cleared group, Luminel lets it go. One dropped with lights still
  placed keeps them until its lease runs out.

### Lights kept by key

From 0.1.0-alpha.23, `set(Map)` keeps each light by a key of yours instead of its index. A key given again keeps its
light whatever order the map comes in, so pieces coming and going around it never move it or fade it; a key left out
fades out. Groups that `shareKeys(true)` pass lights between them: a key one group drops and another sets before the
next frame is drawn keeps its light, with its fade, the game light it stands in for and its shadow, where a new light
would fade in over the old one fading out. Drop and set in the same place, both in your client tick or both at frame
time: a key dropped at frame time and set at the next tick fades for the frames between.

```java
/** A run of light pieces fed by one controller, whose pieces pass to another controller as runs split and join. */
final class LuminelRun {
    private final LightGroup run = LuminelApi.owner("mymod").group().lease(20).shareKeys(true);

    /** One piece of the run: the block it lies on and its colour. */
    record Piece(BlockPos pos, int rgb) {
    }

    /** Each client tick: a strip along each piece, kept by its block whatever order the pieces come in. */
    void tick(List<Piece> pieces) {
        Map<Long, Light> lights = new HashMap<>();
        for (Piece piece : pieces) {
            BlockPos pos = piece.pos();
            lights.put(pos.asLong(), SegmentLight.between(pos.getX(), pos.getY() + 0.05, pos.getZ() + 0.5,
                pos.getX() + 1, pos.getY() + 0.05, pos.getZ() + 0.5).colour(piece.rgb()).facing(0, 1, 0)
                .standingInFor(10));
        }
        run.set(lights);
    }

    /** How strongly the piece on that block was drawn this frame, for a glow of the mod's own at 1 - shown. */
    float shown(BlockPos pos) {
        return run.shownFor(pos.asLong());
    }
}
```

- Keys compare by `equals`, so give values that never change: `asLong()` of a block position, or a record of your
  own. A `BlockPos` you hold may be a mutable one.
- A light dropped waits under its key while it fades out, and at least until the next frame however many ticks the
  game catches up. Set before that frame it is kept whole; set a tick later it is still continued, faded by the
  frames between. Have the losing group drop it first: a key set while another group still holds it gets a light of its own, and the two cross as the old
  one fades, unless they lie exactly alike.
- Ask by key: `shownFor(key)` and `drawnFor(key)`; by index a keyed group answers 0. In a group sharing keys,
  `shownFor` also sees a light another group dropped until this one takes it, so your glow at `1 - shownFor` meets it.
- `continued(key)` says whether the last `set` took the key's light from one dropped, for a log line or a check.
- Lights pass only between groups alike in `shadows` and in following a pose or not, and by place only under the
  same pose. Groups that don't share keys never trade lights, so the same keys in unrelated groups are safe.
- Give a group its lights one way: a keyed `set` takes away lights given by `add` or a list, and those take keyed
  ones away.

### Lights kept by place

From 0.1.0-alpha.25 Luminel keys a light by where it lies, so groups passing lights between them need no key of
yours. In the run above, `run.setByPlace(lights)` takes a list in place of the map and keeps each light by
`LightKey.at(light)`, and `run.shownFor(LightKey.at(light))` asks after it.

- A key is the light's kind, its point or both ends, and its facing, each to a 64th of a block. Two owners working a
  strip's ends out from different corners, or giving them the other way round, get the same key, and the light carries
  on with each colour where it was. A spot keys by its place alone, so it may turn.
- Colour, intensity, reach, a spot's cone and standing in belong to the light, not its key: change them freely.
- A light that moves gets a new key each time, and fades out as a new one fades in. Key a moving light yourself or give
  it a handle; a group whose every light has moved each set for a second is logged once.
- Two lights lying alike in one list both stay, told apart by their order, and the log says so once for the group, as
  two lights at one place light it as brightly as both.
- In a group following a pose, places are the pose's own, so a contraption's lamp keeps its key as it moves. Lights
  kept by place pass only between groups following the same pose object, so give one moving thing's groups one pose.
  To pass lights between poses on purpose, key them yourself with the thing as well, as
  `record Aboard(UUID thing, LightKey at)`.
- `LightKey.at` works with `set(Map)` too, beside keys of your own; lights pass only under equal keys.

## 4. Spot lights

A `SpotLight` shines in a cone round its aim, full within the inner angle and gone at the outer (in degrees, up to
90). A flashlight, given in the view's coordinates, follows a pose to turn with the camera every frame:

```java
/** The player's flashlight: a spot light at their eyes, turned with their view every frame. */
final class Flashlight implements PoseSource {
    /** The beam in the view's own coordinates: at the eyes, aimed along +z. */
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

    /** The player's eyes and view this frame, between last tick and this one. */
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

![Red, green and blue spot lights on a white wall](images/spot-lights.jpg)
*Three spot lights, adding up towards white where they overlap.*

## 5. Lights that move

Anything that moves between ticks works like the flashlight: give its lights in its own coordinates and have the
group follow a pose. An entity's pose moves to its position between `xo` and `getX()` by the partial tick and returns
`!entity.isRemoved()`. Held and dropped torches need no Java (section 13).

Projectiles and particles share one group with `shadows(false)`, so their lights never wait for a shadow: each
`add`s its light as it spawns, moves it with `handle.set(...)` each tick and `remove()`s it as it goes.

On Sable's ships (1.21.1) the lamp works unchanged, shadowed by the ship. Create's contraptions and Ponder scenes
copy your block entities into a level of their own, which `lightsIn` turns away. Light a moving contraption's lamp
from its `MovementBehaviour`'s `tick`, at `context.localPos`, with a pose from the contraption entity's
`applyLocalTransforms`, in a class loaded only where Create and Luminel both are. Its blocks cast no shadows.

## 6. Flashes

`group.flash(light, ticks)` lights a light for a moment, with nothing to remove, as a muzzle flash:
`flash(PointLight.at(x, y, z).colour(0xFFC46B).reach(12), 2)`. It holds that many ticks, fades over three more and
takes its group's pose, priority and shadows.

## 7. Your own fallback

Where Luminel draws nothing, your mod keeps its own glow. `LuminelApi.drawing()` says whether any light is drawn,
and `handle.shown()` or `group.shown(index)` how strongly one is this frame, from 0 to 1 (0 past the cap, while it
waits for its shadow, or for a kind the backend doesn't draw).

Draw a fallback halo at `1 - shown()`: it shows past the cap and fades out as the light fades in. A glow you want
always ignores `shown()`. Draw either over the light, never under it: Luminel reads each surface's colour from the
picture, so a glow already there makes the light flare. `drawAfterLights` calls you once the light is on the picture,
after your renderers have run: they collect the halos and your drawing draws them:

```java
/** Draws a mod's halos over Luminel's light, never under it. */
final class LuminelHalos {
    private static final double INNER = 0.5;
    private static final double OUTER = 1.5;
    /** Luminel's call of the halos, or null where Luminel is not in use. */
    private static volatile LitDrawing drawing;

    /** The mod's halos: each adds its quads, at 1 - shown(). */
    interface Halos {
        void draw(LitQuads quads);
    }

    /** Called once as the client starts, where Luminel is in use. */
    static void register(Halos halos) {
        drawing = LuminelApi.drawAfterLights(frame -> halos.draw(frame.beforeTranslucents()));
    }

    /** Whether the mod's own render hook draws the halos this frame: whenever Luminel will not call. */
    static boolean drawnInOwnPass() {
        return drawing == null || !drawing.called();
    }

    /** A soft halo on the floor round a lamp: four strips, each at full colour by the lamp and gone at the edge. */
    static void floor(LitQuads quads, double x, double y, double z, int rgb, float strength) {
        if (!quads.room(4)) {
            return;
        }
        int near = Math.round(96 * strength) << 24 | rgb;
        for (int side = 0; side < 4; side++) {
            double ax = side < 2 ? -1 : 1;
            double az = side == 1 || side == 2 ? 1 : -1;
            double bx = -az;
            double bz = ax;
            quads.corner(x + ax * INNER, y, z + az * INNER, near);
            quads.corner(x + bx * INNER, y, z + bz * INNER, near);
            quads.corner(x + bx * OUTER, y, z + bz * OUTER, rgb);
            quads.corner(x + ax * OUTER, y, z + az * OUTER, rgb);
        }
    }
}
```

- Call `drawAfterLights` once, as the client starts. Luminel calls your drawing on the main thread every frame its own
  renderer draws, until it throws or you `remove()` it, and `drawing.called()` says so for the whole frame, so any of
  your renderers may ask; otherwise draw the halo from your own render hook. Once your drawing has thrown or been
  removed, `called()` stays false.
- `corner(x, y, z, argb)` adds a corner in the world, four to a quad. From 0.1.0-alpha.16,
  `cornerFromCamera(dx, dy, dz, argb)` takes one from the camera along the world's axes, as a block entity renderer's
  pose stack places it. Quads show from both sides and hide behind nearer blocks. One may lie exactly on a block's
  face: Luminel draws quads a hair nearer than they lie, at most a 32nd of a block, so at most that much of one behind
  a surface shows.
- `beforeTranslucents()` blend by their alpha; `additiveBeforeTranslucents()` only add light, for a glow over dark
  surfaces. Blend the fallback halo of a light that stands in: where it shows, the block's own game light is still on
  the floor, and blending turns it the light's colour where adding washes it out towards white.
- Both are drawn before water and glass, which tint them; as they write no depth, even glass farther back covers a
  glow hung in mid-air. `afterTranslucents()`, for a placement preview or a selection box, are drawn after them, so
  they show over water and glass. Before 0.1.0-alpha.24 the three were `quads()`, `additiveQuads()` and
  `overlayQuads()`, which still work.
- Quads are drawn back to front by their middles, so split a long one that overlaps others. Past `LitQuads.max()` a
  frame, every mod's together, the last added are dropped: add those you want most first, and ask `room(n)` before a
  shape of n quads, as a placement preview asks `room(3)` for the faces of its block the camera sees.

When Luminel's light and each batch go on:

| Graphics | Luminel's light | `beforeTranslucents()` | `afterTranslucents()` |
|---|---|---|---|
| Fast or Fancy | the opaque world, then water and glass | between the two | after water and glass |
| Fabulous or improved transparency, 1.21.1 to 26.2 | the same | between the two | once the level is drawn |
| Improved transparency, 26.3 | the opaque world, then water, glass and rain | between the two | after all three |
| A shader pack, with `drawUnderShaderPacks` | the pack's finished picture | after it | right after the others |

The opaque world is solid blocks, entities and block entities. Anything your mod draws itself before the light goes on
is lit too, and so is anything drawn after water and glass that writes depth. Draw markers that must stay unlit as
`afterTranslucents()`.

## 8. Shadows, fog, water and glass

Every group casts shadows unless told otherwise: a full opaque block between a light and a surface keeps the light
off it, with a soft edge. A light's own block never shadows it, so a light inside a lamp block lights the room round
it. With Luminel's own renderer, light through stained glass or panes takes the glass's colour, and tinted glass
stops it. Slabs, stairs and snow stop light by their shapes, and so do closed doors and trapdoors, though the game's
own light passes them.

![A room lit magenta and cyan](images/room.jpg)
*Each pillar's shadow from one light takes the other's colour.*

`group.shadows(false)` lets a group's light through walls, for many small lights moving fast. A new light waits for
its shadow, a few frames for a long reach. Shadows end 48 blocks from the camera.

Luminel's own renderer fogs its light and quads by the game's fog, except under a shader pack. It lights water,
stained glass and ice faintly from either side, the nearest layer only, unless the player sets `"translucents":
false`. It lights particles and the player's hand too, never brighter than full daylight makes them, but flames and
sparks keep their own glow. Your mod's particles are lit too, as long as the game draws them with its own particle
shader or pipelines.

![A pool and a stained-glass window at night](images/translucents.jpg)
*A light sunk in a pool and one by a window, with `translucents` off (left) and on (right).*

## 9. Coloured lamps that give off game light

A lamp block's own game light turns a coloured light over it pale, so section 2's lamp stands in for it with
`standingInFor(level)`, at the reach of its block's light level. It stands in for the light-giving blocks it lies in
or touches, in the picture only: light levels and mob spawning stay the game's. Their light takes the lamp's colour
as far as the lamp's reach, so a room's far corners are lit dimly in its colour; at the reach of the block's level
that is all of it. Its own block's faces keep their glow. The block's light level sets how bright that light is and
how far it spreads, so pass the light's full colour: `colour(0xFFAA33).standingInFor(7)` is a level-7 lamp in orange,
and a colour darkened for level 7 is dimmed twice. A darker colour or lower intensity dims it further, as for a
pulsing lamp. A run whose colour changes along it stands in by the colour of each part, so a chase's dark tail looks
as a dark lamp would. What it lights takes its colour as under a real lamp: under a red one a diamond
sword goes dark. Art drawn full-bright, as glowing sign text or a screen, keeps its look where it shows brighter than
a white block beside it, and holds still while the game's lamps flicker; dimmer art, and an item in a glow item frame,
take the colour like any surface. A light that changes blocks more than once a second stands in for none until it
settles. Only Luminel's own renderer stands lights in (`status().standIns()`), and not in posed groups, aboard ships
or for flashes.

![End rods under a pink strip](images/stand-in.jpg)
*End rods under a pink strip: pale over their warm game light (left), pink standing in for it (right).*

## 10. Shader packs

A pack that supports Luminel draws the lights itself, inside its own fog and bloom, as the backend `shaderpack`,
without shadows or stand-ins. Under other packs nothing is drawn unless the player sets `"drawUnderShaderPacks":
true`. Pack authors: [shader-packs.md](shader-packs.md).

## 11. Threads and limits

Place, change and remove lights on the client's main thread; owners and groups can be made anywhere. Off it a call
throws once Luminel has started, so hand a packet's work to `Minecraft.getInstance().execute(...)`. Leaving a level
removes every light; the next `set` places them again, unless the group was made for that level (`group(level)`),
which places none from then on. One made for any other object than the client's level, a server's say, places
nothing, and the log says so once.

Luminel's own renderer reads a surface's facing off the depth, which at 4K on a 24-bit depth is a degree or two out
by 20 blocks, so it takes a block's face within a few degrees of square for square: a modded block's face sloped 3 to
10 degrees is lit as if flat. Entities in the air keep their own facing.

At most 256 lights are drawn a frame, fewer if the player sets `maxLights`: those in view first, then by priority
(`group.priority(...)`), then by how much light they add, fading at the cap. A frame looks at most at a mod's 4,096
lights nearest the camera; past 65,536 it refuses new ones.

`LuminelApi.status()` says which backend draws, which kinds of light and whether with shadows:

| Backend | When | Kinds | Shadows |
|---|---|---|---|
| `depth`, Luminel's renderer | by default | point, segment, spot | yes |
| `veil`, Veil's lights | 1.21.1, Veil 4.3 to 4.x, no Iris, if the player picks it | all three, roughly | Veil's |
| `shaderpack` | a shader pack that supports Luminel | point, segment, spot | no |
| `none` | nothing can draw | none | no |

## 12. When a light does not show

Three commands, a call and a line on the F3 screen say what Luminel made of your lights last frame:

- `/luminel lights [modid]` lists the ten lights nearest the camera, each with its place key, and why any wasn't
  drawn.
- `group.whyFor(key)` says how a light kept by key or place fared in the last frame: drawn, new, waiting for its
  shadow, past the cap, not drawable, waiting under its key, another level, or none. It is for logs and checks: draw
  your fallback by `shownFor`, as from a renderer `whyFor` is a frame behind, and more answers may come.
- `/luminel owners` counts each mod's lights placed, drawn, standing in, set aside and refused.
- `/luminel debug on` draws the lights near the camera as lines, with their reach, facing and cone: green drawn,
  yellow lost to the cap, aqua waiting for its shadow, red not drawn.
- The F3 line names the backend, counts the lights drawn of those placed, and for Luminel's own renderer gives what
  its pass costs the GPU each frame (average and worst), how long the processor took to hand the frame to the GPU
  (`draw`: long here while the GPU is fast means the driver made it wait) and what Luminel's work costs the processor.
  On macOS the pass is timed only while the F3 screen is open, or for 30 seconds after `/luminel status` (so ask
  twice), and timing it makes each timed frame wait for the GPU, so a frame rate read with F3 open on a Mac runs a
  little low.

## 13. A lamp without a block entity

A block that needs only one fixed colour needs no Java: a file in your mod's assets,
`assets/mymod/luminel/lights/<name>.json`, gives it a light that stands in for its game light
([light-files.md](light-files.md)). The same file lights items, held or dropped, and entities.

## 14. Testing without the game

`dev.luminel:luminel-api-testkit` runs your Luminel code in plain unit tests: add it with `testImplementation` at
Luminel's version (`./gradlew :luminel-api-testkit:publishToMavenLocal` until it is published). `TestLuminel.start()`
takes Luminel's place: it keeps the lights your code places, `tick(n)` runs leases and flashes down, and `status(...)`
and `shown(...)` set its answers. Call `start()` before each test, on one thread. `enterLevel(level)` and
`leaveLevel()` move the client between levels, for groups made for one. `callAfterLights(frame)` calls the drawings
handed over since `start()`, which drops those of earlier tests, and `TestLuminel.cornersBeforeTranslucents(frame)`
reads their quads' corners back in the world.

```java
class LuminelLampTest {
    private final LightOwner mymod = LuminelApi.owner("mymod");
    private TestLuminel luminel;

    @BeforeEach
    void startLuminel() {
        luminel = TestLuminel.start();
    }

    @Test
    void theLampLightsItsBlockUntilItStopsTicking() {
        LuminelLamp lamp = new LuminelLamp();
        lamp.tick(new BlockPos(4, 64, -2));
        assertEquals(List.of(PointLight.at(4.5, 64.5, -1.5).colour(0xFFAA33).standingInFor(14)),
            luminel.lights(mymod));
        assertEquals(1F, lamp.shown());
        luminel.tick(20);
        assertEquals(List.of(), luminel.lights(mymod), "gone a second after the last tick");
    }

    @Test
    void theLampKnowsWhenNothingIsDrawn() {
        luminel.status(LightStatus.none());
        LuminelLamp lamp = new LuminelLamp();
        lamp.tick(new BlockPos(4, 64, -2));
        assertEquals(0F, lamp.shown());
    }
}
```
