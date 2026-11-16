package dev.luminel.examples;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PoseSource;
import java.util.List;
import org.joml.Matrix4d;

/** Lamps on a drawbridge the mod swings itself: given in the bridge's own blocks, turned with it each frame. */
final class BridgeLamps implements PoseSource {
    private final LightGroup lamps = LuminelApi.owner("mymod").group().lease(20);
    /** The bridge's hinge in world blocks; its deck runs along +x from it when lowered. */
    private final double hingeX;
    private final double hingeY;
    private final double hingeZ;
    /** How far the bridge is raised about its hinge, in degrees: last tick, and now. */
    private float angleO;
    private float angle;

    BridgeLamps(double hingeX, double hingeY, double hingeZ) {
        this.hingeX = hingeX;
        this.hingeY = hingeY;
        this.hingeZ = hingeZ;
        lamps.follow(this);
    }

    /** Each client tick of the bridge: how far it is raised now, and its lamps in blocks from its hinge. */
    void tick(float raised, List<Light> lampsOnDeck) {
        angleO = angle;
        angle = raised;
        lamps.set(lampsOnDeck);
    }

    /** As the bridge is taken down. */
    void removed() {
        lamps.clear();
    }

    /** The hinge, and the deck raised partialTick of the way from last tick's angle to this one's. */
    @Override
    public boolean pose(float partialTick, Matrix4d localToWorld) {
        localToWorld.translation(hingeX, hingeY, hingeZ)
            .rotateZ(Math.toRadians(angleO + (angle - angleO) * partialTick));
        return true;
    }
}
