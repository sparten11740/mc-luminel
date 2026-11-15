package dev.luminel.backend;

import dev.luminel.api.Light;
import java.util.List;
import java.util.Set;

/**
 * One way of drawing the lights: our own renderer, another mod's lights (Veil's), or none. Each frame the active
 * backend is handed the lights chosen for it, at most {@link #maxLights()}, each at the fade it is drawn at; the
 * lights are handed whole each frame, so a backend coming or going between frames loses nothing, and one that keeps
 * lights drawn between frames (in another mod's renderer) takes them away when told to {@link #release()}.
 */
public interface Backend {
    /** The backend that draws nothing, active when no other backend can draw on this client. */
    Backend NONE = new NoBackend();

    /** The backend's id, for consumers' status and the status command: "depth", "veil", "none". */
    String id();

    /** Whether the backend can draw on this client now; asked once a frame, so a backend may come and go. */
    boolean available();

    /** The most lights it draws at once; the frame's lights are chosen to fit. */
    int maxLights();

    /** The kinds of light it draws, exactly or as near as it can. */
    Set<Class<? extends Light>> kinds();

    /** Draws the lights handed to it into the frame; a backend whose lights the game draws for it hands them on. */
    void draw(Frame frame, List<? extends DrawnLight> lights);

    /**
     * Whether it keeps light off surfaces that solid blocks hide from it, for the lights that ask (shadows): false
     * for a backend whose light passes walls to its reach.
     */
    default boolean drawsShadows() {
        return false;
    }

    /** A line on how the backend is doing, for the status command (what its pass costs), or null when it has none. */
    default String report() {
        return null;
    }

    /**
     * Takes away whatever the backend keeps drawn between frames, as another backend takes over: a backend whose
     * lights another mod draws takes them out of that mod's renderer, which would draw them on otherwise. A backend
     * that keeps nothing does nothing.
     */
    default void release() {
    }
}
