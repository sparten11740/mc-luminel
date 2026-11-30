package dev.luminel.testkit;

import dev.luminel.api.Light;
import dev.luminel.api.LightEngine;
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
import dev.luminel.testkit.KeptGroup.Placed;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Luminel for a mod's unit tests, without the game: {@link #start()} starts the API with this kit in Luminel's place.
 * It keeps the mod's lights as Luminel would, by owner, group and index or key, with handles, settings, leases and
 * flashes, runs leases and flashes down as the test ticks, and answers the status, {@code shown()} and the level the
 * client is in as the test sets them.
 *
 * <p>The API starts once in a JVM, so call {@code start()} before each test: the first call starts it, later ones reset
 * the one kit every test class shares, dropping the drawings after the lights earlier tests handed over. The thread
 * that first calls it is the client's main thread from then on, so tests placing lights run on it, not in parallel.
 *
 * <p>It draws no frames, so a flash's ticks run from its placing rather than its first frame, and a light taken away by
 * key shows at 0 at once and waits under its key three ticks, where Luminel waits until its fade out ends; it keeps
 * every light, where Luminel keeps 65,536 of a mod's and looks at its nearest 4,096; and lights are shown as the test
 * says. A test in Luminel's build holds its lights, handles, leases and settings to Luminel's own.
 */
public final class TestLuminel {
    /** What the status says until a test says otherwise: Luminel's own renderer drawing. */
    private static final LightStatus OWN_RENDERER = LightStatus.none().backend("depth").drawing(true).maxLights(256)
        .kinds(Set.of(PointLight.class, SegmentLight.class, SpotLight.class)).shadows(true).standIns(true)
        .afterLights(true);
    /** The ticks a light taken away by key waits under its key: Luminel's fade out, with a frame each tick. */
    private static final int WAIT_TICKS = 3;
    /** The bytes of a corner in {@link LitQuads#corners()}, and where its colour starts, after x, y and z. */
    private static final int CORNER_BYTES = 16;
    private static final int COLOUR_AT = 3 * Float.BYTES;
    /** A channel's bits, and its brightest value. */
    private static final int CHANNEL = 0xFF;
    /** The kit the API was started with, or null before the first start. */
    private static TestLuminel started;

