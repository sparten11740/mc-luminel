package dev.luminel.lights;

/**
 * What the camera can see this frame, as the registry ranks the lights: a light none of whose reach is in sight comes
 * after every light some of whose reach is, so that when more lights are placed than a backend takes, its places go to
 * the lights that light the picture. Lights out of sight are not dropped while the backend has room for them, so
 * turning to face one never shows it fading in.
 */
@FunctionalInterface
public interface Sight {
    /** Sight of everything, for a frame whose wiring hands over nothing to tell what is in view. */
    Sight EVERYTHING = (minX, minY, minZ, maxX, maxY, maxZ) -> true;

    /** Whether any of the box between those corners, in world blocks, may be in sight. */
    boolean sees(double minX, double minY, double minZ, double maxX, double maxY, double maxZ);
}
