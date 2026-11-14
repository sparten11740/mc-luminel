package dev.lightspike.backend;

import dev.lightspike.api.PointLight;

/**
 * One way of drawing the lights: our own renderer, another mod's lights (Veil's), or none. The registry hands every
 * placed light to the active backend by id, and moves them all when the active backend changes between frames.
 */
public interface Backend {
    /** The backend that draws nothing, active while a shader pack is in use or no other backend can. */
    Backend NONE = new NoBackend();

    /** The backend's name, for consumers and the status command: "depth", "veil", "none". */
    String name();

    /** Whether the backend can draw on this client now; asked once a frame, so a backend may come and go. */
    boolean available();

    /** Takes a new light, known to the registry by its id. */
    void add(int id, PointLight light);

    /** Replaces the light of that id. */
    void update(int id, PointLight light);

    /** Forgets the light of that id. */
    void remove(int id);

    /** Forgets every light, as the registry does when it moves them to another backend. */
    void clear();

    /** Draws the lights it holds into the frame; a backend whose lights the game draws for it does nothing here. */
    void draw(Frame frame);

    /** A line on how the backend is doing, for the status command (what its pass costs), or null when it has none. */
    default String report() {
        return null;
    }
}
