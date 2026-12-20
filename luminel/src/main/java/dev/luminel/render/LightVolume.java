package dev.luminel.render;

import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * The part of the screen a light can reach, so our renderer shades only the pixels it might touch: a rectangle of
 * view-space slopes (x and y over the distance in front of the camera), worked out on the CPU without the projection,
 * bounded by the tangent planes through the eye of the spheres round its stretch's ends, whose hull is the capsule
 * between them. The shader projects its corners through the game's own projection, so view bobbing moves the quad
 * with the light; set up at the farthest depth the light reaches, it holds the light while the eye moves by up to
 * {@link #BOB_MARGIN}.
 */
public final class LightVolume {
    /**
     * How much wider than its reach the rectangle is round a light, in blocks: more than view bobbing moves the eye
     * (about a tenth of a block).
     */
    static final float BOB_MARGIN = 0.25F;
    /**
     * The least depth before the camera, in blocks, a light's reach may come to before its rectangle is the whole
     * screen, as a sphere nearing the plane through the eye spreads across the screen without end.
     */
    static final float NEAREST_DEPTH = 0.25F;

    private boolean wholeScreen;
    private float leastX;
    private float leastY;
    private float mostX;
    private float mostY;
    private float nearDepth;
    private float depth;
    /**
     * The ball the light reaches, where its volume is one (a point light's or a spot light's): its middle across, up
     * and in front of the camera, in blocks, and its radius with the margin; a radius of 0 for none.
     */
    private float ballX;
    private float ballY;
    private float ballDepth;
    private float ballRadius;
    /** The middle of the sphere round a spot light's cone, kept, as lights are measured each frame. */
    private final Vector3f coneMiddle = new Vector3f();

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
        boolean ball = first.x() == second.x() && first.y() == second.y() && firstDepth == secondDepth;
        ballX = first.x();
        ballY = first.y();
        ballDepth = firstDepth;
        ballRadius = ball ? radius : 0F;
        nearDepth = Math.min(firstDepth, secondDepth) - radius;
        depth = Math.max(firstDepth, secondDepth) + radius;
        wholeScreen = nearDepth < NEAREST_DEPTH;
        if (wholeScreen) {
            return true;
        }
        leastX = Math.min(leastSlope(first.x(), firstDepth, radius), leastSlope(second.x(), secondDepth, radius));
        mostX = Math.max(mostSlope(first.x(), firstDepth, radius), mostSlope(second.x(), secondDepth, radius));
        leastY = Math.min(leastSlope(first.y(), firstDepth, radius), leastSlope(second.y(), secondDepth, radius));
        mostY = Math.max(mostSlope(first.y(), firstDepth, radius), mostSlope(second.y(), secondDepth, radius));
        return true;
    }

    /**
     * Works out the volume of a spot light from that view-space apex along {@code aim} (unit length), its outer cone
     * that angle from the aim in radians: by the sphere holding its reach within the cone, centered on the aim
     * {@code reach / (2 cos angle)} from the apex with that radius, smaller than the reach for a cone narrower than 60
     * degrees; else by its reach round the apex.
     */
    public boolean measureCone(Vector3fc apex, Vector3fc aim, float reach, float outerAngle) {
        float radius = reach / (2F * (float) Math.cos(outerAngle));
        if (!(radius > 0F && radius < reach)) {
            return measure(apex, apex, reach);
        }
        coneMiddle.set(aim).mul(radius).add(apex);
        return measure(coneMiddle, coneMiddle, radius);
    }

    /** The middle of the ball the light reaches, across, as {@link #ballRadius} says. */
    float ballX() {
        return ballX;
    }

    /** The middle of that ball, up. */
    float ballY() {
        return ballY;
    }

    /** The middle of that ball, in front of the camera. */
    float ballDepth() {
        return ballDepth;
    }

    /** The radius of the ball the light reaches, margin included, or 0 where its volume is no ball (a segment's). */
    float ballRadius() {
        return ballRadius;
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
     * How near in front of the camera the light reaches, in blocks, the same margin wider: below 0 for a light reaching
     * behind the eye. With {@link #depth()} it bounds the depth of every place the light reaches.
     */
    public float nearDepth() {
        return nearDepth;
    }

    /**
     * The least slope of the planes through the eye that touch a sphere of that radius, its center {@code across}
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
