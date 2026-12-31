# Luminel for mod authors

If your lamp always glows the same color, you can [give it a light with a JSON file](#13-a-lamp-without-a-block-entity).
You can do the same for a torch in a player's hand or an item on the ground.

For a lamp that changes color, a strip that pulses, or a flashlight that follows the camera, use the Java API.
Start with [a single lamp](#2-a-lamp-block). It shows how to place a light, keep it alive, and clean it up when the
block disappears.

- [Group lights into strips and animate them](#3-strips-and-other-groups-of-lights)
- [Keep your own glow when Luminel can't draw a light](#7-your-own-fallback)
- [Keep Minecraft's block light from washing out your colors](#9-colored-lamps-that-give-off-game-light)
- [Find out why a light is missing](#12-when-a-light-does-not-show)
- [Test your integration without Minecraft](#14-testing-without-the-game)

The build compiles the Java examples against this version of Luminel. They omit imports and use `mymod` as a
placeholder for your mod ID. Types like `Entity` and `BlockPos` come from Minecraft.

Already using Veil's lights or LambDynamicLights? See the [migration guide](migrating.md).

## 1. Depending on Luminel

Add the Java 17 API from Maven Central to your compile classpath. The Luminel mod supplies the same
classes at runtime.

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    compileOnly("dev.luminel:luminel-api:1.0.0")
}
```

Put the Luminel jar for your Minecraft version and loader in your dev client's `mods` folder. Leave the API out of
your own jar, including any shaded dependencies.

On CurseForge, mark Luminel as **required** so the launcher installs it alongside your mod. In your loader metadata,
make it **optional** on the client. That lets your mod run on a dedicated server and lets players who install it
by hand play without Luminel.

For Forge or NeoForge on Minecraft 1.20.1, use the Forge jar and add this entry to `META-INF/mods.toml`,
replacing `mymod` with your mod ID. Luminel 1.2.0 supports both loaders starting at 47.1.
If you target only Forge 47.4.28 or later, you can lower the Luminel minimum to 1.1.0.

```toml
[[dependencies.mymod]]
modId = "luminel"
mandatory = false
versionRange = "[1.2.0,2-alpha)"
ordering = "NONE"
side = "CLIENT"
```

For NeoForge on Minecraft 1.21.1 or later, add this entry to `neoforge.mods.toml`.
On Minecraft 26.1 and 26.1.1, use `[1.2.5,2-alpha)`. On 26.4, use `[1.2.6,2-alpha)` for the OpenGL crash fix.
On 26.4.1, use `[1.6.0,2-alpha)`, the first version that supports it.

```toml
# neoforge.mods.toml
[[dependencies.mymod]]
modId = "luminel"
type = "optional"
versionRange = "[1.0.0,2-alpha)"
ordering = "NONE"
side = "CLIENT"
```

For Fabric, add these fields to `fabric.mod.json`. The `suggests` entry is a hint. The `breaks` entry
enforces the range. For both lower bounds, use `1.1.0` on Minecraft 1.20.1 and `1.2.5` on 26.1 and 26.1.1.
On 26.4 and 26.4.1, use `1.2.6` for both to include the OpenGL and Improved Transparency fixes.

```json
"suggests": { "luminel": ">=1.0.0 <2.0.0-" },
"breaks": { "luminel": ["<1.0.0", ">=2.0.0-"] }
```

### What happens if a player updates Luminel?

Players can leave Luminel out or install a compatible 1.x release. If you start using a newer API,
raise the lower bound to the version you compile against. The upper bounds exclude 2.0.0 prereleases.
A plain upper bound of `2` on Forge or NeoForge would let `2.0.0-alpha.1` through.

`LuminelApi.atLeast(1, 0)` checks only the major and minor numbers. It also accepts 1.0 alphas and later
majors, so let the loader enforce the range. If you need to identify one exact build, use
`LuminelApi.version().equals(Optional.of("1.2.0"))`. This returns false if the version is missing.

The 1.x compatibility promise covers the types in `dev.luminel.api` and `dev.luminel.testkit`.
It excludes the internal `dev.luminel.api.engine` subpackage, which can change in any release.
Use the same version of the API and test kit in your build.

If you switch on `Light`, `LightState` or `AbstractLightGroup`, include a `default` branch so new light
shapes, states or group types in a minor release have somewhere to go. `LightPriority` keeps its three
values through 1.x, and `PoseSource` stays a functional interface.

### Check once at startup

Ask the loader whether Luminel is installed before calling its API. The example assumes the loader
enforces the range above. If you check versions yourself, pass `true` only for a compatible version.

Keep the rest of the integration in classes you load only after this check. The second check, in `lightsIn`, keeps
a lamp in a schematic preview from lighting up the player's world.

```java
/** Checks whether this client can use the integration. */
final class LuminelCheck {
    static volatile boolean active;

    private LuminelCheck() {
    }

    /** Call once at startup with the loader's result for the mod ID "luminel". */
    static void clientStarted(boolean installed) {
        active = installed && LuminelApi.atLeast(1, 0);
    }

    /** Skips copies of the world such as schematic previews. */
    static boolean lightsIn(Level level) {
        return active && level == Minecraft.getInstance().level;
    }
}
```

Call `clientStarted` once from your loader's client entry point.

- **Forge and NeoForge** — In `FMLClientSetupEvent`, call `LuminelCheck.clientStarted(ModList.get().isLoaded("luminel"))`.
- **Fabric** — In your `ClientModInitializer`, call
  `LuminelCheck.clientStarted(FabricLoader.getInstance().isModLoaded("luminel"))`.

## 2. A lamp block

Imagine an orange lamp that gives off level-14 block light. Put its Luminel calls in a small helper. Each tick,
the helper puts a point light at the center of the block. The 20-tick lease gives the light a second to expire if
the block stops ticking without a removal callback.

```java
/** One lamp's light, created on its first client tick. */
final class LuminelLamp {
    /** Expires after 20 ticks without an update. */
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Centers the light in the block and replaces its level-14 glow. */
    void tick(BlockPos pos) {
        light.set(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).color(0xFFAA33)
            .standsInFor(14));
    }

    /** Starts the fade when the block entity goes away. */
    void removed() {
        light.clear();
    }

    /** Returns the lamp's visibility this frame, from 0 to 1. */
    float visibility() {
        return light.visibility(0);
    }
}
```

Now wire the helper into the block entity. Create it on the first client tick that passes `lightsIn`, and clear its
light in `setRemoved()`. The renderer can use `haloStrength()` to fill in any glow that's missing while the light
fades in. [Section 7](#7-your-own-fallback) shows how to draw that halo.

```java
/** Client lighting for a lamp block entity. */
class LampBlockEntity extends BlockEntity {
    /** Created on the first client tick with Luminel active. */
    private LuminelLamp light;

    /** Updates the light from the block's client ticker. */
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

    /** Returns full halo strength when the lamp has no visible light. */
    float haloStrength() {
        return light == null ? 1F : 1F - light.visibility();
    }
}
```

Have your block's `getTicker` call `clientTick()` on the client. **Keep the light updated even when the lamp is behind
you.** Minecraft can skip rendering the lamp while its light still falls on the wall in front of you. That's why
the tick owns the light. Each `set` renews the lease, and Luminel eases color and intensity between ticks.

A few choices make a big difference to how the lamp looks.

- **Color.** Pass the full `0xRRGGBB` color. Darkening the orange to match the block's light level would dim it twice.
- **Reach.** For a lamp that emits block light, `standsInFor(14)` matches the reach of level 14 and replaces the warm
  light that would otherwise wash out the orange. You can override the distance by calling `reach(...)` afterward.
  For a block that emits no light, use `reach(...)` alone. Reach is measured in blocks, up to 32. For a spot light
  it goes [up to 96](#lighting-a-large-place).
- **Falloff.** Luminel starts at 60% of the supplied color so overlapping lights have room to brighten. Halfway to
  the edge, only about a tenth of the strength remains. On a wall between two lamps, the nearer lamp sets the tone.
  You can [make it gentler](#brighter-far-from-the-lamp).
- **Off.** Call `set(List.of())` to switch off the lamp. If you read the level straight from the block state,
  `standsInFor(0)` also gives you an unlit lamp.

### Brighter far from the lamp

A lamp in a big cave can wash out the rock beside it while the far end stays dark. Lower `falloff` on a point or spot
light and more of its light gets there, as in `PointLight.at(x, y, z).reach(32).falloff(0.25F)`.

| `falloff` | Light left halfway to the reach |
| --- | --- |
| 1, the default | 11% |
| 0.75 | 17% |
| 0.5 | 25% |
| 0.25 | 38% |
| 0 | 56% |

At the lamp itself nothing changes, and the light still ends at its reach.

If you made the lamp stronger with [`countsAs`](#merging-distant-lights), lower that too. `countsAs(9)` makes a lamp
shine like nine. That lights up a wall halfway to the reach, but it washes out the rock beside the lamp. With
`falloff(0)`, `countsAs(2)` makes the wall about as bright, and the rock keeps its color.

Not every player sees this. A shader pack needs the `luminel.glsl` of Luminel 1.8 or later. Older ones draw the usual
falloff, so a light with a lowered `countsAs` looks dimmer there. Veil makes the whole light brighter, also right beside
the lamp.

`falloff` is new in Luminel 1.8. To use it, compile against `dev.luminel:luminel-api:1.8.0` and
[raise your lower bound](#what-happens-if-a-player-updates-luminel) to 1.8.0, or your mod crashes on older versions.

### Block entities you don't own

Suppose you're adding light to a vanilla block entity. You don't need a field on the block entity or a map of your
own. Pass the object to `groupFor(key, level)` and Luminel will give you the same group each time.

```java
/** Keeps one light group per block entity without adding a field to the block entity. */
final class ForeignLamps {
    private static final LightOwner OWNER = LuminelApi.owner("mymod");

    /** Updates a lit block entity each client tick, even off screen. */
    static void tick(BlockEntity lamp, int rgb) {
        BlockPos pos = lamp.getBlockPos();
        OWNER.groupFor(lamp, lamp.getLevel()).lease(10)
            .set(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).color(rgb).reach(8));
    }

    /** Releases the group immediately and lets any visible light fade out. */
    static void removed(BlockEntity lamp) {
        OWNER.forget(lamp);
    }

    /** Returns the lamp's visibility, or 0 after removal. Draw its halo at 1 - visibility. */
    static float visibility(BlockEntity lamp) {
        return OWNER.existingGroup(lamp).map(group -> group.visibility(0)).orElse(0F);
    }
}
```

Use the **block entity itself** as the key. Luminel compares object identity here. It rejects numbers, strings and
records. A `BlockPos` is allowed, but creating a new one each tick would give you a new group each time.

- Set the lease and other options each time you look up the group. Renewing a lease restarts the timer. If the lease
  expires or the player leaves the level, the next call creates a fresh group. Passing a different level also clears
  the old group.
- In your renderer, use `existingGroup(key)` to look up the group without creating one. Call `forget(key)` when the
  block entity goes away. The next lookup immediately returns an empty `Optional`. Lights already on screen
  fade over three ticks.
- For a [keyed group](#lights-kept-by-key), use `keyedGroupFor(key, level)` and `existingKeyedGroup(key)`. The same
  object can own one of each kind. One call to `forget` clears both.
- If the log says `made a group of lights for a level that is not the client's`, check the argument order.
  Both `groupFor` and `keyedGroupFor` take the block entity first and its client level second. Java
  accepts either order because both parameters have type `Object`.

If the game drops its last reference to the key, Luminel cleans up on a later lookup or removal. A short lease
keeps that delay bounded. A pose you pass to `follow` can itself hold the key alive. If you skip the lease, call
`forget` explicitly.

## 3. Strips and other groups of lights

For a strip that turns a corner, use one segment per straight run. Every tick, build the list of runs and pass it
to `group.set(lights)`. The list describes the entire strip for that tick. A single light works the same way with
`set(light)`.

```java
/** One segment light per straight run of the strip. */
final class LuminelStrip {
    /** How far the light reaches from the strip, in blocks. */
    private static final float REACH = 6;

    private final LightGroup strip;

    /** Binds the strip to its level so late ticks cannot light the next world. */
    LuminelStrip(Level level) {
        strip = LuminelApi.owner("mymod").newGroup(level).lease(20);
    }

    /** A straight run with a color at each end and an overall intensity from 0 to 1. */
    record Run(double x1, double y1, double z1, double x2, double y2, double z2, int startColor, int endColor,
        float brightness) {
    }

    /** Points every run away from its mounting surface on each client tick. */
    void tick(List<Run> runs, double nx, double ny, double nz) {
        List<Light> lights = new ArrayList<>(runs.size());
        for (Run run : runs) {
            lights.add(SegmentLight.between(run.x1(), run.y1(), run.z1(), run.x2(), run.y2(), run.z2())
                .colors(run.startColor(), run.endColor()).intensity(run.brightness()).reach(REACH)
                .facing(nx, ny, nz));
        }
        strip.set(lights);
    }

    /** Clears the strip when the block entity goes away. */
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
*Each of the four segments sits a quarter block out from its corner.*

### Shape, color and brightness

Place the line on the surface or just above it. Use `facing` to keep the light off the back of the surface.
For a corner, add the two face normals and move the line a quarter block along that direction.

Use `color(rgb)` for a solid strip or `colors(start, end)` for a gradient. Each point on the wall picks up the
color of the nearest point on the segment. To make a rainbow, split the strip into shorter runs and match the
colors where the ends meet. Veil uses the midpoint color for a segment that faces one way.

To dim the whole strip, lower `intensity`. Very dark RGB values leave so few steps per channel that dimming the
color itself can shift the hue. To fade just one end, give that end a darker color. Luminel uses the brighter
end when it ranks lights. Intensity tops out at 1. For a segment that represents several lights, see
[`countsAs`](#merging-distant-lights).

### Choosing a group

- **Stable list.** `newGroup(level)` matches lights by index. Keep the order steady and you can move a segment or
  change its color without restarting its fade. Pass the block entity's `getLevel()` so a late tick from a world
  you've just left can't put a strip in the next one.
- **Changing list.** If removing the middle piece would shift all the others by one, give the pieces
  [keys](#lights-kept-by-key).
- **Independent lights.** Use `owner.newHandleGroup()` when lights come and go one at a time. Keep the handle from
  `add(light)`. Update it with `handle.set(...)`, query `visibility()` or `state()`, and call `remove()` when you're
  done. Once `removed()` returns true, the handle is finished.

An empty list or map removes the lights placed by `set` and lets [flashes](#6-flashes) finish.
Use `clear()` to remove the flashes too.

Clear a group before dropping your last reference to it. Otherwise its lights stay until the lease expires.
Without a lease, they stay until the player leaves the level and Luminel logs a warning once per mod.
A cleared group needs no further cleanup.

### Lights kept by key

Imagine removing the second piece of a strip. The third piece is still on the same block, even though its index
has changed. Give each piece a stable key and `owner.newKeyedGroup()` will keep track of it across edits.

Pass a map to `set`. Map order doesn't matter. A key that's still there keeps its light, and a missing key fades out.
Here, the key is the packed position of the block that holds the piece.

```java
/** A controller can pass pieces to another controller when a run splits or joins. */
final class LuminelRun {
    private final KeyedLightGroup<Long> run = LuminelApi.owner("mymod").<Long>newKeyedGroup().lease(20).shareKeys(true);

    /** A piece identified by its block, with its current color. */
    record Piece(BlockPos pos, int rgb) {
    }

    /** Updates each piece by block position so the order can change between ticks. */
    void tick(List<Piece> pieces) {
        Map<Long, Light> lights = new HashMap<>();
        for (Piece piece : pieces) {
            BlockPos pos = piece.pos();
            lights.put(pos.asLong(), SegmentLight.between(pos.getX(), pos.getY() + 0.05, pos.getZ() + 0.5,
                pos.getX() + 1, pos.getY() + 0.05, pos.getZ() + 0.5).color(piece.rgb()).facing(0, 1, 0)
                .standsInFor(10));
        }
        run.set(lights);
    }

    /** Returns the piece's visibility. Draw its glow at 1 - visibility. */
    float visibility(BlockPos pos) {
        return run.visibility(pos.asLong());
    }
}
```

Unlike the object you pass to `groupFor`, a light's key uses `equals`. Pick an immutable value, such as a
`BlockPos` packed with `asLong()` or a record of your own. A `BlockPos` itself can be mutable. Luminel logs a
warning once if a key's hash changes after you set it.

**Moving a light between groups.** If a long strip splits in two, you can move half its lights to a new group
without making them blink. Enable `shareKeys(true)` on both groups, drop the keys from the old group first,
then set them in the new group before the next frame. The lights keep their fade, shadows and the block light
they stand in for. Do both updates together, either in the client tick or during the same frame.

A dropped key stays available while its light fades, at least until the next frame even if the game catches up
on several ticks. If you wait a frame, the new group picks up the fade where it left off. If you set the key
before the old group drops it, you can get two lights that crossfade unless they coincide exactly.

- Use `visibility(key)` or `drawn(key)` to check a piece. With shared keys, `visibility` includes a dropped light
  waiting for pickup, so a fallback at `1 - visibility` still tracks it.
- `continued(key)` tells you whether the last `set` picked up a dropped light. It's handy in a test or a log.
- Both groups need the same shadow setting. Either both follow a pose or neither does. Keys based on position
  also require the same pose object.
- Keys are private by default, so two signs with separate groups can each use `0` for their first lamp.
  When moving a light between groups, use the same key in both. Each shared key must identify one light
  across your entire mod. For example, pair the sign's ID with the lamp number. Groups that share keys
  can pick up a matching light anywhere in the level.
- If either group keeps its keys private, Luminel warns once per mod when one group leaves a key out of
  `set` and another reuses it while the old light is waiting. The lights must share a block in the same
  coordinate space. Removing a light with `clear()` or `owner.forget(sign)` skips this warning, so you
  can replace a sign while its lights fade. If both groups share keys, a separate warning tells you
  which settings prevented the handoff.

### Lights kept by place

For a fixed strip, the shape itself often makes a good key. Create a `KeyedLightGroup<LightKey>` and call
`set(LightKey.byPlace(lights))`. You can still build a list and look up a single piece with
`visibility(LightKey.at(light))`.

A place key includes the kind of light and its position or endpoints. For points and segments it also
includes the facing. A spot light can turn in place without changing its key. Luminel rounds coordinates
and each component of the facing direction to the nearest 1/64.

A segment has the same key whichever end you start from. For a gradient, give the colors in the same order
as the endpoints. To keep the gradient in place, reverse the colors when you reverse the endpoints.

Color, intensity, reach, falloff, cone angle, stand-in settings, count and smoothing can all change without affecting
the key. Iterating the map from `byPlace` visits the lights in the order you supplied them. If two lights share
a place, they get distinct keys. `LightKey.at(light)` gives you the key of the first light at that place.
Both contribute to brightness, so the group warns once about duplicates.

**For moving lights**, use a handle or a key of your own. Moving an endpoint far enough to change a place key
starts a new light while the old one fades. If every light in a group keeps changing keys for a second, check the
log for a warning.

A group that follows a pose uses local coordinates. A lamp bolted to a moving contraption keeps its key as the
contraption moves. Share one pose object across the contraption's groups to pass lights between them by place.
For a deliberate handoff between different poses, include the object's identity in your own key, for example
`record Aboard(UUID thing, LightKey at)`. A `KeyedLightGroup<Object>` can mix your keys with `LightKey.at`.
Only equal keys match.

### Flicker and pulse

A slow pulse looks good when Luminel eases the brightness between ticks. A failing tube should cut out in a single
frame. You can get both effects on the same sign.

Keep the group smooth and call `smooth(false)` on the failing tube. Luminel smooths a light only when both the
light and its group allow it. Use `group.smooth(false)` if you want the whole sign to switch at once.

```java
/** The sign pulses in unison except for one failing tube. */
final class NeonSign {
    private final KeyedLightGroup<Piece> tubes = LuminelApi.owner("mymod").<Piece>newKeyedGroup().lease(20);

    /** The tube and position along it identify a light. */
    record Piece(int tube, int piece) {
    }

    /** Updates the pulse each client tick. The failing tube skips smoothing. */
    void tick(BlockEntity sign, Map<Piece, SegmentLight> pieces, int failing) {
        long time = sign.getLevel().getGameTime() + 1; // the time the next frames show
        float breath = breath(time + 1); // smooth lights get there a tick late
        long seed = sign.getBlockPos().asLong();
        float buzz = dropsOut(seed, failing, time) ? 0.15F
            : breath(time) * (0.92F + 0.08F * noise(seed, failing, time));
        Map<Piece, Light> lights = new HashMap<>();
        pieces.forEach((piece, light) -> lights.put(piece,
            piece.tube() == failing ? light.intensity(buzz).smooth(false) : light.intensity(breath)));
        tubes.set(lights);
    }

    /** Varies brightness between 0.5 and 1 over four seconds. */
    static float breath(long time) {
        return 0.75F + 0.25F * (float) Math.sin(Math.floorMod(time, 80) * Math.PI / 40);
    }

    /** Checks for a dropout every four ticks. */
    static boolean dropsOut(long sign, int tube, long time) {
        return noise(sign, tube, -1 - time / 4) < 0.2F;
    }

    /** Returns the same value from 0 to 1 on every client for this sign, tube and step. Dropouts use negative steps. */
    static float noise(long sign, int tube, long step) {
        long hash = sign * 0x9E3779B97F4A7C15L + tube * 0xC2B2AE3D27D4EB4FL + step;
        hash = (hash ^ hash >>> 30) * 0xBF58476D1CE4E5B9L;
        hash = (hash ^ hash >>> 27) * 0x94D049BB133111EBL;
        return ((hash ^ hash >>> 31) >>> 40) / (float) (1 << 24);
    }
}
```

**Keeping the glow in sync.** The two offsets in `tick` account for when Minecraft advances the clock. If the
ticker reads time 100, the renderer will see 101.

| What you're drawing | Sample time in the ticker | Why |
|---|---|---|
| A tube with `smooth(false)` | `getGameTime() + 1` | The next frame shows the value you just set. |
| A smooth tube | `getGameTime() + 2` | The light takes another tick to reach that value. |

The renderer already sees the new time, so it doesn't need the first offset. If several tubes sputter together,
disable smoothing on all of them or some will take an extra tick to go dark.

**Choosing a clock.** Use the block entity's client ticker and the level's game time to keep players in sync.
The example hashes the sign position, tube and time. Each sign gets its own pattern, and every client and your
renderer can reproduce it. If you don't need that agreement, the block entity's tick count avoids jumps backward
when the server lags.

The block entity ticker, game time and leases pause together when the game pauses or you use `/tick freeze`.
A client tick listener can keep running behind the pause screen. If you use one, run at the start of the tick
(`START_CLIENT_TICK` on Fabric, `TickEvent.ClientTickEvent` with `Phase.START` on Forge or NeoForge 47.1,
and `ClientTickEvent.Pre` on newer NeoForge versions). An end-of-tick listener can run after Luminel
and put smooth lights a tick behind.

**Animating a sign.** Change intensity to make a tube flicker. Removing it and adding it back starts a fade.
For lettering that writes itself, start all the pieces at intensity 0 and brighten them in order. Stretching a
segment would move its endpoint in visible steps, 20 times a second. It can also change the place key or stop
the light from standing in for its block as it moves.

A dark tube keeps its place while there's room. At the light cap, intensity affects the ranking, so it can lose
its slot and have to fade back in. Consider `group.priority(LightPriority.HIGH)` for a sign that needs continuity.

Keep deep flashes to three per second or fewer for players who are sensitive to flashing lights. The example
checks for dropouts every four ticks and varies the buzz by less than a tenth. Luminel doesn't enforce a limit.

## 4. Spot lights

A flashlight needs to turn as soon as the player looks around, even between ticks. Define a `SpotLight` at the
origin, aim it along local +Z, then use a pose to put it at the player's eyes each frame.

In `cone(12, 25)`, the beam stays at full strength within 12° of its aim and fades to zero at 25°. Both angles
are in degrees and can be as large as 90°.

```java
/** A flashlight that follows the player's eyes and turns with the camera. */
final class Flashlight implements PoseSource {
    /** The beam starts at the eyes and points along local +Z. */
    private static final List<Light> BEAM = List.of(SpotLight.at(0, 0, 0).aim(0, 0, 1).cone(12, 25)
        .color(0xFFF4E0).reach(24));

    private final LightGroup beam = LuminelApi.owner("mymod").newGroup().priority(LightPriority.HIGH).lease(10);

    Flashlight() {
        beam.follow(this);
    }

    /** Keeps the beam alive while the flashlight is on. */
    void tick() {
        beam.set(BEAM);
    }

    /** Clears the beam when the player switches off the flashlight. */
    void off() {
        beam.clear();
    }

    /** Interpolates the eye position and view direction for this frame. */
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
*The three beams blend toward white where they overlap.*

### Shining through an image

With `spot.mask(SpotMask.of("mymod:textures/mask/bat.png"))` your spot light shines through a PNG, like a slide in a
projector. The file comes from your mod's assets or a resource pack, so players can swap it.

White lets the light through, black stops it and colors tint it. Transparent pixels stop the light too, so a black
shape on a transparent background gives you no light at all. Draw what you want to see lit in white.

![An orange star and blue bars thrown over each other on a wall](images/masks.jpg)
*Two lamps, one image each. Where both let light through, their colors add up to white.*

- **Size.** `angle(20)` makes the image's longer side span 20° to each side of the aim. If you leave it out, the image
  spans the cone's outer angle. The cone still fades the light toward its edge. To keep the corners bright, use a
  cone that's wider than the image, like `cone(30, 45)` around `angle(20)`.
- **Around the image.** By default the area around the image stays dark (`outside(0)`), so a white emblem stands alone.
  With `outside(1)` it's fully lit, so a black shape stands in a bright circle.
- **Lamps that give off block light.** `outside` also sets how far the lamp's color takes over its block's own light. An
  emblem in the dark leaves that light warm. Close to a wall it can wash the emblem out, so give such a lamp a dim block
  light or none.
- **Which way is up?** On a wall the image stands upright. On the floor its top points north, and on the ceiling it
  points south. Pick another direction with `up(dx, dy, dz)`. In a group that follows a pose the image turns and tilts
  with it, smoothly and without flipping. Changing `up` on client ticks moves it 20 times a second.

You can also make the image in code. `draw` asks you for the color of every pixel as `0xAARRGGBB`, starting at the top
left. If you already have the pixels in an array, pass `(x, y) -> pixels[y * width + x]`.

Make the mask once and keep it, best in a constant of a class you load while the game starts, at the latest in your
client setup (`FMLClientSetupEvent` or your `ClientModInitializer`). Luminel then gets its shaders for masks ready
behind the loading screen. If the first mask comes later, its light shows a plain beam for a few seconds, and the game
stutters while the shaders compile: for up to 0.4 seconds on an RTX 5090, and for several seconds on a Mac with OpenGL.

Masks have their price in two places:

- **At the start.** On an RTX 5090 laptop the first start after an update takes 13 seconds longer with a mask, and later
  starts take as long as before. On a Mac with OpenGL every start takes one to two seconds longer.
- **In a frame.** Eight lamps with masks add 0.02 ms in a typical scene, on the same laptop at 1080p. Among hundreds
  of lights a single one in view adds 0.6 ms, or half of that at quarter light detail.

```java
/** A lamp shining a ring on the floor below it. */
final class RingLamp {
    /** Drawn once and shared by every lamp. */
    private static final SpotMask RING = SpotMask.draw(64, 64, RingLamp::pixel).angle(20);

    /** Call it from your client setup. It loads the class and with it the mask. */
    static void load() {
    }

    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Keeps the ring on the floor on each client tick. */
    void tick(double x, double y, double z) {
        light.set(SpotLight.at(x, y, z).cone(30, 45).reach(16).mask(RING));
    }

    /** White on the ring, transparent everywhere else. */
    private static int pixel(int x, int y) {
        double fromMiddle = Math.hypot(x - 31.5, y - 31.5);
        return fromMiddle > 20 && fromMiddle < 28 ? 0xFFFFFFFF : 0;
    }
}
```

If Luminel can't draw the image, you get the plain beam. That happens when the file is missing, and also for a moment
while a new image loads. `LuminelApi.status().spotMasks()` tells you if the current renderer draws masks at all.
To find out what happened to one light's image, run `/luminel lights`.

### Showing the beam in the air

Your spot light can also light up the air it passes through, like a flashlight in a dusty room. Set how thick the air
looks with `haze`, from 0 (clear, the default) to 1 (dense fog):

```java
/** A ceiling lamp whose beam shows in the air. */
final class DustyLamp {
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Shines down through slightly dusty air on each client tick. */
    void tick(double x, double y, double z) {
        light.set(SpotLight.at(x, y, z).cone(18, 28).reach(16).haze(0.3F));
    }

    /** Whether to draw your own beam, because Luminel shows none right now. */
    boolean drawsOwnBeam() {
        return !LuminelApi.status().haze();
    }
}
```

![Three lamps in a row, their beams from faint to strong](images/beam-strengths.jpg)
*The same lamp with `haze` at 0.1, 0.3 and 1.*

Start at 0.3 and look at it in the dark. A beam never hides more than half of what's behind it, even at 1.

Walls stop the beam where they stop the light. An [image](#shining-through-an-image) cuts it into shafts, and stained
glass colors it.

![A window of nine panes thrown on a wall, its shafts crossing the room](images/beam-window.jpg)
*A lamp with a window mask. You see the image on its way to the wall.*

A beam starts in a point. That looks odd on a lamp with a wide lens, most of all with a narrow cone. Give the lens's
radius in blocks with `lens`, up to 2, and the beam starts that wide:

```java
/** A searchlight whose beam starts as wide as its lens. */
final class Searchlight {
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Shines east from the middle of its lens on each client tick. */
    void tick(double x, double y, double z) {
        light.set(SpotLight.at(x, y, z).aim(1, -0.1, 0).cone(10, 14).reach(32).haze(0.3F).lens(0.3F));
    }
}
```

![The same lamp twice, its beam starting in a point and as wide as the lens](images/beam-lens.jpg)
*The same lamp without and with `lens`.*

Put the light in the middle of the lens, not behind it. `lens` changes nothing about the light on your blocks.

A few things to know:

- **Look from the side.** You see a beam best from there. If you look straight into the lamp, you see rays around
  it, not a cone. Your own flashlight shows you almost nothing of its beam.
- **Distance.** A beam fades out as its lamp gets 40 to 48 blocks away from the camera, even if it shines right past
  you. The beam of a lamp that [reaches past 32 blocks](#lighting-a-large-place) stays. Minecraft's fog hides beams like
  everything else.
- **Water and glass.** Seen through water or glass, a beam is dimmer. Stained glass colors a beam that shines through
  it, but not one you only see through it.
- **Name tags.** A beam behind a name tag brightens the tag too.
- **Your own quads.** With Fabulous graphics, [quads](#textured-quads) from `afterTranslucents()` lie on top of beams.
- **Shadows.** All lights with shadows share one limited space, with a beam or without. About 50 lights with a reach of
  32 fit at once, or about 120 with a reach of 24. Slabs, stairs and other partial blocks take up more of it. With some
  in every light's reach, only 15 to 20 lights with a reach of 32 fit. The rest still light up your blocks, but without
  shadows and without a beam. `/luminel lights` tells you which ones. With `group.shadows(false)` a light needs no space
  and keeps its beam, but both go straight through walls.
- **Cost.** On an RTX 5090 laptop at 1080p, one beam in view makes a frame 0.13 ms longer. Eight make it 0.25 ms longer
  and forty 0.8 ms.

Players can turn beams off with **Light Beams** in Luminel's settings or with `/luminel beams off`.
`LuminelApi.status().haze()` is `false` then, and also under a shader pack or while Veil draws the lights. If your mod
has a beam of its own, that's the time to draw it, as `drawsOwnBeam` above does.

### Lighting a large place

A stadium or a quarry needs lamps that shine farther than 32 blocks. A spot light's `reach` goes up to 96:

```java
/** A mast lamp: a narrow beam for the middle of the field and an ordinary one for the ground below. */
final class MastLamp {
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Shines east from the top of the mast on each client tick. */
    void tick(double x, double y, double z) {
        light.set(List.of(
            SpotLight.at(x, y, z).aim(1, -0.5, 0).cone(10, 22).reach(96).countsAs(14),
            SpotLight.at(x, y, z).aim(1, -1.2, 0).cone(20, 45).reach(32).countsAs(150)));
    }

    /** Whether the narrow beam is dark, because its shadows aren't ready or there's no room for them. */
    boolean isDark() {
        return light.state(0) == LightState.WAITING_FOR_SHADOW;
    }
}
```

![A field with stands at night, lit from six masts](images/far-lamps.jpg)
*A field about 100 blocks wide with six of these masts.*

Light gets weak over such distances, so raise `countsAs` until the ground looks right. If the ground near the lamp
washes out, lower its [`falloff`](#brighter-far-from-the-lamp) and use less `countsAs`. Aim for the middle of the place
and light the ground near the mast with an ordinary lamp. When many lamps switch on at once, the last ones follow after
two or three seconds.

These lamps never shine through a wall, however far away you stand. Each needs a lot of the space that all lights with
shadows share, the more the wider its cone. **So keep the cone narrow.** A wide one doesn't reach as far either:

| Outer angle | Reach | Lamps that fit | With stairs or slabs in every cone |
| --- | --- | --- | --- |
| 22 | 96 blocks | about 20 | about 12 |
| 28 | 96 blocks | about 16 | about 8 |
| 42 | 77 blocks | about 12 | about 4 |

That's without any other lights. Your ordinary lights get their space first. A lamp without space stays dark. Its state
is then `LightState.WAITING_FOR_SHADOW` for longer than a few seconds, and `/luminel lights` shows it too. If that
happens, use fewer lamps or narrower cones.

With `group.shadows(false)`, with shadows turned off by the player, under a shader pack or while Veil draws the lights,
the lamp reaches 32 blocks like any other.

If a lamp turns quickly, its light is cut off at the side for a moment. If you raise a lit lamp's reach past 32, it goes
dark until its shadows are ready. To make a lamp pulse, change its intensity instead.

Masks, `haze` and `lens` are new in Luminel 1.6. Compile against `dev.luminel:luminel-api:1.6.0` to use them. On an
older Luminel your mod would crash as it calls them. Raise your lower bound to 1.6.0, or keep them in a class you load
only after `LuminelApi.atLeast(1, 6)`.

From Luminel 1.7 on, a spot light's `reach` can go past 32. On older versions it stops at 32 blocks. If that's too short
for your lamp, raise your lower bound to 1.7.0.

## 5. Lights that move

Use the flashlight's pose pattern for anything that moves between ticks. Define the lights in the object's own
coordinates. For an entity, interpolate from `xo` to `getX()` by the partial tick, repeat for Y and Z, and return
`!entity.isRemoved()` from the pose. For held or dropped torches, a [light file](light-files.md) is enough.

**Projectiles and particles.** Share a handle group from `newHandleGroup()`. Call `add(light)` on spawn,
`handle.set(...)` each tick, and `handle.remove()` when the object disappears. With `shadows(false)` these short-lived
lights can appear immediately, at the cost of shining through walls.

**Sable ships (1.21.1).** The lamp from section 2 works as it is. The ship casts shadows. A lamp can
light a nearby dock while the deck keeps the ship's own block light. See [section 9](#what-changes-in-the-picture).

**Create contraptions.** Create copies block entities into a separate level for moving contraptions and Ponder
scenes. The `lightsIn` check skips those copies. For a moving lamp, update the light from the `tick` method of its
`MovementBehaviour`. Use `context.localPos` and build the pose from the contraption entity's `applyLocalTransforms`.
Load that code only when both Create and Luminel are present. The contraption's blocks don't cast shadows.
A posed lamp currently shines as an ordinary light even if you ask it to stand in. It can look dimmer
than the same lamp on the ground. Luminel logs that request once per mod. A later 1.x release may
let a posed lamp light the surrounding world at its block light level, as a lamp aboard a ship does.
If you want ordinary lighting even then, leave `standsIn` off. After `standsInFor(level)`, call
`standsIn(false)` to keep the reach without requesting block light replacement.

## 6. Flashes

For a brief spark, call `group.flash(PointLight.at(x, y, z).color(0xFFC46B).reach(12), 2)`. It starts at full
strength, lasts two ticks and fades over three more. The timer can wait briefly for a shadow. A spark
outside the view or left out by the light cap uses up its time as usual.

A flash inherits its group's pose, priority and shadows. If you don't have a group, `owner.flash(light, ticks)`
places it in world space at normal priority with shadows.

## 7. Your own fallback

When a lamp is waiting for its shadow or loses its place at the light cap, its glow can disappear for a few frames.
You can fill the gap with a halo of your own.

| What do you need to decide? | What to check |
| --- | --- |
| Can Luminel draw lights at all? | `LuminelApi.drawing()` |
| How strong should this lamp's halo be? | `1 - visibility` for that light |
| Which pass should draw my halo? | Use Luminel's callback when `drawing.calledThisFrame()` is true. Otherwise use your own pass. |
| Does this renderer offer a callback pass? | `LuminelApi.status().afterLights()` describes the renderer. It can't tell you whether your callback is registered. |
| Will the glowing artwork keep its color? | `LuminelApi.status().keepsFullBright()` for [marked artwork](#art-that-stays-full-bright) |

For one lamp, read `handle.visibility()`, `group.visibility(index)` or `visibility(key)` on a keyed group.
Visibility ranges from 0 to 1. It reads 0 when the active backend can't draw that kind of light.

Draw the halo at **`1 - visibility`**. At 0.75 visibility, for example, your halo contributes the remaining 25%.
If you always want a narrow bloom along a tube, keep it independent of visibility. A broad halo at full strength
would double up with the light.

Draw the halo **after** the light. Luminel reads surface colors from the picture, so a halo already on the floor
can make the lamp flare. Have your renderers collect the halos, then submit their quads in `drawAfterLights`.

```java
/** Draws the mod's halos after lighting. */
final class LuminelHalos {
    private static final double INNER = 0.5;
    private static final double OUTER = 1.5;
    /** The registered drawing, or null before registration. */
    private static volatile LitDrawing drawing;

    /** Submits each halo at 1 - visibility. */
    interface Halos {
        void draw(LitQuads quads);
    }

    /** Registers the halos once at client startup. */
    static void register(Halos halos) {
        drawing = LuminelApi.drawAfterLights(frame -> halos.draw(frame.beforeTranslucents()));
    }

    /** Whether the mod needs to draw the halos in its own render hook. */
    static boolean drawnInOwnPass() {
        return drawing == null || !drawing.calledThisFrame();
    }

    /** Fades four strips from the base of the lamp to the outer edge of the halo. */
    static void floor(LitQuads quads, double x, double y, double z, int rgb, float strength) {
        int near = Math.round(96 * strength) << 24 | rgb;
        if (near >>> 24 == 0 || !quads.room(4)) {
            return;
        }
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

Register `drawAfterLights` once at client startup. Luminel runs your callback on the main thread each frame its
own renderer draws, even with no lights placed. Check `drawing.calledThisFrame()` from any of your renderers.
If it returns false, use your own render hook.

`calledThisFrame()` checks the registration and the active pass **right now**. It can be true before
the callback runs. Register or remove drawings outside rendering. Once Luminel starts calling the
drawings for a frame, a new one can miss that frame and a removed one can still run. Removing a
drawing makes the check false for good. Luminel also unregisters a callback that throws an exception
or a `LinkageError`.

### Placing a halo

Lights use RGB (`0xRRGGBB`). Quad corners use ARGB (`0xAARRGGBB`), with alpha first.
Four consecutive corners make a quad. Use `corner(x, y, z, argb)` for world coordinates. If your block entity
renderer's pose stack has already placed the vertices relative to the camera, use `cornerFromCamera(dx, dy, dz, argb)`.
The axes still follow the world.

Quads show from both sides. Nearer blocks hide them, so you can put a floor halo right on the floor. Luminel pulls
it toward the camera by up to 1/32 of a block to keep the two surfaces from flickering. A quad just behind a
surface can peek through by that much.

### Choosing when to draw

| Use case | Submit quads to | Result |
|---|---|---|
| A fallback for a colored lamp | `beforeTranslucents()` | Alpha blending tints the warm block light on the floor. |
| A glow on a dark surface | `additiveBeforeTranslucents()` | Adds light. Over a bright lamp it can wash out color. |
| A selection box or placement preview | `afterTranslucents()` | Stays visible over water and glass. |

Water and glass tint both early batches. Those quads don't write depth, so even glass behind a floating halo can
cover it. Use the late batch for markers that should stay unlit.

Luminel sorts quads back to front by their centers. Split long quads if they overlap other effects. All mods
share `LitQuads.MAX_QUADS` across all callbacks and batches in a frame. A single drawing can run out
of room earlier. Submit the most important shapes first. Luminel drops the rest once the budget runs out.

Check `room(n)` before starting a shape that needs `n` new quads. The first corner takes a slot even
while the quad is incomplete. Finish all four corners in the same batch before the callback returns.
`room(n)` checks capacity without reserving it. The floor halo above needs four. A preview of three
visible block faces needs `room(3)`. Skip halos too faint to see. A quad with zero alpha at all four corners
takes a slot but draws nothing. Luminel logs a warning once per drawing class.

For a distant sign with three or more tubes, try one soft rectangle around the whole sign. It takes nine quads
in total, one for the middle, four edge strips and four corner wedges.

The exact draw order depends on the player's graphics settings.

| Graphics | Luminel's light | `beforeTranslucents()` | `afterTranslucents()` |
|---|---|---|---|
| Fast or Fancy | the opaque world, then water and glass | between the two | after water and glass |
| Fabulous or improved transparency, 1.20.1 to 26.2 | the same | between the two | once the level is drawn |
| Improved transparency, 26.3+ | the opaque world, then water, glass and rain | between the two | after all three |
| A shader pack, with `drawUnderShaderPacks` | the pack's finished picture | after it | right after the others |

The opaque pass includes solid blocks, entities and block entities. Luminel also lights anything your mod draws
before the light pass, plus anything that writes depth after water and glass.

Improved transparency on 26.3 and later treats blended entities, such as slimes and player skins, like water. They look
pale and flat near a light, and they cover quads from the two early batches that float in front of them.

### Textured quads

Call `textured(id)` on any of the three batches to add texture coordinates to each corner. Both `u` and `v` run
from 0 to 1, starting at the top left. Use the ID of a resource pack texture or a `DynamicTexture` you've registered
with Minecraft's texture manager. Luminel looks up the ID every frame, so you can update or release it at runtime.

```java
/** A textured glow over a sign face. */
final class SignGlow {
    /** A texture in the mod's resource pack. */
    private static final String GLOW = "mymod:textures/misc/sign_glow.png";

    /** Tints the glow on the north face of the block at (x, y, z). */
    static void draw(LitQuads quads, int x, int y, int z, int argb) {
        if (!quads.room(1)) {
            return;
        }
        TexturedQuads glow = quads.textured(GLOW);
        glow.corner(x + 1, y + 1, z, 0F, 0F, argb);
        glow.corner(x, y + 1, z, 1F, 0F, argb);
        glow.corner(x, y, z, 1F, 1F, argb);
        glow.corner(x + 1, y, z, 0F, 1F, argb);
    }
}
```

- Use opaque white for the original texture colors. Each corner's color multiplies the texture. Supply straight
  alpha for both the texture and `argb`. Luminel filters with premultiplied alpha so fully transparent texels can't
  bleed color into the edges.
- Textures use smooth filtering without mipmaps. The edges don't wrap. If Minecraft can't find an ID, Luminel skips
  the quad and logs the first few missing IDs once each.
- Finish all four corners before switching texture or blend mode. `beforeTranslucents()` and
  `additiveBeforeTranslucents()` share a batch and throw if you switch halfway through. `afterTranslucents()` has
  a separate batch. Splitting a quad across batches can silently drop corners or join two different quads.
- Textured and plain quads share the same ordering, limits, fog, blending and depth tests.

### Art that stays full-bright

Suppose the letters on a sign should glow blue even under a red lamp. Full brightness alone doesn't prevent
Luminel from tinting the letters. You can mark the glowing pixels so Luminel leaves their colors alone.

1. At client startup, call `owner.marksFullBright(true)`. Luminel only looks for the mark when a mod opts in.
   That keeps stray alpha values in resource packs from changing the lighting for everyone else.
2. Draw the glowing face with full-bright light and an opaque render type. For a block entity, use `entityCutout`
   with your texture on `RenderType` before 1.21.11 or `RenderTypes` from 1.21.11 onward.
3. Set the vertex color with `setColor(r, g, b, LuminelApi.FULL_BRIGHT_ALPHA)`. You can also put the mark directly
   in an entity or block entity texture by setting alpha to 253. Translucent blending loses the mark.

Check `LuminelApi.status().keepsFullBright()` each frame. Luminel's own renderer honors the mark outside shader
packs unless the player turns **Keep Glowing Textures** off in Luminel's settings. With Veil, a shader pack, or the mark
disabled, keep your existing fallback, such as drawing a second copy of the face over the light.

```java
/** Keeps the sign's artwork bright under colored light. */
final class GlowingFace {
    /** Opts into full-bright marks once at client startup. */
    static void register() {
        LuminelApi.owner("mymod").marksFullBright(true);
    }

    /** Returns the alpha to use for the vertices of the sign face. */
    static int vertexAlpha() {
        return LuminelCheck.active ? LuminelApi.FULL_BRIGHT_ALPHA : 255;
    }

    /** Whether the mod needs to draw a second copy of the face over the light. */
    static boolean drawsOwnCopy() {
        return LuminelCheck.active && LuminelApi.drawing() && !LuminelApi.status().keepsFullBright();
    }
}
```

The mark stays at 253 throughout Luminel 1.x, so it's safe to bake into textures and vertex colors. It doesn't
cover blocks baked into chunks. Starting in 26.1, Minecraft treats block textures with alpha below 255 as translucent.

## 8. Shadows, fog, water and glass

Put a pillar between a lamp and a wall and you'll see a soft-edged shadow. All groups cast shadows by default.
A lamp's own block is exempt, so a point light at its center can still light the room.

With Luminel's renderer, stained glass and panes color the light that passes through them. Tinted glass blocks it.
Slabs, stairs, snow, closed doors and trapdoors cast shadows that follow their shapes, even where Minecraft's
block light passes through. Thin blocks such as fences, iron bars and chains cast none, and neither do leaves.

![A room lit magenta and cyan](images/room.jpg)
*Each pillar blocks one lamp, leaving the other lamp's color in its shadow.*

A new light can take a few frames to appear while Luminel prepares its shadow, especially at long reach.
Shadows end 48 blocks from the camera, except those of spot lights that
[reach past 32 blocks](#lighting-a-large-place). For lots of small, fast-moving lights, `group.shadows(false)` skips the
wait and lets the light pass through walls.

Outside shader packs, Luminel applies Minecraft's fog to lights and quads. Water, stained glass and ice catch a
little light from either side on the nearest layer. Players can turn this off with `"translucents": false`.

Luminel also lights the player's hand and particles, up to daylight brightness. Pieces of broken blocks and items can
get brighter, like the block they came from. Flames and sparks keep their glow.
Your particles work too if they use Minecraft's particle shader or pipelines.

![A pool and a stained-glass window at night](images/translucents.jpg)
*The same pool and window with translucent lighting off (left) and on (right).*

## 9. Colored lamps that give off game light

Place an orange light over a lamp that already emits Minecraft's warm block light and the orange can look pale.
That's what `standsInFor(level)` fixes. It lets your color take over the block light you see, including the faint
light around a corner. **The world's light levels and mob spawning stay the same.**

For a level-7 orange lamp, use `color(0xFFAA33).standsInFor(7)`. This turns on standing in and sets
reach to the level, clamped to 0 through 15. Order matters. `reach(4).standsInFor(7)` reaches seven
blocks, while `standsInFor(7).reach(4)` reaches four.
Keep the full orange unless you want to dim the lamp further, for example during a pulse. If you shorten the
reach, the block light beyond it keeps its original color.

Keep stand-ins within the level. Every block they touch needs a valid packed position, with X and Z
from −33,554,432 to 33,554,431 and Y from −2,048 to 2,047. A light stands in for emitting blocks it
lies in or touches. A segment that ends exactly on a block face
stops there. Along a gradient, each part of the segment uses its own color, so the dark tail of a chase dims
the block light too. The lamp's own faces keep their glow.

### What changes in the picture?

Under a red lamp, a diamond sword looks dark. Dim artwork and items in glow item frames pick up the light like
other surfaces. Glowing text or a screen can keep its own color when it's brighter than a nearby white block,
even as the block light flickers. For art that must always keep its color, see
[Art that stays full-bright](#art-that-stays-full-bright).

Use full brightness only on the parts that glow. A dark backing, a frame or an unlit tube drawn full-bright
can look like a much lighter material to Luminel. Use the lighting your renderer receives for those parts
(`packedLight`, or `lightCoords` from 1.21.11).

Check `LuminelApi.status().standIns()` for support. Only Luminel's own renderer can replace block light.
Flashes keep the original block light. [Posed lamps](#5-lights-that-move) currently do too.
A light that changes blocks more than once a second has to settle before it can stand in again.
Stand-ins work out to at least 48 blocks from the camera. Farther away, the colored light still shines over
the original block light.

On a Sable ship, the blocks' light stays in the ship's plot. A lamp that stands in for its blocks can still
cast its color onto the world around the ship, such as a nearby dock. The ship's own blocks keep their block
light underneath. Luminel uses the emitting blocks along the light itself and ignores `standInBox` aboard ships.

### Sharing a block between lights

Eight tubes in one block can light the room like eight lamps. To get one lamp's worth of light, give each tube
a `standInShare`. For eight equal tubes, use `standInShare(0.125F)` on each. For different lengths, divide each
length by the total. The shares in each block should add up to 1.

A tube contributes its full share to every block it touches. Split it at block boundaries when the proportions
change. Dividing the intensity instead would also dim the block light around corners.

### Covering a whole sign

Suppose the whole sign emits block light, but only the letters have tubes. The gaps between letters can leave
warm patches on the wall. Give every tube the same `standInBox(BlockBox.of(x1, y1, z1, x2, y2, z2))`.
Each tube still shines from its own position, but it can recolor light from every lit block in the box, out to
its reach from the box.

- Fit the box closely. A neighboring lamp inside it counts too. The box must contain or touch a block the light
  occupies. Changing the box counts as moving the light.
- Stay within `BlockBox.MAX_SIDE` (16 blocks per side) and `BlockBox.MAX_BLOCKS` (256 blocks total). Luminel ignores
  an oversized box and logs a warning once.
- Keep adjacent signs' boxes separate. Luminel treats overlapping boxes as one and takes each box as a whole,
  up to a total of 256 lit blocks. That way a sign can't change color halfway across.

### Merging distant lights

From across the room, one light may be enough for the whole sign. Give that light the sign's box and use
`countsAs` to preserve the brightness and ranking of the tubes it replaces. The merged light casts one shadow.

To combine tubes with different colors, work in RGB with each channel between 0 and 1.

1. Add up the shares. Call the total `T`. If it's zero, skip the light. Otherwise set the merged share to `min(T, 1)`.
2. Divide `T` by the merged share to get the count. Eight tubes at 0.5 each give you a share of 1 and `countsAs(4)`.
3. For each tube, multiply its RGB by its intensity and its share. Add those colors channel by channel to get `S`.
4. Divide the brightest channel of `S` by `T` to get the intensity. Scale `S` so its brightest channel reaches 1
   to get the color. If all channels are zero, set intensity to zero and keep the previous color.

The count and share multiply. Increasing intensity instead of the count changes how much of the block light comes
back. The merged light matches the tubes' direct output, but replacing the block light is approximate when the
tubes peak in different channels, like red and blue. Luminel caps the count at 256 (`Light.MAX_COUNT`).
Merging more than that into a single light loses brightness.

Up close, concentrating all that light at one point creates a hot spot. If players can get closer than the width
of the sign, try a few lights. Keep each one within about a block of the farthest tube it represents.

![End rods under a pink strip](images/stand-in.jpg)
*The same pink strip over warm end rods (left) and standing in for their block light (right).*

## 10. Shader packs

A compatible pack draws Luminel's lights with its own fog and bloom. The backend shows up as `shaderpack`.
It supports all three light types, without shadows, stand-ins, masks or beams. `LuminelApi.drawing()` is true,
but `calledThisFrame()` is false. Use your own pass for halos. The full-bright mark has no effect.

With other packs, Luminel stays off unless the player enables `"drawUnderShaderPacks": true`. If you're writing
a pack, see the [shader pack guide](shader-packs.md).

## 11. Threads and limits

Create owners and groups and read status on any thread. Once Luminel starts on the first client tick,
place, update, inspect and remove lights on the client's main thread. An off-thread call throws
`IllegalStateException`. If a packet changes a light, schedule the work with `Minecraft.getInstance().execute(...)`.

You can configure a group on any thread until its first accepted placement, even an empty `set`, or
its first query by key. For example, `group.visibility(key)` counts even when the key is missing.
After that, change settings on the main thread. You can still read them on any thread.

### Before the first client tick

| Call | What survives startup |
| --- | --- |
| Place lights in a group without a level | The latest list or map and the lights still held by handles, up to 4,096 lights total across all mods |
| Place lights in a group tied to a level | Nothing until that exact level is current. Set the lights again in its client tick. |
| Flash a light | Nothing. Wait until the client starts. |
| Configure groups or register drawings | Up to 4,096 groups' settings and 4,096 drawings, each limit shared across mods |
| Opt into full-bright marks | Each owner's most recent choice |

These limits apply before startup and may increase in later releases. If you exceed a limit, Luminel
logs a warning once. Extra handle placements return removed handles. Keep setup on the client.
A dedicated server never starts the renderer.

Leaving a level clears every light. You can repopulate an unbound group with the next `set`. A group created
with `newGroup(level)` belongs to that level for good. It stops accepting lights when the player leaves.
Passing a server level or any object other than the current client level gives you an inactive group and a
one-time warning.

### How Luminel picks the lights to draw

Luminel draws up to 256 lights per frame. Players can lower that limit with **Lights Drawn** in Luminel's
settings. Lights in view come first, then group priority (`group.priority(...)`), then how much light each one
contributes. Lights fade as they enter or leave the selection.

For each mod, Luminel currently considers the 4,096 lights closest to the camera. It keeps up to 65,536
and refuses additional placements. Later releases may raise both limits.

Luminel currently draws 16 different [mask images](#shining-through-an-image) at once. Lights with the same image share
it, so they count once. Any further images are left out and their lights shine as plain beams. Luminel
scales an image down to 256 pixels on its longer side. One made in code can have up to 4,096 on each side.

### Renderer differences

Luminel estimates surface angles from depth. At 4K with 24-bit depth, the estimate can be off by a degree or two
at 20 blocks. To keep flat walls looking flat, Luminel snaps nearly axis-aligned block faces to the nearest axis.
A shallow slope of 3° to 10° on a modded block can therefore look flat under a light. Entities in midair keep
their own orientation.

Particles and the player's hand take the plain beam, so dust or the pieces of a broken block can light up in the dark
parts of an [image](#shining-through-an-image).

Use `LuminelApi.status()` to see which backend is active and what it supports. `maxLights()` returns
an `OptionalInt`. If it's empty, check `drawing()`. When lighting is off there's no cap to report.
When lighting is active but the cap is still unknown, keep submitting lights and check again next frame.
The backend ID for inactive lighting is the string `"none"`.

| Backend | When | Kinds | Shadows |
|---|---|---|---|
| `depth`, Luminel's renderer | by default | point, segment, spot | yes |
| `veil`, Veil's lights | 1.21.1, Veil 4.3 to 4.x, no Iris, if the player picks it | all three, roughly | Veil's |
| `shaderpack` | a shader pack that supports Luminel | point, segment, spot | no |
| `none` | nothing can draw | none | no |

## 12. When a light does not show

Start with `/luminel owners`. Find your mod ID and compare the number of lights placed with the number drawn.
The same line counts lights standing in, set aside or refused.

- **No lights placed?** Check that your client ticker runs, the version check passed and you're using the player's
  current level.
- **Placed but missing?** Run `/luminel lights [modid]`. It lists the ten nearest lights, their place keys and why
  any were skipped. Add `cap` to see scores on both sides of the cutoff.
- **A plain beam where you expected an image?** `/luminel lights` also says how each light's mask is doing, for example
  `mask missing` or `mask loading`.
- **Drawn in the wrong place?** Run `/luminel debug on` to see position, reach, facing and cone. Green means drawn,
  yellow means past the cap, aqua means waiting for a shadow, and red means undrawn.

### What to read from your mod

Use an index for an ordinary group or a key for a keyed group. The timing matters. Your renderer runs before
Luminel finishes choosing the frame's lights.

| Call | What you learn | When to use it |
|---|---|---|
| `visibility` | How visible the light is this frame, from 0 to 1 | Fade a fallback with `1 - visibility`. |
| `drawn` | Whether visibility is above zero this frame | Switch a fallback on or off. |
| `state` | What happened last frame | Log a missing light or adjust detail. |
| `inSight` | Whether the light's reach was in view last frame | Count visible lights that lost a place at the cap. |

For example, `group.state(index)` can tell you a light is new, waiting for its shadow, waiting for a place,
past the cap or unable to draw. It can also report a different level or a missing light.
Only a keyed group can report `WAITING_UNDER_KEY` for a light available for handoff.
Leave a default case in a switch so your mod can handle new states.

If you're reducing detail on a busy sign, wait until a light has been `PAST_CAP` for several ticks and
`group.inSight(index)` is true. A light in `WAITING_FOR_PLACE` has already been chosen and is waiting for another
one to fade out. Keep updating lights outside the view too. A lamp behind the player can still light the floor
in front of them.

### Reading frame times

F3 shows the backend and how many lights were drawn out of those placed. With Luminel's renderer, it also shows
the GPU time for the lighting pass (average and worst), CPU work, and the time the CPU spent handing the frame
to the GPU (`draw`). If `draw` is high while the GPU pass is quick, the driver may have kept the CPU waiting.

The line ends in `half`, `third` or `quarter resolution` when Luminel works the light out for only some of the pixels.
How many depends on the window's size. To see whether something in your picture comes from that, run
`/luminel detail full` and compare. `/luminel status` tells you which pixels it used.

Players can hide the line in Luminel's settings (`/luminel settings`) or with `/luminel debugline off`. Both choices are
saved to `config/luminel.json`.

On macOS, run `/luminel status` to start 30 seconds of GPU timing, then run it again to read the result.
F3 alone doesn't start timing. Each timed frame waits for the GPU, so the frame rate can dip during that window.

## 13. A lamp without a block entity

For a block with a fixed color, put a JSON file in `assets/mymod/luminel/lights/<name>.json`. Luminel can use
it to replace the block's warm light with your color. The same file can cover held items, dropped items and
entities. See [Light files](light-files.md) for the format and examples.

## 14. Testing without the game

You can test the lamp from section 2 with a plain JUnit test. Add `dev.luminel:luminel-api-testkit` to
`testImplementation` at the same version as Luminel.

Call `TestLuminel.start()` before each test. It starts a fresh session on the calling thread. Run tests
one at a time. Two successive tests can use different threads, but each test should place and inspect
lights on the thread that started its session.

A session starts with lighting off. To simulate a client that draws lights, set
`status(TestLuminel.Status.ownRenderer())` and call `frame()`. A new light starts at zero visibility.
The kit makes it fully visible in one frame. In game the light fades in over three ticks.

The first test below checks the lamp's position, color and lease. The second leaves the renderer off to check
the fallback.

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
        luminel.status(TestLuminel.Status.ownRenderer());
        LuminelLamp lamp = new LuminelLamp();
        lamp.tick(new BlockPos(4, 64, -2));
        assertEquals(List.of(PointLight.at(4.5, 64.5, -1.5).color(0xFFAA33).standsInFor(14)),
            luminel.lights(mymod));
        luminel.frame();
        assertEquals(1F, lamp.visibility());
        luminel.tick(20);
        assertEquals(List.of(), luminel.lights(mymod), "gone a second after the last tick");
    }

    @Test
    void theLampKnowsWhenNothingIsDrawn() {
        LuminelLamp lamp = new LuminelLamp();
        lamp.tick(new BlockPos(4, 64, -2));
        assertEquals(0F, lamp.visibility());
    }
}
```

There are a few more things you can check without starting a client.

- Advance leases and flashes with `tick(n)`. Set `visibility(...)` to try a partially visible light.
- Use `enterLevel(level)` and `leaveLevel()` to exercise groups tied to a level.
- Use `reset()` within a test to leave the level and restore the initial status while keeping registered
  drawings and full-bright marks. A new `start()` clears both, along with the previous groups and handles.
- Check `marksFullBright(owner)` to verify that your mod opted in. Use
  `TestLuminel.Status.ownRenderer().keepsFullBright(false)` to exercise your fallback when the mark has no effect.

### Testing a halo

The kit has two ways to work with frames. `luminel.frame()` updates which lights are visible.
`TestLuminel.newFrame(4, 64, -2)` gives you an empty frame with the camera at those coordinates,
an identity view matrix and a partial tick of zero. Creating it leaves the simulated lights alone.

To test [the floor halo](#7-your-own-fallback), enable the renderer and register a drawing that calls
`LuminelHalos.floor` with strength `0.5F`. Pass the new frame to `luminel.callAfterLights(frame)`.
You should find 16 corners in `TestLuminel.cornersBeforeTranslucents(frame)`, four per strip in
submission order. In a second test, register the drawing with strength `0F`. The list should be empty.

The kit reports positions in world coordinates.
For a moving camera, use `TestLuminel.newFrame(view, x, y, z, partialTick)` to supply the view matrix
and the fraction of a tick yourself.
