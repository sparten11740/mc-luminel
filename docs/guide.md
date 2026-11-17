# Luminel for mod authors

How to light a mod with Luminel, one task per section. Luminel's build compiles and runs every example here. Imports
are left out; `Entity`, `BlockPos`, `Level` and the like are the game's classes, and the mod id is `mymod`. For a mod
on Veil's lights or LambDynamicLights, [migrating.md](migrating.md) maps their calls to Luminel's.

## 1. Depending on Luminel

Compile against `dev.luminel:luminel-api`, plain Java 17 with no Minecraft or loader classes. Its one dependency,
JOML, ships with the game.

```kotlin
repositories {
    mavenLocal() // until Luminel is published: `./gradlew :luminel-api:publishToMavenLocal` in Luminel's sources
}

dependencies {
    compileOnly("dev.luminel:luminel-api:0.1.0-alpha.8")
}
```

Don't bundle or shade it: Luminel's jar carries the same classes. For light in your dev client, put Luminel's jar in
the run's `mods` folder (until it is published, `./gradlew :luminel:<minecraft>-<loader>:build` in its sources).

Declare Luminel optional, on the client only:

```toml
# neoforge.mods.toml
[[dependencies.mymod]]
modId = "luminel"
type = "optional"
versionRange = "[0.1.0-alpha.8,0.2-alpha)"
ordering = "NONE"
side = "CLIENT"
```

```json
"suggests": { "luminel": ">=0.1.0-alpha.8 <0.2.0-" }, "breaks": { "luminel": ">=0.2.0-" }
```

While Luminel is 0.x a minor version may change the API, so the range ends before the next minor; from 1.0 nothing
public changes within a major. The lower bound is the version you compiled against, unless you check
`LuminelApi.atLeast(major, minor)` before calling anything newer.

Luminel's classes only exist when it is installed, so ask the loader first (`ModList.get().isLoaded("luminel")` or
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

Call `clientStarted` from your client setup.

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

The block entity calls it from its client ticker and `setRemoved()`:

```java
    /** Made at the first client tick, and only where Luminel is in use. */
    private LuminelLamp light;

    /** From the block's client ticker. */
    void clientTick() {
        if (!LuminelCheck.lightsIn(getLevel())) {
            return;
        }
        if (light == null) {
            light = new LuminelLamp();
        }
        light.tick(getBlockPos());
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (light != null) {
            light.removed();
        }
    }
```

- Set lights from the client tick, never from a renderer. The game skips a block entity's renderer once the block is
  out of view, but its light still falls on what you can see.
- Call `set` every tick. It renews the lease and costs under a microsecond. Luminel eases colour and intensity between
  ticks, so animate from the tick too.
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

![A corridor with strips along its four long edges](images/strips.jpg)
*Four segment lights along a corridor's edges, each facing out of its corner.*

- Lights are matched by index: one that moves or changes colour keeps its place without fading. Keep the order
  stable.
- Put the line at or just above the surface; `facing` keeps light off whatever lies behind it. In a corner, add the
  two surfaces' normals and put the line about a quarter block out along that facing: both surfaces are then lit
  squarely rather than at a graze, and a light standing in still leaves its own block's faces alone.
- Give each light its full colour and dim it with `intensity`, as the brightest are kept when there are too many.
- `group.smooth(false)` turns off the easing, for a chase or a strobe.
- `group.add(light)` returns a handle to one light, dead once the light is gone (`removed()`). Don't mix `add` and
  `set` in one group.

## 4. Spot lights

A `SpotLight` shines in a cone round its aim: full strength within the inner angle, fading to nothing at the outer
(in degrees, up to 90). A flashlight is given in the view's coordinates and follows a pose, so it turns with the
camera every frame:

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

![Red, green and blue spot lights overlapping on a white wall](images/spot-lights.jpg)
*Three spot lights on a white wall. Where the cones overlap, the colours add up towards white.*

The pose reads the player every frame because the game makes a new one on respawn; returning false hides the beam.

## 5. Lights that move

Anything that moves between ticks works like the flashlight: give its lights in its own coordinates and have the
group follow a pose. For an entity, the pose translates to its position between `xo` and `getX()` by the partial tick
and returns `!entity.isRemoved()`.

Projectiles and particles share one group with `shadows(false)`, as a light with shadows waits for its shadow before
it is drawn. Each `add`s its light as it spawns, moves it each tick with `handle.set(...)` and `remove()`s it as it
goes. Positions aren't eased between ticks.

On Sable's ships (1.21.1) the lamp from section 2 works aboard unchanged, shadowed by the ship.

Create's contraptions and Ponder scenes keep copies of your block entities in a level of their own, so place lights
only in the client's own level. On a moving contraption your block entity is gone, but Create ticks the block's
`MovementBehaviour`, on the server and the client: register one for your lamp (`MovementBehaviour.REGISTRY`) and,
in its `tick`, call `if (LuminelCheck.lightsIn(context.world)) ContraptionLamp.tick(context);`. The check stays
outside the class, which implements Luminel's `PoseSource` and so cannot load where Luminel is missing:

