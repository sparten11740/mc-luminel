package dev.luminel.playtest;

import dev.luminel.api.PoseSource;
import dev.luminel.compat.Sable;
import dev.luminel.lights.Ship;
import org.joml.Matrix4d;

/**
 * A pose a mod might give for lights aboard one of Sable's ships, in its plot's coordinates: the transform the ship
 * whose plot holds ({@code x}, {@code z}) is drawn by this frame, hidden while no ship holds it. The play tests use
 * it to check that lights so posed stay aboard, shadowed by the ship's blocks.
 */
record ShipPose(Sable sable, double x, double z) implements PoseSource {
    @Override
    public boolean pose(float partialTick, Matrix4d localToWorld) {
        Ship ship = sable.holding(x, z);
        if (ship != null) {
            localToWorld.set(ship.plotToWorld());
        }
        return ship != null;
    }
}
