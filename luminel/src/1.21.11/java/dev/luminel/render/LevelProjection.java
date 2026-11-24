package dev.luminel.render;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * The projection the game draws the level through this frame, view bobbing, a hurt camera's tilt and the screen's
 * warping in it, as each loader's {@code LevelProjectionMixin} hands it over: the game keeps it on the GPU alone.
 */
public final class LevelProjection {
    private static final Matrix4f PROJECTION = new Matrix4f();
    /** Whether a projection has been handed over, which the mixin does every frame once it applies. */
    private static boolean handed;

    private LevelProjection() {
    }

    /** Takes the projection the level is about to be drawn through. */
    public static void handOver(Matrix4fc projection) {
        PROJECTION.set(projection);
        handed = true;
    }

    /** This frame's projection, or null while none has been handed over. */
    static Matrix4fc current() {
        return handed ? PROJECTION : null;
    }
}
