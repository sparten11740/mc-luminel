package dev.luminel.api;

import java.util.Objects;
import java.util.Set;

/**
 * What Luminel can do on this client at the moment, from {@link LuminelApi#status()}: which backend draws the lights,
 * whether light is drawn at all, how many lights it draws at once, which kinds, whether a shader pack is on and whether
 * solid blocks stop light. A mod that keeps a fallback of its own (a halo, a glow texture) draws it whenever
 * {@link #drawing()} is false.
 *
 * <p>A status is a value, made from {@link #none()} by withers, each giving a new status with one thing changed, as
 * lights are built: {@code LightStatus.none().backend("depth").drawing(true).maxLights(256)}. So what a status says can
 * grow without another way to make one. A wither given what the status says already gives the same status back, so
 * making the status again each frame makes nothing new while nothing changes. Luminel makes its status this way; a mod
 * may make one too, for its own tests.
 */
public final class LightStatus {
    /** Nothing drawn, which every status is made from. */
    private static final LightStatus NONE = new LightStatus("none", false, 0, Set.of(), false, false, false, false);

    private final String backend;
    private final boolean drawing;
    private final int maxLights;
    private final Set<Class<? extends Light>> kinds;
    private final boolean shaderPack;
    private final boolean shadows;
    private final boolean standIns;
    private final boolean afterLights;

    private LightStatus(String backend, boolean drawing, int maxLights, Set<Class<? extends Light>> kinds,
        boolean shaderPack, boolean shadows, boolean standIns, boolean afterLights) {
        this.backend = backend;
        this.drawing = drawing;
        this.maxLights = maxLights;
        this.kinds = kinds;
        this.shaderPack = shaderPack;
        this.shadows = shadows;
        this.standIns = standIns;
        this.afterLights = afterLights;
    }

    /**
     * Nothing drawn: the backend {@code "none"}, not drawing, no lights at once, no kinds, no shader pack, no
     * shadows, no stand-ins and no moment after the lights, the status before Luminel starts and the one every other
     * is made from.
     */
    public static LightStatus none() {
        return NONE;
    }

    /**
     * The backend drawing the lights, by its id: {@code "depth"} for Luminel's own renderer, {@code "veil"} for Veil's
     * lights, {@code "shaderpack"} for a shader pack drawing the lights itself, or {@code "none"} where nothing draws.
     * A later version may add others, so a mod asks {@link #drawing()} and {@link #draws} rather than naming backends.
     */
    public String backend() {
        return backend;
    }

    /** The same status with the backend of that id drawing. */
    public LightStatus backend(String id) {
        Objects.requireNonNull(id, "backend");
        return id.equals(backend) ? this : new LightStatus(id, drawing, maxLights, kinds, shaderPack, shadows,
            standIns, afterLights);
    }

    /**
     * Whether light is drawn at the moment: false while nothing on this client can draw it, and, unless the player has
     * asked for the lights under shader packs, while a shader pack that does not draw Luminel's lights itself draws the
     * world.
     */
    public boolean drawing() {
        return drawing;
    }

    /** The same status saying whether light is drawn. */
    public LightStatus drawing(boolean drawn) {
        return drawn == drawing ? this : new LightStatus(backend, drawn, maxLights, kinds, shaderPack, shadows,
            standIns, afterLights);
    }

    /** The most lights drawn at once; beyond it the lights that matter least are left out. */
    public int maxLights() {
        return maxLights;
    }

    /** The same status drawing at most that many lights at once, none or more; fewer than none is refused. */
    public LightStatus maxLights(int lights) {
        if (lights < 0) {
            throw new IllegalArgumentException("The most lights drawn at once is none or more, not " + lights);
        }
        return lights == maxLights ? this : new LightStatus(backend, drawing, lights, kinds, shaderPack, shadows,
            standIns, afterLights);
    }

    /** The kinds of light drawn, such as {@code PointLight.class}. */
    public Set<Class<? extends Light>> kinds() {
        return kinds;
    }

