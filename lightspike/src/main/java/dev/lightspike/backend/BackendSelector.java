package dev.lightspike.backend;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Picks the backend that draws this frame: the first of the candidates, in order of preference, that is available, or
 * {@link Backend#NONE} when a shader pack has taken over the game's rendering, since a pack draws the world its own
 * way and neither our pass nor another mod's lights belong in it.
 */
public final class BackendSelector {
    /** The backends to choose from, best first. */
    private final List<Backend> candidates;
    /** Whether a shader pack (Iris's) is drawing the world at the moment. */
    private final BooleanSupplier shaderPackInUse;

    public BackendSelector(List<Backend> candidates, BooleanSupplier shaderPackInUse) {
        this.candidates = List.copyOf(candidates);
        this.shaderPackInUse = shaderPackInUse;
    }

    /** The backend for this frame. */
    public Backend pick() {
        if (shaderPackInUse.getAsBoolean()) {
            return Backend.NONE;
        }
        for (Backend candidate : candidates) {
            if (candidate.available()) {
                return candidate;
            }
        }
        return Backend.NONE;
    }
}
