package dev.luminel.playtest;

import dev.luminel.api.PoseSource;
import dev.luminel.backend.Ship;
import dev.luminel.compat.Sable;
import org.joml.Matrix4d;

/**
 * A pose a mod might give for lights aboard one of Sable's ships, in the ship's plot's coordinates: the transform the
 * ship is drawn by this frame, from its plot's blocks to the world's, as Luminel reads it, and hidden while no ship
 * holds the plot. The play tests give it to the script's lights to check that lights so posed are still aboard their
 * ship, its blocks shadowing them.
 *
 * @param sable Luminel's reading of Sable's ships, which knows the frame's ships once the frame has asked for them
 * @param x     a place in the ship's plot, in level blocks, by which the ship holding the plot is found
 * @param z     a place in the ship's plot, in level blocks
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
