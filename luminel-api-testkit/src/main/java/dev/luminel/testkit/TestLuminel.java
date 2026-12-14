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
 * Luminel for a mod's unit tests, without the game: {@link #start()} starts the API with this kit in Luminel's place.
 * It keeps the mod's lights as Luminel would, by owner, group and index, key or handle, with settings, leases and
 * flashes, runs leases and flashes down as the test ticks, and answers the status, {@code visibility()} and the level
 * the client is in as the test sets them. Like Luminel, it starts drawing nothing, its most lights unknown, until the
 * test sets the status ({@link #status(Status)}), and a light starts {@code NEW} at visibility 0 until the test steps
 * a frame ({@link #frame()}).
 *
 * <p>The API starts once in a JVM, so call {@code start()} before each test: the first call starts it, later ones give
 * the one kit every test class shares as a new session, dropping the groups, marks and drawings earlier tests left. The
 * thread that calls it is the client's main thread until the next call, so tests placing lights run on it, one at a
 * time, not in parallel.
 *
 * <p>Its frames choose every light the status draws, which shows whole from then on, at 1, until the test says
 * otherwise with {@code visibility}, where Luminel's lights fade in over three ticks and the cap leaves some out. A
 * flash's ticks run from its placing rather than its first frame, and a light taken away by key shows at 0 at once and
 * waits under its key three ticks, where Luminel waits until its fade out ends; it keeps every light, where Luminel
 * keeps 65,536 of a mod's and looks at its nearest 4,096. A test in Luminel's build holds its lights, handles, leases
 * and settings to Luminel's own.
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
     * The kit, started in Luminel's place: the first call in a JVM starts the API with it, handing it what was called
     * before; every later call gives the same kit as a new session, as {@link #reset()} puts it back and with every
     * group, full-bright mark and drawing after the lights ({@link #dropAfterLights}) dropped. The calling thread is
     * the client's main thread until the next call.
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
     * Puts the kit back as a test begins: every light and flash taken away, handle removed and group kept for a key let
     * go, as leaving a level does, the client in no level, no calls noted, and the status and fades back to their
     * defaults. Groups keep their settings and what was handed to {@link LuminelApi#drawAfterLights} stays, as the API
     * hands both over only once; {@link #start()} drops the drawings, so a test whose code hands its drawing over once
     * a JVM resets the kit instead.
     */
    public void reset() {
        leave(null);
        calls.clear();
        status = Status.none().status;
        visibleByDefault = 1F;
        level = null;
    }

    /**
     * Has the client enter that level, any object standing for the game's, which a group made for a level
     * ({@code owner.newGroup(level)}) is compared with by identity; the client first leaves another it was in
     * ({@link #leaveLevel}). It starts in none.
     */
    public TestLuminel enterLevel(Object entered) {
        Objects.requireNonNull(entered, "level");
        if (level != null && level != entered) {
            leave(entered);
        }
        level = entered;
        return this;
    }

    /**
     * Has the client leave the level it is in, as Luminel sees it leave: every light and flash taken away, handle
     * removed and group kept for a key let go, and a group made for that level places none from then on.
     */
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
     * A frame drawn: every light the status draws is chosen, and shows from then on at the kit's visibility, 1 until
     * told, as {@code visibility()}, {@code drawn()} and {@code state()} read it. Until then a light shows at 0 and is
     * {@code NEW}, unless the test gave it a visibility of its own.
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
     * Has {@link LuminelApi#status()} give this from now on: {@link Status#ownRenderer()} for Luminel's own renderer
     * drawing, {@link Status#none()} where nothing draws, as the kit starts.
     */
    public TestLuminel status(Status given) {
        status = Objects.requireNonNull(given, "status").status;
        return this;
    }

    /**
     * Shows every light a frame chose ({@link #frame()}), without a visibility of its own, at that visibility, from 0
     * to 1, as {@code visibility()} and {@code drawn()} read it; 1 until told. A light shows at 0 whatever it is told
     * while the status draws nothing, no lights at once or not its kind, or its most lights are unknown.
     */
    public TestLuminel visibility(float visible) {
        visibleByDefault = checked(visible);
        return this;
    }

    /** Shows the handle's light at that visibility, from 0 to 1, until it is removed, with or without a frame. */
    public TestLuminel visibility(LightHandle handle, float visible) {
        at(handle).visibility = checked(visible);
        return this;
    }

    /** Shows the group's light at that index, as its {@code set} counts, at that visibility until it is removed. */
    public TestLuminel visibility(LightGroup group, int index, float visible) {
        at(group, index).visibility = checked(visible);
        return this;
    }

    /**
     * Shows the group's light for that key, as its {@code set} keeps it, at that visibility until it is taken away; a
     * light passed to another group by key keeps it.
     */
    public <K> TestLuminel visibility(KeyedLightGroup<K> group, K key, float visible) {
        forKey(group, key).visibility = checked(visible);
        return this;
    }

    /**
     * Has the handle's light fare in that state as {@code state()} reads it, until it is removed; otherwise the kit
     * answers {@code NOT_DRAWABLE} where the status draws it not or it has a reach of 0, {@code DRAWN} where it is
     * shown, and {@code NEW} where it shows at 0, as it does until a frame.
     */
    public TestLuminel state(LightHandle handle, LightState state) {
        at(handle).state = Objects.requireNonNull(state, "state");
        return this;
    }

    /** Has the group's light at that index fare in that state, until it is removed, as the handle's form says. */
    public TestLuminel state(LightGroup group, int index, LightState state) {
        at(group, index).state = Objects.requireNonNull(state, "state");
        return this;
    }

    /** Has the group's light for that key fare in that state, until it is taken away, as the handle's form says. */
    public <K> TestLuminel state(KeyedLightGroup<K> group, K key, LightState state) {
        forKey(group, key).state = Objects.requireNonNull(state, "state");
        return this;
    }

    /**
     * Has the handle's light in sight or not as {@code inSight()} reads it, until it is removed; otherwise the kit has
     * it in sight where {@code state} answers {@code DRAWN}, {@code WAITING_FOR_SHADOW}, {@code WAITING_FOR_PLACE} or
     * {@code PAST_CAP}, as a light the frame weighed.
     */
    public TestLuminel inSight(LightHandle handle, boolean inSight) {
        at(handle).inSight = inSight;
        return this;
    }

    /** Has the group's light at that index in sight or not, until it is removed, as the handle's form says. */
    public TestLuminel inSight(LightGroup group, int index, boolean inSight) {
        at(group, index).inSight = inSight;
        return this;
    }

    /** Has the group's light for that key in sight or not, until it is taken away, as the handle's form says. */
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
     * A client tick: each lease runs down a tick, taking away the lights of a group none were placed in within it,
     * which lets go of a group kept for a key, each flash runs down a tick, going once its time is up, and so does each
     * light waiting under its key.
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

    /** That many client ticks, none or more. */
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
     * Calls what mods handed {@link LuminelApi#drawAfterLights} with that frame, while
     * {@link LightStatus#afterLights()} is true. One that throws is not called again, its handle's
     * {@code calledThisFrame()} false from then on, and stops no other, as in Luminel; the kit throws the first failure
     * once the rest have run, so the test sees it. The quads they added are read from the frame afterwards
     * ({@link #cornersBeforeTranslucents}, {@link #cornersAfterTranslucents}).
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

    /**
     * Drops every drawing handed to {@link LuminelApi#drawAfterLights}, as Luminel drops one that throws: its handle's
     * {@code calledThisFrame()} is false from then on, so a test can see the mod's own pass take over.
     */
    public TestLuminel dropAfterLights() {
        afterLights.clear();
        return this;
    }

    /**
     * The corners of the frame's {@code beforeTranslucents()} and {@code additiveBeforeTranslucents()}, which hold the
     * same quads, as Luminel draws them: in the order added, four to a quad, whole quads only. A test tells which of
     * the two a quad went to by its color, {@link Corner#added} against {@link Corner#blended}: an additive quad's
     * alpha is 0.
     */
    public static List<Corner> cornersBeforeTranslucents(LitFrame frame) {
        return corners(frame, frame.beforeTranslucents());
    }

    /**
     * The corners of the frame's {@code afterTranslucents()}, as {@link #cornersBeforeTranslucents} gives the others.
     */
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
     * The owner's groups that have lights or flashes now, in the order the kit was first handed each; the group
     * {@code owner.flash} lights in is one of them.
     */
    public List<AbstractLightGroup> groups(LightOwner owner) {
        return groups.entrySet().stream().filter(entry -> entry.getValue().owner == owner && !entry.getValue().empty())
            .map(Map.Entry::getKey).toList();
    }

    /** The lights of all the owner's groups now, group by group as {@link #groups} gives them; no flashes. */
    public List<Light> lights(LightOwner owner) {
        return groups(owner).stream().flatMap(group -> lightsOf(group).stream()).toList();
    }

    /**
     * Whether the owner's mod said last that it marks pixels full-bright ({@code owner.marksFullBright(true)}); kept
     * through {@link #reset()}, as Luminel keeps it until the game closes.
     */
    public boolean marksFullBright(LightOwner owner) {
        return markingFullBright.contains(owner);
    }

    /** The group's lights now, by index, as its {@code set} and {@code visibility(index)} count them; no flashes. */
    public List<Light> lights(LightGroup group) {
        return lightsOf(group);
    }

    /** The group's lights now, in the order added and not removed; no flashes. */
    public List<Light> lights(HandleLightGroup group) {
        return lightsOf(group);
    }

    /** A group's lights now, in the order placed, a keyed group's in no fixed order; no flashes. */
    private List<Light> lightsOf(AbstractLightGroup group) {
        KeptGroup kept = groups.get(group);
        return kept == null ? List.of() : kept.lights.stream().map(placed -> placed.light).toList();
    }

    /**
     * The group's lights now, by their keys, as its {@code set} and {@code visibility(key)} name them, in no fixed
     * order, so compare it as a map.
     */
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

    /** The owner's flashes whose time is not up, every group's, {@code owner.flash}'s too. */
    public List<Light> flashes(LightOwner owner) {
        return groups(owner).stream().flatMap(group -> flashes(group).stream()).toList();
    }

    /** The group's flashes whose time is not up. */
    public List<Light> flashes(AbstractLightGroup group) {
        KeptGroup kept = groups.get(group);
        return kept == null ? List.of() : kept.flashes.stream().map(placed -> placed.light).toList();
    }

    /**
     * The group's settings as Luminel holds them, those handed over and Luminel's defaults for the rest, or before
     * they are handed over, with its first light, as the group holds them.
     */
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
     * Each call the API handed the kit since it started or was reset, in order: {@code add <light>}, {@code set
     * <light>} for a handle's, {@code set 2 lights} for a group's, {@code set 2 lights by key} for a group's by key,
     * {@code flash 5 <light>}, {@code remove},
     * {@code clear group}, {@code clear owner}, {@code renew}, the settings given as {@code lease 20, shadows false},
     * {@code marks full-bright true} or {@code false}, {@code after lights} and {@code stop after lights}.
     */
    public List<String> calls() {
        synchronized (calls) {
            return List.copyOf(calls);
        }
    }

    /**
     * A group's settings as Luminel holds them, compared as values: a test builds those it expects from
     * {@link #defaults()}, each wither named as the group's setting is, such as
     * {@code Settings.defaults().priority(LightPriority.HIGH).lease(20)}.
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

        /** The settings every group starts with: normal priority, world coordinates, no lease, shadows, smooth. */
        public static Settings defaults() {
            return DEFAULTS;
        }

        public LightPriority priority() {
            return priority;
        }

        /** The pose the group follows, or empty for world coordinates. */
        public Optional<PoseSource> pose() {
            return Optional.ofNullable(pose);
        }

        /** The lease in ticks, or empty for none. */
        public OptionalInt leaseTicks() {
            return leaseTicks > 0 ? OptionalInt.of(leaseTicks) : OptionalInt.empty();
        }

        public boolean shadows() {
            return shadows;
        }

        public boolean smooth() {
            return smooth;
        }

        public boolean shareKeys() {
            return shareKeys;
        }

        public Settings priority(LightPriority given) {
            return new Settings(Objects.requireNonNull(given, "priority"), pose, leaseTicks, shadows, smooth,
                shareKeys);
        }

        /** Following that pose, or none for null. */
        public Settings follow(PoseSource given) {
            return new Settings(priority, given, leaseTicks, shadows, smooth, shareKeys);
        }

        /** A lease of that many ticks, 0 or fewer for none. */
        public Settings lease(int ticks) {
            return new Settings(priority, pose, Math.max(ticks, 0), shadows, smooth, shareKeys);
        }

        /** No lease. */
        public Settings noLease() {
            return lease(0);
        }

        public Settings shadows(boolean on) {
            return new Settings(priority, pose, leaseTicks, on, smooth, shareKeys);
        }

        public Settings smooth(boolean on) {
            return new Settings(priority, pose, leaseTicks, shadows, on, shareKeys);
        }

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
     * What a test has the status say ({@link #status(Status)}), built from {@link #none()} or {@link #ownRenderer()},
     * each wither giving a new one: {@code Status.ownRenderer().shadows(false).maxLights(64)}.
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

        /** Nothing drawn, the most lights unknown: Luminel before its first frame, and the kit as it starts. */
        public static Status none() {
            return new Status(new StatusBuilder());
        }

        /**
         * Luminel's own renderer drawing: every kind of light, 256 at once, with shadows, stand-ins, the moment after
         * the lights and pixels marked full-bright kept as drawn.
         */
        public static Status ownRenderer() {
            return new Status(new StatusBuilder().backend("depth").drawing(true).maxLights(256).kinds(EVERY_KIND)
                .shadows(true).standIns(true).afterLights(true).keepsFullBright(true));
        }

        public Status backend(String id) {
            return new Status(builder().backend(id));
        }

        public Status drawing(boolean drawn) {
            return new Status(builder().drawing(drawn));
        }

        /** Drawing at most that many lights at once, none or more; while not drawing, the status gives none. */
        public Status maxLights(int lights) {
            return new Status(builder().maxLights(lights));
        }

        public Status kinds(Set<Class<? extends Light>> drawn) {
            return new Status(builder().kinds(drawn));
        }

        public Status shaderPack(boolean inUse) {
            return new Status(builder().shaderPack(inUse));
        }

        public Status shadows(boolean drawn) {
            return new Status(builder().shadows(drawn));
        }

        public Status standIns(boolean drawn) {
            return new Status(builder().standIns(drawn));
        }

        public Status afterLights(boolean announced) {
            return new Status(builder().afterLights(announced));
        }

        public Status keepsFullBright(boolean kept) {
            return new Status(builder().keepsFullBright(kept));
        }

        /** The status as {@link LuminelApi#status()} gives it. */
        public LightStatus status() {
            return status;
        }

        private StatusBuilder builder() {
            StatusBuilder builder = new StatusBuilder().backend(status.backend()).drawing(status.drawing())
                .kinds(status.kinds()).shaderPack(status.shaderPack()).shadows(status.shadows())
                .standIns(status.standIns()).afterLights(status.afterLights())
                .keepsFullBright(status.keepsFullBright());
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
     * A corner as Luminel draws it: its place in the world, in blocks, to a float's precision from the camera, where it
     * samples its quad's texture, and its color times its alpha, 0xAARRGGBB, laid on the picture as
     * {@code picture * (1 - alpha / 255) + color}. A corner given {@code 0x60FFAA33} reads
     * {@link #blended blended(0x60FFAA33)}, {@code 0x60604013}, or as an additive quad's, whose alpha is 0,
     * {@link #added added(0x60FFAA33)}, {@code 0x00604013}. The texture is the id its quad's corners were added
     * under, through {@code textured}; an untextured quad's corners have none (empty), and u and v of 0.
     */
    public record Corner(double x, double y, double z, float u, float v, int argb, Optional<String> texture) {
        public Corner {
            Objects.requireNonNull(texture, "texture");
        }

        /** An untextured corner. */
        public Corner(double x, double y, double z, int argb) {
            this(x, y, z, 0F, 0F, argb, Optional.empty());
        }

        /** What a corner of {@code beforeTranslucents()} or {@code afterTranslucents()} given {@code argb} reads. */
        public static int blended(int argb) {
            int alpha = argb >>> 24;
            return alpha << 24 | times(argb >> 16, alpha) << 16 | times(argb >> 8, alpha) << 8 | times(argb, alpha);
        }

        /** What an additive corner given {@code argb} reads: the color it adds, alpha 0. */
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
