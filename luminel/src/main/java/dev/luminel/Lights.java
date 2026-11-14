package dev.luminel;

import dev.luminel.backend.Backend;

/**
 * The spike's light calls, which the test command places its lights through until the registry is rewired to the
 * public API of {@code dev.luminel.api}: add a light and keep its handle, which moves or removes it. Which backend
 * draws the lights is the library's business, chosen each frame from what the game in hand supports;
 * {@link #drawing()} says whether real light is being drawn at the moment. Called on the client's render thread only,
 * as rendering code does.
 */
public final class Lights {
    private static LightRegistry registry;

    private Lights() {
    }

    /** Adds a light to the world and returns the handle that moves or removes it. */
    public static LightHandle add(PointLight light) {
        return registry().add(light);
    }

    /** The backend drawing the lights now: our own renderer, Veil, or {@link Backend#NONE} when nothing can. A shader
     * pack does not change it; the status command and the log say when one is in use. */
    public static Backend activeBackend() {
        return registry().activeBackend();
    }

    /** Whether real light is drawn at the moment: false when no backend can draw on this client. */
    public static boolean drawing() {
        return activeBackend() != Backend.NONE;
    }

    /** How many lights are placed, whichever backend draws them. */
    public static int count() {
        return registry().count();
    }

    /** Hands the API its registry, once, as the client starts. */
    public static void install(LightRegistry installed) {
        registry = installed;
    }

    private static LightRegistry registry() {
        if (registry == null) {
            throw new IllegalStateException("Luminel has not started on this client");
        }
        return registry;
    }
}
