package dev.luminel.api;

/**
 * A light shining from one point in a cone round its aim: a flashlight, a headlight, a searchlight, built as
 * {@code SpotLight.at(x, y, z).aim(0, -1, 0).cone(20, 30).colour(0xFFF4E0).reach(24)}, each step giving a new light.
 * It starts white, at full intensity, reaching {@link Light#DEFAULT_REACH}, aimed straight down, in a cone of
 * {@link #DEFAULT_INNER_ANGLE} to {@link #DEFAULT_OUTER_ANGLE} degrees; positions are as {@link Light} says, and under
 * a pose its aim turns with the pose.
 *
 * <p>Each cone angle is measured from the aim to the edge, so a cone of 30 degrees is 60 across: full strength within
 * the inner angle, fading to nothing at the outer, on top of the fall with distance. Its aim is its facing
 * ({@link #facing}, {@link #facingX()}), so it lights nothing behind it; solid blocks shadow it as a point light at its
 * place.
 */
public final class SpotLight extends Light {
    /** A new spot light's inner cone, in degrees from its aim. */
    public static final float DEFAULT_INNER_ANGLE = atRunTime(20F);
    /** A new spot light's outer cone, in degrees from its aim. */
    public static final float DEFAULT_OUTER_ANGLE = atRunTime(30F);
    /** The widest outer cone, in degrees from its aim: all that lies before the light. */
    public static final float MAX_ANGLE = atRunTime(90F);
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

    /** The same light aimed the way given, of any length; a direction of no length, or not finite, is refused. */
    public SpotLight aim(double dx, double dy, double dz) {
        return facing(dx, dy, dz);
    }

    /**
     * The same light with another cone, in degrees from its aim: full strength within {@code innerDegrees}, nothing
     * past {@code outerDegrees}. The outer is above 0 and at most {@link #MAX_ANGLE}, the inner from 0 to the outer
     * (equal for a hard edge); anything else, NaN included, is refused.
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
    public SpotLight standingInFor(int level) {
        return reach(reachOfLevel(level)).standingIn(true);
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
