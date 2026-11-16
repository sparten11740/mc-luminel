# Luminel for mod authors

How to light a mod with Luminel, one task per section. Luminel's build compiles and runs every example here
(`luminel-api/src/test/java/dev/luminel/examples`). Imports are left out. `Entity`, `BlockEntity`, `BlockPos`, `Level`
and `Minecraft` are the game's classes, and the mod id is `mymod`.

## 1. Depending on Luminel

Compile against `dev.luminel:luminel-api`, plain Java 17 with no Minecraft or loader classes. Its one dependency,
JOML, ships with the game.

```kotlin
repositories {
    mavenLocal() // until Luminel is published: `./gradlew :luminel-api:publishToMavenLocal` in Luminel's sources
}

dependencies {
    compileOnly("dev.luminel:luminel-api:0.1.0-alpha.4")
}
```

Don't bundle or shade it: Luminel's jar carries the same classes. To see the light in your dev client, put Luminel's
jar for that version and loader (`luminel-0.1.0-alpha.4+1.21.11-neoforge.jar`, say) in the run's `mods` folder. Until
Luminel is published, build it from Luminel's sources: `./gradlew :luminel:1.21.11-neoforge:build` puts it in
`build/libs`.

Declare Luminel optional, on the client only:

```toml
# neoforge.mods.toml
[[dependencies.mymod]]
modId = "luminel"
type = "optional"
versionRange = "[0.1.0-alpha.4,0.2-alpha)"
ordering = "NONE"
side = "CLIENT"
```

```json
"suggests": { "luminel": ">=0.1.0-alpha.4 <0.2.0-" }, "breaks": { "luminel": ">=0.2.0-" }
```

Until 1.0 a minor version may change the API, so the range stops at the next minor's first alpha, which Maven and
Fabric both sort before the release. From 1.0 it is the major: `[1.0.0-alpha,2-alpha)`, or `>=1.0.0- <2.0.0-`. The
lower bound is the version you compiled against, unless you check `LuminelApi.atLeast(major, minor)` before calling
anything newer.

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

Call `clientStarted` from your client setup. Section 5 says why the level matters.

## 2. A lamp block

A lamp's light belongs to its block entity. The calls to Luminel go in a class of their own:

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
- Call `set` every tick. It renews the lease, which removes the light a second after the ticks stop, and costs well
  under a microsecond per light: 4,096 lamps setting theirs every tick spend about 0.3 ms in the calls.
- Animate from the tick too. Luminel eases colour and intensity between ticks, so small steps look smooth.
- To switch the lamp off, `set(List.of())`. `Light.reachOfLevel(0)` throws, so check a level read from the block
  state before passing it.
- Colour is `0xRRGGBB`. Reach is in blocks, at most 32; `Light.reachOfLevel(14)` matches light level 14.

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

- Lights are matched by index. One that moves or changes colour keeps its place without fading; only lights added or
  dropped at the end fade. Keep the order stable.
- `facing` keeps light off whatever is behind the surface the strip lies on. In a corner, add the two surfaces'
  normals. Put the line at or just above the surface.
- Give each light its colour at full brightness and dim it with `intensity`: when there are too many lights, the
  brightest are kept.
- `group.smooth(false)` turns off the easing, for a chase or a strobe.
- `group.add(light)` returns a handle for a single light. The handle stops working once its light is gone (cleared,
  lease expired, level left), so check `removed()` and add the light again. Use `add` or `set` in a group, not both:
  `set` takes the places of lights added, and the log warns once, naming your mod.

## 4. Spot lights

A `SpotLight` shines in a cone around its aim: full strength within the inner angle, fading to nothing at the outer.
Both are in degrees from the aim, the outer at most 90. A light the player carries is given in the view's own
coordinates, and its group follows a pose that places it every frame, so the beam turns with the camera instead of a
tick behind it:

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

The pose reads the player every frame because the game makes a new one on respawn, and returning false hides the
beam. `HIGH` priority keeps the player's light when there are too many. Shader packs that draw the lights
themselves draw the cone too, and so does Veil from 4.4; Veil 4.3, which Sable carries, is bright only along the aim,
so the beam looks narrower.

## 5. Lights that move

Anything that moves between ticks works like the flashlight: give its lights in its own coordinates and have the
group follow a pose. For an entity, the pose translates to its position between `xo` and `getX()` by the partial tick
and returns `!entity.isRemoved()`. Luminel asks every frame, even when the entity's renderer is culled.

Projectiles and particles come in numbers and don't live long. Keep them in one group with `shadows(false)`: a light
with shadows waits for its shadow before it is drawn, and has it worked out again as it moves. Each one `add`s its
light as it spawns, moves it each tick with `handle.set(...)` and calls `remove()` as it goes. Positions aren't eased
between ticks, so the light steps with its projectile, by blocks for an arrow; give one that must glide a group of
its own with a pose, as above.

Sable's ships (1.21.1) need no pose. A light given at a block's position in the ship's plot, as a block entity aboard
has it, is drawn where the ship shows that block, and the ship's blocks cast shadows. So the lamp from section 2 works
on a ship unchanged.

