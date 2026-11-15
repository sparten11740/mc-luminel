package dev.luminel.api;

import java.util.Objects;
import java.util.Set;

/**
 * What Luminel can do on this client at the moment, from {@link LuminelApi#status()}: which backend draws the lights,
 * whether light is drawn at all, how many lights it draws at once, which kinds, and whether a shader pack is on. A mod
 * that keeps a fallback of its own (a halo, a glow texture) draws it whenever {@link #drawing()} is false. A status is
 * a value: a new one is made when anything in it changes.
 */
public final class LightStatus {
    private final String backend;
    private final boolean drawing;
    private final int maxLights;
    private final Set<Class<? extends Light>> kinds;
    private final boolean shaderPack;

    private LightStatus(String backend, boolean drawing, int maxLights, Set<Class<? extends Light>> kinds,
        boolean shaderPack) {
        this.backend = backend;
        this.drawing = drawing;
        this.maxLights = maxLights;
        this.kinds = kinds;
        this.shaderPack = shaderPack;
    }

    /** A status as Luminel reports it; the kinds are copied. */
    public static LightStatus of(String backend, boolean drawing, int maxLights, Set<Class<? extends Light>> kinds,
        boolean shaderPack) {
        return new LightStatus(Objects.requireNonNull(backend, "backend"), drawing, maxLights, Set.copyOf(kinds),
            shaderPack);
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

    @Override
    public boolean equals(Object other) {
        return other instanceof LightStatus status && backend.equals(status.backend) && drawing == status.drawing
            && maxLights == status.maxLights && kinds.equals(status.kinds) && shaderPack == status.shaderPack;
    }

    @Override
    public int hashCode() {
        return Objects.hash(backend, drawing, maxLights, kinds, shaderPack);
    }

    @Override
    public String toString() {
        return "LightStatus[" + backend + (drawing ? ", drawing" : ", not drawing") + ", " + maxLights + " lights, "
            + kinds.stream().map(Class::getSimpleName).sorted().toList() + (shaderPack ? ", shader pack" : "") + "]";
    }
}
