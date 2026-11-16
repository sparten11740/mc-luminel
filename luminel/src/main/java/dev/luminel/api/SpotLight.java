package dev.luminel.api;

/**
 * A light shining from one point in a cone round the way it aims: a flashlight, a weapon light, a headlight, an
 * airship's searchlight, a stage light. It is built fluently from where it is,
 * {@code SpotLight.at(x, y, z).aim(0, -1, 0).cone(20, 30).colour(0xFFF4E0).reach(24)}, each step giving a new light;
 * until a step says otherwise it is white, at full intensity, reaching {@link Light#DEFAULT_REACH}, aimed straight
 * down, with a cone of {@link #DEFAULT_INNER_ANGLE} and {@link #DEFAULT_OUTER_ANGLE} degrees. Positions are world
 * coordinates in blocks, as doubles; in a group that follows a pose they are the group's own coordinates, and its aim
 * turns with the pose.
 *
 * <p>Its cone is two angles, each measured from its aim to the cone's edge, so a cone of 30 degrees is 60 across: it
 * shines at full strength within the inner one and fades smoothly to nothing at the outer one, on top of the fall by
 * distance every light has to its reach. A spot light faces where it aims, so {@link #facing} is the same step as
 * {@link #aim} and the aim is read back as its facing ({@link #facingX()}); like any facing light it lights nothing
 * behind it. Solid blocks stop its light as they stop a point light's at its place.
 */
public final class SpotLight extends Light {
    /** A new spot light's inner cone, in degrees from its aim: within it, it shines at full strength. */
    public static final float DEFAULT_INNER_ANGLE = atRunTime(20F);
    /** A new spot light's outer cone, in degrees from its aim: beyond it, it lights nothing. */
    public static final float DEFAULT_OUTER_ANGLE = atRunTime(30F);
    /** The widest a cone may be, in degrees from its aim: a right angle, lighting all that lies before the light. */
    public static final float MAX_ANGLE = atRunTime(90F);
    /** A new spot light's shine: as every new light's, aimed straight down, as a lamp under a ceiling hangs. */
    private static final Shine AIMED_DOWN = Shine.DEFAULT.facing(0, -1, 0);

    private final double x;
    private final double y;
    private final double z;
    private final float innerAngle;
    private final float outerAngle;

    private SpotLight(double x, double y, double z, Shine shine, float innerAngle, float outerAngle) {
        super(shine);
        this.x = x;
        this.y = y;
        this.z = z;
        this.innerAngle = innerAngle;
        this.outerAngle = outerAngle;
    }

    /** A white spot light at that position, in blocks, aimed straight down; a position not finite is refused. */
    public static SpotLight at(double x, double y, double z) {
        return new SpotLight(coordinate(x), coordinate(y), coordinate(z), AIMED_DOWN, DEFAULT_INNER_ANGLE,
            DEFAULT_OUTER_ANGLE);
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    /** The angle from its aim within which it shines at full strength, in degrees. */
    public float innerAngle() {
        return innerAngle;
    }

    /** The angle from its aim beyond which it lights nothing, in degrees. */
    public float outerAngle() {
        return outerAngle;
    }

    /** The same light at another position, in blocks; a position not finite is refused. */
    public SpotLight movedTo(double x, double y, double z) {
        return new SpotLight(coordinate(x), coordinate(y), coordinate(z), shine(), innerAngle, outerAngle);
    }

    /**
     * The same light aimed the way given, of any length but zero, as {@link #facing} does: a direction of no length,
     * or not finite, is refused.
     */
    public SpotLight aim(double dx, double dy, double dz) {
        return facing(dx, dy, dz);
    }

    /**
     * The same light with another cone, each angle in degrees from its aim to the cone's edge: full strength within
     * {@code innerDegrees}, fading to nothing at {@code outerDegrees}. The outer angle is above 0 and at most
     * {@link #MAX_ANGLE}, the inner from 0 to the outer, the two the same for a hard edge; anything else, NaN among it,
     * is refused.
     */
    public SpotLight cone(float innerDegrees, float outerDegrees) {
        if (!(outerDegrees > 0F && outerDegrees <= MAX_ANGLE)) {
            throw new IllegalArgumentException("A spot light's outer cone is above 0 and at most " + MAX_ANGLE
                + " degrees from its aim, not " + outerDegrees);
        }
        if (!(innerDegrees >= 0F && innerDegrees <= outerDegrees)) {
            throw new IllegalArgumentException("A spot light's inner cone is from 0 to its outer cone, "
                + outerDegrees + " degrees, not " + innerDegrees);
        }
        return new SpotLight(x, y, z, shine(), innerDegrees, outerDegrees);
    }

    @Override
    public SpotLight colour(int rgb) {
        return new SpotLight(x, y, z, shine().colour(rgb), innerAngle, outerAngle);
    }

    @Override
    public SpotLight intensity(float intensity) {
        return new SpotLight(x, y, z, shine().intensity(intensity), innerAngle, outerAngle);
    }

    @Override
    public SpotLight reach(float blocks) {
        return new SpotLight(x, y, z, shine().reach(blocks), innerAngle, outerAngle);
    }

    /** The same light aimed the way given: a spot light faces where it aims, so this is {@link #aim}. */
    @Override
    public SpotLight facing(double nx, double ny, double nz) {
        return new SpotLight(x, y, z, shine().facing(nx, ny, nz), innerAngle, outerAngle);
    }

    @Override
    public SpotLight standingIn(boolean standsIn) {
        return new SpotLight(x, y, z, shine().standingIn(standsIn), innerAngle, outerAngle);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SpotLight light && Double.compare(x, light.x) == 0
            && Double.compare(y, light.y) == 0 && Double.compare(z, light.z) == 0
            && Float.compare(innerAngle, light.innerAngle) == 0 && Float.compare(outerAngle, light.outerAngle) == 0
            && shine().equals(light.shine());
    }

    @Override
    public int hashCode() {
        int hash = Double.hashCode(x);
        hash = 31 * hash + Double.hashCode(y);
        hash = 31 * hash + Double.hashCode(z);
        hash = 31 * hash + Float.hashCode(innerAngle);
        hash = 31 * hash + Float.hashCode(outerAngle);
        return 31 * hash + shine().hashCode();
    }

    @Override
    public String toString() {
        return "SpotLight[" + x + " " + y + " " + z + ", cone " + innerAngle + " to " + outerAngle + " degrees, "
            + shine() + "]";
    }
}
