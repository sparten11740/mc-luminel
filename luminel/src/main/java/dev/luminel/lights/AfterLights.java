package dev.luminel.lights;

import dev.luminel.Luminel;
import dev.luminel.api.LitFrame;
import dev.luminel.api.LitQuads;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * What mods have called once a frame's light is on the picture ({@code LuminelApi.drawAfterLights}), in the order
 * handed over: mods hand theirs over, ask after and stop them on any thread, and the client calls them on its main
 * thread.
 */
final class AfterLights {
    private final List<Consumer<LitFrame>> drawings = new CopyOnWriteArrayList<>();
    /** Whether a frame holding the most quads it draws has been logged, which is done once. */
    private boolean warnedFull;

    void add(Consumer<LitFrame> drawing) {
        drawings.add(drawing);
    }

    boolean contains(Consumer<LitFrame> drawing) {
        return drawings.contains(drawing);
    }

    void remove(Consumer<LitFrame> drawing) {
        drawings.remove(drawing);
    }

    boolean isEmpty() {
        return drawings.isEmpty();
    }

    /**
     * Calls each with the frame; one that throws, or calls what its mod's Luminel lacks, is logged and not called
     * again, the others still called. The first to fill a frame with the most quads it draws is logged.
     */
    void announce(LitFrame frame) {
        for (Consumer<LitFrame> drawing : drawings) {
            try {
                drawing.accept(frame);
            } catch (Exception | LinkageError e) {
                drawings.remove(drawing);
                Luminel.LOGGER.error("What a mod draws after Luminel's lights threw, and is not called again", e);
            }
            noteFull(frame, drawing);
        }
    }

    private void noteFull(LitFrame frame, Consumer<LitFrame> drawing) {
        if (!warnedFull && frame.beforeTranslucents().size() == LitQuads.MAX_QUADS) {
            warnedFull = true;
            Luminel.LOGGER.warn("A frame's quads reached the {} a frame draws in the call of {}; any past that are"
                + " not drawn", LitQuads.MAX_QUADS, drawing);
        }
    }
}
