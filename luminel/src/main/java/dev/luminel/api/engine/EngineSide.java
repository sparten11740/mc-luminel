package dev.luminel.api.engine;

import dev.luminel.api.AbstractLightGroup;
import dev.luminel.api.BlockBox;
import dev.luminel.api.Light;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LitQuads;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.SpotMask;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Objects;
import org.joml.Matrix4fc;

/**
 * Internal access to API state for the renderer and test kit. {@link LuminelApi} supplies the implementation when
 * its class loads.
 */
public final class EngineSide {
    /** Stride in bytes between consecutive corners in {@link #corners}. */
    public static final int CORNER_BYTES = atRunTime(24);
    /** Byte offset of the two texture coordinates within a corner. */
    public static final int UV_AT = atRunTime(3 * Float.BYTES);
    /** Byte offset of the four color channels within a corner. */
    public static final int COLOR_AT = atRunTime(5 * Float.BYTES);
    /** What the API's classes do for Luminel's side; null until they hand it over. */
    private static volatile Internals internals;

    private EngineSide() {
    }

    /** Operations supplied by the API to the engine. Only the API implements this interface. */
    public interface Internals {
        /** Connects the engine and transfers pending calls. */
        void start(LightEngine engine);

        /** Treats the calling thread as the client thread for the next test session. */
        void restart(LightEngine running);

        /** Copies the supplied fields into a new status. */
        LightStatus status(StatusBuilder built);

        /** Builds an empty frame from the view, camera position and partial tick. */
        LitFrame frame(Matrix4fc view, double cameraX, double cameraY, double cameraZ, float partialTick);

        /** Returns the stand-in box or null if the light has none. */
        BlockBox standInBox(Light light);

        /** Returns the mask's image. */
        MaskImage maskImage(SpotMask mask);

        /** Returns the complete quads in this batch as a read-only buffer. */
        ByteBuffer corners(LitQuads quads);

        /** Returns one texture ID per quad, with null for untextured quads. */
        List<String> textures(LitQuads quads);

        /** Returns this group's settings with defaults filled in. */
        GroupSettings settings(AbstractLightGroup group);

        /** Releases any object association retained for the expired group. */
        void leaseRanOut(AbstractLightGroup group);

        /** Releases retained groups outside the new level. Null means no current level. */
        void levelLeft(Object now);
    }

    /**
     * Installs the API's implementation during class initialization. A second installation throws
     * {@link IllegalStateException}.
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

    /** Starts the API once on the client's main thread and transfers pending state to the engine. */
    public static void start(LightEngine engine) {
        internals().start(Objects.requireNonNull(engine, "engine"));
    }

    /** Starts the next test session on the calling thread. Only the engine passed to {@link #start} can restart. */
    public static void restart(LightEngine running) {
        internals().restart(Objects.requireNonNull(running, "running"));
    }

    /** Creates a frame for the renderer or test kit using the API's frame implementation. */
    public static LitFrame newFrame(Matrix4fc view, double cameraX, double cameraY, double cameraZ, float partialTick) {
        return internals().frame(Objects.requireNonNull(view, "view"), cameraX, cameraY, cameraZ, partialTick);
    }

    /**
     * Returns the light's stand-in box or null. Per-light rendering code can read it without creating an {@code
     * Optional}.
     */
    public static BlockBox standInBox(Light light) {
        return internals().standInBox(Objects.requireNonNull(light, "light"));
    }

    /** Returns the mask's image, by which the renderer keeps it. */
    public static MaskImage maskImage(SpotMask mask) {
        return internals().maskImage(Objects.requireNonNull(mask, "mask"));
    }

    /**
     * Returns a read-only view of complete quads in submission order. The early blend modes share a batch. Each
     * corner contains camera-relative XYZ and UV as native-order floats, then four RGBA bytes. RGB is premultiplied
     * by alpha. Additive quads store zero in the alpha byte.
     */
    public static ByteBuffer corners(LitQuads quads) {
        return internals().corners(Objects.requireNonNull(quads, "quads"));
    }

    /** Returns texture IDs in the order of {@link #corners}, with a null entry for each untextured quad. */
    public static List<String> textures(LitQuads quads) {
        return internals().textures(Objects.requireNonNull(quads, "quads"));
    }

    /** Returns the group's effective settings including defaults. Safe to read from any thread. */
    public static GroupSettings settings(AbstractLightGroup group) {
        return internals().settings(Objects.requireNonNull(group, "group"));
    }

    /** Reports expiry on the main thread so the API can release any object association for this group. */
    public static void leaseRanOut(AbstractLightGroup group) {
        internals().leaseRanOut(Objects.requireNonNull(group, "group"));
    }

    /**
     * Reports the new client level on the main thread. Pass null when leaving without entering another level. The
     * API releases retained groups from the old level.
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
