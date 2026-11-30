package dev.luminel.api;

import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Where a mod starts with Luminel: {@link #owner(String)} gives the mod its lights, and {@link #status()} says what
 * this client can draw; a mod with a fallback of its own draws it while {@link #drawing()} is false.
 *
 * <p>Threads: making owners and groups, setting a group before its first light, and reading the status work on any
 * thread. Everything else belongs to the client's main thread, which Luminel learns on the client's first tick, before
 * any level opens; from then on a call from another thread, the integrated server's included, throws
 * {@link IllegalStateException}. Calls made before then are kept, up to 4096 lights (past that a light's handle comes
 * back removed), and drawn once Luminel starts, so never on a dedicated server. Leaving a level removes every light
 * and handle; owners and groups remain.
 */
public final class LuminelApi {
    /** The API's version, the mod's major.minor, held to the build's by a test; private so no mod compiles it in. */
    private static final int MAJOR = 0;
    private static final int MINOR = 1;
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

    private LuminelApi() {
    }

    /**
     * The owner of the mod with that id, the same for the same id; an id not 2 to 64 of a-z, 0-9, _ and -, starting
     * with a letter, is refused. Any thread may ask at any time, so a mod may keep its owner in a static field.
     */
    public static LightOwner owner(String modId) {
        if (modId == null || !MOD_ID.matcher(modId).matches()) {
            throw new IllegalArgumentException("A mod id is 2 to 64 of a-z, 0-9, _ and -, starting with a letter, not "
                + modId);
        }
        return OWNERS.computeIfAbsent(modId, LightOwner::new);
    }

    /** What Luminel can do on this client at the moment; any thread may ask. */
    public static LightStatus status() {
        return engine.status();
    }

    /** Whether light is drawn at the moment, the short form of {@link #status()}, cheap enough to ask each frame. */
    public static boolean drawing() {
        return engine.status().drawing();
    }

    /**
     * Has {@code drawing} called each frame once Luminel has laid its light on the picture, even with no light placed,
     * so a glow drawn there, as the frame's {@link LitFrame#beforeTranslucents()}, lies over the light instead of being
     * lit as a surface. It is called on the client's main thread while the handle's {@link LitDrawing#called()} is
     * true, and a mod draws its glow where it always did otherwise. Any thread may hand one over at any time; one that
     * throws is logged and not called again. Geometry that glows of itself belongs there, over the light: what a mod
     * draws itself between the opaque world and the translucent terrain takes the translucents' light only where
     * Luminel sees it.
     */
    public static LitDrawing drawAfterLights(Consumer<LitFrame> drawing) {
        Objects.requireNonNull(drawing, "drawing");
        OwnCall call = new OwnCall(drawing);
        engine.afterLights(call);
        return new LitDrawing(call);
    }

    /**
     * Has {@code drawing} called each frame once Luminel has laid its light on the picture, as
     * {@link #drawAfterLights} does.
     *
     * @deprecated A drawing that throws is no longer called while {@link LightStatus#afterLights()} stays true, so its
     *     glow is drawn nowhere: use {@link #drawAfterLights}, whose handle says whether it is called.
     */
    @Deprecated(since = "0.1.0-alpha.7", forRemoval = true)
    public static void afterLights(Consumer<LitFrame> drawing) {
        drawAfterLights(drawing);
    }

    /**
     * Whether the Luminel running carries at least API version {@code major.minor}, for a mod supporting older Luminels
     * to ask before calling what came later. Any thread may ask; a version below 0 is refused.
     */
    public static boolean atLeast(int major, int minor) {
        if (major < 0 || minor < 0) {
            throw new IllegalArgumentException("A version is two numbers from 0 up, not " + major + "." + minor);
        }
        return MAJOR == major ? MINOR >= minor : MAJOR > major;
    }

    /**
     * Luminel's own side, never called by mods: starts the engine once, on the client's main thread, which alone places
     * lights from then on, and hands it the calls made before.
     */
    public static void start(LightEngine started) {
        Objects.requireNonNull(started, "engine");
        synchronized (PENDING) {
            if (clientThread != null) {
                throw new IllegalStateException("Luminel has started already");
            }
            clientThread = Thread.currentThread();
            PENDING.handOver(started);
            engine = started;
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
}
