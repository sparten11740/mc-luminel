package dev.luminel.examples;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import java.util.List;
import org.joml.Matrix4d;

/** A glow over an entity, following it smoothly between ticks, set from the entity's client tick. */
final class EntityGlow implements PoseSource {
    /** The glow in the entity's own coordinates: a block over its feet. */
    private static final List<Light> GLOW = List.of(PointLight.at(0, 1, 0).colour(0x66CCFF).reach(10));

    private final Entity entity;
    private final LightGroup glow = LuminelApi.owner("mymod").group().lease(40);

    EntityGlow(Entity entity) {
        this.entity = entity;
        glow.follow(this);
    }

    /** Each client tick of the entity, seen or not. */
    void tick() {
        glow.set(GLOW);
    }

    /** As the entity is removed. */
    void removed() {
        glow.clear();
    }

    /** Where the entity is drawn this frame: partialTick of the way from its place last tick to its place now. */
    @Override
    public boolean pose(float partialTick, Matrix4d localToWorld) {
        localToWorld.translation(lerp(partialTick, entity.xo, entity.getX()),
            lerp(partialTick, entity.yo, entity.getY()), lerp(partialTick, entity.zo, entity.getZ()));
        return !entity.isRemoved();
    }

    private static double lerp(float partialTick, double from, double to) {
        return from + (to - from) * partialTick;
    }
}
