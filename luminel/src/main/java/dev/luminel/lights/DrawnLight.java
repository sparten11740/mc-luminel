package dev.luminel.lights;

/**
 * One light as a backend draws it this frame: the stretch it shines from in world coordinates, a group's pose already
 * applied (a point light's two ends are the same point, and a spot light's too), its colour, intensity, reach and
 * facing, the cone round its facing a spot light shines in, the fade it is drawn at, from 0 to 1, and whether solid
 * blocks stop it. A backend multiplies the intensity by the fade, so that
 * lights come and go over a few ticks instead of popping in and out. A light is handed over as the same object every
 * frame while it is placed, so a backend may keep what it works out for a light, such as its shadows, by that object.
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

    /** The colour, 0xRRGGBB. */
    int colour();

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
     * The blocks whose own game light it stands in for now, each as {@link BlockCells} packs it: those it lies in, for
     * a light told to stand in ({@link dev.luminel.api.Light#standingIn}), which a backend then filters for the ones
     * that give off light; none for any other light. The same array while the blocks are the same.
     */
    default long[] standInBlocks() {
        return BlockCells.NONE;
    }

    /**
     * The ship it lies aboard, given at a block of the ship's plot: drawn where the ship shows that block, as the ship
     * was last seen, or, in a group following a pose given in the plot's coordinates, where the pose puts it while the
     * ship holds that block; null for a light in the world or in a pose's coordinates of its own.
     */
    default Ship ship() {
        return null;
    }

    /**
     * The light where the level keeps the blocks round it: itself, but for a light aboard a ship ({@link #ship}), the
     * same light at its place in the ship's plot, its ends and facing as given, where the level holds the ship's blocks
     * and the game's light on them. The same object every frame.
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
        return (colour() >> 16 & 0xFF) / 255F;
    }

    /** The colour's green, from 0 to 1. */
    default float green() {
        return (colour() >> 8 & 0xFF) / 255F;
    }

    /** The colour's blue, from 0 to 1. */
    default float blue() {
        return (colour() & 0xFF) / 255F;
    }
}