```java
/** A lamp's light on a moving Create contraption, kept in the context Create hands the lamp's MovementBehaviour. */
final class ContraptionLamp implements PoseSource {
    private final AbstractContraptionEntity contraption;
    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);

    private ContraptionLamp(AbstractContraptionEntity contraption) {
        this.contraption = contraption;
        light.follow(this);
    }

    /** From MovementBehaviour.tick, behind the check: a light mid-block, in the contraption's coordinates. */
    static void tick(MovementContext context) {
        if (!(context.temporaryData instanceof ContraptionLamp)) {
            context.temporaryData = new ContraptionLamp(context.contraption.entity);
        }
        BlockPos pos = context.localPos;
        ((ContraptionLamp) context.temporaryData).light.set(List.of(PointLight.at(pos.getX() + 0.5,
            pos.getY() + 0.5, pos.getZ() + 0.5).colour(0xFFAA33).reach(Light.reachOfLevel(14))));
    }

    /** Where Create draws the contraption this frame: where its entity is, then its renderer's own transform. */
    @Override
    public boolean pose(float partialTick, Matrix4d localToWorld) {
        PoseStack local = new PoseStack();
        contraption.applyLocalTransforms(local, partialTick);
        localToWorld.translation(lerp(partialTick, contraption.xo, contraption.getX()),
                lerp(partialTick, contraption.yo, contraption.getY()),
                lerp(partialTick, contraption.zo, contraption.getZ()))
            .mul(new Matrix4d(local.last().pose()));
        return !contraption.isRemoved();
    }

    private static double lerp(float partialTick, double from, double to) {
        return from + (to - from) * partialTick;
    }
}
```

Keep it in a class loaded only when Create is installed. The light follows bearings, pistons, gantries and trains;
the contraption's own blocks cast no shadows.

## 6. Flashes

`group.flash(light, ticks)` lights a light for a moment, with nothing to remove: a muzzle flash might be
`flash(PointLight.at(x, y, z).colour(0xFFC46B).reach(12), 2)`. It holds that many ticks, fades over three more and
takes its group's pose, priority and shadows.

## 7. Your own fallback

Some clients draw nothing, and there your mod keeps its own glow:

- `LuminelApi.drawing()` says whether light is drawn at all. It is false with no backend, under a shader pack without
  Luminel support and before Luminel starts, and cheap to ask every frame.
- `handle.shown()`, or `group.shown(index)`, says how strongly a light is drawn this frame, from 0 to 1: 0 past the
  cap, while it waits for its shadow, or for a kind the backend doesn't draw.

Draw your halo at `1 - shown()`, so it fades out as Luminel's light fades in, and draw it over that light: Luminel
reads each surface's colour from the picture, so a glow already there makes the light flare. Luminel calls you once
its light is on the picture, with a frame that takes coloured quads and draws them for you on every version:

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

- Luminel calls your drawing on the render thread while `drawing.called()` is true: every frame its own renderer
  draws, an answer that holds for the whole frame. With no backend, under Veil, where a shader pack draws the lights,
  or once your drawing has thrown (Luminel logs it and stops calling), there is no call: draw the halo from your own
  render hook, as before. `drawing.remove()` stops the calls. Call `drawAfterLights` once, as the client starts: each
  call registers another drawing.
- `frame.quads().corner(x, y, z, argb)` adds a corner at a place in the world, four to a quad. Colours blend between
  corners, so alpha 0 at the outer two gives a soft edge. `frame.additiveQuads()` only adds light. Both sides of a
  quad show, nearer blocks hide it, and the game's fog fades it as it fades Luminel's light. Lift a quad a little off
  the face it lies on (0.002 will do).
- Quads go ahead of water and stained glass and write no depth, so a glow hung in mid-air shows behind such glass
  farther back.
- Which batch: a halo on a face goes in `quads()`, so water or glass in front of it tints it as it tints the face. A
  placement preview, a selection box or a marker goes in `frame.overlayQuads()`, the same quads drawn after water and
  stained glass: it shows over them in its own colour, and a window nearer than it hides it, as a block would. All
  three batches share the one cap. On 26.3, should Luminel's mixin not apply, overlay quads are drawn with `quads()`.
- Quads are drawn back to front, so add the ones you most want first: a frame draws at most `LitQuads.max()`, every
  mod's together, and past that `corner` answers false and the last added are dropped. A quad left short of four
  corners when your call returns is dropped. The order goes by each quad's middle, so a long beam beside a small glow
  may sort wrongly; split a long quad into shorter ones if they overlap.
- For anything quads cannot draw, use your own code in the same call: the model-view matrix is the level's view
  (`frame.view()`), and places are given less the camera's (`frame.cameraX()`).
