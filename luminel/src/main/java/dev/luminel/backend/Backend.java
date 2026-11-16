package dev.luminel.backend;

import dev.luminel.api.Light;
import dev.luminel.lights.DrawnLight;
import java.util.List;
import java.util.Set;

/**
 * One way of drawing the lights: our own renderer, another mod's lights (Veil's), a shader pack's own lighting, or
 * none. Each frame the active
 * backend is handed the lights chosen for it, at most {@link #maxLights()}, each at the fade it is drawn at; the
 * lights are handed whole each frame, so a backend coming or going between frames loses nothing, and one that keeps
 * anything between frames lets go of it when told to {@link #release()}.
 */
public interface Backend {
    /** The backend that draws nothing, active when no other backend can draw on this client. */
    Backend NONE = new NoBackend();

    /** The backend's id, for consumers' status and the status command: "depth", "veil", "shaderpack", "none". */
    String id();

    /** Whether the backend can draw on this client now; asked once a frame, so a backend may come and go. */
    boolean available();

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
     * Whether it showed a light it was handed in the frame it last drew, for the API's {@code drawn}: false for one it
     * held back, as a renderer holds back a light with shadows until its first visibility volume is ready, lest it
     * shine through walls meanwhile. Every light handed is shown unless a backend says otherwise.
     */
    default boolean showed(DrawnLight light) {
        return true;
    }

    /** A line on how the backend is doing, for the status command (what its pass costs), or null when it has none. */
    default String report() {
        return null;
    }

    /** Forgets what it keeps of the level the player has left, as our renderer's shadow volumes and grids. */
    default void leaveLevel() {
    }

    /**
     * Lets go of whatever the backend keeps between frames, as another backend takes over: lights another mod draws
     * are taken out of that mod's renderer, which would draw them on otherwise, and textures and grids are freed. A
     * backend that keeps nothing does nothing.
     */
    default void release() {
    }
}
