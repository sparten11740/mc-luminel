# Luminel for mod authors

Every example in this guide is compiled against the latest Luminel version. The examples leave imports out for
brevity. `Entity`, `BlockPos` and the like are Minecraft classes. `mymod` is the assumed mod id of the implementing mod.

If you're coming from Veil's lights or LambDynamicLights refer to the [migration guide](migrating.md).

## 1. Depending on Luminel

Compile against `dev.luminel:luminel-api`. The API is written in plain Java 17.

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    compileOnly("dev.luminel:luminel-api:1.0.0-alpha.11")
}
```

Do not bundle or shade the Luminel API, the Luminel jar includes all API classes. For your dev client, put Luminel's jar
in the run's `mods` folder. On CurseForge, list Luminel as a required dependency so it installs with your mod, but
declare it optional and client only in your mod metadata:

```toml
# neoforge.mods.toml
[[dependencies.mymod]]
modId = "luminel"
type = "optional"
versionRange = "[1.0.0-alpha.11]"
ordering = "NONE"
side = "CLIENT"
```

In `fabric.mod.json`:

```json
"suggests": { "luminel": "1.0.0-alpha.11" },
"breaks": { "luminel": ["<1.0.0-alpha.11", ">1.0.0-alpha.11"] }
```

While Luminel is in alpha, pin the exact alpha you compiled against. Any alpha can break the API, and
`LuminelApi.atLeast` can't tell alphas apart. From 1.0.0 on, start the range at the version you compiled against and
end it before the next major: `[1.0.0,2-alpha)` on NeoForge, because `2.0.0-alpha.1` sorts before `2`, and
`>=1.0.0 <2.0.0-` on Fabric. Fabric never enforces `suggests`, so `breaks` holds the bounds.

With an exact pin, a player who updates Luminel to the next alpha gets a game that won't start. If you'd rather your
mod starts anyway, accept any Luminel in your metadata (`[0,)` on NeoForge, `*` on Fabric, no `breaks`) and check the
version yourself as the client starts. Ask the loader for it (`ModList.get().getModContainerById("luminel")` or
`FabricLoader.getInstance().getModContainer("luminel")`) and only turn on your Luminel side if it's the alpha you
compiled against. Otherwise log a warning and run without colored light.

Luminel's classes exist only where it is installed, so ask the loader first (`ModList.get().isLoaded("luminel")` or
`FabricLoader.getInstance().isModLoaded("luminel")`) and keep every call to Luminel in classes reached only after that:

```java
/** Whether this mod lights anything through Luminel. */
final class LuminelCheck {
    static volatile boolean active;

    private LuminelCheck() {
    }

    /** Called once as the client starts, with whether the loader has the mod "luminel". */
    static void clientStarted(boolean installed) {
        active = installed && LuminelApi.atLeast(1, 0);
    }

    /** Only for blocks in the world the player is in, not in copies of it drawn elsewhere, like a schematic preview. */
    static boolean lightsIn(Level level) {
        return active && level == Minecraft.getInstance().level;
    }
}
```

Call it once as your client starts: `LuminelCheck.clientStarted(ModList.get().isLoaded("luminel"))` from NeoForge's
`FMLClientSetupEvent`, or `LuminelCheck.clientStarted(FabricLoader.getInstance().isModLoaded("luminel"))` from your
`ClientModInitializer`.

## 2. A lamp block

The lamp's block entity keeps its calls to Luminel in a class of their own:

```java
/** The block entity encapsulates Luminel related logic in a separate class. */
final class LuminelLamp {
    /** A leased light, removed after 20 ticks (1s) unless refreshed (see tick). */
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Keep the light centered in the block, taking over the block's level-14 light. */
    void tick(BlockPos pos) {
        light.set(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).color(0xFFAA33)
            .standsInFor(14));
    }

    /** Fades the light out upon removal. */
    void removed() {
        light.clear();
    }

    /** How visible the light at index 0 was this frame, from 0 to 1. */
    float visibility() {
        return light.visibility(0);
    }
}
```

The block entity checks `LuminelCheck.lightsIn` on every client tick and only instantiates and ticks the light when
Luminel is installed (with open metadata, the alpha you compiled against) and the block is in the player's world.

```java
/** The parts of a lamp's block entity that deal with its light. */
class LampBlockEntity extends BlockEntity {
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

