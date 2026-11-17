# Luminel for mod authors

One task per section; Luminel's build compiles and runs every example. Imports are left out, `Entity`, `BlockPos` and
the like are the game's classes, and the mod id is `mymod`. Leaving Veil's lights or LambDynamicLights:
[migrating.md](migrating.md).

## 1. Depending on Luminel

Compile against `dev.luminel:luminel-api`, plain Java 17 with no Minecraft or loader classes. Its one dependency,
JOML, ships with the game.

```kotlin
repositories {
    mavenLocal() // until Luminel is published: `./gradlew :luminel-api:publishToMavenLocal` in Luminel's sources
}

dependencies {
    compileOnly("dev.luminel:luminel-api:0.1.0-alpha.9")
}
```

Don't bundle or shade it: Luminel's jar carries the same classes. In your dev client, put Luminel's jar in the
run's `mods` folder (`./gradlew :luminel:<minecraft>-<loader>:build` in its sources until it is published). Declare
Luminel optional, on the client only:

```toml
# neoforge.mods.toml
[[dependencies.mymod]]
modId = "luminel"
type = "optional"
versionRange = "[0.1.0-alpha.9,0.2-alpha)"
ordering = "NONE"
side = "CLIENT"
```

In `fabric.mod.json`:

```json
"suggests": { "luminel": ">=0.1.0-alpha.9 <0.2.0-" },
"breaks": { "luminel": ["<0.1.0-alpha.9", ">=0.2.0-"] }
```

The lower bound is the version you compiled against: alphas add calls, and `LuminelApi.atLeast(major, minor)` can't
tell them apart. While Luminel is 0.x a minor version may change the API, so the range ends before 0.2. NeoForge
sorts `0.2.0-alpha.1` before `0.2`, hence `0.2-alpha`, below every 0.2 build. Fabric never enforces `suggests`, so
`breaks` holds both bounds: it breaks on either range in its list.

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

    /** Each client tick, on screen or not: a light in the middle of the block. */
    void tick(BlockPos pos) {
        light.set(List.of(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).colour(0xFFAA33)
            .reach(Light.reachOfLevel(14))));
    }

    /** As the block entity is removed: the light goes at once. */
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

- Set lights from the client tick, never from a renderer: the game skips a block entity's renderer once the block is
  out of view, but its light still falls on what you can see.
- Call `set` every tick: it renews the lease and costs under a microsecond. Luminel eases colour and intensity
  between ticks, so animate from the tick too.
- `set(List.of())` switches the lamp off. Check a light level read from the block state first, as
  `Light.reachOfLevel(0)` throws.
- Colour is `0xRRGGBB`, reach in blocks up to 32.

## 3. Strips and other groups of lights

`group.set(lights)` makes a group's lights exactly the ones given. A strip passes one segment light per straight run:

