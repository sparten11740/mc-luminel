package dev.lightspike.backend;

import java.util.List;

/**
 * Picks the backend that draws this frame: the first of the candidates, in order of preference, that is available, or
 * {@link Backend#NONE} when none is. A shader pack drawing the world does not change the pick: the lights are drawn
 * over the pack's picture too, and the pack is only reported, so that what they look like there can be judged.
 */
public final class BackendSelector {
    /** The backends to choose from, best first. */
    private final List<Backend> candidates;

    public BackendSelector(List<Backend> candidates) {
        this.candidates = List.copyOf(candidates);
    }

    /** The backend for this frame. */
    public Backend pick() {
        for (Backend candidate : candidates) {
            if (candidate.available()) {
                return candidate;
            }
        }
        return Backend.NONE;
    }
}
