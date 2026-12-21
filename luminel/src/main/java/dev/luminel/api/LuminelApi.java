package dev.luminel.api;

import dev.luminel.api.engine.EngineSide;
import dev.luminel.api.engine.GroupSettings;
import dev.luminel.api.engine.LightEngine;
import dev.luminel.api.engine.StatusBuilder;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.joml.Matrix4fc;

/**
 * Entry point for placing lights and finding out what the client can draw. Keep the {@link #owner} for your mod ID
 * and use it to create groups. Read {@link #status()} whenever you need to choose a rendering path.
 *
 * <p>On any thread you can create owners and groups, read settings and status, mark full-bright art and register
 * drawings. You can also change a group's settings until its first accepted placement (including an empty set) or
 * first query by key. After that, change them on the client's main thread. See {@link AbstractLightGroup}.
 *
 * <p>Luminel learns the main thread on the first client tick. From then on, placing, updating, inspecting or
 * removing lights on another thread throws {@link IllegalStateException}. This includes the integrated server's
 * thread.
 *
 * <p>Before startup, unbound groups keep the latest lists, maps and live handles. Across all mods, Luminel
 * currently buffers up to 4,096 lights, settings for 4,096 groups and 4,096 drawings. Later releases may raise
 * these limits. Extra handles come back removed. Luminel keeps each owner's latest full-bright choice and drops
 * flashes. A level-bound group accepts placements only in its own level. Luminel never starts on a dedicated server.
 */
public final class LuminelApi {
    /** The API's version, the mod's major.minor, held to the build's by a test; private so no mod compiles it in. */
    private static final int MAJOR = 1;
    private static final int MINOR = 3;
    /**
     * Alpha value for opaque, full-bright pixels that should keep their original color. Set
     * {@link LightOwner#marksFullBright} and check {@link LightStatus#keepsFullBright()} before relying on the mark.
     * The value stays 253 throughout 1.x so you can bake it into textures.
     */
    public static final int FULL_BRIGHT_ALPHA = Light.atRunTime(253);
    /** Through Java's own logging, as the API names nothing but Java, JOML and itself. */
    static final System.Logger LOG = System.getLogger("luminel");
    /** What a mod id is made of, as the loaders allow it. */
    private static final Pattern MOD_ID = Pattern.compile("[a-z][a-z0-9_-]{1,63}");

    /** Every owner made, by mod id. */
    private static final Map<String, LightOwner> OWNERS = new ConcurrentHashMap<>();
    /** The calls made before Luminel starts, handed over as it does. */
    private static final PendingLights PENDING = new PendingLights();
    /** Where calls go: the pending lights until Luminel starts, then Luminel's registry. */
    private static volatile LightEngine engine = PENDING;
    /** The client's main thread, the only one placing lights once Luminel has started; null until then. */
    private static volatile Thread clientThread;

    static {
        EngineSide.handOver(new Internals());
    }

    private LuminelApi() {
    }

    /**
     * Returns the same owner for every call with this mod ID, even across level changes. Safe to keep in a static
     * field.
     *
     * @throws IllegalArgumentException if the ID is null or fails to match {@code [a-z][a-z0-9_-]{1,63}}
     */
    public static LightOwner owner(String modId) {
        if (modId == null || !MOD_ID.matcher(modId).matches()) {
            throw new IllegalArgumentException("A mod id is 2 to 64 of a-z, 0-9, _ and -, starting with a letter, not "
                + modId);
        }
        return OWNERS.computeIfAbsent(modId, LightOwner::new);
    }

    /** Returns a snapshot of the active renderer and its capabilities. Any thread can ask. */
    public static LightStatus status() {
        return engine.status();
    }

    /** Whether the client can draw lights now. Check each frame. For a particular lamp, read its visibility. */
    public static boolean drawing() {
        return engine.status().drawing();
    }

    /**
     * Registers a drawing for the pass after lighting. Use it for halos that would otherwise pick up the light a
     * second time. When the renderer provides this pass, the drawing runs on the main thread even if no lamp is lit.
     *
     * <p>Register once at startup. Keep the returned handle and use {@link LitDrawing#calledThisFrame()} to choose
     * between this pass and your own. If the drawing throws an exception or {@link LinkageError}, Luminel
     * drops its quads for this frame, logs the failure and removes it. A null drawing is rejected.
     */
    public static LitDrawing drawAfterLights(Consumer<LitFrame> drawing) {
        Objects.requireNonNull(drawing, "drawing");
        OwnCall call = new OwnCall(drawing);
        engine.afterLights(call);
        return new LitDrawing(call);
    }