    /** How strongly the lamp's renderer draws its own halo: whole where Luminel's light is missing. */
    float haloStrength() {
        return light == null ? 1F : 1F - light.visibility();
    }
}
```

Your block's `getTicker` returns a ticker that calls `clientTick()` on the client.

- Set lights every client tick, never from a renderer: the game skips renderers out of view, but their light still
  falls in view. `set` renews the lease, as every call that places a light does; Luminel eases color and intensity
  between ticks, so animate from the tick.
- `set(List.of())` switches the lamp off. A level of 0 read from the block state is fine too: `standsInFor(0)` lights
  nothing.
- Color is `0xRRGGBB`, reach in blocks up to 32.
- Luminel draws a light at 60% of its color, so several meet short of white, and it fades fast: after half of its
  maximum reach, only a tenth of its strength remains, so that a wall takes the color of the nearest light.
- `standsInFor(14)` replaces the block's own game light of level 14, which would turn the light pale (section 9), and
  sets the reach to match. Call `reach(...)` after it to change that.
- For a block that emits no light on its own, use `reach(...)` instead.
- `standsInFor` and `reach` already set how far the light gets, and so how bright the room is. Pass the lamp's full
  color: if you darken it to match the level, the light gets dimmed twice and ends up too dark.

### Block entities you don't own

When adding lights to blocks you don't own, such as vanilla's or another mod's block entities, you can't keep the light
in a class field. `groupFor(key, level)` can be used instead. Pass the block entity as the key, and you get the same
group every time for that same object. Once the game drops the object, its group goes too:

```java
/** Lights on block entities this mod does not own, a group each, which Luminel keeps for them. */
final class ForeignLamps {
    private static final LightOwner OWNER = LuminelApi.owner("mymod");

    /** Each client tick of a lit block entity, on screen or not. */
    static void tick(BlockEntity lamp, int rgb) {
        BlockPos pos = lamp.getBlockPos();
        OWNER.groupFor(lamp, lamp.getLevel()).lease(10)
            .set(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).color(rgb).reach(8));
    }

    /** As the block entity is removed: its light goes at once. */
    static void removed(BlockEntity lamp) {
        OWNER.forget(lamp);
    }

    /** How visible its light is this frame, for a halo drawn at 1 - visibility(); 0 once it is removed. */
    static float visibility(BlockEntity lamp) {
        LightGroup light = OWNER.existingGroup(lamp);
        return light == null ? 0 : light.visibility(0);
    }
}
```

- The key is the object itself, told apart by identity. A number, string or record is refused. A `BlockPos` isn't,
  but each new one is a new key, so pass the block entity.
- Give the settings on every call, like the lease above. Once the lease runs out or the player leaves the level,
  Luminel lets the group go and the next call makes a new one. A lease given again renews, never stacks.
- `forget(key)` takes the lights at once. `existingGroup(key)` looks a group up without making one, so a renderer can
  ask each frame and hears none after `forget`.
- A group whose key the game drops is cleared on a later call of any of the three, so lease it to have it go
  promptly.
- Asked with another level, `groupFor` clears the old group and makes one for the new level.
- `keyedGroupFor(key, level)` and `existingKeyedGroup(key)` do the same for a keyed group (section 3). A key holds one
  group of each kind side by side, and `forget` clears both.
- A pose (`follow`) may hold the key. That's fine: the group goes with its lease or its level, and the key with it.
  Without a lease, `forget` the key.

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
        strip = LuminelApi.owner("mymod").newGroup(level).lease(20);
    }

    /** One straight run: its ends, its color at each end at full brightness, and its brightness from 0 to 1. */
    record Run(double x1, double y1, double z1, double x2, double y2, double z2, int startColor, int endColor,
        float brightness) {
    }

    /** Each client tick: one light per run, facing out of the surface the strip lies on. */
    void tick(List<Run> runs, double nx, double ny, double nz) {
        List<Light> lights = new ArrayList<>(runs.size());
        for (Run run : runs) {
            lights.add(SegmentLight.between(run.x1(), run.y1(), run.z1(), run.x2(), run.y2(), run.z2())
                .colors(run.startColor(), run.endColor()).intensity(run.brightness()).reach(REACH)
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

- A run's color runs from its first end's to its second's, each place taking the color of the run's point nearest
  it; `color(rgb)` gives a run one. Cut a rainbow or a chase into short runs, each with the colors at its own two
  ends, and no step shows between them. Veil draws a run facing one way in its middle's color.
- `newGroup(level)` ties the strip to its level, `getLevel()` of its block entity: leaving the level clears it, and a
  last tick from the old level lights nothing in the next.
- Lights are matched by index: keep the order stable and one that moves or changes color won't fade. Where lights
  come and go mid-list or pass between groups, use a keyed group instead (below).
- Put the line at or just over the surface; `facing` keeps light off what lies behind it. In a corner, face it along
  the sum of the two normals, a quarter block out that way.
- Use `intensity` to dim a whole light. A dark color has only a few steps per channel, so its hue can shift. It stops
  at 1; for a light brighter than that, count it as more lights with `countsAs` (section 9).
- To fade a run from one end to the other, give its ends different brightness with `colors(start, end)`. Luminel
  ranks a run by its brighter end.
- `group.smooth(false)` turns off easing for the whole group, for example for a chase or a strobe.
  `light.smooth(false)` does the same for a single light (see Flicker and pulse below).
- `set(light)` sets a single light, the same as a list of one.
- For lights you place and move one at a time, `owner.newHandleGroup()` gives a group whose `add(light)` returns a
  handle. Move the light with `handle.set(...)`, ask `handle.visibility()` or `handle.state()`, and `remove()` it. A
  handle is dead once its light is gone (`removed()`).
- Groups need no disposing of: once you drop a cleared group, Luminel lets it go. One dropped with lights still
  placed keeps them until its lease runs out, or without a lease until the player leaves the level. The log tells you
  once.

### Lights kept by key

`owner.newKeyedGroup()` makes a group that keeps each light by a key of yours instead of its index, so its `set` takes a
map. A key given again keeps its light whatever order the map comes in, so pieces coming and going around it never move
it or fade it; a key left out fades out. Groups that `shareKeys(true)` pass lights between them: a key one group drops
and another sets before the next frame is drawn keeps its light, with its fade, the game light it stands in for and its
shadow, where a new light would fade in over the old one fading out. Drop and set in the same place, both in your client
tick or both at frame time: a key dropped at frame time and set at the next tick fades for the frames between.

```java
/** A run of light pieces fed by one controller, whose pieces pass to another controller as runs split and join. */
final class LuminelRun {
    private final KeyedLightGroup<Long> run = LuminelApi.owner("mymod").<Long>newKeyedGroup().lease(20).shareKeys(true);

