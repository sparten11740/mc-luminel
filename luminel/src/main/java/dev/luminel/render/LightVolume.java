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
    /** The stretch's other end, its first the ball's middle, and the radius round it with the margin. */
    private float secondX;
    private float secondY;
    private float secondDepth;
    private float radius;
    /**
     * The ball last cut ({@link #slopesWithin}), its middle and radius, and where lines from the eye touch it, across
     * then up: each touch's depth (NaN for none) and slope, kept as they hold in every bin.
     */
    private double touchedX = Double.NaN;
    private double touchedY;
    private double touchedDepth;
    private double touchedRadius;
    private final double[] touches = new double[8];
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
        secondX = second.x();
        secondY = second.y();
        this.secondDepth = secondDepth;
        this.radius = radius;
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
     * degrees; else by its reach round the apex. A beam starting as wide as a {@code lens} lies further from the
     * sphere's middle by at most the lens's radius, both in square.
     */
    public boolean measureCone(Vector3fc apex, Vector3fc aim, float reach, float outerAngle, float lens) {
        float radius = reach / (2F * (float) Math.cos(outerAngle));
        if (!(radius > 0F && radius < reach)) {
            return measure(apex, apex, (float) Math.hypot(reach, lens));
        }
        coneMiddle.set(aim).mul(radius).add(apex);
        return measure(coneMiddle, coneMiddle, (float) Math.hypot(radius, lens));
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
     * Puts the view slopes the light reaches from {@code near} to {@code far} blocks deep into {@code into} from
     * {@code at}: least x, least y, most x, most y, unbounded within {@link #NEAREST_DEPTH} of the eye; false for none.
     * A stretch's are those of the ball round its part within reach of those depths.
     */
    boolean slopesWithin(float near, float far, float[] into, int at) {
        double reach = radius;
        double run = secondDepth - ballDepth;
        double from = 0;
        double to = 1;
        if (run != 0) {
            double enter = (near - reach - ballDepth) / run;
            double leave = (far + reach - ballDepth) / run;
            from = Math.max(from, Math.min(enter, leave));
            to = Math.min(to, Math.max(enter, leave));
        }
        double middle = (from + to) / 2;
        double x = ballX + (secondX - ballX) * middle;
        double y = ballY + (secondY - ballY) * middle;
        double depth = ballDepth + run * middle;
        double ball = reach + (to - from) / 2 * Math.sqrt((secondX - ballX) * (secondX - ballX)
            + (secondY - ballY) * (secondY - ballY) + run * run);
        double least = Math.max(near, depth - ball);
        double most = Math.min(far, depth + ball);
        if (!(from <= to && least <= most)) {
            return false;
        }
        if (least < NEAREST_DEPTH) {
            into[at] = Float.NEGATIVE_INFINITY;
            into[at + 1] = Float.NEGATIVE_INFINITY;
            into[at + 2] = Float.POSITIVE_INFINITY;
            into[at + 3] = Float.POSITIVE_INFINITY;
            return true;
        }
        touch(x, y, depth, ball);
        double nearChord = halfChord(depth, ball, least);
        double farChord = halfChord(depth, ball, most);
        into[at] = (float) slope(x, nearChord, farChord, least, most, 0, -1);
        into[at + 1] = (float) slope(y, nearChord, farChord, least, most, 4, -1);
        into[at + 2] = (float) slope(x, nearChord, farChord, least, most, 0, 1);
        into[at + 3] = (float) slope(y, nearChord, farChord, least, most, 4, 1);
        return true;
    }

    /** Half the chord a ball's plane at that depth cuts from it, along an axis across the view. */
    private static double halfChord(double depth, double radius, double at) {
        return Math.sqrt(Math.max(radius * radius - (at - depth) * (at - depth), 0));
    }

    /** Works out where lines from the eye touch a ball ({@link #touches}), unless it is the ball last cut. */
    private void touch(double x, double y, double depth, double radius) {
        if (x == touchedX && y == touchedY && depth == touchedDepth && radius == touchedRadius) {
            return;
        }
        touchedX = x;
        touchedY = y;
        touchedDepth = depth;
        touchedRadius = radius;
        touchAlong(x, depth, radius, 0);
        touchAlong(y, depth, radius, 4);
    }

    /** Puts where lines from the eye touch a ball's disc along one axis into {@link #touches} from {@code at}. */
    private void touchAlong(double across, double depth, double radius, int at) {
        double apart = across * across + depth * depth;
        double touch = Math.sqrt(Math.max(apart - radius * radius, 0));
        for (int turn = -1; turn <= 1; turn += 2) {
            double touchAcross = across - radius * (radius * across - turn * touch * depth) / apart;
            double touchDepth = depth - radius * (radius * depth + turn * touch * across) / apart;
            touches[at + turn + 1] = apart > radius * radius ? touchDepth : Double.NaN;
            touches[at + turn + 2] = touchAcross / touchDepth;
        }
    }

    /**
     * The least (side -1) or most (1) slope of a ball's disc through the eye, its middle {@code across}, between the
     * depths {@code least} and {@code most}: at the cut's corners or where a line from the eye touches it.
     */
    private double slope(double across, double nearChord, double farChord, double least, double most, int at,
        int side) {
        double best = Math.max(side * ((across + side * nearChord) / least),
            side * ((across + side * farChord) / most));
        for (int touch = at; touch < at + 4; touch += 2) {
            if (touches[touch] >= least && touches[touch] <= most) {
                best = Math.max(best, side * touches[touch + 1]);
            }
        }
        return side * best;
    }

    /**
     * The least slope of the planes through the eye that touch a sphere of that radius, its center {@code across}
     * blocks to the side (along x or y) and {@code depth} blocks in front, more than its radius.
     */
    static float leastSlope(float across, float depth, float radius) {
        return (across * depth - radius * tangentReach(across, depth, radius)) / (depth * depth - radius * radius);
    }

    /** The most slope of those planes. */
    static float mostSlope(float across, float depth, float radius) {
        return (across * depth + radius * tangentReach(across, depth, radius)) / (depth * depth - radius * radius);
    }

    /** How far the eye is from the touching points of a sphere in the plane of its side and depth. */
    private static float tangentReach(float across, float depth, float radius) {
        return (float) Math.sqrt(across * across + depth * depth - radius * radius);
    }
}
