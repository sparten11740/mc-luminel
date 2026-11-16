package dev.luminel.lights;

/**
 * What the camera can see this frame: lights none of whose reach is in sight rank after the rest, so a backend's places
 * go to lights in the picture, but are not dropped while it has room, so turning to face one never shows it fading in.
 */
@FunctionalInterface
public interface Sight {
    /** Sight of everything, for a frame whose wiring has nothing yet to tell what is in view. */
    Sight EVERYTHING = (minX, minY, minZ, maxX, maxY, maxZ) -> true;

    /** Whether any of the box between those corners, in world blocks, may be in sight. */
    boolean sees(double minX, double minY, double minZ, double maxX, double maxY, double maxZ);
}
