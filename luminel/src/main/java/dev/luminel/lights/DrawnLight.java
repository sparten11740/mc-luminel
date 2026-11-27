package dev.luminel.lights;

/**
 * One light as a backend draws it this frame: the stretch it shines from in world coordinates, any pose applied, with
 * its colour, intensity, reach, facing, cone, fade and shadows; a backend multiplies the intensity by the fade. It is
 * the same object every frame while placed, so a backend may key what it works out for it, such as shadows, by it, and
 * carry that over to a light that takes its place ({@link #tookOver}).
 */
public interface DrawnLight {
    /** The half-angle of the cone a light without one shines in, in radians: open all the way round. */
    float OPEN_CONE = (float) Math.PI;

    /** The first end, in world blocks. */
    double x1();

    double y1();

    double z1();

    /** The second end, in world blocks; the first again for a point light. */
    double x2();

    double y2();

    double z2();

    /** The colour, 0xRRGGBB: at the first end, for a light whose colour runs along its stretch. */
    int colour();

    /** The colour at the second end, 0xRRGGBB: the first end's unless the colour runs along the stretch. */
    default int endColour() {
        return colour();
    }

    /** Whether its colour runs from one end of its stretch to the other. */
    default boolean coloursRun() {
        return endColour() != colour();
    }

    /** How strong the light is, from 0 to 1, before its fade. */
    float intensity();

    /** How far it reaches from the nearest point of its stretch, in blocks. */
    float reach();

    /** Whether it lights only what is before its facing. */
    boolean hasFacing();

    /** The facing normal in world coordinates, of unit length, or zero when it faces every way. */
    double facingX();

    double facingY();

    double facingZ();

    /**
     * The angle from its facing within which it shines at full strength, in radians, for a spot light; {@link
     * #OPEN_CONE} for any other light.
     */
    default float coneInner() {
        return OPEN_CONE;
    }

    /**
     * The angle from its facing beyond which it lights nothing, in radians, from above 0 to a right angle for a spot
     * light; {@link #OPEN_CONE} for any other light.
     */
    default float coneOuter() {
        return OPEN_CONE;
    }

    /** Whether it shines only in a cone round its facing, as a spot light does. */
    default boolean hasCone() {
        return coneOuter() < OPEN_CONE;
    }

    /** How far it has faded in, from 0 (not yet, or gone) to 1 (fully drawn). */
    float fade();

    /** Whether solid blocks stop it, as its group asks; a backend drawing no shadows passes it through them. */
    boolean shadows();

    /**
     * The light drawn last frame whose place and fade it took over in this one, as it was placed just as that one was
     * taken away; null for none.
     */
    default DrawnLight tookOver() {
        return null;
    }

    /**
     * The blocks whose game light it stands in for now ({@link dev.luminel.api.Light#standingIn}), packed by
     * {@link BlockCells}; a backend keeps those giving off light. The same array while the blocks are the same.
     */
    default long[] standInBlocks() {
        return BlockCells.NONE;
    }

    /**
     * Whether it was placed to stand in for its blocks' game light, taken over yet or not: it then leaves the faces of
     * the block it lies in to that block's own glow.
     */
    default boolean placedStandingIn() {
        return false;
    }

    /** The ship it lies aboard, given in that ship's plot whether a pose places it or not; null otherwise. */
    default Ship ship() {
        return null;
    }

    /**
     * The light where the level keeps the blocks round it: itself, or for one aboard a ship the same light at its place
     * in the ship's plot, where its blocks and their game light are. The same object every frame.
     */
    default DrawnLight inLevel() {
        return this;
    }

    /** The square distance from a place, in world blocks, to the nearest point of its stretch. */
    default double distanceSquaredTo(double x, double y, double z) {
        return distanceSquared(x1(), y1(), z1(), x2(), y2(), z2(), x, y, z);
    }

    /** The square distance from a place to the nearest point of the stretch between two ends. */
    static double distanceSquared(double x1, double y1, double z1, double x2, double y2, double z2, double x,
        double y, double z) {
        double alongX = x2 - x1;
        double alongY = y2 - y1;
        double alongZ = z2 - z1;
        double lengthSquared = alongX * alongX + alongY * alongY + alongZ * alongZ;
        double t = 0;
        if (lengthSquared > 0) {
            double dot = (x - x1) * alongX + (y - y1) * alongY + (z - z1) * alongZ;
            t = Math.min(Math.max(dot / lengthSquared, 0), 1);
        }
        double dx = x1 + alongX * t - x;
        double dy = y1 + alongY * t - y;
        double dz = z1 + alongZ * t - z;
        return dx * dx + dy * dy + dz * dz;
    }

    /** The colour's red, from 0 to 1. */
    default float red() {
        return red(colour());
    }

    /** The colour's green, from 0 to 1. */
    default float green() {
        return green(colour());
    }

    /** The colour's blue, from 0 to 1. */
    default float blue() {
        return blue(colour());
    }

    /** A 0xRRGGBB colour's red, from 0 to 1. */
    static float red(int rgb) {
        return (rgb >> 16 & 0xFF) / 255F;
    }

    /** A 0xRRGGBB colour's green, from 0 to 1. */
    static float green(int rgb) {
        return (rgb >> 8 & 0xFF) / 255F;
    }

    /** A 0xRRGGBB colour's blue, from 0 to 1. */
    static float blue(int rgb) {
        return (rgb & 0xFF) / 255F;
    }

    /**
     * The colour at the point of its stretch {@code along} of the way from the first end to the second, 0 to 1, each
     * channel mixed straight between the ends', from 0 to 1: red, green and blue into {@code into}.
     */
    default void colourAlong(double along, float[] into) {
        int start = colour();
        int end = endColour();
        float share = (float) Math.min(Math.max(along, 0), 1);
        into[0] = red(start) + (red(end) - red(start)) * share;
        into[1] = green(start) + (green(end) - green(start)) * share;
        into[2] = blue(start) + (blue(end) - blue(start)) * share;
    }
}
