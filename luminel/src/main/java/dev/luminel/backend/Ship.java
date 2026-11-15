package dev.luminel.backend;

import java.util.UUID;
import org.joml.Matrix4dc;

/**
 * A ship of Sable's as a frame sees it: Sable keeps each ship's blocks in a plot of its own, far out in the client
 * level, and draws them wherever the ship is. A ship has the box its blocks fill in its plot, and where it is drawn
 * this frame, as a transform from its plot's blocks to the world's.
 *
 * @param id          the ship's own id, the same from frame to frame while the ship lasts
 * @param minX        the least block of its plot its blocks fill, in level blocks, inclusive
 * @param minY        the least block of its plot its blocks fill, in level blocks, inclusive
 * @param minZ        the least block of its plot its blocks fill, in level blocks, inclusive
 * @param maxX        the most block of its plot its blocks fill, inclusive; less than {@code minX} when it has none
 * @param maxY        the most block of its plot its blocks fill, inclusive
 * @param maxZ        the most block of its plot its blocks fill, inclusive
 * @param plotToWorld where it is drawn this frame: the transform from its plot's blocks to the world's
 */
public record Ship(UUID id, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, Matrix4dc plotToWorld) {
}
