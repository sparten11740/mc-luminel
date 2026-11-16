package dev.luminel.lights;

import java.util.UUID;
import org.joml.Matrix4dc;

/**
 * A ship of Sable's as a frame sees it: the box its blocks fill in its plot, far out in the client level, in level
 * blocks, inclusive ({@code maxX} below {@code minX} when it has none), and where it is drawn this frame.
 *
 * @param id          the same from frame to frame while the ship lasts
 * @param plotToWorld the transform from its plot's blocks to the world's this frame
 */
public record Ship(UUID id, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, Matrix4dc plotToWorld) {
}