Copies of the world are the trap. A moving Create contraption or a Ponder scene keeps copies of your block entities in
a level of its own, at positions that aren't where the copy is drawn. Only place lights in the client's own level.

So on a Create contraption the lamp from section 2 goes dark: its block entity is removed as the contraption is
assembled, and Create never ticks the copy. Create does tick a block's `MovementBehaviour` there, on the client too,
and hands it the contraption. Register one for your lamp (`MovementBehaviour.REGISTRY`) and call this from its `tick`:

```java
/** A lamp's light on a moving Create contraption, kept in the context Create hands the lamp's MovementBehaviour. */
final class ContraptionLamp implements PoseSource {
    private final AbstractContraptionEntity contraption;
    private final LightGroup light = LuminelApi.owner("mymod").group().lease(20);

    private ContraptionLamp(AbstractContraptionEntity contraption) {
        this.contraption = contraption;
        light.follow(this);
    }

    /** From MovementBehaviour.tick: a light in the middle of the block, in the contraption's coordinates. */
    static void tick(MovementContext context) {
        if (!LuminelCheck.lightsIn(context.world)) {
            return;
        }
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

This compiles against Create, so keep it in a class only loaded when Create is installed. The light turns with
bearings and rides pistons, gantries and trains alike, as the pose is the one Create draws by. The contraption's own
blocks cast no shadows, since they aren't in the level; the world's blocks do. Lights listed for blocks in resource
packs don't follow contraptions.

## 6. Flashes

`group.flash(light, ticks)` lights a light for a moment, with no handle and nothing to remove: a muzzle flash might be
`flash(PointLight.at(x, y, z).colour(0xFFC46B).reach(12), 2)`. It appears at full strength, stays that many ticks and
fades out over three more. It takes its group's pose, priority and shadows, and `set` leaves it alone.

## 7. Your own fallback

Some clients draw nothing, and there your mod keeps its own glow:

- `LuminelApi.drawing()` says whether light is drawn at all. It is false where no backend can draw, under a shader pack
  without Luminel support, and before Luminel starts. It is cheap enough to ask every frame.
- `handle.shown()`, or `group.shown(index)`, says how strongly a light is drawn this frame, from 0 to 1. It is also 0
  for a light past the cap, one waiting for its first shadow, or a kind the backend doesn't draw. `drawn()` means
  `shown() > 0`.

Draw your halo at `1 - shown()`, so it fades out as Luminel's light fades in, and draw it over Luminel's light, not
under it. Luminel reads each surface's colour from the picture, so a glow already there makes the light flare as it
fades in. Luminel calls you once its light is on the picture:

```java
/** Draws a mod's halos over Luminel's light, never under it. */
final class LuminelHalos {
    /** This version's code that draws every halo at once, from the camera's place, each at 1 - shown(). */
    interface Drawing {
        void draw(double cameraX, double cameraY, double cameraZ);
    }

    /** Called once as the client starts, where Luminel is in use. */
    static void register(Drawing halos) {
        LuminelApi.afterLights(frame -> halos.draw(frame.cameraX(), frame.cameraY(), frame.cameraZ()));
    }