```java
/** A light strip: one segment light for each straight run. */
final class LuminelStrip {
    /** How far the light reaches from the strip, in blocks. */
    private static final float REACH = 6;

    private final LightGroup strip = LuminelApi.owner("mymod").group().lease(20);

    /** One straight run: its ends, its colour at full brightness and its brightness from 0 to 1. */
    record Run(double x1, double y1, double z1, double x2, double y2, double z2, int colour, float brightness) {
    }

    /** Each client tick: one light per run, facing out of the surface the strip lies on. */
    void tick(List<Run> runs, double nx, double ny, double nz) {
        List<Light> lights = new ArrayList<>(runs.size());
        for (Run run : runs) {
            lights.add(SegmentLight.between(run.x1(), run.y1(), run.z1(), run.x2(), run.y2(), run.z2())
                .colour(run.colour()).intensity(run.brightness()).reach(REACH).facing(nx, ny, nz));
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

- Lights are matched by index, so one that moves or changes colour keeps its place without fading. Keep the order
  stable.
- Put the line at or just over the surface; `facing` keeps light off what lies behind it. In a corner, face it along
  the sum of the two surfaces' normals and put it a quarter block out that way, so both are lit squarely.
- Dim a light with `intensity`, not its colour: the brightest are kept when there are too many.
- `group.smooth(false)` turns off the easing, for a chase or a strobe.
- `group.add(light)` returns a handle to one light, dead once the light is gone (`removed()`). Don't mix `add` and
  `set` in one group.

## 4. Spot lights

A `SpotLight` shines in a cone round its aim, full within the inner angle and fading to nothing at the outer (in
degrees, up to 90). A flashlight is given in the view's coordinates and follows a pose, so it turns with the camera
every frame:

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
group follow a pose. An entity's pose translates to its position between `xo` and `getX()` by the partial tick and
returns `!entity.isRemoved()`.

Projectiles and particles share one group with `shadows(false)`, so their lights never wait for a shadow. Each `add`s
its light as it spawns, moves it each tick with `handle.set(...)` and `remove()`s it as it goes.

On Sable's ships (1.21.1) the lamp from section 2 works aboard unchanged, shadowed by the ship.

Create's contraptions and Ponder scenes keep copies of your block entities in a level of their own, which `lightsIn`
turns away. On a moving contraption, register a `MovementBehaviour` for the lamp (`MovementBehaviour.REGISTRY`),
which Create ticks on both sides, and from its `tick`, behind `LuminelCheck.lightsIn(context.world)`, call a class
that loads only where Create and Luminel both are. Kept in `context.temporaryData`, it sets a group's light at
`context.localPos` and has it follow a pose that translates to the contraption entity between `xo` and `getX()`,
multiplies in what its `applyLocalTransforms` puts on a `PoseStack` and returns `!isRemoved()`. The light follows
bearings, pistons, gantries and trains; the contraption's blocks cast no shadows.

## 6. Flashes

`group.flash(light, ticks)` lights a light for a moment, with nothing to remove, as a muzzle flash:
`flash(PointLight.at(x, y, z).colour(0xFFC46B).reach(12), 2)`. It holds that many ticks, fades over three more and
takes its group's pose, priority and shadows.

## 7. Your own fallback

Where Luminel draws nothing, your mod keeps its own glow. `LuminelApi.drawing()` says whether light is drawn at all,
and `handle.shown()` or `group.shown(index)` how strongly a light is drawn this frame, from 0 to 1 (0 past the cap,
while it waits for its shadow, or for a kind the backend doesn't draw).

Draw your halo at `1 - shown()`, so it fades out as the light fades in, and over the light: Luminel reads each
surface's colour from the picture, so a glow already there makes the light flare. With `drawAfterLights`, Luminel
calls you once the light is on the picture, with a frame that draws coloured quads on every version:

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
        drawing = LuminelApi.drawAfterLights(frame -> halos.draw(frame.quads()));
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

- Call `drawAfterLights` once, as the client starts. Your drawing is called on the render thread while
  `drawing.called()` is true: every frame Luminel's own renderer draws, until it throws or you `remove()` it.
  Otherwise draw the halo from your own render hook.
- `corner(x, y, z, argb)` adds a corner at a place in the world, four to a quad, colours blended between them. Quads
  show from both sides, hide behind nearer blocks and fade in the game's fog. Lift one 0.002 off the face it lies on.
- `quads()` go in ahead of water and stained glass, which tint them, and write no depth, so a glow hung in mid-air
  shows behind glass farther back. `additiveQuads()` only add light. `overlayQuads()`, for a placement preview or a
  selection box, are drawn after water and glass, over them in their own colour.
- Quads are drawn back to front by their middles, so split a long one that overlaps others. Past `LitQuads.max()` a
  frame, every mod's together, the last added are dropped: add those you most want first, and ask `room(n)` before a
  shape of n quads. A placement preview asks `room(3)` and adds the faces of its block that face the camera.

When Luminel's light and each batch go on:

| Graphics | Luminel's light | `quads()` | `overlayQuads()` |
|---|---|---|---|
| Fast or Fancy | the opaque world, then water and glass | between the two | after water and glass |
| Fabulous or improved transparency, 1.21.1 to 26.2 | the same | between the two | once the level is drawn |
| Improved transparency, 26.3 | the opaque world, then water, glass and rain | between the two | after all three |
| A shader pack, with `drawUnderShaderPacks` | the pack's finished picture | after it | right after `quads()` |
| A shader pack, Veil, or nothing drawing | the pack's or Veil's, or none | your own pass | your own pass |

The opaque world is solid blocks, entities and block entities, lit at NeoForge's `AFTER_BLOCK_ENTITIES` (1.21.1),
`AfterEntities` (1.21.11) or `AfterOpaqueFeatures` (26.1, 26.2), Fabric's `BEFORE_DEBUG_RENDER`, `BEFORE_TRANSLUCENT`
or `AFTER_SOLID_FEATURES` on the same versions, and on 26.3 at the end of the main pass's solid part. Anything drawn
before that is lit as a surface. The game's fog fades the light and the quads, except under a shader pack. If
Luminel's hook into 26.3's main pass fails, everything goes on as that pass ends, over water and glass.

## 8. Shadows, fog, water and glass

Every group casts shadows unless told otherwise: a full opaque block between a light and a surface keeps the light
off it, with a soft edge. A light's own block never shadows it, so a light inside a lamp block lights the room round
it.

![A room lit magenta and cyan](images/room.jpg)
*Each pillar blocks one light or the other, so its shadows take the other light's colour.*

`group.shadows(false)` lets a group's light through walls, for many small lights moving fast. A new light waits for
its shadow before it is drawn, a few frames for a long reach. There are none beyond 48 blocks from the camera.

Luminel's own renderer fogs its light as the game fogs the surface under it, and lights water, stained glass and ice
faintly from either side, the nearest layer only, in the light's colour rather than the glass's. Particles stay
unlit. The player's `"translucents": false` leaves translucents unlit.

![A pool and a stained-glass window at night](images/translucents.jpg)
*A light sunk in a pool and one by a window, with `translucents` off (left) and on (right).*

## 9. Coloured lamps that give off game light

A lamp block's own game light, which keeps mobs away and the world lit without Luminel, turns a coloured light over
it pale. Give the light `.standingIn(true)` and the reach of its block's light level, as `Light.reachOfLevel(12)` for
level 12, and it stands in for that light.

![End rods under a pink strip](images/stand-in.jpg)
*End rods under a pink strip: pale over their warm game light (left), pink standing in for it (right).*

The light stands in for the light-giving blocks it lies in or touches, in the picture only: light levels and mob
spawning stay the game's. Even dimmed it recolours all their light, and it leaves its own block's faces with the
game's glow. Recolouring is free; a light that changes blocks more than once a second stands in for none until it
settles. Only Luminel's own renderer stands lights in (`status().standIns()`), and not in posed groups, aboard ships
or for flashes.

## 10. Shader packs

A pack that supports Luminel draws the lights itself, inside its own fog and bloom, as the backend `shaderpack`,
without shadows or stand-ins. Under other packs nothing is drawn unless the player sets `"drawUnderShaderPacks":
true`. Pack authors: [shader-packs.md](shader-packs.md).

## 11. Threads and limits

Place, change and remove lights on the client's main thread; owners and groups can be made anywhere. Off it a call
throws once Luminel has started, so a packet handler hands its work to `Minecraft.getInstance().execute(...)`.
Leaving a level removes every light, and the next `set` places them again.

At most 256 lights are drawn a frame, fewer under the player's `maxLights`: those in view first, then by priority
(`group.priority(...)`), then by how much light they add, fading in and out at the cap. A frame looks at a mod's
4,096 lights nearest the camera at most, and past 65,536 refuses its new ones.

`LuminelApi.status()` says which backend draws, which kinds of light and whether with shadows:

| Backend | When | Kinds | Shadows |
|---|---|---|---|
| `depth`, Luminel's renderer | every version and loader, by default | point, segment, spot | yes |
| `veil`, Veil's lights | 1.21.1, Veil 4.3 to 4.x, no Iris, if the player picks it | all three, roughly | Veil's |
| `shaderpack` | a shader pack that supports Luminel | point, segment, spot | no |
| `none` | nothing can draw | none | no |

## 12. When a light does not show

Three commands and a line on the F3 screen say what Luminel made of your lights last frame:

- `/luminel lights [modid]` lists the ten lights nearest the camera and why any wasn't drawn.
- `/luminel owners` counts each mod's lights placed, drawn, standing in, set aside and refused.
- `/luminel debug on` draws the lights near the camera as lines, with their reach, facing and cone: green drawn,
  yellow lost to the cap, aqua waiting for its shadow, red not drawn.

## 13. A lamp without a block entity

A block that needs only one fixed colour needs no Java: a file in your mod's assets,
`assets/mymod/luminel/lights/<name>.json`, gives it a light that stands in for its game light
([light-files.md](light-files.md)). The same file lights items, held or dropped, and entities.

## 14. Testing without the game

`dev.luminel:luminel-api-testkit` runs your Luminel code in plain unit tests: add it with `testImplementation` at
Luminel's version (`./gradlew :luminel-api-testkit:publishToMavenLocal` until it is published). `TestLuminel.start()`
stands in for Luminel: it keeps the lights your code places, `tick(n)` runs leases and flashes down, and `status(...)`
and `shown(...)` set its answers. Call `start()` before each test, on one thread. `callAfterLights(frame)` calls your
drawings, which stay from test to test until `dropAfterLights()` drops them, as Luminel drops one that throws.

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
        assertEquals(List.of(PointLight.at(4.5, 64.5, -1.5).colour(0xFFAA33).reach(Light.reachOfLevel(14))),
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
