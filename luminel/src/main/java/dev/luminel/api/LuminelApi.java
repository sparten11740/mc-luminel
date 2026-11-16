package dev.luminel.api;

import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Where a mod starts with Luminel: {@link #owner(String)} gives the mod its share of the lights, from which it makes
 * groups and adds lights, and {@link #status()} says what can be drawn on this client. A mod that keeps a fallback of
 * its own asks {@link #drawing()} each frame and draws the fallback while it is false.
 *
 * <p>One rule for threads: whatever places nothing may be called on any thread at any time, which is making an owner
 * or a group, giving a group its settings before its first light is placed, and reading the status; whatever places,
 * changes, reads back or takes away lights, or gives a group its settings once it has had a light, belongs to the
 * client's main thread. Luminel learns that thread as it starts, on the client's first tick,
 * which comes before any level can be opened; until then such calls from any thread are kept, as mods load on several
 * threads, and from then on one from any other thread throws {@link IllegalStateException}, the integrated server's
 * among them. Calls kept before Luminel starts on a client are drawn once it has; on a dedicated server Luminel never
 * starts, so they are kept and never drawn. What is kept is bounded, at 4096 lights today: past that a light is let
 * go, its handle coming back removed.
 * Leaving a level takes every light away and leaves every handle removed; owners and groups go on as they were.
 */
public final class LuminelApi {
    /**
     * The version of the API this Luminel carries, major and minor, the mod's own major.minor; luminel-api's tests
     * hold them to the version the build is given. Private, so that no mod compiles them into itself.
     */
    private static final int MAJOR = 0;
    private static final int MINOR = 1;
    /** The API's log, through Java's own logging, as the API names nothing but Java, JOML and itself. */
    static final System.Logger LOG = System.getLogger("luminel");
    /** What a mod id is made of, as the loaders allow it. */
    private static final Pattern MOD_ID = Pattern.compile("[a-z][a-z0-9_-]{1,63}");

    /** Every owner made, by its mod id, so that a mod id always gives the same owner. */
    private static final Map<String, LightOwner> OWNERS = new ConcurrentHashMap<>();
    /** What the calls before Luminel starts leave, handed over as it does. */
    private static final PendingLights PENDING = new PendingLights();
    /** Where calls go: the pending lights until Luminel starts, then Luminel's registry. */
    private static volatile LightEngine engine = PENDING;
    /** The client's main thread, the only one placing lights once Luminel has started; null until then. */
    private static volatile Thread clientThread;

    private LuminelApi() {
    }

    /**
     * The lights of the mod with that id; the same id always gives the same owner. An id that is not 2 to 64 of
     * a-z, 0-9, _ and -, starting with a letter, as the loaders' mod ids are, is refused. Any thread may ask, at any
     * time, so a mod may keep its owner in a field set as its classes load.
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
     * Has {@code drawing} called each frame once Luminel has laid the frame's light on the picture, also while no
     * light is placed, so that what it draws lies over the light, not under it: a glow drawn sooner is taken for the
     * surface's own colour and lit too. It is called on the client's main thread only while
     * {@link LightStatus#afterLights()} says so; otherwise a mod draws where it always did. Any thread may hand one
     * over, at any time; one that throws is not called again.
     */
    public static void afterLights(Consumer<LitFrame> drawing) {
        Objects.requireNonNull(drawing, "drawing");
        engine.afterLights(drawing);
    }

    /**
     * Whether the Luminel running carries at least that version of the API, {@code major.minor}: a mod built against
     * a later API than the oldest Luminel it supports asks before calling what came later, as
     * {@code LuminelApi.atLeast(0, 2)}. Any thread may ask, at any time; a version below 0 is refused.
     */
    public static boolean atLeast(int major, int minor) {
        if (major < 0 || minor < 0) {
            throw new IllegalArgumentException("A version is two numbers from 0 up, not " + major + "." + minor);
        }
        return MAJOR == major ? MINOR >= minor : MAJOR > major;
    }

    /**
     * Luminel's own side: starts the engine behind the API, called once by Luminel on the client's main thread, which
     * from then on is the only one placing lights. What was called before is handed to the engine. Mods never call it.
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

    /** The engine calls go to, once the calling thread is checked. */
    static LightEngine engine() {
        checkThread();
        return engine;
    }

    /** Refuses a call off the client's main thread once Luminel has started and the thread is known. */
    static void checkThread() {
        Thread client = clientThread;
        if (client != null && Thread.currentThread() != client) {
            throw new IllegalStateException("Luminel's lights are placed on the client's main thread only, not on "
                + Thread.currentThread().getName());
        }
    }
}
