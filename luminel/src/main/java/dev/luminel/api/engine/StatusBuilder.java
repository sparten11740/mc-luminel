package dev.luminel.api.engine;

import dev.luminel.api.Light;
import dev.luminel.api.LightStatus;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Builds a {@link LightStatus}, as only Luminel and its test kit do. It starts as the status before Luminel starts:
 * backend {@code "none"}, not drawing, no most lights known, no kinds and all else false.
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

    public StatusBuilder backend(String id) {
        backend = Objects.requireNonNull(id, "backend");
        return this;
    }

    public StatusBuilder drawing(boolean drawn) {
        drawing = drawn;
        return this;
    }

    /** The most lights drawn at once, none or more; fewer is held at none, and a status not drawing drops it. */
    public StatusBuilder maxLights(int lights) {
        maxLights = OptionalInt.of(Math.max(lights, 0));
        return this;
    }

    /** The kinds drawn, copied. */
    public StatusBuilder kinds(Set<Class<? extends Light>> drawn) {
        kinds = Set.copyOf(drawn);
        return this;
    }

    public StatusBuilder shaderPack(boolean inUse) {
        shaderPack = inUse;
        return this;
    }

    public StatusBuilder shadows(boolean drawn) {
        shadows = drawn;
        return this;
    }

    public StatusBuilder standIns(boolean drawn) {
        standIns = drawn;
        return this;
    }

    public StatusBuilder afterLights(boolean announced) {
        afterLights = announced;
        return this;
    }

    public StatusBuilder keepsFullBright(boolean kept) {
        keepsFullBright = kept;
        return this;
    }

    public String backend() {
        return backend;
    }

    public boolean drawing() {
        return drawing;
    }

    public OptionalInt maxLights() {
        return maxLights;
    }

    public Set<Class<? extends Light>> kinds() {
        return kinds;
    }

    public boolean shaderPack() {
        return shaderPack;
    }

    public boolean shadows() {
        return shadows;
    }

    public boolean standIns() {
        return standIns;
    }

    public boolean afterLights() {
        return afterLights;
    }

    public boolean keepsFullBright() {
        return keepsFullBright;
    }

    /** The status as built so far. */
    public LightStatus build() {
        return EngineSide.status(this);
    }
}
