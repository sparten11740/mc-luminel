package dev.luminel.api;

import java.util.function.Consumer;

/**
 * What a mod handed {@link LuminelApi#drawAfterLights}, as Luminel calls it: in a call of its own, so a quad it leaves
 * short is dropped, all its quads are if it throws, and none takes another mod's corners.
 */
final class OwnCall implements Consumer<LitFrame> {
    private final Consumer<LitFrame> drawing;

    OwnCall(Consumer<LitFrame> drawing) {
        this.drawing = drawing;
    }

    @Override
    public void accept(LitFrame frame) {
        frame.call(drawing);
    }

    /** The class of the mod's drawing, for the log. */
    @Override
    public String toString() {
        return drawing.getClass().getName();
    }
}
