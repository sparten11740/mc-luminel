package dev.luminel.api;

import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;

/**
 * What Luminel can do on this client at the moment, from {@link LuminelApi#status()}: a value to read, never made by a
 * mod. A mod with a fallback of its own (a halo, a glow texture) draws it whenever {@link #drawing()} is false. A
 * mod's tests set it through the test kit.
 */
public final class LightStatus {
    /** Nothing drawn: the status before Luminel starts. */
    static final LightStatus NONE = new LightStatus("none", false, OptionalInt.empty(), Set.of(), false, false, false,
        false, false);

    private final String backend;
    private final boolean drawing;
    private final OptionalInt maxLights;
    private final Set<Class<? extends Light>> kinds;
    private final boolean shaderPack;
    private final boolean shadows;
    private final boolean standIns;
    private final boolean afterLights;
    private final boolean keepsFullBright;

    LightStatus(String backend, boolean drawing, OptionalInt maxLights, Set<Class<? extends Light>> kinds,
        boolean shaderPack, boolean shadows, boolean standIns, boolean afterLights, boolean keepsFullBright) {
        this.backend = backend;
        this.drawing = drawing;
        this.maxLights = drawing ? maxLights : OptionalInt.empty();
        this.kinds = Set.copyOf(kinds);
        this.shaderPack = shaderPack;
        this.shadows = shadows;
        this.standIns = standIns;
        this.afterLights = afterLights;
        this.keepsFullBright = keepsFullBright;
    }

    /**
     * The id of the backend drawing: {@code "depth"} (Luminel's own renderer), {@code "veil"} (Veil's lights),
     * {@code "shaderpack"} (a shader pack drawing them itself) or {@code "none"}. Others may come, so a mod asks
     * {@link #drawing()} and {@link #draws} rather than naming backends.
     */
    public String backend() {
        return backend;
    }

    /**
     * Whether light is drawn at the moment: false while nothing here can draw it, or while a shader pack that does not
     * draw Luminel's lights itself is on, unless the player asked for the lights under it.
     */
    public boolean drawing() {
        return drawing;
    }

    /**
     * The most lights drawn at once, empty while nothing draws ({@link #drawing()}); beyond it the lights that matter
     * least are left out. Empty until the first frame says how many the backend takes.
     */
    public OptionalInt maxLights() {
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
     * Whether a shader pack draws the world. A pack declaring Luminel's contract draws the lights in its own lighting,
     * perhaps fewer kinds ({@link #draws}) and no {@link #shadows()}. Under any other pack {@link #drawing()} is false
     * by default, as the lights could only go over its finished picture, unless the player asks for them there.
     */
    public boolean shaderPack() {
        return shaderPack;
    }

    /**
     * Whether solid blocks stop light at the moment: false where the backend cannot or the player turned shadows off,
     * and lights then pass walls. It says whether a group's {@link AbstractLightGroup#shadows} does anything.
     */
    public boolean shadows() {
        return shadows;
    }

    /**
     * Whether lights told to stand in for their blocks' game light ({@link Light#standsIn(boolean)}) do at the moment:
     * true while Luminel's own renderer draws, false under another backend or a shader pack.
     */
    public boolean standIns() {
        return standIns;
    }

    /**
     * Whether Luminel calls what mods handed {@link LuminelApi#drawAfterLights} this frame: only while its own renderer
     * lays the light on the picture. While false, a mod draws its own glow where it always did. From the moment the
     * level starts being drawn it is the frame's own answer, so a mod's renderer asking draws its glow once. A drawing
     * that threw or was removed is not called whatever this says, as its {@link LitDrawing#calledThisFrame()} tells.
     */
    public boolean afterLights() {
        return afterLights;
    }

    /**
     * Whether Luminel's renderer leaves pixels at {@link LuminelApi#FULL_BRIGHT_ALPHA} as drawn once a mod
     * {@link LightOwner#marksFullBright marks}: true while it draws outside a shader pack, unless the player turned it
     * off. While false, keep your own way of showing that art unlit; read it each frame.
     */
    public boolean keepsFullBright() {
        return keepsFullBright;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LightStatus status && backend.equals(status.backend) && drawing == status.drawing
            && maxLights.equals(status.maxLights) && kinds.equals(status.kinds) && shaderPack == status.shaderPack
            && shadows == status.shadows && standIns == status.standIns && afterLights == status.afterLights
            && keepsFullBright == status.keepsFullBright;
    }

    @Override
    public int hashCode() {
        return Objects.hash(backend, drawing, maxLights, kinds, shaderPack, shadows, standIns, afterLights,
            keepsFullBright);
    }

    @Override
    public String toString() {
        String most = maxLights.isPresent() ? maxLights.getAsInt() + " lights" : "most lights unknown";
        return "LightStatus[" + backend + (drawing ? ", drawing" : ", not drawing") + ", " + most + ", "
            + kinds.stream().map(Class::getSimpleName).sorted().toList() + (shaderPack ? ", shader pack" : "")
            + (shadows ? ", shadows" : "") + (standIns ? ", stand-ins" : "")
            + (afterLights ? ", after lights" : "") + (keepsFullBright ? ", keeps full-bright" : "") + "]";
    }
}
