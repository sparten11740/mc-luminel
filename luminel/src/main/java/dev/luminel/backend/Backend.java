package dev.luminel.backend;

import dev.luminel.api.Light;
import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Set;

/**
 * One way of drawing the lights: our own renderer, Veil's lights, a shader pack's own lighting, or none. Each frame
 * the active backend is handed every light chosen for it, so a backend coming or going between frames loses nothing;
 * one keeping anything between frames lets it go on {@link #release()}.
 */
public interface Backend {
    /** The backend that draws nothing, active when no other backend can draw on this client. */
    Backend NONE = new NoBackend();

    /** The backend's id, for consumers' status and the status command: "depth", "veil", "shaderpack", "none". */
    String id();

    /** Whether the backend can draw on this client now; asked once a frame, so a backend may come and go. */
    boolean available();

    /** Whether this game can draw with it at all, now or later: what it needs is installed. */
    default boolean installed() {
        return true;
    }

    /** The most lights it draws at once; the frame's lights are chosen to fit. */
    int maxLights();

    /** The kinds of light it draws, exactly or as near as it can. */
    Set<Class<? extends Light>> kinds();

    /** What it does beyond drawing the lights it is handed: nothing, unless a backend says otherwise. */
    default Capabilities capabilities() {
        return Capabilities.PLAIN;
    }

    /** Draws the lights handed to it into the frame; a backend whose lights the game draws for it hands them on. */
    void draw(Frame frame, List<? extends DrawnLight> lights);

    /**
     * Just before the translucent terrain is drawn, where the version's wiring hands that moment over, for a backend
     * that lights it afterwards by what has changed since.
     */
    default void beforeTranslucents() {
    }

    /** Whether {@link #drawTranslucents} has anything to draw this frame, where handing that moment over costs. */
    default boolean awaitsTranslucents() {
        return false;
    }

    /**
     * Once the translucent terrain is drawn, where the version's wiring hands that moment over: lights it with the
     * lights of the frame just drawn, for a backend that lit only the opaque world then.
     */
    default void drawTranslucents() {
    }

    /**
     * Draws the quads mods added once its light was on the picture, their corners and textures as
     * {@code EngineSide.corners} and {@code EngineSide.textures} give them: those of
     * {@code LitFrame.beforeTranslucents}, or its {@code afterTranslucents}, hidden by the translucent geometry before
     * them too; asked only of a backend laying its light {@link Capabilities#ontoPicture}.
     */
    default void drawQuads(Frame frame, ByteBuffer corners, List<String> textures, boolean overlay) {
    }

    /** When a frame's overlay quads ({@code LitFrame.afterTranslucents}) are drawn. */
    enum OverlayMoment {
        /** Right after the frame's other quads, where no later moment is handed over. */
        WITH_QUADS,
        /** Once the translucent terrain is on the main target. */
        AFTER_TRANSLUCENTS,
        /** Once the level is drawn, where translucent geometry is composited onto the main target only then. */
        AFTER_LEVEL
    }

    /**
     * Once the translucent terrain is drawn, in a frame whose overlay quads wait for the level
     * ({@link OverlayMoment#AFTER_LEVEL}): keeps the depth that hides them, where it is gone by then.
     */
    default void keepOverlayDepth(Frame frame) {
    }

    /** When it draws the overlay quads of a frame it has drawn. */
    default OverlayMoment overlayMoment(Frame frame) {
        return OverlayMoment.WITH_QUADS;
    }

    /** Whether it may draw in the air this frame, so that it is to be told of {@link #beforeOnTop}. */
    default boolean drawsInAir() {
        return false;
    }

    /**
     * Once the level is drawn but what the game draws on top of everything, as chunk borders, for which it first
     * empties the level's depth, where the version hands that moment over: draws what shows in the air.
     */
    default void beforeOnTop() {
    }

    /** Once the whole level and the overlay quads are drawn, before the hand: draws it then, if not told before. */
    default void afterLevel() {
    }

    /**
     * Whether it showed a light in the frame it last drew, for the API's {@code drawn}: false for one held back, as a
     * light with shadows before its first visibility volume, lest it shine through walls.
     */
    default boolean showed(DrawnLight light) {
        return true;
    }

    /** How a light's mask fares, for the debugging commands; asked of a light with one alone. */
    default MaskState maskState(DrawnLight light) {
        return MaskState.NOT_DRAWN_HERE;
    }

    /** A line on how the backend is doing, for the status command (what its pass costs), or null when it has none. */
    default String report() {
        return null;
    }

    /** A few words on what the backend costs for the debug screen: by default its report's first part, or null. */
    default String debugSummary() {
        String report = report();
        return report == null ? null : report.split("[,;:]", 2)[0];
    }

    /** Forgets what it keeps of the level the player has left, as our renderer's shadow volumes and grids. */
    default void leaveLevel() {
    }

    /**
     * Lets go of whatever it keeps between frames as another backend takes over: lights handed to another mod's
     * renderer, which would draw them on otherwise, and its textures and grids.
     */
    default void release() {
    }
}
