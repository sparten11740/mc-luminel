package dev.luminel.api;

import dev.luminel.api.engine.LightEngine;
import java.util.function.Consumer;

/**
 * One registration from {@link LuminelApi#drawAfterLights}. Keep it to decide which pass draws your glow and to
 * unregister it later.
 */
public final class LitDrawing {
    /** What the engine holds and calls: the mod's drawing in a call of its own. */
    private final Consumer<LitFrame> call;

    LitDrawing(Consumer<LitFrame> call) {
        this.call = call;
    }

    /**
     * Whether this drawing is currently registered and the active renderer has an after-lights pass. Check from your
     * renderer each frame. When true, leave the glow to the callback. When false, draw it in your own pass. Any
     * thread can ask.
     *
     * <p>This is a live check. It can return true before the callback runs, even with no lights placed. The pass is
     * chosen when level rendering begins. Before startup, with lighting off, under Veil or while a shader pack
     * handles lighting, this returns false.
     *
     * <p>Register or remove drawings outside rendering. Dispatch may already have captured the callbacks for this
     * frame. A new drawing can miss that dispatch and a removed one can still run. The handle reports false
     * permanently after removal, including automatic removal for an exception or {@link LinkageError}.
     */
    public boolean calledThisFrame() {
        LightEngine engine = LuminelApi.anyThread();
        return engine.status().afterLights() && engine.callsAfterLights(call);
    }

    /**
     * Unregisters this drawing. Any thread may call this repeatedly. A dispatch already in progress may still call
     * it.
     */
    public void remove() {
        LuminelApi.anyThread().stopAfterLights(call);
    }
}
