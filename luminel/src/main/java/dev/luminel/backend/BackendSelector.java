package dev.luminel.backend;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Picks the backend that draws this frame: the first available candidate, in the version's order or with the player's
 * choice first, else {@link Backend#NONE}. Under a shader pack every backend stands down unless the player asks for
 * the lights over it, as they could only go over its finished picture; one drawing inside the pack
 * ({@link Capabilities#insideShaderPack()}) is spared. The pick can be held to one id, "none" among them, so a check
 * that light is drawn can be seen to fail.
 */
public final class BackendSelector {
    /** The backends to choose from, best first. */
    private final List<Backend> candidates;
    /** The id of the backend the pick is held to, or null while it picks by preference. */
    private String held;
    /** Whether the lights are drawn while a shader pack draws the world, as the settings or the command say. */
    private boolean underShaderPacks;
    /** Whether a shader pack draws the world this frame, as last told. */
    private boolean shaderPack;

    /** Chooses from the candidates in the order given, best first. */
    public BackendSelector(List<Backend> candidates) {
        this.candidates = List.copyOf(candidates);
    }

    /**
     * Chooses with the candidate whose id is {@code preferred} first; "none" holds the pick to none, and null or an id
     * no candidate has keeps the order given.
     */
    public BackendSelector(List<Backend> candidates, String preferred) {
        this(candidates.stream().sorted(Comparator.comparing(candidate -> !candidate.id().equals(preferred))).toList());
        if (Backend.NONE.id().equals(preferred)) {
            held = preferred;
        }
    }

    /** The backend for this frame: the one the pick is held to while that one is available, else the best. */
    public Backend pick() {
        for (Backend candidate : candidates) {
            if (draws(candidate) && (held == null || candidate.id().equals(held))) {
                return candidate;
            }
        }
        return Backend.NONE;
    }

    /** The backend that would draw this frame were the pick not held: the first available. */
    public Backend best() {
        for (Backend candidate : candidates) {
            if (draws(candidate)) {
                return candidate;
            }
        }
        return Backend.NONE;
    }

    /** Whether a backend may draw this frame: it is available, and does not stand down under a shader pack. */
    private boolean draws(Backend candidate) {
        return candidate.available() && (!standsDown() || candidate.capabilities().insideShaderPack());
    }

    /** Holds the pick to the backend with that id, nothing drawing while it is unavailable; null lets go. */
    public void hold(String id) {
        held = id;
    }

    /** The id of the backend the pick is held to, or null while it picks by preference. */
    public String held() {
        return held;
    }

    /** Tells it whether a shader pack draws the world this frame, standing every backend down unless told not to. */
    public void shaderPack(boolean inUse) {
        shaderPack = inUse;
    }

    /** Whether the lights are drawn over a shader pack's finished picture; false, the default, stands backends down. */
    public void drawUnderShaderPacks(boolean draw) {
        underShaderPacks = draw;
    }

    /** Whether the lights are drawn under a shader pack. */
    public boolean drawsUnderShaderPacks() {
        return underShaderPacks;
    }

    /** Whether the backends drawing into the game's picture stand down this frame under a shader pack. */
    private boolean standsDown() {
        return shaderPack && !underShaderPacks;
    }

    /** The ids of the backends it chooses from, best first, then "none". */
    public List<String> ids() {
        return Stream.concat(candidates.stream().map(Backend::id), Stream.of(Backend.NONE.id())).distinct().toList();
    }
}
