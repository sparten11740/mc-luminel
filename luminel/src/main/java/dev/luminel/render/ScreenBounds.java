package dev.luminel.render;

import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import org.joml.Vector4f;

/**
 * The part of the view the screen shows this frame, from the projection the level is drawn through, view bobbing, a
 * hurt camera's tilt and the screen's warping in it: its four side planes in view space, wholly past any of which a
 * light lights nothing on screen, and the rectangle of view slopes the screen spans, which the tiles are laid over.
 * Unknown where the version cannot say what that projection is: every light is then kept and the tiles laid as wide
 * as the lights reach.
 */
final class ScreenBounds {
    /**
     * The nearest depth, in blocks, at which the screen's slopes are taken besides far off: nearer, view bobbing's
     * small shift of the eye may carry a pixel past them, into the edge tiles, which list every light past the edge.
     */
    static final float NEAREST_SLOPES = 1F;
    /** How much wider than the screen the tiles' rectangle is on each side, as a share of the screen's span. */
    static final float TILE_MARGIN = 0.02F;
    /** The side planes as JOML numbers them: least x, most x, least y, most y. */
    private static final int[] SIDES = {Matrix4fc.PLANE_NX, Matrix4fc.PLANE_PX, Matrix4fc.PLANE_NY,
        Matrix4fc.PLANE_PY};

    /** The side planes in view space, each a unit normal pointing in and its offset, as {@link #SIDES} orders them. */
    private final Vector4f[] planes = {new Vector4f(), new Vector4f(), new Vector4f(), new Vector4f()};
    private boolean known;
    private float leastX;
    private float leastY;
    private float mostX;
    private float mostY;

    /** Takes this frame's screen from the projection the level is drawn through, or forgets it for null. */
    void take(Matrix4fc projection) {
        known = projection != null && projection.isFinite();
        if (!known) {
            return;
        }
        for (int side = 0; side < SIDES.length; side++) {
            projection.frustumPlane(SIDES[side], planes[side]);
        }
        leastX = Float.POSITIVE_INFINITY;
        leastY = Float.POSITIVE_INFINITY;
        mostX = Float.NEGATIVE_INFINITY;
        mostY = Float.NEGATIVE_INFINITY;
        for (float depth : new float[] {NEAREST_SLOPES, Float.POSITIVE_INFINITY}) {
            corners(depth);
        }
        float marginX = (mostX - leastX) * TILE_MARGIN;
        float marginY = (mostY - leastY) * TILE_MARGIN;
        leastX -= marginX;
        mostX += marginX;
        leastY -= marginY;
        mostY += marginY;
    }

    /** Grows the slopes' rectangle to hold the screen's four corners at that depth in front of the eye. */
    private void corners(float depth) {
        for (int across = 0; across < 2 && known; across++) {
            for (int up = 2; up < 4 && known; up++) {
                corner(planes[across], planes[up], depth);
            }
        }
    }

    /**
     * Grows the slopes' rectangle to hold the corner where two side planes meet at that depth in front of the eye:
     * a x + b y + c z + d = 0 at z = -depth gives a sx + b sy = c - d / depth in slopes sx and sy.
     */
    private void corner(Vector4f across, Vector4f up, float depth) {
        float acrossRight = across.z - across.w / depth;
        float upRight = up.z - up.w / depth;
        float determinant = across.x * up.y - up.x * across.y;
        if (!(Math.abs(determinant) > Float.MIN_NORMAL)) {
            known = false;
            return;
        }
        float slopeX = (acrossRight * up.y - upRight * across.y) / determinant;
        float slopeY = (across.x * upRight - up.x * acrossRight) / determinant;
        leastX = Math.min(leastX, slopeX);
        mostX = Math.max(mostX, slopeX);
        leastY = Math.min(leastY, slopeY);
        mostY = Math.max(mostY, slopeY);
    }

    /** Whether the screen is known this frame. */
    boolean known() {
        return known;
    }

    /**
     * Whether the capsule round the stretch between two view-space ends, of that radius in blocks, lies wholly past one
     * of the screen's side planes, so it lights nothing on screen; never while the screen is unknown.
     */
    boolean outside(Vector3fc first, Vector3fc second, float radius) {
        if (!known) {
            return false;
        }
        for (Vector4f plane : planes) {
            if (distance(plane, first) < -radius && distance(plane, second) < -radius) {
                return true;
            }
        }
        return false;
    }

    private static float distance(Vector4f plane, Vector3fc point) {
        return plane.x * point.x() + plane.y * point.y() + plane.z * point.z() + plane.w;
    }

    /** The least slope across the screen spans, a little wider; only while it is known. */
    float leastX() {
        return leastX;
    }

    float leastY() {
        return leastY;
    }

    float mostX() {
        return mostX;
    }

    float mostY() {
        return mostY;
    }
}