    /** One piece of the run: the block it lies on and its color. */
    record Piece(BlockPos pos, int rgb) {
    }

    /** Each client tick: a strip along each piece, kept by its block whatever order the pieces come in. */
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

    /** How visible the piece on that block was this frame, for a glow of the mod's own at 1 - visibility. */
    float visibility(BlockPos pos) {
        return run.visibility(pos.asLong());
    }
}
```

- The type in `<Long>` is your key's. Keys compare by `equals`, so give values that never change: `asLong()` of a
  block position, or a record of your own. A `BlockPos` you hold may be a mutable one. A key whose hash changes after
  you set it is logged once.
- A light dropped waits under its key while it fades out, and at least until the next frame however many ticks the game
  catches up. Set before that frame it is kept whole; set a tick later it is still continued, faded by the frames
  between. Have the losing group drop it first: a key set while another group still holds it gets a light of its own,
  and the two cross as the old one fades, unless they lie exactly alike.
- Ask by key: `visibility(key)` and `drawn(key)`. In a group sharing keys, `visibility` also sees a light another
  group dropped until this one takes it, so your glow at `1 - visibility` meets it.
- `continued(key)` says whether the last `set` took the key's light from one dropped, for a log line or a check.
- Lights pass only between groups alike in `shadows` and in following a pose or not, and by place only under the
  same pose. The log names the difference once when a light can't pass.
- Groups that don't share keys never trade lights, so the same keys in unrelated groups are safe. Set a key one of
  your groups just let go in another that doesn't share keys, and the log tells you once.

### Lights kept by place

Luminel can also key a light by where it lies, so groups passing lights between them need no key of
yours. In a `KeyedLightGroup<LightKey>`, `set(LightKey.byPlace(lights))` takes a list in place of the map and keeps
each light by `LightKey.at(light)`, and `visibility(LightKey.at(light))` asks after it.

- A key is the light's kind, its point or both ends, and its facing, each to a 64th of a block. Two owners working a
  strip's ends out from different corners, or giving them the other way round, get the same key, and the light carries
  on with each color where it was. A spot keys by its place alone, so it may turn.
- Color, intensity, reach, a spot's cone, standing in, the stand-in share, the count and smoothing aren't part of the
  key, so you can change them freely.
- A light that moves gets a new key each time, and fades out as a new one fades in. Key a moving light yourself or give
  it a handle; a group whose every light has moved each set for a second is logged once.
- Two lights lying alike in one list both stay, told apart by their order, and the log says so once for the group, as
  two lights at one place light it as brightly as both.
- In a group following a pose, places are the pose's own, so a contraption's lamp keeps its key as it moves. Lights
  kept by place pass only between groups following the same pose object, so give one moving thing's groups one pose.
  To pass lights between poses on purpose, key them yourself with the thing as well, as
  `record Aboard(UUID thing, LightKey at)`.
- In a `KeyedLightGroup<Object>`, `LightKey.at` keys sit beside keys of your own; lights pass only under equal keys.

### Flicker and pulse

Animate your lights from the client tick. Luminel eases each light from one tick's value to the next, which is all a
slow pulse needs. A flicker shouldn't be eased though. Keep the group smooth and call `smooth(false)` on the lights that
flicker. A light is only eased when both the light and its group are smooth, so the flickering lights are drawn exactly
as you set them while the rest still ease.

In this example the tubes of a neon sign breathe together, while one failing tube buzzes and drops out:

```java
/** The lights of a neon sign. All tubes breathe together, except a failing one that buzzes. */
final class NeonSign {
    private final KeyedLightGroup<Piece> tubes = LuminelApi.owner("mymod").<Piece>newKeyedGroup().lease(20);

