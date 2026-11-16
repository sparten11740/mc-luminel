package dev.luminel.examples;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.PoseSource;
import java.util.List;
import org.joml.Matrix4d;

/** The glow of a spell's bolt in flight, following it as an entity's light does, without shadows. */
final class BoltGlow implements PoseSource {
    private static final List<Light> GLOW = List.of(PointLight.at(0, 0, 0).colour(0xB04CFF).reach(6));

    private final Entity bolt;
    /** No shadows: a bolt crosses a block a tick, so each bolt's shadow would be worked out again every frame. */
    private final LightGroup glow = LuminelApi.owner("mymod").group().shadows(false).lease(10);

    BoltGlow(Entity bolt) {
        this.bolt = bolt;
        glow.follow(this);
    }

    /** Each client tick of the bolt. */
    void tick() {
        glow.set(GLOW);
    }

    /** As the bolt is removed. */
    void removed() {
        glow.clear();
    }

    /** Where the bolt is drawn this frame, partialTick of the way from its place last tick to its place now. */
    @Override
    public boolean pose(float partialTick, Matrix4d localToWorld) {
        localToWorld.translation(bolt.xo + (bolt.getX() - bolt.xo) * partialTick,
            bolt.yo + (bolt.getY() - bolt.yo) * partialTick, bolt.zo + (bolt.getZ() - bolt.zo) * partialTick);
        return !bolt.isRemoved();
    }
}