    /**
     * Whether the installed API's major and minor numbers are at least the given pair. For example,
     * {@code atLeast(1, 0)} accepts both 1.0 alphas and later majors. This checks a lower bound only. Use
     * {@link #version()} for an exact alpha and loader metadata to exclude incompatible majors.
     */
    public static boolean atLeast(int major, int minor) {
        return MAJOR == major ? MINOR >= minor : MAJOR > major;
    }

    /**
     * Returns the installed version including any prerelease suffix. The optional is empty if the build omitted
     * the version. Any thread can read it. For an exact match, compare the result with
     * {@code Optional.of(expected)} using the version string you compiled against.
     */
    public static Optional<String> version() {
        return Version.FULL;
    }

    /** Starts the engine once, on the client's main thread, and hands it the calls made before. */
    static void start(LightEngine started) {
        synchronized (PENDING) {
            if (clientThread != null) {
                throw new IllegalStateException("Luminel has started already");
            }
            clientThread = Thread.currentThread();
            PENDING.handOver(started);
            engine = started;
        }
    }

    /** Binds the running engine to the calling thread as the client's main thread; refused for any other engine. */
    static void restart(LightEngine running) {
        synchronized (PENDING) {
            if (clientThread == null || engine != running) {
                throw new IllegalStateException("Only the engine Luminel started with may be restarted");
            }
            clientThread = Thread.currentThread();
        }
    }

    /** The engine calls go to, for what any thread may ask or hand over. */
    static LightEngine anyThread() {
        return engine;
    }

    /** The engine calls go to, once the calling thread is checked. */
    static LightEngine engine() {
        checkThread();
        return engine;
    }

    /** Refuses a call off the client's main thread once Luminel has started and the thread is known. */
    static void checkThread() {
        if (!mayPlace()) {
            throw new IllegalStateException("Luminel's lights are placed on the client's main thread only, not on "
                + Thread.currentThread().getName());
        }
    }

    /** Whether this thread may place lights now: the client's main thread, or any before Luminel starts. */
    static boolean mayPlace() {
        Thread client = clientThread;
        return client == null || Thread.currentThread() == client;
    }

    /** The version the build wrote beside these classes, read once asked; empty where it left none. */
    private static final class Version {
        static final Optional<String> FULL = read();

        private static Optional<String> read() {
            try (InputStream in = LuminelApi.class.getResourceAsStream("version.txt")) {
                return in == null ? Optional.empty()
                    : Optional.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).strip());
            } catch (IOException unread) {
                return Optional.empty();
            }
        }
    }

    /** What the API's classes do for Luminel's side ({@link EngineSide}). */
    private static final class Internals implements EngineSide.Internals {
        @Override
        public void start(LightEngine engine) {
            LuminelApi.start(engine);
        }

        @Override
        public void restart(LightEngine running) {
            LuminelApi.restart(running);
        }

        @Override
        public LightStatus status(StatusBuilder built) {
            return new LightStatus(built.backend(), built.drawing(), built.maxLights(), built.kinds(),
                built.shaderPack(), built.shadows(), built.standIns(), built.afterLights(), built.keepsFullBright());
        }

        @Override
        public LitFrame frame(Matrix4fc view, double cameraX, double cameraY, double cameraZ, float partialTick) {
            return new LitFrame(view, cameraX, cameraY, cameraZ, partialTick);
        }

        @Override
        public BlockBox standInBox(Light light) {
            return light.shine().box;
        }

        @Override
        public ByteBuffer corners(LitQuads quads) {
            return quads.corners();
        }

        @Override
        public List<String> textures(LitQuads quads) {
            return quads.textures();
        }

        @Override
        public GroupSettings settings(AbstractLightGroup group) {
            return group.settings();
        }

        @Override
        public void leaseRanOut(AbstractLightGroup group) {
            group.owner().leaseRanOut(group);
        }

        @Override
        public void levelLeft(Object now) {
            OWNERS.values().forEach(owner -> owner.levelLeft(now));
        }
    }
}