    private final Engine engine = new Engine();
    /** Every group handed to the kit, in the order first handed. */
    private final Map<LightGroup, KeptGroup> groups = new LinkedHashMap<>();
    /** Every light placed with a handle and not yet removed, by its handle. */
    private final Map<LightHandle, Placed> byHandle = new HashMap<>();
    /** The lights each owner's groups sharing keys took away by key, waiting under their keys. */
    private final Map<LightOwner, Map<Object, Placed>> sharedWaiting = new HashMap<>();
    /** The lights taken away by key, waiting under their keys, some no longer, run down a tick at a time. */
    private final List<Placed> waiting = new ArrayList<>();
    /** What mods handed {@link LuminelApi#drawAfterLights} and is still called, on any thread. */
    private final List<Consumer<LitFrame>> afterLights = new CopyOnWriteArrayList<>();
    /** The calls noted, written on any thread, as afterLights may be called on any. */
    private final List<String> calls = Collections.synchronizedList(new ArrayList<>());
    /** Read on any thread, as the API's status is. */
    private volatile LightStatus status = OWN_RENDERER;
    /** The fade of every light not shown at one of its own. */
    private float shownByDefault = 1F;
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
     * before; every later call resets it ({@link #reset()}), drops every drawing after the lights
     * ({@link #dropAfterLights}) and gives the same kit. Until 0.1.0-alpha.24 the drawings stayed.
     */
    public static synchronized TestLuminel start() {
        if (started == null) {
            TestLuminel kit = new TestLuminel();
            LuminelApi.start(kit.engine);
            started = kit;
        } else {
            started.reset();
            started.dropAfterLights();
        }
        return started;
    }

    /**
     * Puts the kit back as a test begins: every light and flash taken away and handle removed, as leaving a level does,
     * the client in no level, no calls noted, and the status and fades back to their defaults. Groups keep their
     * settings and what was handed to {@link LuminelApi#drawAfterLights} stays, as the API hands both over only once;
     * {@link #start()} drops the drawings, so a test whose code hands its drawing over once a JVM resets the kit
     * instead.
     */
    public void reset() {
        groups.values().forEach(this::clear);
        stopWaiting();
        calls.clear();
        status = OWN_RENDERER;
        shownByDefault = 1F;
        level = null;
    }

    /**
     * Has the client enter that level, any object standing for the game's, which a group made for a level
     * ({@code owner.group(level)}) is compared with by identity; the client first leaves another it was in
     * ({@link #leaveLevel}). It starts in none.
     */
    public TestLuminel enterLevel(Object entered) {
        Objects.requireNonNull(entered, "level");
        if (level != null && level != entered) {
            leaveLevel();
        }
        level = entered;
        return this;
    }

    /**
     * Has the client leave the level it is in, as Luminel sees it leave: every light and flash taken away and handle
     * removed, and a group made for that level places none from then on.
     */
    public TestLuminel leaveLevel() {
        groups.values().forEach(this::clear);
        stopWaiting();
        level = null;
        return this;
    }

    /**
     * Has {@link LuminelApi#status()} give this from now on, {@code LightStatus.none()} where nothing draws. It starts
     * as Luminel's own renderer's: drawing every kind of light, 256 at once, with shadows, stand-ins and the moment
     * after the lights.
     */
    public TestLuminel status(LightStatus given) {
        status = Objects.requireNonNull(given, "status");
        return this;
    }

    /**
     * Shows every light without a fade of its own at that fade, from 0 to 1, as {@code shown()} and {@code drawn()}
     * read it; 1 until told. A light shows at 0 whatever it is told while the status draws nothing, no lights at once
     * or not its kind.
     */
    public TestLuminel shown(float fade) {
        shownByDefault = checked(fade);
        return this;
    }

    /** Shows the handle's light at that fade, from 0 to 1, until it is removed. */
    public TestLuminel shown(LightHandle handle, float fade) {
        Placed placed = byHandle.get(Objects.requireNonNull(handle, "handle"));
        if (placed == null) {
            throw new IllegalArgumentException("The handle's light is removed");
        }
        placed.fade = checked(fade);
        return this;
    }

    /** Shows the group's light at that index, as its {@code set} counts, at that fade until it is removed. */
    public TestLuminel shown(LightGroup group, int index, float fade) {
        KeptGroup kept = groups.get(Objects.requireNonNull(group, "group"));
        Placed placed = kept == null ? null : kept.at(index);
        if (placed == null) {
            throw new IllegalArgumentException("The group has no light at index " + index);
        }
        placed.fade = checked(fade);
        return this;
    }

    /**
     * Shows the group's light for that key, as its {@code set} by key keeps it, at that fade until it is taken away; a
     * light passed to another group by key keeps it. From 0.1.0-alpha.23.
     */
    public TestLuminel shownFor(LightGroup group, Object key, float fade) {
        KeptGroup kept = groups.get(Objects.requireNonNull(group, "group"));
        Placed placed = kept == null ? null : kept.byKey.get(Objects.requireNonNull(key, "key"));
        if (placed == null) {
            throw new IllegalArgumentException("The group has no light for the key " + key);
        }
        placed.fade = checked(fade);
        return this;
    }

    /**
     * Has the group's light for that key, as its {@code set} by key keeps it, fare in that state as {@code whyFor}
     * reads it, until it is taken away; otherwise the kit answers {@code DRAWN} where it is shown, {@code NEW} where it
     * shows at 0, {@code NOT_DRAWABLE} where the status draws it not. From 0.1.0-alpha.24.
     */
    public TestLuminel whyFor(LightGroup group, Object key, LightState state) {
        KeptGroup kept = groups.get(Objects.requireNonNull(group, "group"));
        Placed placed = kept == null ? null : kept.byKey.get(Objects.requireNonNull(key, "key"));
        if (placed == null) {
            throw new IllegalArgumentException("The group has no light for the key " + key);
        }
        placed.state = Objects.requireNonNull(state, "state");
        return this;
    }

    /**
     * A client tick: each lease runs down a tick, taking away the lights of a group not renewed or set within it, each
     * flash runs down a tick, going once its time is up, and so does each light waiting under its key.
     */
    public TestLuminel tick() {
        for (KeptGroup kept : groups.values()) {
            if (kept.leaseRunsOut()) {
                clear(kept);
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
     * {@link LightStatus#afterLights()} is true. One that throws is not called again, its handle's {@code called()}
     * false from then on, and stops no other, as in Luminel; the kit throws the first failure once the rest have run,
     * so the test sees it. The quads they added are read from the frame afterwards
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
            } catch (RuntimeException | LinkageError failure) {
                afterLights.remove(drawing);
                first = first == null ? failure : suppressing(first, failure);
            }
        }
        if (first instanceof RuntimeException runtime) {
            throw runtime;
        }
        if (first != null) {
            throw (LinkageError) first;
        }
    }

    /**
     * Drops every drawing handed to {@link LuminelApi#drawAfterLights}, as Luminel drops one that throws: its handle's
     * {@code called()} is false from then on, so a test can see the mod's own pass take over.
     */
    public TestLuminel dropAfterLights() {
        afterLights.clear();
        return this;
    }

    /**
     * The corners of the frame's {@code beforeTranslucents()} and {@code additiveBeforeTranslucents()}, which hold the
     * same quads, as Luminel draws them: in the order added, four to a quad, whole quads only. A test tells which of
     * the two a quad went to by its colour, {@link Corner#added} against {@link Corner#blended}: an additive quad's
     * alpha is 0. From 0.1.0-alpha.24.
     */
    public static List<Corner> cornersBeforeTranslucents(LitFrame frame) {
        return corners(frame, frame.beforeTranslucents());
    }

    /**
     * The corners of the frame's {@code afterTranslucents()}, as {@link #cornersBeforeTranslucents} gives the others.
     * From 0.1.0-alpha.24.
     */
    public static List<Corner> cornersAfterTranslucents(LitFrame frame) {
        return corners(frame, frame.afterTranslucents());
    }

    /**
     * The corners {@link #cornersBeforeTranslucents} gives.
     *
     * @deprecated Named for the batch's moment now: use {@link #cornersBeforeTranslucents}.
     */
    @Deprecated(since = "0.1.0-alpha.24")
    public static List<Corner> corners(LitFrame frame) {
        return cornersBeforeTranslucents(frame);
    }

    /**
     * The corners {@link #cornersAfterTranslucents} gives.
     *
     * @deprecated Named for the batch's moment now: use {@link #cornersAfterTranslucents}.
     */
    @Deprecated(since = "0.1.0-alpha.24")
    public static List<Corner> overlayCorners(LitFrame frame) {
        return cornersAfterTranslucents(frame);
    }

    private static List<Corner> corners(LitFrame frame, LitQuads quads) {
        ByteBuffer bytes = quads.corners();
        List<Corner> corners = new ArrayList<>(bytes.remaining() / CORNER_BYTES);
        for (int at = 0; at < bytes.limit(); at += CORNER_BYTES) {
            int colour = at + COLOUR_AT;
            int argb = (bytes.get(colour + 3) & CHANNEL) << 24 | (bytes.get(colour) & CHANNEL) << 16
                | (bytes.get(colour + 1) & CHANNEL) << 8 | bytes.get(colour + 2) & CHANNEL;
            corners.add(new Corner(frame.cameraX() + bytes.getFloat(at), frame.cameraY() + bytes.getFloat(at + 4),
                frame.cameraZ() + bytes.getFloat(at + 8), argb));
        }
        return corners;
    }

    /** The first failure, with a later one noted as suppressed by it. */
    private static Throwable suppressing(Throwable first, Throwable later) {
        first.addSuppressed(later);
        return first;
    }

    /** The owner's groups that have lights or flashes now, in the order the kit was first handed each. */
    public List<LightGroup> groups(LightOwner owner) {
        return groups.entrySet().stream().filter(entry -> entry.getValue().owner == owner && !entry.getValue().empty())
            .map(Map.Entry::getKey).toList();
    }

    /** The lights of all the owner's groups now, group by group as {@link #groups} gives them; no flashes. */
    public List<Light> lights(LightOwner owner) {
        return groups(owner).stream().flatMap(group -> lights(group).stream()).toList();
    }

    /**
     * The group's lights now, by index, as its {@code set} and {@code shown(index)} count them, or for a group given
     * its lights by key in no fixed order ({@link #keyedLights} has them by key); no flashes.
     */
    public List<Light> lights(LightGroup group) {
        KeptGroup kept = groups.get(group);
        return kept == null ? List.of() : kept.lights.stream().map(placed -> placed.light).toList();
    }

    /**
     * The group's lights given by key now, by their keys, as its {@code set} by key and {@code shownFor} name them, in
     * no fixed order, so compare it as a map; none for a group given its lights another way. From 0.1.0-alpha.23.
     */
    public Map<Object, Light> keyedLights(LightGroup group) {
        KeptGroup kept = groups.get(group);
        Map<Object, Light> keyed = new LinkedHashMap<>();
        if (kept != null) {
            kept.lights.stream().filter(placed -> placed.key != null).forEach(placed -> keyed.put(placed.key,
                placed.light));
        }
        return Collections.unmodifiableMap(keyed);
    }

    /** The group's flashes whose time is not up. */
    public List<Light> flashes(LightGroup group) {
        KeptGroup kept = groups.get(group);
        return kept == null ? List.of() : kept.flashes.stream().map(placed -> placed.light).toList();
    }

    /** The group's settings as Luminel holds them: those handed over, and Luminel's defaults for the rest. */
    public Settings settings(LightGroup group) {
        KeptGroup kept = Objects.requireNonNullElseGet(groups.get(Objects.requireNonNull(group, "group")),
            () -> new KeptGroup(group.owner()));
        return new Settings(kept.priority, kept.pose, kept.leaseTicks, kept.shadows, kept.smooth, kept.shareKeys);
    }

    /**
     * Each call the API handed the kit since it started or was reset, in order: {@code add <light>}, {@code set
     * <light>} for a handle's, {@code set 2 lights} for a group's, {@code set 2 lights by key} for a group's by key,
     * {@code flash 5 <light>}, {@code remove},
     * {@code clear group}, {@code clear owner}, {@code renew}, the settings given as {@code lease 20, shadows false},
     * {@code after lights} and {@code stop after lights}.
     */
    public List<String> calls() {
        synchronized (calls) {
            return List.copyOf(calls);
        }
    }

    /**
     * A group's settings as Luminel holds them: its priority, the pose it follows or null for world coordinates, its
     * lease in ticks or 0 for none, and whether it casts shadows, is smooth and shares keys.
     */
    public record Settings(LightPriority priority, PoseSource pose, int leaseTicks, boolean shadows, boolean smooth,
        boolean shareKeys) {
        /** The settings of a group sharing no keys, as every group's were before 0.1.0-alpha.23. */
        public Settings(LightPriority priority, PoseSource pose, int leaseTicks, boolean shadows, boolean smooth) {
            this(priority, pose, leaseTicks, shadows, smooth, false);
        }
    }

    /**
     * A corner as Luminel draws it: its place in the world, in blocks, to a float's precision from the camera, and its
     * colour times its alpha, 0xAARRGGBB, laid on the picture as {@code picture * (1 - alpha / 255) + colour}. A corner
     * given {@code 0x60FFAA33} reads {@link #blended blended(0x60FFAA33)}, {@code 0x60604013}, or as an additive
     * quad's, whose alpha is 0, {@link #added added(0x60FFAA33)}, {@code 0x00604013}.
     */
    public record Corner(double x, double y, double z, int argb) {
        /** What a corner of {@code beforeTranslucents()} or {@code afterTranslucents()} given {@code argb} reads. */
        public static int blended(int argb) {
            int alpha = argb >>> 24;
            return alpha << 24 | times(argb >> 16, alpha) << 16 | times(argb >> 8, alpha) << 8 | times(argb, alpha);
        }

        /** What an additive corner given {@code argb} reads: the colour it adds, alpha 0. */
        public static int added(int argb) {
            return blended(argb) & 0xFFFFFF;
        }

        /** A channel, the low eight bits, times an alpha out of 255, rounded as Luminel rounds it. */
        private static int times(int channel, int alpha) {
            return ((channel & CHANNEL) * alpha + CHANNEL / 2) / CHANNEL;
        }
    }

    private KeptGroup kept(LightGroup group) {
        return groups.computeIfAbsent(group, made -> new KeptGroup(made.owner()));
    }

    /** Takes every light and flash of the group away, their handles removed, those given by key waiting. */
    private void clear(KeptGroup kept) {
        letGoOfLights(kept);
        kept.flashes.clear();
    }

    /** Takes the group's lights away, its flashes aside, as {@link #clear(KeptGroup)} does. */
    private void letGoOfLights(KeptGroup kept) {
        kept.lights.forEach(placed -> byHandle.remove(placed.handle));
        kept.lights.stream().filter(placed -> placed.key != null).forEach(this::waitUnderKey);
        kept.lights.clear();
        kept.byKey.clear();
    }

    /**
     * Gives the group's lights by key the lights given, as Luminel's set by key does: those it holds no longer given
     * taken away first, each waiting under its key, then each key kept, taken from those waiting or placed anew.
     */
    private void setByKey(KeptGroup kept, Map<?, ? extends Light> given) {
        kept.renew();
        if (kept.byKey.isEmpty() && !kept.lights.isEmpty()) {
            letGoOfLights(kept);
        }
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
     * The fade a placed light is shown at: none where it is removed, or the status draws no light at all or not its
     * kind.
     */
    private float fade(Placed placed) {
        LightStatus now = status;
        if (placed == null || !now.drawing() || now.maxLights() == 0 || !now.draws(placed.light.getClass())) {
            return 0F;
        }
        return placed.fade != null ? placed.fade : shownByDefault;
    }

    private static float checked(float fade) {
        if (!(fade >= 0F && fade <= 1F)) {
            throw new IllegalArgumentException("A fade is from 0 to 1, not " + fade);
        }
        return fade;
    }

    /** The kit's side of the API, which owners, groups and handles hand their calls to. */
    private final class Engine implements LightEngine {
        @Override
        public void add(LightGroup group, LightHandle handle, Light light) {
            calls.add("add " + light);
            KeptGroup kept = kept(group);
            if (!kept.byKey.isEmpty()) {
                letGoOfLights(kept);
            }
            byHandle.put(handle, kept.place(handle, light, 0));
        }

        @Override
        public void set(LightHandle handle, Light light) {
            calls.add("set " + light);
            Placed placed = byHandle.get(handle);
            if (placed != null) {
                placed.light = light;
            }
        }

        @Override
        public void set(LightGroup group, List<? extends Light> lights) {
            calls.add("set " + lights.size() + " lights");
            KeptGroup kept = kept(group);
            if (!kept.byKey.isEmpty()) {
                letGoOfLights(kept);
            }
            kept.set(lights).forEach(placed -> byHandle.remove(placed.handle));
        }

        @Override
        public void set(LightGroup group, Map<?, ? extends Light> lights) {
            calls.add("set " + lights.size() + " lights by key");
            setByKey(kept(group), lights);
        }

        @Override
        public void flash(LightGroup group, Light light, int ticks) {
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
        public float shown(LightHandle handle) {
            return fade(byHandle.get(handle));
        }

        @Override
        public float shown(LightGroup group, int index) {
            KeptGroup kept = groups.get(group);
            return kept == null ? 0F : fade(kept.at(index));
        }

        @Override
        public float shownFor(LightGroup group, Object key) {
            KeptGroup kept = groups.get(group);
            return kept == null ? 0F : fade(kept.byKey.get(key));
        }

        @Override
        public boolean continued(LightGroup group, Object key) {
            KeptGroup kept = groups.get(group);
            Placed placed = kept == null ? null : kept.byKey.get(key);
            return placed != null && placed.continuedAt == kept.keyedSets;
        }

        @Override
        public LightState whyFor(LightGroup group, Object key) {
            KeptGroup kept = groups.get(group);
            Placed placed = kept == null ? null : kept.byKey.get(key);
            if (placed == null) {
                Placed waiting = kept == null ? null : scope(kept).get(key);
                return waiting != null && kept.alike(waiting.group, key) ? LightState.WAITING_UNDER_KEY
                    : LightState.NONE;
            }
            if (placed.state != null) {
                return placed.state;
            }
            LightStatus now = status;
            if (!now.drawing() || now.maxLights() == 0 || !now.draws(placed.light.getClass())) {
                return LightState.NOT_DRAWABLE;
            }
            return fade(placed) > 0F ? LightState.DRAWN : LightState.NEW;
        }

        @Override
        public boolean removed(LightHandle handle) {
            return !byHandle.containsKey(handle);
        }

        @Override
        public void clear(LightGroup group) {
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
        public boolean hasLights(LightGroup group) {
            KeptGroup kept = groups.get(group);
            return kept != null && !kept.lights.isEmpty();
        }

        @Override
        public void renew(LightGroup group) {
            calls.add("renew");
            kept(group).renew();
        }

        @Override
        public void settings(LightGroup group, GroupSettings given) {
            calls.add(given.toString());
            kept(group).take(given);
        }

        @Override
        public LightStatus status() {
            return status;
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