- In a test, make a `LitFrame`, hand it to your drawing and read `frame.quads().size()` and `corners()`;
  `frame.overlayQuads().corners()` holds the overlay quads.

## 8. Shadows

Every group casts shadows unless told otherwise: a full opaque block between a light and a surface keeps the light
off it, with a soft edge. A light's own block never shadows it, so a light inside a lamp block lights the room around
it.

![A room of birch planks lit by a magenta and a cyan light](images/room.jpg)
*Each pillar blocks one light or the other, so its shadows on the back wall take the other light's colour.*

`group.shadows(false)` lets a group's light through walls, for many small lights moving fast. A new light waits for its
shadow before it is drawn, a few frames for a long reach. Beyond 48 blocks from the camera there are none.

## 9. Coloured lamps that give off game light

A lamp block usually gives off the game's own light too, so mobs don't spawn near it and the world stays lit without
Luminel. That warm white light turns a coloured light over it pale, so tell the light to stand in for it:

```java
/** A neon lamp whose block gives off game light; the lamp's own colour stands in for that light. */
final class NeonLamp {
    /** The light level the lamp's block gives off. */
    static final int LIGHT_LEVEL = 12;

    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);

    /** Each client tick: a light in the middle of the block, reaching as far as the block's own light. */
    void tick(BlockPos pos, int colour) {
        light.set(List.of(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).colour(colour)
            .reach(Light.reachOfLevel(LIGHT_LEVEL)).standingIn(true)));
    }

    /** As the block entity is removed. */
    void removed() {
        light.clear();
    }
}
```

![A row of end rods with a pink light, before and after standing in](images/stand-in.jpg)
*End rods under a pink light: pale over their warm game light (left), and in its own colour standing in for it
(right).*

The light stands in for the light-giving blocks it lies in or touches, in the picture only, and never lights the
faces of the block it lies in, which keep the glow the game gives them. Recolouring is free, but a light that moves
to other blocks more than once a second stands in for none until it settles. Only Luminel's own renderer stands
lights in (`status().standIns()`), and not in posed groups, aboard ships or for flashes.

## 10. Shader packs

A pack that supports Luminel lights its world with Luminel's lights itself, inside its own fog and bloom, as the
backend `shaderpack`, without shadows or stand-ins. Under other packs nothing is drawn unless the player sets
`"drawUnderShaderPacks": true`. Pack authors will find the contract in [shader-packs.md](shader-packs.md).

## 11. Threads and limits

Place, change and remove lights on the client's main thread; owners and groups can be made anywhere. A call from
another thread throws once Luminel has started, so a packet handler hands its work to
`Minecraft.getInstance().execute(...)`. Leaving a level removes every light; the next `set` places them again. Leases
and fades pause while a single-player game is paused.

At most 256 lights are drawn a frame, fewer under the player's `maxLights`: those in view first, then by priority
(`group.priority(...)`), then by how much light they add, fading in and out at the cap. Each frame looks only at a
mod's 4,096 lights nearest the camera; past 65,536 its new lights are refused.

`LuminelApi.status()` says which backend draws, which kinds of light and whether with shadows:

| Backend | When | Kinds | Shadows |
|---|---|---|---|
| `depth`, Luminel's renderer | every version and loader, by default | point, segment, spot | yes |
| `veil`, Veil's lights | 1.21.1, Veil 4.3 to 4.x, no Iris, if the player picks it | all three, roughly | Veil's |
| `shaderpack` | a shader pack that supports Luminel | point, segment, spot | no |
| `none` | nothing can draw | none | no |

## 12. When a light does not show

Three client commands, and a line on the F3 screen, show what Luminel made of your lights in the last frame:

- `/luminel lights [modid]` lists the ten lights nearest the camera and why any wasn't drawn: a kind the backend
  doesn't draw, too far away, below the cap, waiting for its shadow, or nothing drawing.
- `/luminel owners` counts each mod's lights: placed, drawn, waiting for shadows, standing in, set aside and refused.
- `/luminel debug on` draws the lights near the camera as lines, with their reach, facing and cone: green drawn,
  yellow lost to the cap, aqua waiting for its shadow, red not drawn.

## 13. A lamp without a block entity

A block that only needs one fixed colour needs no Java: a file in your mod's assets,
`assets/mymod/luminel/lights/<name>.json`, gives it a light that stands in for its game light, as
[light-files.md](light-files.md) shows. The same file lights an item while it is held or dropped, and an entity. Keep
the API for lights that change or belong to something else.

## 14. Testing without the game

`dev.luminel:luminel-api-testkit` runs your Luminel code in plain unit tests: add it with `testImplementation` at
Luminel's version (`./gradlew :luminel-api-testkit:publishToMavenLocal` until it is published). `TestLuminel.start()`
stands in for Luminel: it keeps the lights your code places, `tick(n)` runs leases and flashes down, and `status(...)`
and `shown(...)` set its answers. Call `start()` before each test, on one thread.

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
