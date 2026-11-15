package dev.luminel.render;

import dev.luminel.backend.DrawnLight;
import org.joml.Matrix4dc;
import org.joml.Vector3d;

/**
 * A light at its place in a ship's frame, for its ship volume: its ends and facing turned back into the ship's plot by
 * the inverse of the ship's pose, in doubles, all else as the light. Set afresh each frame for a light in the world
 * near a ship ({@link #at}); kept by the light's own volumes so that nothing new is made each frame.
 */
final class ShipPlace implements DrawnLight {
    /** The two ends in the plot, x, y, z, then x, y, z, and the facing there. */
    private final double[] ends = new double[6];
    private final Vector3d facing = new Vector3d();
    /** An end on its way through the transform. */
    private final Vector3d end = new Vector3d();
    private DrawnLight light;

    /** Puts the light at its place in a ship's plot by the ship's transform from the world back to it; itself. */
    ShipPlace at(DrawnLight light, Matrix4dc worldToPlot) {
        this.light = light;
        worldToPlot.transformPosition(end.set(light.x1(), light.y1(), light.z1()));
        ends[0] = end.x;
        ends[1] = end.y;
        ends[2] = end.z;
        worldToPlot.transformPosition(end.set(light.x2(), light.y2(), light.z2()));
        ends[3] = end.x;
        ends[4] = end.y;
        ends[5] = end.z;
        facing.set(light.facingX(), light.facingY(), light.facingZ());
        if (light.hasFacing()) {
            worldToPlot.transformDirection(facing).normalize();
        }
        return this;
    }

    @Override
    public double x1() {
        return ends[0];
    }

    @Override
    public double y1() {
        return ends[1];
    }

    @Override
    public double z1() {
        return ends[2];
    }

    @Override
    public double x2() {
        return ends[3];
    }

    @Override
    public double y2() {
        return ends[4];
    }

    @Override
    public double z2() {
        return ends[5];
    }

    @Override
    public int colour() {
        return light.colour();
    }

    @Override
    public float intensity() {
        return light.intensity();
    }

    @Override
    public float reach() {
        return light.reach();
    }

    @Override
    public boolean hasFacing() {
        return light.hasFacing();
    }

    @Override
    public double facingX() {
        return facing.x;
    }

    @Override
    public double facingY() {
        return facing.y;
    }

    @Override
    public double facingZ() {
        return facing.z;
    }

    @Override
    public float coneInner() {
        return light.coneInner();
    }

    @Override
    public float coneOuter() {
        return light.coneOuter();
    }

    @Override
    public float fade() {
        return light.fade();
    }

    @Override
    public boolean shadows() {
        return light.shadows();
    }
}
