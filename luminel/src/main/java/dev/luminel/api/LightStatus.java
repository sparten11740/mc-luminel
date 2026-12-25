package dev.luminel.api;

import dev.luminel.api.engine.StatusBuilder;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;

/**
 * A snapshot of what this client can draw. Read {@link LuminelApi#status()} again when choosing what to render each
 * frame. Tests can supply a status through the test kit.
 */
public final class LightStatus {
    /** Nothing drawn: the status before Luminel starts. */
    static final LightStatus NONE = new LightStatus(new StatusBuilder());

    private final String backend;
    private final boolean drawing;
    private final OptionalInt maxLights;
    private final Set<Class<? extends Light>> kinds;
    private final boolean shaderPack;
    private final boolean shadows;
    private final boolean standIns;
    private final boolean afterLights;
    private final boolean keepsFullBright;
    private final boolean spotMasks;
    private final boolean haze;

    LightStatus(StatusBuilder built) {
        backend = built.backend();
        drawing = built.drawing();
        maxLights = drawing ? built.maxLights() : OptionalInt.empty();
        kinds = built.kinds();
        shaderPack = built.shaderPack();
        shadows = built.shadows();
        standIns = built.standIns();
        afterLights = built.afterLights();
        keepsFullBright = built.keepsFullBright();
        spotMasks = built.spotMasks();
        haze = built.haze();
    }

    /**
     * Returns the renderer ID for diagnostics. Current values are {@code depth}, {@code veil}, {@code shaderpack}
     * and {@code none}. New IDs can appear. Check capabilities such as {@link #draws} in rendering code.
     */
    public String backend() {
        return backend;
    }

    /** Whether a renderer is available for lights. A shader pack without Luminel support normally turns this off. */
    public boolean drawing() {
        return drawing;
    }

    /**
     * Returns the maximum number of lights the renderer can draw at once. Empty while lighting is off or the
     * limit is unknown. If {@link #drawing()} is true and the limit is still unknown, keep submitting lights
     * and check again next frame.
     */
    public OptionalInt maxLights() {
        return maxLights;
    }

    /** Returns the unmodifiable set of supported shapes, such as {@code PointLight.class}. */
    public Set<Class<? extends Light>> kinds() {
        return kinds;
    }

    /** Whether the renderer supports the given light shape. */
    public boolean draws(Class<? extends Light> kind) {
        return kinds.contains(kind);
    }

    /**
     * Whether a shader pack draws the world. A compatible pack draws lights itself. Other packs require the player
     * to opt into lighting over the finished picture.
     */
    public boolean shaderPack() {
        return shaderPack;
    }

    /**
     * Whether this renderer and the player's settings allow shadows. When false, light can pass through walls even
     * if the group requests shadows.
     */
    public boolean shadows() {
        return shadows;
    }

    /** Whether the renderer can replace block light for lamps that request it. See {@link Light#standsIn(boolean)}. */
    public boolean standIns() {
        return standIns;
    }

    /**
     * Whether the renderer offers the pass used by {@link LuminelApi#drawAfterLights}. To choose where to draw a
     * particular glow, use {@link LitDrawing#calledThisFrame()} because the drawing may have been removed.
     */
    public boolean afterLights() {
        return afterLights;
    }

    /**
     * Whether this renderer honors {@link LuminelApi#FULL_BRIGHT_ALPHA} when a mod opts in. Luminel's renderer
     * supports it outside shader packs unless the player turns it off. Check each frame.
     */
    public boolean keepsFullBright() {
        return keepsFullBright;
    }

    /**
     * Whether the renderer shines spot lights through their {@link SpotLight#mask masks}. When false they shine as
     * plain beams.
     */
    public boolean spotMasks() {
        return spotMasks;
    }

    /**
     * Whether the renderer draws spot lights' beams in the air ({@link SpotLight#haze}). False while the player has
     * them turned off, under a shader pack, with another renderer or where the device can't draw them, so a mod can
     * show a beam of its own instead.
     */
    public boolean haze() {
        return haze;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LightStatus status && backend.equals(status.backend) && drawing == status.drawing
            && maxLights.equals(status.maxLights) && kinds.equals(status.kinds) && shaderPack == status.shaderPack
            && shadows == status.shadows && standIns == status.standIns && afterLights == status.afterLights
            && keepsFullBright == status.keepsFullBright && spotMasks == status.spotMasks
            && haze == status.haze;
    }

    @Override
    public int hashCode() {
        return Objects.hash(backend, drawing, maxLights, kinds, shaderPack, shadows, standIns, afterLights,
            keepsFullBright, spotMasks, haze);
    }

    @Override
    public String toString() {
        String most = maxLights.isPresent() ? maxLights.getAsInt() + " lights" : "most lights unknown";
        return "LightStatus[" + backend + (drawing ? ", drawing" : ", not drawing") + ", " + most + ", "
            + kinds.stream().map(Class::getSimpleName).sorted().toList() + (shaderPack ? ", shader pack" : "")
            + (shadows ? ", shadows" : "") + (standIns ? ", stand-ins" : "")
            + (afterLights ? ", after lights" : "") + (keepsFullBright ? ", keeps full-bright" : "")
            + (spotMasks ? ", spot masks" : "") + (haze ? ", haze" : "") + "]";
    }
}
