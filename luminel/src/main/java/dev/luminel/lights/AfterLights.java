package dev.luminel.lights;

import dev.luminel.Luminel;
import dev.luminel.api.LitFrame;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * What mods have called once a frame's light is on the picture ({@code LuminelApi.afterLights}), in the order handed
 * over: mods hand theirs over on any thread, and the client calls them on its main thread.
 */
final class AfterLights {
    private final List<Consumer<LitFrame>> drawings = new CopyOnWriteArrayList<>();

    void add(Consumer<LitFrame> drawing) {
        drawings.add(drawing);
    }

    boolean isEmpty() {
        return drawings.isEmpty();
    }

    /**
     * Calls each with the frame; one that throws, or calls what its mod's Luminel lacks, is logged and not called
     * again, the others still called.
     */
    void announce(LitFrame frame) {
        for (Consumer<LitFrame> drawing : drawings) {
            try {
                drawing.accept(frame);
            } catch (RuntimeException | LinkageError e) {
                drawings.remove(drawing);
                Luminel.LOGGER.error("What a mod draws after Luminel's lights threw, and is not called again", e);
            }
        }
    }
}
