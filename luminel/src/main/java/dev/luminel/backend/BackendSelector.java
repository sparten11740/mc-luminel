package dev.luminel.backend;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Picks the backend that draws this frame: the first of the candidates, in order of preference, that is available, or
 * {@link Backend#NONE} when none is. The order is the version's own, best first, unless the player's settings put
 * one backend first. While a shader pack draws the world every backend stands down, unless the player's settings ask
 * for the lights under packs too: they could only go over the pack's finished picture, without its grading, bloom, fog
 * and shadows, so by default nothing is drawn under a pack and the API tells mods so, that they keep their own
 * fallbacks. A backend drawing inside the pack's own lighting ({@link Capabilities#insideShaderPack()}) is spared: a
 * pack that lights its world with Luminel's lights itself draws them as it draws a torch. The pick can be held to one
 * backend by its id, as the command does for comparing backends and the play tests do: held to "none", a client that
 * could draw draws nothing, so a check that light is drawn can be seen to fail.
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
     * Chooses from the candidates in the order given, but with the one whose id is {@code preferred} first, as the
     * player's settings may ask; "none" holds the pick to none, as {@link #hold} does, and null, or an id no candidate
     * has, keeps the order given.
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

    /** Tells it whether a shader pack draws the world this frame, standing every backend down unless told not to. */
    public void shaderPack(boolean inUse) {
        shaderPack = inUse;
    }

    /**
     * Whether the lights are drawn under a shader pack, over its finished picture: false, the default, stands every
     * backend down while one draws the world.
     */
    public void drawUnderShaderPacks(boolean draw) {
        underShaderPacks = draw;
    }

    /** Whether the lights are drawn under a shader pack. */
    public boolean drawsUnderShaderPacks() {
        return underShaderPacks;
    }

    /**
     * Whether the backends drawing into the game's picture stand down this frame: a shader pack draws the world, and
     * no light is drawn over one.
     */
    private boolean standsDown() {
        return shaderPack && !underShaderPacks;
    }

    /** The ids of the backends it chooses from, best first, then "none". */
    public List<String> ids() {
        return Stream.concat(candidates.stream().map(Backend::id), Stream.of(Backend.NONE.id())).distinct().toList();
    }
}
