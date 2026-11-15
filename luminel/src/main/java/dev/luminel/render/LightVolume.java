package dev.luminel.render;

import org.joml.Vector3fc;

/**
 * The part of the screen a light can reach, so that our renderer shades only the pixels the light might touch rather
 * than the whole screen once for every light. It is worked out on the CPU each frame from where the light stands in
 * view space (x right, y up, the camera looking down negative z), without the projection: as a rectangle of slopes,
 * x and y over the distance in front of the camera, that holds every ray from the eye passing within the light's reach
 * of its stretch, set up at a depth in front of the camera. The light shader's vertex stage turns the rectangle's four
 * corners at that depth into a quad on screen through the game's own projection, so the view bobbing, the hurt tilt
 * and the screen effects that projection carries move the quad with the light. A light reaching round the camera, or
 * close to the plane through the eye, covers the whole screen; one wholly behind the camera covers none of it.
 *
 * <p>The rectangle holds a stretch's two end spheres' rectangles (whose tangent planes through the eye bound them
 * exactly), which together hold the rectangle of the capsule between them, since seen from the eye the capsule is no
 * more than the hull of its ends. It is set up at the farthest depth the light reaches, which keeps the quad round the
 * light when the projection moves the eye by up to {@link #BOB_MARGIN}: a point of the light seen from the moved eye
 * lands on the quad's plane within that distance of where it lands seen from the eye itself, never farther, as long as
 * the plane lies beyond it.
 */
public final class LightVolume {
    /**
     * How much farther than its reach the rectangle reaches round a light, in blocks: more than the view bobbing moves
     * the eye in the projection the shader draws with (about a tenth of a block), which the rectangle knows nothing of.
     */
    static final float BOB_MARGIN = 0.25F;
    /**
     * The least depth before the camera, in blocks, the light's reach may come to before its rectangle is the whole
     * screen: a sphere nearing the plane through the eye spreads across the screen without end, and one crossing it
     * reaches round the edge of the view.
     */
    static final float NEAREST_DEPTH = 0.25F;

    private boolean wholeScreen;
    private float leastX;
    private float leastY;
    private float mostX;
    private float mostY;
    private float depth;

    /**
     * Works out the volume of a light whose stretch runs between those view-space ends, reaching that far from its
     * nearest point, in blocks; false when nothing within its reach is in front of the camera, so it need not be drawn.
     */
    public boolean measure(Vector3fc first, Vector3fc second, float reach) {
        float radius = reach + BOB_MARGIN;
        float firstDepth = -first.z();
        float secondDepth = -second.z();
        if (firstDepth + radius <= 0F && secondDepth + radius <= 0F) {
            return false;
        }
        wholeScreen = Math.min(firstDepth, secondDepth) - radius < NEAREST_DEPTH;
        if (wholeScreen) {
            return true;
        }
        leastX = Math.min(leastSlope(first.x(), firstDepth, radius), leastSlope(second.x(), secondDepth, radius));
        mostX = Math.max(mostSlope(first.x(), firstDepth, radius), mostSlope(second.x(), secondDepth, radius));
        leastY = Math.min(leastSlope(first.y(), firstDepth, radius), leastSlope(second.y(), secondDepth, radius));
        mostY = Math.max(mostSlope(first.y(), firstDepth, radius), mostSlope(second.y(), secondDepth, radius));
        depth = Math.max(firstDepth, secondDepth) + radius;
        return true;
    }

    /** Whether the light reaches round the camera, or near the plane through the eye, and covers the whole screen. */
    public boolean wholeScreen() {
        return wholeScreen;
    }

    /** The least slope, x over the distance in front of the camera, the light reaches, unless it covers the screen. */
    public float leastX() {
        return leastX;
    }

    /** The least slope, y over the distance in front of the camera, the light reaches. */
    public float leastY() {
        return leastY;
    }

    /** The most slope, x over the distance in front of the camera, the light reaches. */
    public float mostX() {
        return mostX;
    }

    /** The most slope, y over the distance in front of the camera, the light reaches. */
    public float mostY() {
        return mostY;
    }

    /** How far in front of the camera the rectangle is set up, in blocks: as far as the light reaches. */
    public float depth() {
        return depth;
    }

    /**
     * The least slope of the planes through the eye that touch a sphere of that radius, its centre {@code across}
     * blocks to the side (along x or y) and {@code depth} blocks in front, more than its radius.
     */
    private static float leastSlope(float across, float depth, float radius) {
        return (across * depth - radius * tangentReach(across, depth, radius)) / (depth * depth - radius * radius);
    }

    /** The most slope of those planes. */
    private static float mostSlope(float across, float depth, float radius) {
        return (across * depth + radius * tangentReach(across, depth, radius)) / (depth * depth - radius * radius);
    }

    /** How far the eye is from the touching points of a sphere in the plane of its side and depth. */
    private static float tangentReach(float across, float depth, float radius) {
        return (float) Math.sqrt(across * across + depth * depth - radius * radius);
    }
}
