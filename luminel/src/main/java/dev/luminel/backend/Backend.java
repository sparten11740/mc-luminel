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
 * lights drawn between frames (in another mod's renderer) takes them away when told to {@link #release()}.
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

    /** Draws the lights handed to it into the frame; a backend whose lights the game draws for it hands them on. */
    void draw(Frame frame, List<? extends DrawnLight> lights);

    /**
     * Whether it keeps light off surfaces that solid blocks hide from it, for the lights that ask (shadows): false
     * for a backend whose light passes walls to its reach.
     */
    default boolean drawsShadows() {
        return false;
    }

    /**
     * Whether it works its shadows out from the blocks round the camera that stop light, which the client then keeps
     * while lights with shadows are drawn and hands it in the {@link Frame}: a backend drawing shadows needs them
     * unless it keeps its own record of the blocks, as Veil does.
     */
    default boolean needsOcclusionGrid() {
        return drawsShadows();
    }

    /**
     * Whether it also keeps light off surfaces that the blocks of Sable's ships hide from it, from the grids of the
     * ships' blocks the client then keeps and hands it in the {@link Frame}: our own renderer, where a version's shader
     * reads them.
     */
    default boolean drawsShipShadows() {
        return false;
    }

    /**
     * Whether it reads the game's own light round the camera, a byte a block, to find each lit surface's own colour
     * under it, which the client then keeps while it draws and hands it in the {@link Frame}.
     */
    default boolean needsGameLight() {
        return false;
    }

    /**
     * Whether it has a light stand in for its block's game light where told to ({@link
     * dev.luminel.api.Light#standingIn}), from the game's light without such blocks, which the client then keeps while
     * a placed light lies in one and hands it in the {@link Frame}: our own renderer.
     */
    default boolean drawsStandIns() {
        return false;
    }

    /**
     * Whether it lays the light on the game's picture itself, where it is handed the frame: after it, mods are told
     * the frame's light is drawn ({@code LuminelApi.afterLights}). False where another mod or a shader pack draws the
     * light at a moment of its own.
     */
    default boolean drawsOntoPicture() {
        return false;
    }

    /**
     * Whether it draws inside a shader pack's own lighting, handing the pack the frame's lights for the pack to light
     * its world with (docs/shader-packs.md): such a backend stays up while a pack draws the world, whatever the
     * player's setting for drawing over packs says, and is handed each frame's lights before the level is drawn, as the
     * pack reads them while it draws the level. False for a backend drawing into the game's picture itself.
     */
    default boolean drawsInsideShaderPack() {
        return false;
    }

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
     * Takes away whatever the backend keeps drawn between frames, as another backend takes over: a backend whose
     * lights another mod draws takes them out of that mod's renderer, which would draw them on otherwise. A backend
     * that keeps nothing does nothing.
     */
    default void release() {
    }
}