    /** Whether the mod's own render hook draws the halos this frame: whenever Luminel will not call. */
    static boolean drawnInOwnPass() {
        return !LuminelCheck.active || !LuminelApi.status().afterLights();
    }
}
```

- `afterLights` is called every frame Luminel's own renderer draws, lights placed or not, on the render thread.
  `status().afterLights()` says whether it will be this frame. It is false with no backend, under Veil, and where a
  shader pack draws the lights or none are drawn; draw from your own render hook then, as without Luminel.
- In the call the game's model-view matrix is the level's view (`frame.view()`), as while block entities are drawn,
  so draw at places less the camera's.
- Draw at once; nothing collects what you submit there. That code is yours and differs by Minecraft version: a buffer
  source and `endBatch` up to 26.1, a `StagedVertexBuffer` from 26.2, in a render pass of your own on 26.3, where
  Luminel draws once the level is finished. `luminel/src/playtest/java/dev/luminel/playtest/Glow.java` draws a quad
  that way on every version.

## 8. Shadows

Every group casts shadows unless told otherwise: a full opaque block between a light and a surface keeps the light
off it, with a soft edge about a block wide. A light's own block never shadows it, so a light inside a lamp block
lights the room around it.

![A room of birch planks lit by a magenta and a cyan light](images/room.jpg)
*Each pillar blocks one light or the other, so its shadows on the back wall take the other light's colour.*

`group.shadows(false)` lets a group's light through walls, which suits many small lights moving fast. Shadows are
worked out on the CPU when a light is placed or moves, and a new light waits for its shadow before it is drawn, which
can take several frames for a long reach. Beyond 48 blocks from the camera there are none.
`LuminelApi.status().shadows()` says whether they are drawn at all.

## 9. Coloured lamps that give off game light

A lamp block usually gives off the game's own light, so mobs don't spawn near it and the world stays lit where
Luminel draws nothing. That light is warm white, and a coloured light on top of it comes out pale. Tell the light to
stand in for it:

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
*A pink light along a row of end rods. Left: over the rods' warm game light it comes out pale. Right: standing in for
that light, it keeps its colour.*

The light stands in for the light-emitting blocks it lies in or touches, though not the block just past a strip's end.
Only the picture changes: light levels and mob spawning stay as the block sets them. Give it the reach of the block's
light level. Recolouring is free, but a light that moves to other blocks more than once a second stands in for nothing
until it settles. It works under Luminel's own renderer without a shader pack (`LuminelApi.status().standIns()`), and
not for posed groups, lights aboard ships or flashes.

## 10. Shader packs

A pack that supports Luminel lights its world with Luminel's lights itself, inside its own fog and bloom. `drawing()`
is true and the backend is `shaderpack`, with every kind of light but no shadows or stand-ins. Under any
other pack Luminel draws nothing unless the player sets `"drawUnderShaderPacks": true`, so `drawing()` is false and
your fallback shows. The contract for pack authors is in [shader-packs.md](shader-packs.md).

## 11. Threads, limits and versions

Lights are placed, changed and removed on the client's main thread; owners and groups can be made anywhere. Once
Luminel has started, a call from another thread throws `IllegalStateException`, so a packet handler hands its work to
`Minecraft.getInstance().execute(...)`. Leaving a level removes every light, and the next `set` places them
again. Leases and fades pause while a single-player game is paused.

Each frame looks at a mod's 4,096 lights nearest the camera; the rest wait, kept but not drawn, and come back as
the player nears them. Past 65,536 a mod's new lights are refused. At most 256 are drawn per frame, fewer if the player
sets `maxLights`: those in view first, then by priority (`group.priority(...)`), then by how much light they add.
Lights fade over three ticks, so nothing pops at the cap.

`LuminelApi.status()` says which backend draws, which kinds of light and whether with shadows:

| Backend | When | Kinds | Shadows |
|---|---|---|---|
| `depth`, Luminel's renderer | every version and loader, by default | point, segment, spot | yes |
| `veil`, Veil's lights | 1.21.1, Veil 4.3 up to 5, no Iris, if the player picks it | all three, roughly | Veil's |
| `shaderpack` | a shader pack that supports Luminel | point, segment | no |
| `none` | nothing can draw | none | no |

The API follows semantic versioning. Within a major version nothing public is removed or changed, and `PoseSource`,
the one interface you implement, never gains a method you must write. Before 1.0 a minor version may still change the
API, hence the range in section 1. `LightEngine` is Luminel's side: never call or implement it.

## 12. When a light does not show

Three client commands show what Luminel made of your lights in the last frame:

- `/luminel lights [modid]` lists the ten lights nearest the camera with their owner, group number, kind, place,
  colour and reach, and whether they were drawn. A light that wasn't says why: nothing draws (no backend, or a shader
  pack without Luminel support), set aside among the mod's farthest past 4,096, a kind the backend doesn't draw,
  hidden by its pose, no ship holds its plot, beyond the render distance plus its reach, ranked below the backend's
  cap (in view or not), waiting for a place, or waiting for its first shadow.
- `/luminel owners` counts each mod's lights: placed, drawn, waiting for shadows, standing in, set aside past the
  4,096 nearest, and refused past 65,536. A refused light is never placed, so its handle comes back removed. Lights
  cleared by a lease running out are counted too.
- `/luminel debug on` draws each light near the camera as lines: its point or strip, its reach, its facing and a spot
  light's cone. Green was drawn, yellow lost to the cap, aqua is waiting for its shadow, red was not drawn.
  `/luminel debug off` stops it, and it is off whenever the game starts.

The F3 screen has a line too: the backend, how many lights it drew of those placed, and what its pass costs.

## 13. A lamp without a block entity

A block that only needs one fixed colour needs no Java at all. Put a file in your mod's assets, say
`assets/mymod/luminel/block_lights/lamps.json`:

```json
{
  "format_version": 1,
  "luminel:block_lights": {
    "mymod:neon_lamp": { "light_color": "#FF3B6B" }
  }
}
```

Luminel finds the block near the camera and gives it a light in the middle of the block, reaching as far as the
block's own light level and standing in for its game light, as in section 9. Block states, offsets, rods and what a
resource pack can override are in [block-lights.md](block-lights.md). Keep the API for lights that change colour at
run time, move, or belong to something that is not a block.

## 14. Testing without the game

`dev.luminel:luminel-api-testkit` runs your Luminel code in plain unit tests: add it with `testImplementation` at
Luminel's version (`./gradlew :luminel-api-testkit:publishToMavenLocal` until it is published). `TestLuminel.start()`
stands in for Luminel. It keeps the lights your code places and your groups' settings, `tick(n)` runs leases and
flashes down, and `status(...)` and `shown(...)` set what Luminel answers, at first its own renderer drawing every
light whole. The API starts once per JVM, so call `start()` before each test: the first call starts it, later ones
take every light away and reset the answers. Keep these tests on one thread.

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