    /** One light of the sign: the tube it belongs to and its position along that tube. */
    record Piece(int tube, int piece) {
    }

    /** Called every client tick of the sign's block entity. Tubes breathe over 4 s, the failing one isn't eased. */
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

    /** How bright the tubes are at a game time: they breathe between 0.5 and 1 over 4 s. */
    static float breath(long time) {
        return 0.75F + 0.25F * (float) Math.sin(Math.floorMod(time, 80) * Math.PI / 40);
    }

    /** Whether the tube is out. Decided in steps of 4 ticks, so it drops out at most three times a second. */
    static boolean dropsOut(long sign, int tube, long time) {
        return noise(sign, tube, -1 - time / 4) < 0.2F;
    }

    /** A number from 0 to 1, the same on every client for a sign, tube and step. Drop-outs use negative steps. */
    static float noise(long sign, int tube, long step) {
        long hash = sign * 0x9E3779B97F4A7C15L + tube * 0xC2B2AE3D27D4EB4FL + step;
        hash = (hash ^ hash >>> 30) * 0xBF58476D1CE4E5B9L;
        hash = (hash ^ hash >>> 27) * 0x94D049BB133111EBL;
        return ((hash ^ hash >>> 31) >>> 40) / (float) (1 << 24);
    }
}
```

- Set the lights from your block entity's client ticker and use the level's game time as the clock. Game time is the
  same on every client, so everyone sees the same flicker.
- The ticker and game time both stop while the game is paused or the level is frozen with `/tick freeze`. Leases wait
  too, so your lights stay as they were.
- A client tick listener keeps running behind the pause screen. If you use one, listen at the start of the tick
  (`START_CLIENT_TICK` on Fabric, `ClientTickEvent.Pre` on NeoForge). A listener at the end of the tick may run after
  Luminel's, and your smooth lights then lag a tick behind.
- Game time can jump back when the server lags. If clients don't need to agree, use the block entity's own tick count
  instead.
- Get your noise from a hash of the sign, the tube and the time, not from `Math.random()`. Every client then sees the
  same flicker, each sign flickers differently, and your renderer can work out the same value to match its glow.
- Your ticker runs before the game time moves on, so the frames after it show `getGameTime() + 1`. A light with
  `smooth(false)` shows what you set from the next frame, so set it for that time. A smooth light moves from the last
  tick's value to the new one over the next tick, so set it one tick further, for `getGameTime() + 2`. Your renderer
  reads the game time after it moved on, so it needs no `+ 1`.
- When a sputter hits several tubes, set all of them to `smooth(false)`. Otherwise the smooth ones fade into the drop
  over a tick instead of cutting out.
- Flicker with intensity, don't remove and add lights. A removed light fades out and a new one fades in.
- The same goes for a sign that writes itself: place every piece at intensity 0 and ramp them up one by one. Don't grow
  a line by moving its end. Ends aren't eased, so they jump 20 times a second. A standing-in light that moves more than
  once a second stops standing in, and with lights kept by place, every new end counts as a new light.
- If your signs may hit the cap, give their group a higher priority (`group.priority(LightPriority.HIGH)`). A tube at
  0 keeps its place below the cap, but intensity counts in Luminel's ranking, so at the cap it can lose its place and
  has to fade back in.
- Keep deep flashes, like a tube dropping out or going dark, to three a second or fewer, for players who are sensitive
  to flashing light. The example decides its drop-outs in steps of 4 ticks, so it never has more, and its buzz changes
  the brightness by less than a tenth. Luminel doesn't check any of this for you.

## 4. Spot lights

A `SpotLight` shines in a cone round its aim, full within the inner angle and gone at the outer (in degrees, up to
90). A flashlight, given in the view's coordinates, follows a pose to turn with the camera every frame:

```java
/** The player's flashlight: a spot light at their eyes, turned with their view every frame. */
final class Flashlight implements PoseSource {
    /** The beam in the view's own coordinates: at the eyes, aimed along +z. */
    private static final List<Light> BEAM = List.of(SpotLight.at(0, 0, 0).aim(0, 0, 1).cone(12, 25)
        .color(0xFFF4E0).reach(24));

