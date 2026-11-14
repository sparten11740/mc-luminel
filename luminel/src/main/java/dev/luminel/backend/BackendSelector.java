package dev.luminel.backend;

import java.util.List;
import java.util.stream.Stream;

/**
 * Picks the backend that draws this frame: the first of the candidates, in order of preference, that is available, or
 * {@link Backend#NONE} when none is. A shader pack drawing the world does not change the pick: the lights are drawn
 * over the pack's picture too, and the pack is only reported, so that what they look like there can be judged. Only
 * the play tests hold the pick to one backend by its id: held to "none", a client that could draw draws nothing, so a
 * check that light is drawn can be seen to fail.
 */
public final class BackendSelector {
    /** The backends to choose from, best first. */
    private final List<Backend> candidates;
    /** The id of the backend the pick is held to, or null while it picks by preference. */
    private String held;

    public BackendSelector(List<Backend> candidates) {
        this.candidates = List.copyOf(candidates);
    }

    /** The backend for this frame: the one the pick is held to while that one is available, else the best. */
    public Backend pick() {
        for (Backend candidate : candidates) {
            if (candidate.available() && (held == null || candidate.id().equals(held))) {
                return candidate;
            }
        }
        return Backend.NONE;
    }

    /** The backend that would draw this frame were the pick not held: the first available. */
    public Backend best() {
        for (Backend candidate : candidates) {
            if (candidate.available()) {
                return candidate;
            }
        }
        return Backend.NONE;
    }

    /**
     * Holds the pick to the backend with that id, which draws only while it is available, nothing drawing meanwhile;
     * "none", like any id no candidate has, draws nothing. Null lets the pick go back to the order of preference.
     */
    public void hold(String id) {
        held = id;
    }

    /** The id of the backend the pick is held to, or null while it picks by preference. */
    public String held() {
        return held;
    }

    /** The ids of the backends it chooses from, best first, then "none". */
    public List<String> ids() {
        return Stream.concat(candidates.stream().map(Backend::id), Stream.of(Backend.NONE.id())).distinct().toList();
    }
}
