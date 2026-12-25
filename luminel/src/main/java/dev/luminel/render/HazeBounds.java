package dev.luminel.render;

import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * The part of the screen a spot light's beam can show in: the rectangle of view slopes holding its cone, bounded by the
 * cone's tip and the corners of an octagon round its far rim, and the ball its light is measured by
 * ({@link LightVolume}), whichever is less on each side. From beside a beam that ball holds the camera long before the
 * beam does.
 */
final class HazeBounds {
    /** The corners round the far rim, and how much wider than the rim they lie, so that their sides hold it. */
    private static final int CORNERS = 8;
    private static final float WIDER = 1F / (float) Math.cos(Math.PI / CORNERS);
    /** The widest cone bounded so, in radians: one nearing a right angle has its far rim without end. */
    private static final float WIDEST = (float) Math.toRadians(75);
    /** The room round each place, as the light's own rectangle has it: more than view bobbing moves the eye. */
    private static final float ROOM = LightVolume.BOB_MARGIN;

    /** The rectangle's sides, how near and far before the camera the beam lies, and whether it is the whole screen. */
    float leastX;
    float leastY;
    float mostX;
    float mostY;
    float near;
    float far;
    boolean whole;

    /** The room round each place of the beam measured, which lies no further off its cone than its lens is wide. */
    private float room;
    private final Vector3f across = new Vector3f();
    private final Vector3f up = new Vector3f();
    private final Vector3f place = new Vector3f();

    /**
     * Bounds the beam of a light at {@code tip}, aimed along {@code aim} (of unit length), both in view space, with its
     * cone's outer half-angle in radians and its lens's radius, whose light was measured as {@code ball}.
     */
    void measure(Vector3fc tip, Vector3fc aim, float reach, float outer, float lens, LightVolume ball) {
        clear();
        room = ROOM + lens;
        boolean bounded = outer < WIDEST && boundCone(tip, aim, reach, outer);
        if (!bounded) {
            clear();
        }
        whole = !bounded && ball.wholeScreen();
        near = Math.max(bounded ? Math.max(near, ball.nearDepth()) : ball.nearDepth(), 0F);
        far = bounded ? Math.min(far, ball.depth()) : ball.depth();
        if (!ball.wholeScreen()) {
            leastX = bounded ? Math.max(leastX, ball.leastX()) : ball.leastX();
            leastY = bounded ? Math.max(leastY, ball.leastY()) : ball.leastY();
            mostX = bounded ? Math.min(mostX, ball.mostX()) : ball.mostX();
            mostY = bounded ? Math.min(mostY, ball.mostY()) : ball.mostY();
        }
    }

    /** Forgets the sides, for places to be held. */
    void clear() {
        leastX = Float.POSITIVE_INFINITY;
        leastY = Float.POSITIVE_INFINITY;
        mostX = Float.NEGATIVE_INFINITY;
        mostY = Float.NEGATIVE_INFINITY;
        near = Float.POSITIVE_INFINITY;
        far = Float.NEGATIVE_INFINITY;
        whole = false;
    }

    /** Grows these to hold another beam's. */
    void hold(HazeBounds other) {
        leastX = Math.min(leastX, other.leastX);
        leastY = Math.min(leastY, other.leastY);
        mostX = Math.max(mostX, other.mostX);
        mostY = Math.max(mostY, other.mostY);
        near = Math.min(near, other.near);
        far = Math.max(far, other.far);
        whole |= other.whole;
    }

    /** Holds the cone's tip and the corners round its far rim; false where one lies too near the eye or behind it. */
    private boolean boundCone(Vector3fc tip, Vector3fc aim, float reach, float outer) {
        // Square to the aim, from the axis it lies farthest from.
        across.set(Math.abs(aim.x()) < 0.5F ? 1F : 0F, Math.abs(aim.x()) < 0.5F ? 0F : 1F, 0F).cross(aim).normalize();
        up.set(aim).cross(across);
        boolean before = hold(tip);
        float wide = reach * (float) Math.tan(outer) * WIDER;
        for (int corner = 0; corner < CORNERS && before; corner++) {
            double turn = 2 * Math.PI * corner / CORNERS;
            place.set(tip).fma(reach, aim).fma(wide * (float) Math.cos(turn), across)
                .fma(wide * (float) Math.sin(turn), up);
            before = hold(place);
        }
        return before;
    }

    /** Grows the sides to hold a place with room round it; false for one too near the eye or behind it. */
    private boolean hold(Vector3fc at) {
        float depth = -at.z();
        if (depth - room < LightVolume.NEAREST_DEPTH) {
            return false;
        }
        leastX = Math.min(leastX, LightVolume.leastSlope(at.x(), depth, room));
        leastY = Math.min(leastY, LightVolume.leastSlope(at.y(), depth, room));
        mostX = Math.max(mostX, LightVolume.mostSlope(at.x(), depth, room));
        mostY = Math.max(mostY, LightVolume.mostSlope(at.y(), depth, room));
        near = Math.min(near, depth - room);
        far = Math.max(far, depth + room);
        return true;
    }
}