    private final LightGroup beam = LuminelApi.owner("mymod").newGroup().priority(LightPriority.HIGH).lease(10);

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

Projectiles and particles share one handle group (`newHandleGroup()`) with `shadows(false)`, so their lights never
wait for a shadow: each `add`s its light as it spawns, moves it with `handle.set(...)` each tick and `remove()`s it as
it goes.

On Sable's ships (1.21.1) the lamp works unchanged, shadowed by the ship. Create's contraptions and Ponder scenes
copy your block entities into a level of their own, which `lightsIn` turns away. Light a moving contraption's lamp
from its `MovementBehaviour`'s `tick`, at `context.localPos`, with a pose from the contraption entity's
`applyLocalTransforms`, in a class loaded only where Create and Luminel both are. Its blocks cast no shadows.

## 6. Flashes

`group.flash(light, ticks)` lights a light for a moment, with nothing to remove, as a muzzle flash:
`flash(PointLight.at(x, y, z).color(0xFFC46B).reach(12), 2)`. It holds that many ticks, fades over three more and
takes its group's pose, priority and shadows. Without a group of your own, `owner.flash(light, ticks)` does the same in
world space, at normal priority, with shadows.

## 7. Your own fallback

Where Luminel draws nothing, your mod keeps its own glow. `LuminelApi.drawing()` says whether any light is drawn,
and `handle.visibility()`, `group.visibility(index)` or a keyed group's `visibility(key)` how visible one is this
frame: 1 when drawn whole, 0 when not drawn (past the cap, while it waits for its shadow, or for a kind the backend
doesn't draw).

Draw a fallback halo at `1 - visibility()`: it shows past the cap and fades out as the light fades in. A glow you
always want, like a tight bloom along a tube, ignores `visibility()`. Keep that one small, because a broad glow on top
of Luminel's light doubles the light. Draw either over the light, never under it: Luminel reads each surface's color
from the picture, so a glow already there makes the light flare. `drawAfterLights` calls you once the light is on the
picture, after your renderers have run: they collect the halos and your drawing draws them:

```java
/** Draws a mod's halos over Luminel's light, never under it. */
final class LuminelHalos {
    private static final double INNER = 0.5;
    private static final double OUTER = 1.5;
    /** Luminel's call of the halos, or null where Luminel is not in use. */
    private static volatile LitDrawing drawing;

    /** The mod's halos: each adds its quads, at 1 - visibility(). */
    interface Halos {
        void draw(LitQuads quads);
    }

    /** Called once as the client starts, where Luminel is in use. */
    static void register(Halos halos) {
        drawing = LuminelApi.drawAfterLights(frame -> halos.draw(frame.beforeTranslucents()));
    }

    /** Whether the mod's own render hook draws the halos this frame: whenever Luminel will not call. */
    static boolean drawnInOwnPass() {
        return drawing == null || !drawing.calledThisFrame();
    }

    /** A soft halo on the floor round a lamp: four strips, each at full color by the lamp and gone at the edge. */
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

- Call `drawAfterLights` once, as the client starts. Luminel calls your drawing on the main thread every frame its own
  renderer draws, until it throws or you `remove()` it, and `drawing.calledThisFrame()` says so for the whole frame,
  so any of your renderers may ask; otherwise draw the halo from your own render hook. Once your drawing has thrown or
  been removed, `calledThisFrame()` stays false.
- `corner(x, y, z, argb)` adds a corner in the world, four to a quad.
  `cornerFromCamera(dx, dy, dz, argb)` takes one from the camera along the world's axes, as a block entity renderer's
  pose stack places it. Quads show from both sides and hide behind nearer blocks. One may lie exactly on a block's
  face: Luminel draws quads a hair nearer than they lie, at most a 32nd of a block, so at most that much of one behind
  a surface shows.
- `beforeTranslucents()` blend by their alpha; `additiveBeforeTranslucents()` only add light, for a glow over dark
  surfaces. Blend the fallback halo of a light that stands in: where it shows, the block's own game light is still on
  the floor, and blending turns it the light's color where adding washes it out towards white.
- Both are drawn before water and glass, which tint them; as they write no depth, even glass farther back covers a
  glow hung in mid-air. `afterTranslucents()`, for a placement preview or a selection box, are drawn after them, so
  they show over water and glass.
- Quads are drawn back to front by their middles, so split a long one that overlaps others. A frame draws at most
  `LitQuads.MAX_QUADS` quads, every mod's together, and Luminel may share them out between mods; past your call's room
  the last added are dropped: add those you want most first, and ask `room(n)` before a shape of n quads, as a
  placement preview asks `room(3)` for the faces of its block the camera sees.
- Skip halos that are too faint to see. A quad uses up room no matter how transparent it is, and one with alpha 0 at
  all four corners draws nothing, which the log says once for your drawing.
- For a sign with three or more tubes seen from far away, one soft rectangle around the whole sign is cheaper than a
  halo per tube. It takes 9 quads: one in the middle, a strip along each edge and a wedge in each corner.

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

### Textured quads

A quad can show a texture too. `textured(id)` on any of the three batches gives you quads whose corners also take `u`
and `v`, from 0 to 1 across the texture from its top left. The id names a texture the game knows: one in a resource
pack, or a `DynamicTexture` you registered with the texture manager under your own id. Luminel looks it up every
frame, so you can register, change or release yours whenever you like.

```java
/** A sign's glow: a texture over its face. */
final class SignGlow {
    /** A texture in the mod's resource pack. */
    private static final String GLOW = "mymod:textures/misc/sign_glow.png";

    /** The glow over the north face of the block at x, y, z, tinted by argb. */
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

- The corner color multiplies the texture, so white shows it as it is. Texels are straight alpha, like a corner's
  `argb`, and Luminel filters them premultiplied, so a clear texel adds nothing, whatever its color.
- Everything else is the same as for your other quads. They blend or add, hide behind blocks, fade in fog, and share
  the room, the cap and the back-to-front order.
- A quad is four corners in a row in one batch. `beforeTranslucents` and `additiveBeforeTranslucents` share a batch,
  so switching texture, or between blending and adding, mid-quad throws. `afterTranslucents` has its own. Don't spread
  one quad's corners across batches: Luminel can't catch that, and may drop them or join corners from two quads.
- Luminel samples the texture smoothly, without mipmaps, and doesn't wrap it at the edges.
- An id the game doesn't know draws nothing. The log names the first few such ids, once each.

### Art that stays full-bright

Luminel lights the whole opaque world, so a sign's glowing face or a screen drawn at full brightness takes on a light's
color too. Mark that art and Luminel leaves it as drawn:

- Draw it opaque with alpha 253, `LuminelApi.FULL_BRIGHT_ALPHA`. The vertex color is the easy route: in a block entity
  renderer, take `entityCutout` with your texture (`RenderType` before 1.21.11, `RenderTypes` from then on), full-bright
  light, and `setColor(r, g, b, LuminelApi.FULL_BRIGHT_ALPHA)` on the face's vertices. A texture whose alpha is 253
  works too, for entities and block entity renderers. A translucent render type blends the alpha away, so it can't
  carry the mark.
- Say once as your client starts that your mod marks: `owner.marksFullBright(true)`. Luminel only honors 253 while a
  mod says so, so a stray 253 in a resource pack is lit as usual for everyone else.
- `LuminelApi.status().keepsFullBright()` says whether the mark holds this frame. It does while Luminel's own renderer
  draws outside a shader pack. Under a shader pack, with Veil drawing the lights, or once the player turns it off with
  `/luminel fullbright off`, it doesn't, so keep doing what you did before, like drawing your own copy of the face over
  the light.

```java
/** A sign's glowing face: left as drawn where Luminel can, the mod's own copy over the light where it can't. */
final class GlowingFace {
    /** Called once as the client starts, where Luminel is in use. */
    static void register() {
        LuminelApi.owner("mymod").marksFullBright(true);
    }

    /** The alpha the face's vertices take. */
    static int vertexAlpha() {
        return LuminelCheck.active ? LuminelApi.FULL_BRIGHT_ALPHA : 255;
    }

    /** Whether the mod draws its own copy of the face over the light this frame, as it did before the mark. */
    static boolean drawsOwnCopy() {
        return LuminelCheck.active && LuminelApi.drawing() && !LuminelApi.status().keepsFullBright();
    }
}
```

Blocks baked into chunks aren't covered: from 26.1 the game draws a block texture with alpha under 255 as
translucent. The mark stays 253 for all of 1.x, so you can bake it into textures and vertex colors.

## 8. Shadows, fog, water and glass

Every group casts shadows unless told otherwise: a full opaque block between a light and a surface keeps the light
off it, with a soft edge. A light's own block never shadows it, so a light inside a lamp block lights the room round
it. With Luminel's own renderer, light through stained glass or panes takes the glass's color, and tinted glass
stops it. Slabs, stairs and snow stop light by their shapes, and so do closed doors and trapdoors, though the game's
own light passes them.

![A room lit magenta and cyan](images/room.jpg)
*Each pillar's shadow from one light takes the other's color.*

`group.shadows(false)` lets a group's light through walls, for many small lights moving fast. A new light waits for
its shadow, a few frames for a long reach. Shadows end 48 blocks from the camera.

Luminel's own renderer fogs its light and quads by the game's fog, except under a shader pack. It lights water,
stained glass and ice faintly from either side, the nearest layer only, unless the player sets `"translucents":
false`. It lights particles and the player's hand too, never brighter than full daylight makes them, but flames and
sparks keep their own glow. Your mod's particles are lit too, as long as the game draws them with its own particle
shader or pipelines.

![A pool and a stained-glass window at night](images/translucents.jpg)
*A light sunk in a pool and one by a window, with `translucents` off (left) and on (right).*

## 9. Colored lamps that give off game light

A lamp block's own game light turns a colored light over it pale, so section 2's lamp stands in for it with
`standsInFor(level)`, at the reach of its block's light level. It stands in for the light-giving blocks it lies in or
touches, in the picture only: light levels and mob spawning stay the game's. Their light takes the lamp's color as far
as the lamp's reach, so a room's far corners are lit dimly in its color; at the reach of the block's level that is all
of it. Its own block's faces keep their glow. The block's light level sets how bright that light is and how far it
spreads, so pass the light's full color: `color(0xFFAA33).standsInFor(7)` is a level-7 lamp in orange, and a color
darkened for level 7 is dimmed twice. A darker color or lower intensity dims it further, as for a pulsing lamp. A run
whose color changes along it stands in by the color of each part, so a chase's dark tail looks as a dark lamp would.
What it lights takes its color as under a real lamp: under a red one a diamond sword goes dark. Art drawn full-bright,
as glowing sign text or a screen, keeps its look where it shows brighter than a white block beside it, and holds still
while the game's lamps flicker; dimmer art, and an item in a glow item frame, take the color like any surface. A light
that changes blocks more than once a second stands in for none until it settles. Only Luminel's own renderer stands
lights in (`status().standIns()`), and not in posed groups or for flashes. On a Sable ship the blocks' game light stays
in the ship's plot, so a light standing in there lights the world around the ship the way its blocks would, in its
color. The ship's own blocks keep the game's light. Lights stand in up to at least 48 blocks from the camera. Farther
away they light as if they didn't stand in.

Several lights can stand in for the same block, like the tubes of a sign. Lights add up, so eight tubes standing in
light the room like eight lamps. Give each light a share of the block's light with `standInShare`, for example by tube
length, so that the shares of the lights in each block add up to 1. Together they then light the room like one lamp of
the block's level, around corners too. A light counts its share in every block it lies in or touches, so cut a tube at
the edge of a block. Don't divide the intensity between them instead, because that also dims the block's light around
them.

Say a sign's tubes don't lie in every lit block of it, like letters on a glowing board. The blocks no tube lies in keep
their warm game light around the sign. Give each light the sign's blocks with
`standInBox(BlockBox.of(x1, y1, z1, x2, y2, z2))`, then it stands in for every lit block in that box as well, and
recolors their light as far from the box as from itself. The box has to hold or touch the light, and it's at most 16
blocks on a side and 256 blocks in all (`BlockBox.MAX_SIDE`, `MAX_BLOCKS`): a bigger one stands in for nothing, and the
log says so once. Use the same box for all lights of a sign, since each light counts its share in
every block of the box. That goes for a lamp next to the sign too, so keep the box tight. Luminel takes a box whole or
not at all, so a sign never stands in halfway. Boxes that overlap count as one, and Luminel stands in for 256 lit
blocks at most, so keep the boxes of signs next to each other apart. Changing the box counts as a move.

Far away, one light can stand for a whole sign. Give it the sign's box and count it as the lights it replaces with
`countsAs`. It then lights like that many copies of itself in one place, so the room gets the sign's full light and the
light ranks like the sign at the cap. Work it out from the tubes it replaces:

- Add up each tube's color times its intensity times its share, each channel from 0 to 1. Call that sum S.
- Its share is the sum of the tubes' shares, at most 1. Its count is that sum over its share, so eight tubes at share
  0.5 make one light at share 1 that `countsAs(4)`.
- Its intensity is the brightest channel of S over the sum of the shares.
- Its color is S, scaled up until its brightest channel is full.

Its own light then matches the tubes'. The block's light it takes out goes by the brightest channel, so tubes that peak
in different channels, like red and blue, give that light back only roughly. Share and count multiply. A share splits
a block's light between lights, a count merges lights into one. Don't put the count into the intensity, as the
intensity also sets how strong the block's light comes back. A light counts as 256 at most (`Light.MAX_COUNT`), so a
bigger merge comes out dimmer. All its light comes from one point, so anything closer to it than the sign is wide gets
a hot spot. On a sign wider than a few blocks, merge into a few lights instead of one, each about a block at most from
the farthest tube it stands for.

Only draw the parts that really glow at full brightness. Luminel judges a surface by the game's light at its position,
so a dark backing, a frame or a switched-off tube drawn full-bright looks lighter than it is, and Luminel lights it up.
Draw those with the light your renderer gets (`packedLight`, or `lightCoords` from 1.21.11).

![End rods under a pink strip](images/stand-in.jpg)
*End rods under a pink strip: pale over their warm game light (left), pink standing in for it (right).*

## 10. Shader packs

A pack that supports Luminel draws the lights itself, inside its own fog and bloom, as the backend `shaderpack`,
without shadows or stand-ins. Under other packs nothing is drawn unless the player sets `"drawUnderShaderPacks":
true`. Pack authors: [shader-packs.md](shader-packs.md).

## 11. Threads and limits

Place, change and remove lights on the client's main thread; owners and groups can be made anywhere. Off it a call
throws once Luminel has started, so hand a packet's work to `Minecraft.getInstance().execute(...)`. Leaving a level
removes every light; the next `set` places them again, unless the group was made for that level (`newGroup(level)`),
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

Three commands, two calls and a line on the F3 screen say what Luminel made of your lights last frame:

- `/luminel lights [modid]` lists the ten lights nearest the camera, each with its place key, and why any wasn't
  drawn. Add `cap` to see the lights ranked just above and below the cap instead, with the score each was ranked by.
- `group.state(index)`, or `state(key)` in a keyed group, says how a light fared in the last frame: drawn, new,
  waiting for its shadow, waiting for a place, past the cap, not drawable, waiting under its key, another level, or
  none. Use it for logs, checks, or to lower your own detail when a light stays past the cap for more than a few
  ticks. Draw your fallback based on `visibility`, because from a renderer `state` is one frame behind. More answers
  may be added later, but a light the cap leaves out always answers past the cap. A light chosen while others fade out
  to make room answers waiting for a place for a few ticks, so don't count it as lost.
- `group.inSight(index)`, or `inSight(key)`, says whether that light's reach was in view last frame. Lights in view win
  at the cap, so when you lower your detail, only count the lights that are past the cap and in sight. Keep setting the
  ones out of sight though: their light can still reach what you see.
- `/luminel owners` counts each mod's lights placed, drawn, standing in, set aside and refused.
- `/luminel debug on` draws the lights near the camera as lines, with their reach, facing and cone: green drawn,
  yellow lost to the cap, aqua waiting for its shadow, red not drawn.
- The F3 line names the backend, counts the lights drawn of those placed, and for Luminel's own renderer gives what
  its pass costs the GPU each frame (average and worst), how long the processor took to hand the frame to the GPU
  (`draw`: long here while the GPU is fast means the driver made it wait) and what Luminel's work costs the processor.
  On macOS the pass is timed only for 30 seconds after `/luminel status` (so ask twice), and timing it makes each
  timed frame wait for the GPU, so the frame rate runs a little low for those 30 seconds. F3 alone shows no GPU time
  there.

Which call to read for what:

| Call | Says | Read it for |
|---|---|---|
| `visibility` | how visible the light is this frame: 1 drawn whole, 0 not drawn | your fallback, at `1 - visibility` |
| `drawn` | whether any of it is drawn this frame, `visibility > 0` | a fallback that's on or off |
| `state` | how it fared last frame, a frame behind from a renderer | logs, checks, detail while it stays `PAST_CAP` |
| `inSight` | whether its reach was in view last frame | your detail: count only the lights past the cap and in sight |

## 13. A lamp without a block entity

A block that needs only one fixed color needs no Java: a file in your mod's assets,
`assets/mymod/luminel/lights/<name>.json`, gives it a light that stands in for its game light
([light-files.md](light-files.md)). The same file lights items, held or dropped, and entities.

## 14. Testing without the game

`dev.luminel:luminel-api-testkit` runs your Luminel code in plain unit tests: add it with `testImplementation` at
Luminel's version. `TestLuminel.start()`
takes Luminel's place: it keeps the lights your code places, `tick(n)` runs leases and flashes down, and `status(...)`
and `visibility(...)` set its answers. Like Luminel, it starts drawing nothing, so a test of what's drawn first sets
`status(TestLuminel.Status.ownRenderer())`. A new light shows at 0 until the test steps a frame with `frame()`.
Call `start()` before each test, on one thread. `enterLevel(level)` and `leaveLevel()` move the client between levels,
for groups made for one. `callAfterLights(frame)` calls the drawings handed over since `start()`, which drops those of
earlier tests, and `TestLuminel.cornersBeforeTranslucents(frame)` reads their quads' corners back in the world.
`marksFullBright(owner)` says whether your mod marked full-bright art, and `Status.ownRenderer().keepsFullBright(false)`
tries a frame where the mark doesn't hold.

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
