package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.MovedLight;
import org.joml.Matrix4dc;
import org.joml.Vector3d;

/**
 * A light at its place in a ship's frame, for its ship volume: its ends and facing turned back into the ship's plot by
 * the inverse of the ship's pose, in doubles, all else as the light. Set afresh each frame for a light in the world
 * near a ship ({@link #at}); kept by the light's own volumes so that nothing new is made each frame.
 */
final class ShipPlace extends MovedLight {
    /** An end on its way through the transform. */
    private final Vector3d end = new Vector3d();

    /** Puts the light at its place in a ship's plot by the ship's transform from the world back to it; itself. */
    ShipPlace at(DrawnLight moved, Matrix4dc worldToPlot) {
        light = moved;
        worldToPlot.transformPosition(end.set(moved.x1(), moved.y1(), moved.z1()));
        ends[0] = end.x;
        ends[1] = end.y;
        ends[2] = end.z;
        worldToPlot.transformPosition(end.set(moved.x2(), moved.y2(), moved.z2()));
        ends[3] = end.x;
        ends[4] = end.y;
        ends[5] = end.z;
        facing.set(moved.facingX(), moved.facingY(), moved.facingZ());
        if (moved.hasFacing()) {
            worldToPlot.transformDirection(facing).normalize();
        }
        return this;
    }
}