    /** The same status drawing lights of those kinds, which are copied. */
    public LightStatus kinds(Set<Class<? extends Light>> drawn) {
        Set<Class<? extends Light>> copy = Set.copyOf(drawn);
        return copy.equals(kinds) ? this : new LightStatus(backend, drawing, maxLights, copy, shaderPack, shadows,
            standIns, afterLights);
    }

    /** Whether lights of that kind are drawn. */
    public boolean draws(Class<? extends Light> kind) {
        return kinds.contains(kind);
    }

    /**
     * Whether a shader pack draws the world. A pack that declares Luminel's contract draws the lights itself, inside
     * its own lighting, so {@link #drawing()} is true, though it may draw fewer kinds of light ({@link #draws}) and no
     * shadows ({@link #shadows()}). Under any other pack no light is drawn by default, as it could only go over the
     * pack's finished picture, without its grading, bloom, fog and shadows, so {@link #drawing()} is false and a mod
     * draws its fallback; a player who asks for the lights there has them drawn over the pack's picture.
     */
    public boolean shaderPack() {
        return shaderPack;
    }

    /** The same status saying whether a shader pack draws the world. */
    public LightStatus shaderPack(boolean inUse) {
        return inUse == shaderPack ? this
            : new LightStatus(backend, drawing, maxLights, kinds, inUse, shadows, standIns,
                afterLights);
    }

    /**
     * Whether solid blocks stop light at the moment, as a wall stops the game's own: false where the backend drawing
     * cannot, or the player has turned shadows off, and the lights then pass walls to their reach. Groups ask for
     * shadows or not ({@link LightGroup#shadows}); this says whether asking does anything.
     */
    public boolean shadows() {
        return shadows;
    }

    /** The same status saying whether solid blocks stop light. */
    public LightStatus shadows(boolean drawn) {
        return drawn == shadows ? this
            : new LightStatus(backend, drawing, maxLights, kinds, shaderPack, drawn, standIns,
                afterLights);
    }

    /**
     * Whether a light told to stand in for its block's game light does at the moment ({@link Light#standingIn}):
     * true while Luminel's own renderer draws, false under any other backend or a shader pack, where the game's light
     * is drawn as it was and the light over it as any other.
     */
    public boolean standIns() {
        return standIns;
    }

    /** The same status saying whether lights stand in for their blocks' game light. */
    public LightStatus standIns(boolean drawn) {
        return drawn == standIns ? this
            : new LightStatus(backend, drawing, maxLights, kinds, shaderPack, shadows, drawn,
                afterLights);
    }

    /**
     * Whether Luminel calls what mods handed {@link LuminelApi#afterLights} this frame: only while its own renderer
     * lays the light on the picture. While false, a mod draws its own glow where it always did.
     */
    public boolean afterLights() {
        return afterLights;
    }

    /** The same status saying whether the moment after the lights is announced. */
    public LightStatus afterLights(boolean announced) {
        return announced == afterLights ? this
            : new LightStatus(backend, drawing, maxLights, kinds, shaderPack, shadows, standIns, announced);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LightStatus status && backend.equals(status.backend) && drawing == status.drawing
            && maxLights == status.maxLights && kinds.equals(status.kinds) && shaderPack == status.shaderPack
            && shadows == status.shadows && standIns == status.standIns && afterLights == status.afterLights;
    }

    @Override
    public int hashCode() {
        return Objects.hash(backend, drawing, maxLights, kinds, shaderPack, shadows, standIns, afterLights);
    }

    @Override
    public String toString() {
        return "LightStatus[" + backend + (drawing ? ", drawing" : ", not drawing") + ", " + maxLights + " lights, "
            + kinds.stream().map(Class::getSimpleName).sorted().toList() + (shaderPack ? ", shader pack" : "")
            + (shadows ? ", shadows" : "") + (standIns ? ", stand-ins" : "")
            + (afterLights ? ", after lights" : "") + "]";
    }
}
