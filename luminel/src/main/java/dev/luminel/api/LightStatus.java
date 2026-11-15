package dev.luminel.api;

import java.util.Objects;
import java.util.Set;

/**
 * What Luminel can do on this client at the moment, from {@link LuminelApi#status()}: which backend draws the lights,
 * whether light is drawn at all, how many lights it draws at once, which kinds, whether a shader pack is on and whether
 * solid blocks stop light. A mod that keeps a fallback of its own (a halo, a glow texture) draws it whenever
 * {@link #drawing()} is false. A status is a value: a new one is made when anything in it changes.
 */
public final class LightStatus {
    private final String backend;
    private final boolean drawing;
    private final int maxLights;
    private final Set<Class<? extends Light>> kinds;
    private final boolean shaderPack;
    private final boolean shadows;

    private LightStatus(String backend, boolean drawing, int maxLights, Set<Class<? extends Light>> kinds,
        boolean shaderPack, boolean shadows) {
        this.backend = backend;
        this.drawing = drawing;
        this.maxLights = maxLights;
        this.kinds = kinds;
        this.shaderPack = shaderPack;
        this.shadows = shadows;
    }

    /** A status as Luminel reports it, without shadows; the kinds are copied. */
    public static LightStatus of(String backend, boolean drawing, int maxLights, Set<Class<? extends Light>> kinds,
        boolean shaderPack) {
        return of(backend, drawing, maxLights, kinds, shaderPack, false);
    }

    /** A status as Luminel reports it, with whether shadows are drawn; the kinds are copied. */
    public static LightStatus of(String backend, boolean drawing, int maxLights, Set<Class<? extends Light>> kinds,
        boolean shaderPack, boolean shadows) {
        return new LightStatus(Objects.requireNonNull(backend, "backend"), drawing, maxLights, Set.copyOf(kinds),
            shaderPack, shadows);
    }

    /** The backend drawing the lights, by its id: {@code "depth"} for Luminel's own renderer, {@code "none"}. */
    public String backend() {
        return backend;
    }

    /**
     * Whether light is drawn at the moment: false while nothing on this client can draw it, and, unless the player has
     * asked for the lights under shader packs, while a shader pack draws the world.
     */
    public boolean drawing() {
        return drawing;
    }

    /** The most lights drawn at once; beyond it the lights that matter least are left out. */
    public int maxLights() {
        return maxLights;
    }

    /** The kinds of light drawn, such as {@code PointLight.class}. */
    public Set<Class<? extends Light>> kinds() {
        return kinds;
    }

    /** Whether lights of that kind are drawn. */
    public boolean draws(Class<? extends Light> kind) {
        return kinds.contains(kind);
    }

    /**
     * Whether a shader pack draws the world. Under one no light is drawn by default, as it could only go over the
     * pack's finished picture, without its grading, bloom, fog and shadows, so {@link #drawing()} is false and a mod
     * draws its fallback; a player who asks for the lights there has them drawn over the pack's picture.
     */
    public boolean shaderPack() {
        return shaderPack;
    }

    /**
     * Whether solid blocks stop light at the moment, as a wall stops the game's own: false where the backend drawing
     * cannot, or the player has turned shadows off, and the lights then pass walls to their reach. Groups ask for
     * shadows or not ({@link LightGroup#shadows}); this says whether asking does anything.
     */
    public boolean shadows() {
        return shadows;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LightStatus status && backend.equals(status.backend) && drawing == status.drawing
            && maxLights == status.maxLights && kinds.equals(status.kinds) && shaderPack == status.shaderPack
            && shadows == status.shadows;
    }

    @Override
    public int hashCode() {
        return Objects.hash(backend, drawing, maxLights, kinds, shaderPack, shadows);
    }

    @Override
    public String toString() {
        return "LightStatus[" + backend + (drawing ? ", drawing" : ", not drawing") + ", " + maxLights + " lights, "
            + kinds.stream().map(Class::getSimpleName).sorted().toList() + (shaderPack ? ", shader pack" : "")
            + (shadows ? ", shadows" : "") + "]";
    }
}
