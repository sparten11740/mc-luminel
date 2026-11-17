package dev.luminel.api;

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
     * Whether Luminel calls the drawing in the frame being drawn: while {@link LightStatus#afterLights()} is true, and
     * until the drawing throws, which drops it for good, or is removed. Any thread may ask, cheaply, every frame.
     */
    public boolean called() {
        LightEngine engine = LuminelApi.anyThread();
        return engine.status().afterLights() && engine.callsAfterLights(call);
    }

    /** Stops Luminel calling the drawing, from the next frame; any thread may, and a second time does nothing. */
    public void remove() {
        LuminelApi.anyThread().stopAfterLights(call);
    }
}
