package dev.luminel.testkit;

import dev.luminel.api.AbstractLightGroup;
import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.KeyedLightGroup;
import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LightState;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LitQuads;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import dev.luminel.api.SegmentLight;
import dev.luminel.api.SpotLight;
import dev.luminel.api.engine.EngineSide;
import dev.luminel.api.engine.GroupSettings;
import dev.luminel.api.engine.LightEngine;
import dev.luminel.api.engine.StatusBuilder;
import dev.luminel.testkit.KeptGroup.Placed;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * Exercises a mod's lighting code without starting Minecraft. Call {@link #start()} before each test and run tests
 * sequentially. The kit records lights, flashes, group settings and calls. You control the level, renderer status,
 * ticks and frames.
 *
 * <p>New lights start at zero visibility. Set {@link Status#ownRenderer()} with {@link #status(Status)} and call
 * {@link #frame()} to make eligible lights visible. Override individual results to test a lamp waiting for a shadow
 * or a fallback fading out. An override needs an existing light. A removed handle, missing index or absent key
 * throws {@link IllegalArgumentException}.
 *
 * <p>The kit keeps every placement and selects all eligible lights without ranking or gradual fades. In game,
 * Luminel currently keeps up to 65,536 lights per mod and considers the nearest 4,096. A simulated flash counts
 * ticks from placement. In game, a flash can wait briefly for a shadow. A removed keyed light drops to zero
 * visibility immediately in the kit and waits three ticks for a handoff. In game it waits through its fade.
 */
public final class TestLuminel {
    /** The ticks a light taken away by key waits under its key: Luminel's fade out, with a frame each tick. */
    private static final int WAIT_TICKS = 3;
    /** A corner's layout, as {@link EngineSide#corners} gives it. */
    private static final int CORNER_BYTES = EngineSide.CORNER_BYTES;
    private static final int UV_AT = EngineSide.UV_AT;
    private static final int COLOR_AT = EngineSide.COLOR_AT;
    private static final int QUAD_CORNERS = 4;
    /** A channel's bits, and its brightest value. */
    private static final int CHANNEL = 0xFF;
    /** The kit the API was started with, or null before the first start. */
    private static TestLuminel started;

    private final Engine engine = new Engine();
    /** Every group handed to the kit, in the order first handed. */
    private final Map<AbstractLightGroup, KeptGroup> groups = new LinkedHashMap<>();
    /** Every light placed with a handle and not yet removed, by its handle. */
    private final Map<LightHandle, Placed> byHandle = new HashMap<>();
    /** The lights each owner's groups sharing keys took away by key, waiting under their keys. */
    private final Map<LightOwner, Map<Object, Placed>> sharedWaiting = new HashMap<>();
    /** The lights taken away by key, waiting under their keys, some no longer, run down a tick at a time. */
    private final Set<Placed> waiting = new LinkedHashSet<>();
    /** What mods handed {@link LuminelApi#drawAfterLights} and is still called, on any thread. */
    private final List<Consumer<LitFrame>> afterLights = new CopyOnWriteArrayList<>();
    /** The calls noted, written on any thread, as afterLights may be called on any. */
    private final List<String> calls = Collections.synchronizedList(new ArrayList<>());
    /** Read on any thread, as the API's status is. */
    private volatile LightStatus status = Status.none().status;
    /** The owners whose mods said they mark pixels full-bright, written on any thread. */
    private final Set<LightOwner> markingFullBright = ConcurrentHashMap.newKeySet();
    /** The visibility of every light a frame chose, not shown at one of its own. */
    private float visibleByDefault = 1F;
    /** The level the client is in, which groups made for a level are compared with; null outside one. */
    private volatile Object level;

    private TestLuminel() {
    }

    /** A kit apart from the API, for Luminel's own test holding the kit to its registry; a mod's tests start theirs. */
    static TestLuminel apart() {
        return new TestLuminel();
    }

    /** The kit's side of the API, which the API hands its calls to once started with it. */
    LightEngine engine() {
        return engine;
    }

    /**
     * Starts a session on the calling thread. Run tests one at a time. The next test can start on a different
     * thread.
     * <p>The first call picks up pending API calls, just as the client does at startup. Each later call clears the
     * previous session's groups, handles, drawings and full-bright marks. Use {@link #reset()} to simulate leaving a
     * level while keeping drawings and marks.
     */
    public static synchronized TestLuminel start() {
        if (started == null) {
            TestLuminel kit = new TestLuminel();
            EngineSide.start(kit.engine);
            started = kit;
        } else {
            EngineSide.restart(started.engine);
            started.newSession();
        }
        return started;
    }

    /** Resets the kit, then drops what a reset keeps: its groups, full-bright marks and drawings after the lights. */
    private void newSession() {
        reset();
        groups.clear();
        byHandle.clear();
        sharedWaiting.clear();
        markingFullBright.clear();
        afterLights.clear();
    }

    /**
     * Creates an empty frame with the camera at these world coordinates in blocks, an identity view matrix and a
     * partial tick of zero. Pass it to {@link #callAfterLights} to run registered drawings. Creating the frame leaves
     * light selection unchanged. Use {@link #frame()} to advance selection.
     */
    public static LitFrame newFrame(double x, double y, double z) {
        return EngineSide.newFrame(new Matrix4f(), x, y, z, 0F);
    }

    /**
     * Creates an empty frame with a copy of the supplied view matrix. Give the camera position in world coordinates
     * and the fraction of a tick to simulate. The view transforms camera-relative positions into view space. A null
     * matrix is rejected.
     */
    public static LitFrame newFrame(Matrix4fc view, double x, double y, double z, float partialTick) {
        return EngineSide.newFrame(Objects.requireNonNull(view, "view"), x, y, z, partialTick);
    }

    /**
     * Simulates leaving the level and restores the initial status and default visibility. Removes lights and
     * flashes, retires handles, drops object-to-group associations and empties the call log. Existing groups keep
     * their settings. Drawing registrations and full-bright marks survive.
     */
    public void reset() {
        leave(null);
        calls.clear();
        status = Status.none().status;
        visibleByDefault = 1F;
        level = null;
    }

    /**
     * Enters a simulated level, leaving the previous one if different. Any non-null object can represent a level.
     * The kit compares levels by identity and starts outside a level.
     */
    public TestLuminel enterLevel(Object entered) {
        Objects.requireNonNull(entered, "level");
        if (level != null && level != entered) {
            leave(entered);
        }
        level = entered;
        return this;
    }

    /** Leaves the current level, removes lights and flashes, retires handles and releases groups held for objects. */
    public TestLuminel leaveLevel() {
        leave(null);
        level = null;
        return this;
    }

    /** Takes every light away as the client leaves for {@code now}, null for none, and has the API know it. */
    private void leave(Object now) {
        groups.values().forEach(this::clear);
        stopWaiting();
        EngineSide.levelLeft(now);
    }

    /**
     * Selects all eligible lights at the default visibility (initially 1) unless a light has its own override. This
     * advances selection only. To run drawings use {@link #callAfterLights}.
     */
    public TestLuminel frame() {
        for (KeptGroup kept : groups.values()) {
            kept.lights.forEach(this::frame);
            kept.flashes.forEach(this::frame);
        }
        return this;
    }

    private void frame(Placed placed) {
        placed.framed = true;
        placed.seen |= draws(placed);
    }

    /**
     * Sets the value reported by {@link LuminelApi#status()}. Use {@link Status#ownRenderer()} for lighting or
     * {@link Status#none()} for a fallback.
     */
    public TestLuminel status(Status given) {
        status = Objects.requireNonNull(given, "status").status;
        return this;
    }

    /**
     * Sets the default fade for selected lights from 0 to 1. Other values throw {@link IllegalArgumentException}.
     * Even an explicit fade reads as 0 if the renderer is off, the cap is unknown or zero, the kind is unsupported
     * or the reach is zero.
     */
    public TestLuminel visibility(float visible) {
        visibleByDefault = checked(visible);
        return this;
    }

    /** Overrides a live handle's fade from 0 to 1, even before a frame. Renderer restrictions still apply. */
    public TestLuminel visibility(LightHandle handle, float visible) {
        at(handle).visibility = checked(visible);
        return this;
    }

    /** Overrides a light's fade from 0 to 1 at its zero-based list index. */
    public TestLuminel visibility(LightGroup group, int index, float visible) {
        at(group, index).visibility = checked(visible);
        return this;
    }

    /** Overrides the keyed light's fade from 0 to 1. A handoff carries the override to the receiving group. */
    public <K> TestLuminel visibility(KeyedLightGroup<K> group, K key, float visible) {
        forKey(group, key).visibility = checked(visible);
        return this;
    }

    /**
     * Overrides the handle's reported state until removal. Without an override, a new light starts at {@code NEW}.
     * After selection, an ineligible light reports {@code NOT_DRAWABLE}, a visible light {@code DRAWN} and an
     * eligible light at zero visibility {@code NEW}.
     */
    public TestLuminel state(LightHandle handle, LightState state) {
        at(handle).state = Objects.requireNonNull(state, "state");
        return this;
    }

    /** Overrides the state of the light at this list index until removal. */
    public TestLuminel state(LightGroup group, int index, LightState state) {
        at(group, index).state = Objects.requireNonNull(state, "state");
        return this;
    }

    /** Overrides the reported state for the light held under this key. */
    public <K> TestLuminel state(KeyedLightGroup<K> group, K key, LightState state) {
        forKey(group, key).state = Objects.requireNonNull(state, "state");
        return this;
    }

    /**
     * Overrides the handle's view test. By default the kit treats {@code DRAWN}, {@code WAITING_FOR_SHADOW},
     * {@code WAITING_FOR_PLACE} and {@code PAST_CAP} as in view.
     */
    public TestLuminel inSight(LightHandle handle, boolean inSight) {
        at(handle).inSight = inSight;
        return this;
    }

    /** Overrides the view test for the light at this list index. */
    public TestLuminel inSight(LightGroup group, int index, boolean inSight) {
        at(group, index).inSight = inSight;
        return this;
    }

    /** Overrides the view test for the light held under this key. */
    public <K> TestLuminel inSight(KeyedLightGroup<K> group, K key, boolean inSight) {
        forKey(group, key).inSight = inSight;
        return this;
    }

    /** The handle's light, refused where it is removed. */
    private Placed at(LightHandle handle) {
        Placed placed = byHandle.get(Objects.requireNonNull(handle, "handle"));
        if (placed == null) {
            throw new IllegalArgumentException("The handle's light is removed");
        }
        return placed;
    }

    /** The group's light at that index, refused where it has none. */
    private Placed at(LightGroup group, int index) {
        Placed placed = placedAt(Objects.requireNonNull(group, "group"), index);
        if (placed == null) {
            throw new IllegalArgumentException("The group has no light at index " + index);
        }
        return placed;
    }

    /** The group's light for that key, refused where it holds none. */
    private Placed forKey(KeyedLightGroup<?> group, Object key) {
        Placed placed = placedFor(Objects.requireNonNull(group, "group"), Objects.requireNonNull(key, "key"));
        if (placed == null) {
            throw new IllegalArgumentException("The group has no light for the key " + key);
        }
        return placed;
    }

    /** The group's light at that index, or null where it has none. */
    private Placed placedAt(LightGroup group, int index) {
        KeptGroup kept = groups.get(group);
        return kept == null ? null : kept.at(index);
    }

    /** The group's light for that key, or null where it holds none. */
    private Placed placedFor(KeyedLightGroup<?> group, Object key) {
        KeptGroup kept = groups.get(group);
        return kept == null ? null : kept.byKey.get(key);
    }

    /**
     * Advances leases, flashes and waiting keys by one client tick. Expiring a lease clears the group and releases
     * any association with an object.
     */
    public TestLuminel tick() {
        for (Map.Entry<AbstractLightGroup, KeptGroup> group : List.copyOf(groups.entrySet())) {
            KeptGroup kept = group.getValue();
            if (kept.leaseRunsOut()) {
                clear(kept);
                EngineSide.leaseRanOut(group.getKey());
            }
            kept.flashes.removeIf(Placed::flashRunsOut);
        }
        waiting.removeIf(Placed::waitRunsOut);
        return this;
    }

    /**
     * Advances the simulated clock by a nonnegative number of ticks. Negative counts throw
     * {@link IllegalArgumentException}.
     */
    public TestLuminel tick(int ticks) {
        if (ticks < 0) {
            throw new IllegalArgumentException("Ticks are none or more, not " + ticks);
        }
        for (int tick = 0; tick < ticks; tick++) {
            tick();
        }
        return this;
    }

    /**
     * Runs registered drawings when {@link LightStatus#afterLights()} is true. Dispatch uses the registrations
     * present when it starts. An exception or linkage error removes that drawing. The kit finishes the others and
     * rethrows the first failure. Inspect submitted quads with {@link #cornersBeforeTranslucents} and
     * {@link #cornersAfterTranslucents}.
     */
    public void callAfterLights(LitFrame frame) {
        Objects.requireNonNull(frame, "frame");
        if (!status.afterLights()) {
            return;
        }
        Throwable first = null;
        for (Consumer<LitFrame> drawing : afterLights) {
            try {
                drawing.accept(frame);
            } catch (Exception | LinkageError failure) {
                afterLights.remove(drawing);
                first = first == null ? failure : suppressing(first, failure);
            }
        }
        if (first != null) {
            throw TestLuminel.<RuntimeException>asThrown(first);
        }
    }

    /** Unregisters all drawings so you can check that your mod switches back to its own pass. */
    public TestLuminel dropAfterLights() {
        afterLights.clear();
        return this;
    }

    /**
     * Returns the early alpha-blended and additive corners together in submission order, four per complete quad.
     * Compare colors with {@link Corner#blended} or {@link Corner#added}. Additive corners store zero alpha.
     */
    public static List<Corner> cornersBeforeTranslucents(LitFrame frame) {
        return corners(frame, frame.beforeTranslucents());
    }

    /** Returns complete quads submitted after translucent blocks, four corners per quad in submission order. */
    public static List<Corner> cornersAfterTranslucents(LitFrame frame) {
        return corners(frame, frame.afterTranslucents());
    }

    private static List<Corner> corners(LitFrame frame, LitQuads quads) {
        ByteBuffer bytes = EngineSide.corners(quads);
        List<String> textures = EngineSide.textures(quads);
        List<Corner> corners = new ArrayList<>(bytes.remaining() / CORNER_BYTES);
        for (int at = 0; at < bytes.limit(); at += CORNER_BYTES) {
            int color = at + COLOR_AT;
            int argb = (bytes.get(color + 3) & CHANNEL) << 24 | (bytes.get(color) & CHANNEL) << 16
                | (bytes.get(color + 1) & CHANNEL) << 8 | bytes.get(color + 2) & CHANNEL;
            corners.add(new Corner(frame.cameraX() + bytes.getFloat(at), frame.cameraY() + bytes.getFloat(at + 4),
                frame.cameraZ() + bytes.getFloat(at + 8), bytes.getFloat(at + UV_AT),
                bytes.getFloat(at + UV_AT + Float.BYTES), argb,
                Optional.ofNullable(textures.get(corners.size() / QUAD_CORNERS))));
        }
        return corners;
    }

    /** Throws a mod's failure as its code threw it, a checked exception from Kotlin's code included. */
    @SuppressWarnings("unchecked")
    private static <T extends Throwable> T asThrown(Throwable failure) throws T {
        throw (T) failure;
    }

    /** The first failure, with a later one noted as suppressed by it. */
    private static Throwable suppressing(Throwable first, Throwable later) {
        first.addSuppressed(later);
        return first;
    }

    /**
     * Returns groups with lights or flashes in the order the kit first saw each group. Includes the group used by
     * {@link LightOwner#flash}.
     */
    public List<AbstractLightGroup> groups(LightOwner owner) {
        return groups.entrySet().stream().filter(entry -> entry.getValue().owner == owner && !entry.getValue().empty())
            .map(Map.Entry::getKey).toList();
    }

    /** Returns all current lights for the owner in {@link #groups} order. Query flashes separately. */
    public List<Light> lights(LightOwner owner) {
        return groups(owner).stream().flatMap(group -> lightsOf(group).stream()).toList();
    }

    /** Whether this owner opted into full-bright marks. The choice survives {@link #reset()}. */
    public boolean marksFullBright(LightOwner owner) {
        return markingFullBright.contains(owner);
    }

    /** Returns the current list in index order without flashes. */
    public List<Light> lights(LightGroup group) {
        return lightsOf(group);
    }

    /** Returns lights with live handles in insertion order without flashes. */
    public List<Light> lights(HandleLightGroup group) {
        return lightsOf(group);
    }

    /** A group's lights now, in the order placed, a keyed group's in no fixed order; no flashes. */
    private List<Light> lightsOf(AbstractLightGroup group) {
        KeptGroup kept = groups.get(group);
        return kept == null ? List.of() : kept.lights.stream().map(placed -> placed.light).toList();
    }

    /** Returns an unmodifiable snapshot of current lights by key. Iteration order is unspecified. */
    @SuppressWarnings("unchecked")
    public <K> Map<K, Light> keyedLights(KeyedLightGroup<K> group) {
        KeptGroup kept = groups.get(group);
        Map<K, Light> keyed = new LinkedHashMap<>();
        if (kept != null) {
            kept.lights.stream().filter(placed -> placed.key != null).forEach(placed -> keyed.put((K) placed.key,
                placed.light));
        }
        return Collections.unmodifiableMap(keyed);
    }

    /** Returns all live flashes for this owner, including those placed with {@link LightOwner#flash}. */
    public List<Light> flashes(LightOwner owner) {
        return groups(owner).stream().flatMap(group -> flashes(group).stream()).toList();
    }

    /** Returns the flashes still running in this group. */
    public List<Light> flashes(AbstractLightGroup group) {
        KeptGroup kept = groups.get(group);
        return kept == null ? List.of() : kept.flashes.stream().map(placed -> placed.light).toList();
    }

    /** Returns the group's effective settings including defaults, even before its first placement. */
    public Settings settings(AbstractLightGroup group) {
        KeptGroup kept = groups.get(Objects.requireNonNull(group, "group"));
        if (kept == null) {
            GroupSettings given = EngineSide.settings(group);
            return Settings.DEFAULTS.priority(given.priority()).follow(given.pose()).lease(given.leaseTicks())
                .shadows(given.shadows()).smooth(given.smooth()).shareKeys(given.shareKeys());
        }
        return Settings.DEFAULTS.priority(kept.priority).follow(kept.pose).lease(kept.leaseTicks).shadows(kept.shadows)
            .smooth(kept.smooth).shareKeys(kept.shareKeys);
    }

    /**
     * Returns API calls recorded in order since startup or reset, including placement, renewal, settings and
     * registration changes. For example, an indexed update records {@code set 2 lights} and a keyed update records
     * {@code set 2 lights by key}.
     */
    public List<String> calls() {
        synchronized (calls) {
            return List.copyOf(calls);
        }
    }

    /**
     * Immutable group settings for assertions. Start with {@link #defaults()} and change the fields your mod sets,
     * for example {@code Settings.defaults().priority(LightPriority.HIGH).lease(20)}.
     */
    public static final class Settings {
        private static final Settings DEFAULTS = new Settings(LightPriority.NORMAL, null, 0, true, true, false);

        private final LightPriority priority;
        private final PoseSource pose;
        private final int leaseTicks;
        private final boolean shadows;
        private final boolean smooth;
        private final boolean shareKeys;

        private Settings(LightPriority priority, PoseSource pose, int leaseTicks, boolean shadows, boolean smooth,
            boolean shareKeys) {
            this.priority = priority;
            this.pose = pose;
            this.leaseTicks = leaseTicks;
            this.shadows = shadows;
            this.smooth = smooth;
            this.shareKeys = shareKeys;
        }

        /** Returns normal priority, world coordinates, no lease, shadows and smoothing enabled, and private keys. */
        public static Settings defaults() {
            return DEFAULTS;
        }

        /** Returns the group's priority. */
        public LightPriority priority() {
            return priority;
        }

        /** Returns the pose, or an empty optional for world coordinates. */
        public Optional<PoseSource> pose() {
            return Optional.ofNullable(pose);
        }

        /** Returns the configured lease in ticks, or empty for no lease. */
        public OptionalInt leaseTicks() {
            return leaseTicks > 0 ? OptionalInt.of(leaseTicks) : OptionalInt.empty();
        }

        /** Whether the group requests shadows. */
        public boolean shadows() {
            return shadows;
        }

        /** Whether the group allows smoothing. */
        public boolean smooth() {
            return smooth;
        }

        /** Whether the group opts into keyed handoffs. */
        public boolean shareKeys() {
            return shareKeys;
        }

        /** Returns a copy with the given non-null priority. */
        public Settings priority(LightPriority given) {
            return new Settings(Objects.requireNonNull(given, "priority"), pose, leaseTicks, shadows, smooth,
                shareKeys);
        }

        /** Returns a copy following this pose. Pass null to use world coordinates. */
        public Settings follow(PoseSource given) {
            return new Settings(priority, given, leaseTicks, shadows, smooth, shareKeys);
        }

        /** Returns a copy with this lease in ticks. Zero or less removes it. */
        public Settings lease(int ticks) {
            return new Settings(priority, pose, Math.max(ticks, 0), shadows, smooth, shareKeys);
        }

        /** Returns a copy without a lease. */
        public Settings noLease() {
            return lease(0);
        }

        /** Returns a copy with the given shadow setting. */
        public Settings shadows(boolean on) {
            return new Settings(priority, pose, leaseTicks, on, smooth, shareKeys);
        }

        /** Returns a copy with the given smoothing setting. */
        public Settings smooth(boolean on) {
            return new Settings(priority, pose, leaseTicks, shadows, on, shareKeys);
        }

        /** Returns a copy with the given key sharing setting. */
        public Settings shareKeys(boolean on) {
            return new Settings(priority, pose, leaseTicks, shadows, smooth, on);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Settings settings && priority == settings.priority && pose == settings.pose
                && leaseTicks == settings.leaseTicks && shadows == settings.shadows && smooth == settings.smooth
                && shareKeys == settings.shareKeys;
        }

        @Override
        public int hashCode() {
            return Objects.hash(priority, System.identityHashCode(pose), leaseTicks, shadows, smooth, shareKeys);
        }

        @Override
        public String toString() {
            return "Settings[priority " + priority + ", pose " + pose + ", lease " + leaseTicks + ", shadows "
                + shadows + ", smooth " + smooth + ", shareKeys " + shareKeys + "]";
        }
    }

    /**
     * Renderer capabilities for a test. Each change returns a new value and leaves other fields alone. For example,
     * {@code Status.ownRenderer().shadows(false).maxLights(64)} models a player who lowered the light cap and
     * disabled shadows.
     */
    public static final class Status {
        private static final Set<Class<? extends Light>> EVERY_KIND = Set.of(PointLight.class, SegmentLight.class,
            SpotLight.class);

        private final LightStatus status;
        /** The most lights as given, kept while not drawing, which the status then leaves out. */
        private final OptionalInt maxLights;

        private Status(StatusBuilder built) {
            status = built.build();
            maxLights = built.maxLights();
        }

        /** Returns the initial status with no active renderer and an unknown cap. */
        public static Status none() {
            return new Status(new StatusBuilder());
        }

        /**
         * Models Luminel's depth renderer with all light shapes, a cap of 256, shadows, stand-ins, the after-lights
         * pass, full-bright support, spot masks and beams in the air.
         */
        public static Status ownRenderer() {
            return new Status(new StatusBuilder().backend("depth").drawing(true).maxLights(256).kinds(EVERY_KIND)
                .shadows(true).standIns(true).afterLights(true).keepsFullBright(true).spotMasks(true)
                .haze(true));
        }

        /** Changes the renderer ID reported to the mod. */
        public Status backend(String id) {
            return new Status(builder().backend(id));
        }

        /** Sets whether lighting is active. */
        public Status drawing(boolean drawn) {
            return new Status(builder().drawing(drawn));
        }

        /**
         * Sets the reported cap. Negative values become zero. With a positive cap, the kit selects every eligible
         * light even if the total exceeds the cap. Turning lighting off hides the cap until you turn it back on.
         */
        public Status maxLights(int lights) {
            return new Status(builder().maxLights(lights));
        }

        /** Copies the set of supported shapes. */
        public Status kinds(Set<Class<? extends Light>> drawn) {
            return new Status(builder().kinds(drawn));
        }

        /** Sets whether a shader pack is active. Set its lighting capabilities separately. */
        public Status shaderPack(boolean inUse) {
            return new Status(builder().shaderPack(inUse));
        }

        /** Sets whether the renderer supports shadows. */
        public Status shadows(boolean drawn) {
            return new Status(builder().shadows(drawn));
        }

        /** Sets whether the renderer can replace block light. */
        public Status standIns(boolean drawn) {
            return new Status(builder().standIns(drawn));
        }

        /** Sets whether the kit can dispatch registered drawings. */
        public Status afterLights(boolean announced) {
            return new Status(builder().afterLights(announced));
        }

        /** Sets whether the renderer honors full-bright marks. */
        public Status keepsFullBright(boolean kept) {
            return new Status(builder().keepsFullBright(kept));
        }

        /** Sets whether the renderer shines spot lights through their masks. */
        public Status spotMasks(boolean drawn) {
            return new Status(builder().spotMasks(drawn));
        }

        /** Sets whether the renderer draws spot lights' beams in the air. */
        public Status haze(boolean drawn) {
            return new Status(builder().haze(drawn));
        }

        /** Returns the snapshot that {@link LuminelApi#status()} will report when this value is installed. */
        public LightStatus status() {
            return status;
        }

        private StatusBuilder builder() {
            StatusBuilder builder = new StatusBuilder().backend(status.backend()).drawing(status.drawing())
                .kinds(status.kinds()).shaderPack(status.shaderPack()).shadows(status.shadows())
                .standIns(status.standIns()).afterLights(status.afterLights())
                .keepsFullBright(status.keepsFullBright()).spotMasks(status.spotMasks())
                .haze(status.haze());
            maxLights.ifPresent(builder::maxLights);
            return builder;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Status given && status.equals(given.status) && maxLights.equals(given.maxLights);
        }

        @Override
        public int hashCode() {
            return 31 * status.hashCode() + maxLights.hashCode();
        }

        @Override
        public String toString() {
            return status.toString();
        }
    }

    /**
     * One submitted corner in world coordinates, with float precision relative to the camera. For an untextured quad,
     * {@code texture()} returns an empty optional and both texture coordinates are zero. RGB channels are
     * premultiplied by alpha.
     * For example, input {@code 0x60FFAA33} becomes {@code 0x60604013} when blended and {@code 0x00604013} when
     * additive.
     */
    public record Corner(double x, double y, double z, float u, float v, int argb, Optional<String> texture) {
        /**
         * Creates a corner with its stored color and texture ID. Pass {@code Optional.empty()} for an untextured
         * quad.
         */
        public Corner {
            Objects.requireNonNull(texture, "texture");
        }

        /**
         * Creates an expected untextured corner using the stored color. Convert the input with {@link #blended} or
         * {@link #added} first.
         */
        public Corner(double x, double y, double z, int argb) {
            this(x, y, z, 0F, 0F, argb, Optional.empty());
        }

        /** Converts a straight ARGB input to the premultiplied color stored for alpha blending. */
        public static int blended(int argb) {
            int alpha = argb >>> 24;
            return alpha << 24 | times(argb >> 16, alpha) << 16 | times(argb >> 8, alpha) << 8 | times(argb, alpha);
        }

        /** Converts a straight ARGB input to the premultiplied color stored for addition, with alpha zero. */
        public static int added(int argb) {
            return blended(argb) & 0xFFFFFF;
        }

        /** A channel, the low eight bits, times an alpha out of 255, rounded as Luminel rounds it. */
        private static int times(int channel, int alpha) {
            return ((channel & CHANNEL) * alpha + CHANNEL / 2) / CHANNEL;
        }
    }

    /** The kit's record of the group, made with the settings the group holds, as one known from a session before. */
    private KeptGroup kept(AbstractLightGroup group) {
        return groups.computeIfAbsent(group, made -> new KeptGroup(made.owner(), EngineSide.settings(made)));
    }

    /** Takes every light and flash of the group away, their handles removed, those given by key waiting. */
    private void clear(KeptGroup kept) {
        kept.lights.forEach(placed -> byHandle.remove(placed.handle));
        kept.lights.stream().filter(placed -> placed.key != null).forEach(this::waitUnderKey);
        kept.lights.clear();
        kept.byKey.clear();
        kept.flashes.clear();
    }

    /**
     * Gives the group's lights by key the lights given, as Luminel's set by key does: those it holds no longer given
     * taken away first, each waiting under its key, then each key kept, taken from those waiting or placed anew.
     */
    private void setByKey(KeptGroup kept, Map<?, ? extends Light> given) {
        kept.renew();
        int set = ++kept.keyedSets;
        List<Placed> unset = kept.lights.stream().filter(placed -> !given.containsKey(placed.key)).toList();
        kept.lights.removeAll(unset);
        for (Placed placed : unset) {
            kept.byKey.remove(placed.key);
            waitUnderKey(placed);
        }
        for (Map.Entry<?, ? extends Light> entry : given.entrySet()) {
            Placed placed = kept.byKey.get(entry.getKey());
            if (placed == null) {
                placed = placedByKey(kept, entry.getKey(), entry.getValue(), set);
            }
            placed.light = entry.getValue();
            placed.keyedSet = set;
        }
    }

    /** A light for a key the group holds none for: the one waiting under it where it may take that, or a new one. */
    private Placed placedByKey(KeptGroup kept, Object key, Light light, int set) {
        Map<Object, Placed> scope = scope(kept);
        Placed placed = scope.get(key);
        if (placed != null && kept.alike(placed.group, key)) {
            scope.remove(key);
            placed.waitingIn = null;
            if (kept.empty()) {
                kept.renew();
            }
            placed.group = kept;
            placed.continuedAt = set;
            kept.lights.add(placed);
        } else {
            placed = kept.place(null, light, 0);
        }
        placed.key = key;
        kept.byKey.put(key, placed);
        return placed;
    }

    /** Has a light taken away by key wait under it, in its group's scope, one waiting under it already let go. */
    private void waitUnderKey(Placed placed) {
        Map<Object, Placed> scope = scope(placed.group);
        Placed before = scope.put(placed.key, placed);
        if (before != null && before != placed) {
            before.waitingIn = null;
        }
        placed.waitingIn = scope;
        placed.waitTicksLeft = WAIT_TICKS;
        waiting.add(placed);
    }

    /** Where the group's lights taken away by key wait: among its owner's while it shares keys, else its own. */
    private Map<Object, Placed> scope(KeptGroup kept) {
        return kept.shareKeys ? sharedWaiting.computeIfAbsent(kept.owner, owner -> new HashMap<>()) : kept.waiting;
    }

    /** Has no light wait under its key any longer, as a level is left. */
    private void stopWaiting() {
        for (Placed placed : waiting) {
            if (placed.waitingIn != null) {
                placed.waitingIn.remove(placed.key, placed);
                placed.waitingIn = null;
            }
        }
        waiting.clear();
    }

    /**
     * The visibility a placed light is shown at: its own where the test gave one, else the kit's once a frame chose it;
     * none where it is removed, or the status draws no light at all or not its kind.
     */
    private float visibilityOf(Placed placed) {
        if (placed == null || !draws(placed)) {
            return 0F;
        }
        if (placed.visibility != null) {
            return placed.visibility;
        }
        return placed.seen ? visibleByDefault : 0F;
    }

    /** Whether a placed light is drawn as the status says: drawing, some lights at once, its kind, and some reach. */
    private boolean draws(Placed placed) {
        LightStatus now = status;
        OptionalInt most = now.maxLights();
        return now.drawing() && most.isPresent() && most.getAsInt() > 0 && now.draws(placed.light.getClass())
            && placed.light.reach() > 0F;
    }

    /**
     * How a light a group holds fares, as the test said, else {@code NEW} until a frame, {@code NOT_DRAWABLE} where it
     * is not drawn as the status says or has no reach, {@code DRAWN} where shown, {@code NEW} where it shows at 0.
     */
    private LightState fared(Placed placed) {
        if (placed.state != null) {
            return placed.state;
        }
        if (!placed.framed && placed.visibility == null) {
            return LightState.NEW;
        }
        if (!draws(placed)) {
            return LightState.NOT_DRAWABLE;
        }
        return visibilityOf(placed) > 0F ? LightState.DRAWN : LightState.NEW;
    }

    /** Whether a light a group holds is in sight, as the test said, else where the frame weighed it as it fared. */
    private boolean inSight(Placed placed) {
        if (placed.inSight != null) {
            return placed.inSight;
        }
        LightState state = fared(placed);
        return state == LightState.DRAWN || state == LightState.WAITING_FOR_SHADOW
            || state == LightState.WAITING_FOR_PLACE || state == LightState.PAST_CAP;
    }

    private static float checked(float visible) {
        if (!(visible >= 0F && visible <= 1F)) {
            throw new IllegalArgumentException("A visibility is from 0 to 1, not " + visible);
        }
        return visible;
    }

    /** The kit's side of the API, which owners, groups and handles hand their calls to. */
    private final class Engine implements LightEngine {
        @Override
        public void add(HandleLightGroup group, LightHandle handle, Light light) {
            calls.add("add " + light);
            byHandle.put(handle, kept(group).place(handle, light, 0));
        }

        @Override
        public void set(LightHandle handle, Light light) {
            calls.add("set " + light);
            Placed placed = byHandle.get(handle);
            if (placed != null) {
                placed.group.renew();
                placed.light = light;
            }
        }

        @Override
        public void set(LightGroup group, List<? extends Light> lights) {
            calls.add("set " + lights.size() + " lights");
            kept(group).set(lights);
        }

        @Override
        public void set(KeyedLightGroup<?> group, Map<?, ? extends Light> lights) {
            calls.add("set " + lights.size() + " lights by key");
            setByKey(kept(group), lights);
        }

        @Override
        public void flash(AbstractLightGroup group, Light light, int ticks) {
            calls.add("flash " + ticks + " " + light);
            kept(group).place(null, light, ticks);
        }

        @Override
        public Light light(LightHandle handle) {
            Placed placed = byHandle.get(handle);
            return placed == null ? null : placed.light;
        }

        @Override
        public void remove(LightHandle handle) {
            calls.add("remove");
            Placed placed = byHandle.remove(handle);
            if (placed != null) {
                placed.group.lights.remove(placed);
            }
        }

        @Override
        public float visibility(LightHandle handle) {
            return visibilityOf(byHandle.get(handle));
        }

        @Override
        public LightState state(LightHandle handle) {
            Placed placed = byHandle.get(handle);
            return placed == null ? LightState.NONE : fared(placed);
        }

        @Override
        public boolean inSight(LightHandle handle) {
            Placed placed = byHandle.get(handle);
            return placed != null && TestLuminel.this.inSight(placed);
        }

        @Override
        public float visibility(LightGroup group, int index) {
            return visibilityOf(placedAt(group, index));
        }

        @Override
        public LightState state(LightGroup group, int index) {
            Placed placed = placedAt(group, index);
            return placed == null ? LightState.NONE : fared(placed);
        }

        @Override
        public boolean inSight(LightGroup group, int index) {
            Placed placed = placedAt(group, index);
            return placed != null && TestLuminel.this.inSight(placed);
        }

        @Override
        public float visibility(KeyedLightGroup<?> group, Object key) {
            return visibilityOf(placedFor(group, key));
        }

        /** A light the group holds by key has it as its {@code group}, placed or taken there. */
        @Override
        public boolean continued(KeyedLightGroup<?> group, Object key) {
            Placed placed = placedFor(group, key);
            return placed != null && placed.continuedAt == placed.group.keyedSets;
        }

        @Override
        public LightState state(KeyedLightGroup<?> group, Object key) {
            Placed placed = placedFor(group, key);
            if (placed != null) {
                return fared(placed);
            }
            KeptGroup kept = groups.get(group);
            Placed waiting = kept == null ? null : scope(kept).get(key);
            return waiting != null && kept.alike(waiting.group, key) ? LightState.WAITING_UNDER_KEY : LightState.NONE;
        }

        @Override
        public boolean inSight(KeyedLightGroup<?> group, Object key) {
            Placed placed = placedFor(group, key);
            return placed != null && TestLuminel.this.inSight(placed);
        }

        @Override
        public boolean removed(LightHandle handle) {
            return !byHandle.containsKey(handle);
        }

        @Override
        public void clear(AbstractLightGroup group) {
            calls.add("clear group");
            KeptGroup kept = groups.get(group);
            if (kept != null) {
                TestLuminel.this.clear(kept);
            }
        }

        @Override
        public void clear(LightOwner owner) {
            calls.add("clear owner");
            groups.values().stream().filter(kept -> kept.owner == owner).forEach(TestLuminel.this::clear);
        }

        @Override
        public void renew(AbstractLightGroup group) {
            calls.add("renew");
            kept(group).renew();
        }

        @Override
        public void settings(AbstractLightGroup group, GroupSettings given) {
            calls.add(given.toString());
            kept(group).take(given);
        }

        @Override
        public LightStatus status() {
            return status;
        }

        @Override
        public void marksFullBright(LightOwner owner, boolean marks) {
            calls.add("marks full-bright " + marks);
            if (marks) {
                markingFullBright.add(owner);
            } else {
                markingFullBright.remove(owner);
            }
        }

        @Override
        public Object level() {
            return level;
        }

        @Override
        public void afterLights(Consumer<LitFrame> drawing) {
            calls.add("after lights");
            afterLights.add(drawing);
        }

        @Override
        public boolean callsAfterLights(Consumer<LitFrame> drawing) {
            return afterLights.contains(drawing);
        }

        @Override
        public void stopAfterLights(Consumer<LitFrame> drawing) {
            calls.add("stop after lights");
            afterLights.remove(drawing);
        }
    }
}
