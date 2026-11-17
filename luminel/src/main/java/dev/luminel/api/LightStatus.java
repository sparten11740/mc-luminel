package dev.luminel.api;

import java.util.Objects;
import java.util.Set;

/**
 * What Luminel can do on this client at the moment, from {@link LuminelApi#status()}. A mod with a fallback of its own
 * (a halo, a glow texture) draws it whenever {@link #drawing()} is false.
 *
 * <p>A status is a value made from {@link #none()} by withers, each changing one thing:
 * {@code LightStatus.none().backend("depth").drawing(true).maxLights(256)}; a wither changing nothing gives the same
 * status back. A mod may make one for its own tests.
 */
public final class LightStatus {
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

    /** Nothing drawn: backend {@code "none"}, all else false, zero or empty; the status before Luminel starts. */
    public static LightStatus none() {
        return NONE;
    }

    /**
     * The id of the backend drawing: {@code "depth"} (Luminel's own renderer), {@code "veil"} (Veil's lights),
     * {@code "shaderpack"} (a shader pack drawing them itself) or {@code "none"}. Others may come, so a mod asks
     * {@link #drawing()} and {@link #draws} rather than naming backends.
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
     * Whether light is drawn at the moment: false while nothing here can draw it, or while a shader pack that does not
     * draw Luminel's lights itself is on, unless the player asked for the lights under it.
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
     * Whether a shader pack draws the world. A pack declaring Luminel's contract draws the lights in its own lighting,
     * perhaps fewer kinds ({@link #draws}) and no {@link #shadows()}. Under any other pack {@link #drawing()} is false
     * by default, as the lights could only go over its finished picture, unless the player asks for them there.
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
     * Whether solid blocks stop light at the moment: false where the backend cannot or the player turned shadows off,
     * and lights then pass walls. It says whether a group's {@link LightGroup#shadows} does anything.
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
     * Whether lights told to stand in for their blocks' game light ({@link Light#standingIn}) do at the moment: true
     * while Luminel's own renderer draws, false under another backend or a shader pack.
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
     * Whether Luminel calls what mods handed {@link LuminelApi#drawAfterLights} this frame: only while its own renderer
     * lays the light on the picture. While false, a mod draws its own glow where it always did. From the moment the
     * level starts being drawn it is the frame's own answer, so a mod's renderer asking draws its glow once. A drawing
     * that threw or was removed is not called whatever this says, as its {@link LitDrawing#called()} tells.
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
