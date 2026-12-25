package dev.luminel.api.engine;

import dev.luminel.api.Light;
import dev.luminel.api.LightStatus;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Collects renderer capabilities for a {@link LightStatus} snapshot. Initially the backend is {@code none}, the cap
 * is unknown, the set of light shapes is empty and all flags are false.
 */
public final class StatusBuilder {
    private String backend = "none";
    private boolean drawing;
    private OptionalInt maxLights = OptionalInt.empty();
    private Set<Class<? extends Light>> kinds = Set.of();
    private boolean shaderPack;
    private boolean shadows;
    private boolean standIns;
    private boolean afterLights;
    private boolean keepsFullBright;
    private boolean spotMasks;
    private boolean haze;

    /** Sets the renderer ID. */
    public StatusBuilder backend(String id) {
        backend = Objects.requireNonNull(id, "backend");
        return this;
    }

    /** Sets whether lighting is active. */
    public StatusBuilder drawing(boolean drawn) {
        drawing = drawn;
        return this;
    }

    /**
     * Sets the simultaneous light limit, clamping negative values to zero. The snapshot reports a limit only while
     * lighting is active.
     */
    public StatusBuilder maxLights(int lights) {
        maxLights = OptionalInt.of(Math.max(lights, 0));
        return this;
    }

    /** Copies the supported light shapes. */
    public StatusBuilder kinds(Set<Class<? extends Light>> drawn) {
        kinds = Set.copyOf(drawn);
        return this;
    }

    /** Sets whether a shader pack draws the world. */
    public StatusBuilder shaderPack(boolean inUse) {
        shaderPack = inUse;
        return this;
    }

    /** Sets whether lights can cast shadows. */
    public StatusBuilder shadows(boolean drawn) {
        shadows = drawn;
        return this;
    }

    /** Sets whether lights can replace block light. */
    public StatusBuilder standIns(boolean drawn) {
        standIns = drawn;
        return this;
    }

    /** Sets whether an after-lights pass is available. */
    public StatusBuilder afterLights(boolean announced) {
        afterLights = announced;
        return this;
    }

    /** Sets whether the renderer honors full-bright marks. */
    public StatusBuilder keepsFullBright(boolean kept) {
        keepsFullBright = kept;
        return this;
    }

    /** Sets whether spot lights shine through their masks. */
    public StatusBuilder spotMasks(boolean drawn) {
        spotMasks = drawn;
        return this;
    }

    /** Sets whether spot lights' beams show in the air. */
    public StatusBuilder haze(boolean drawn) {
        haze = drawn;
        return this;
    }

    /** Reports the renderer ID. */
    public String backend() {
        return backend;
    }

    /** Reports whether lighting is active. */
    public boolean drawing() {
        return drawing;
    }

    /** Returns the configured limit, or empty before a limit is supplied. */
    public OptionalInt maxLights() {
        return maxLights;
    }

    /** Returns the immutable set of light shapes. */
    public Set<Class<? extends Light>> kinds() {
        return kinds;
    }

    /** Reports whether a shader pack draws the world. */
    public boolean shaderPack() {
        return shaderPack;
    }

    /** Reports whether lights can cast shadows. */
    public boolean shadows() {
        return shadows;
    }

    /** Reports whether lights can replace block light. */
    public boolean standIns() {
        return standIns;
    }

    /** Reports whether an after-lights pass is available. */
    public boolean afterLights() {
        return afterLights;
    }

    /** Reports whether the renderer honors full-bright marks. */
    public boolean keepsFullBright() {
        return keepsFullBright;
    }

    /** Reports whether spot lights shine through their masks. */
    public boolean spotMasks() {
        return spotMasks;
    }

    /** Reports whether spot lights' beams show in the air. */
    public boolean haze() {
        return haze;
    }

    /** Copies the current fields into a status snapshot. */
    public LightStatus build() {
        return EngineSide.status(this);
    }
}
