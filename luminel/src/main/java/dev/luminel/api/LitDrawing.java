package dev.luminel.api;

import dev.luminel.api.engine.LightEngine;
import java.util.function.Consumer;

/**
 * A drawing handed to {@link LuminelApi#drawAfterLights}: whether Luminel calls it this frame, so a mod draws its glow
 * in its own pass whenever it does not, and how to stop it.
 */
public final class LitDrawing {
    /** What the engine holds and calls: the mod's drawing in a call of its own. */
    private final Consumer<LitFrame> call;

    LitDrawing(Consumer<LitFrame> call) {
        this.call = call;
    }

    /**
     * Whether Luminel calls the drawing this frame, so a mod draws its glow in its own pass exactly when it does not.
     * True while Luminel holds the drawing and the frame's backend lays the light on the picture itself, as Luminel's
     * own renderer does, light placed or not ({@link LightStatus#afterLights()}). The answer is the frame's own from
     * the moment its level starts being drawn and holds until the next frame's does. False before Luminel starts on
     * the client's first tick, while nothing draws, while another draws the lights at a moment of its own (Veil's
     * lights, a shader pack lighting them) and under any other shader pack unless the player draws the lights over
     * it; each may change with the next frame. False for good once the drawing throws, losing that frame's quads, or
     * is removed. Any thread may ask, cheaply, every frame.
     */
    public boolean calledThisFrame() {
        LightEngine engine = LuminelApi.anyThread();
        return engine.status().afterLights() && engine.callsAfterLights(call);
    }

    /** Stops Luminel calling the drawing, from the next frame; any thread may, and a second time does nothing. */
    public void remove() {
        LuminelApi.anyThread().stopAfterLights(call);
    }
}
