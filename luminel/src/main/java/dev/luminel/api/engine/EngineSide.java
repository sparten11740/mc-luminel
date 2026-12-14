package dev.luminel.api.engine;

import dev.luminel.api.AbstractLightGroup;
import dev.luminel.api.BlockBox;
import dev.luminel.api.Light;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LitQuads;
import dev.luminel.api.LuminelApi;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Objects;
import org.joml.Matrix4fc;

/**
 * What Luminel and its test kit do with the API that mods never do: start it, make a status ({@link StatusBuilder}),
 * read a group's settings and the quads a frame holds, and tell it of groups gone dark. The API's own classes do the
 * work, handed over as {@link LuminelApi} loads.
 */
public final class EngineSide {
    /** A corner's bytes in {@link #corners}, and where its u and v, then its color, start within them. */
    public static final int CORNER_BYTES = atRunTime(24);
    public static final int UV_AT = atRunTime(3 * Float.BYTES);
    public static final int COLOR_AT = atRunTime(5 * Float.BYTES);
    /** What the API's classes do for Luminel's side; null until they hand it over. */
    private static volatile Internals internals;

    private EngineSide() {
    }

    /** What the API's own classes do for Luminel's side, which only they implement. */
    public interface Internals {
        void start(LightEngine engine);

        void restart(LightEngine running);

        LightStatus status(StatusBuilder built);

        /** Builds an empty frame from the view, camera position and partial tick. */
        LitFrame frame(Matrix4fc view, double cameraX, double cameraY, double cameraZ, float partialTick);

        BlockBox standInBox(Light light);

        ByteBuffer corners(LitQuads quads);

        List<String> textures(LitQuads quads);

        GroupSettings settings(AbstractLightGroup group);

        void leaseRanOut(AbstractLightGroup group);

        void levelLeft(Object now);
    }

    /**
     * The API's own call as {@link LuminelApi} loads; any other is refused, as {@code LuminelApi} is loaded first and
     * hands its own over before.
     */
    public static void handOver(Internals given) {
        Objects.requireNonNull(given, "internals");
        loadApi();
        synchronized (EngineSide.class) {
            if (internals != null) {
                throw new IllegalStateException("The API's internals are handed over once, as LuminelApi loads");
            }
            internals = given;
        }
    }

    /**
     * Starts the API once, on the client's main thread, which alone places lights from then on, and hands the engine
     * the calls made before.
     */
    public static void start(LightEngine engine) {
        internals().start(Objects.requireNonNull(engine, "engine"));
    }

    /**
     * Binds the running engine to the calling thread as the client's main thread, for the test kit's next session;
     * refused for any engine but the one running.
     */
    public static void restart(LightEngine running) {
        internals().restart(Objects.requireNonNull(running, "running"));
    }

    /** Creates a frame for the renderer or test kit using the API's frame implementation. */
    public static LitFrame newFrame(Matrix4fc view, double cameraX, double cameraY, double cameraZ, float partialTick) {
        return internals().frame(Objects.requireNonNull(view, "view"), cameraX, cameraY, cameraZ, partialTick);
    }

    /** The light's stand-in box, null for none: {@link Light#standInBox()} without an Optional, for per-light paths. */
    public static BlockBox standInBox(Light light) {
        return internals().standInBox(Objects.requireNonNull(light, "light"));
    }

    /**
     * The corners of a batch of a frame's quads as added ({@code afterTranslucents} its own, the other two the same),
     * whole quads only, read-only, {@link #CORNER_BYTES} each in the machine's byte order: x, y, z from the camera,
     * then u and v, as floats; then red, green, blue and alpha as bytes, the color times its alpha, the alpha 0 for a
     * quad that adds.
     */
    public static ByteBuffer corners(LitQuads quads) {
        return internals().corners(Objects.requireNonNull(quads, "quads"));
    }

    /**
     * The texture each quad of that batch samples, by the id its mod named, in the order of {@link #corners}; null for
     * a quad without one.
     */
    public static List<String> textures(LitQuads quads) {
        return internals().textures(Objects.requireNonNull(quads, "quads"));
    }

    /** The group's settings as given, over the defaults for those not given; any thread may ask. */
    public static GroupSettings settings(AbstractLightGroup group) {
        return internals().settings(Objects.requireNonNull(group, "group"));
    }

    /**
     * Tells the API the group's lease ran out, taking its lights, so a group kept for a key lets the key go; on the
     * client's main thread.
     */
    public static void leaseRanOut(AbstractLightGroup group) {
        internals().leaseRanOut(Objects.requireNonNull(group, "group"));
    }

    /**
     * Tells the API the client left its level for {@code now}, null for none, so groups kept for keys in another level
     * let their keys go; on the client's main thread.
     */
    public static void levelLeft(Object now) {
        internals().levelLeft(now);
    }

    static LightStatus status(StatusBuilder built) {
        return internals().status(built);
    }

    /** What the API's classes handed over, loading {@link LuminelApi} first if no one has yet. */
    private static Internals internals() {
        Internals handed = internals;
        if (handed != null) {
            return handed;
        }
        loadApi();
        return Objects.requireNonNull(internals, "the API's internals");
    }

    /** Loads {@link LuminelApi}, which hands its internals over as it does; nothing while it is loading. */
    private static void loadApi() {
        try {
            Class.forName(LuminelApi.class.getName(), true, LuminelApi.class.getClassLoader());
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException(missing);
        }
    }

    /** The value, through a call so the field is no compile-time constant and the kit reads the running API's. */
    private static int atRunTime(int value) {
        return value;
    }
}
