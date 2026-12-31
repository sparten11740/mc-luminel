package dev.luminel.lights;

import dev.luminel.api.BlockBox;
import dev.luminel.api.SpotMask;

/**
 * One light as a backend draws it this frame: the stretch it shines from in world coordinates, any pose applied, with
 * its color, intensity, reach, facing, cone, fade and shadows; a backend multiplies the intensity by the fade. It is
 * the same object every frame while placed, so a backend may key what it works out for it, such as shadows, by it, and
 * carry that over to a light that takes its place ({@link #tookOver}).
 */
public interface DrawnLight {
    /** The half-angle of the cone a light without one shines in, in radians: open all the way round. */
    float OPEN_CONE = (float) Math.PI;
    /** The steps to 1 a light's share of its blocks' light and its count are drawn in, as the shader reads them. */
    int PART_STEPS = 255;

    /** How much wider than its cone a far light's shadows are worked out, in radians, so that it may turn a little. */
    double FAR_TURN = Math.toRadians(2);
    /** How many blocks a far light's cone may span along an axis, so that they fit the grid it reads them from. */
    float FAR_ACROSS = 108;

    /**
     * How far a light reaching past {@link dev.luminel.api.Light#MAX_REACH} may reach, by its cone's half-angle in
     * radians: along an axis a cone spans no more than its reach, or twice the reach times the half-angle's sine where
     * that is more, whatever its aim.
     */
    static float farthest(float coneOuter) {
        double widest = Math.sin(Math.min(coneOuter + FAR_TURN, Math.PI / 2));
        return (float) (FAR_ACROSS / Math.max(2 * widest, 1));
    }

    /** The first end, in world blocks. */
    double x1();

    double y1();

    double z1();

    /** The second end, in world blocks; the first again for a point light. */
    double x2();

    double y2();

    double z2();

    /** The color, 0xRRGGBB: at the first end, for a light whose color runs along its stretch. */
    int color();

    /** The color at the second end, 0xRRGGBB: the first end's unless the color runs along the stretch. */
    default int endColor() {
        return color();
    }

    /** Whether its color runs from one end of its stretch to the other. */
    default boolean colorsRun() {
        return endColor() != color();
    }

    /**
     * How strong the light is before its fade: its share of its blocks' light and the lights it counts as are in it, so
     * it may pass 1.
     */
    float intensity();

    /**
     * Its share of its blocks' game light, 0 to 1, 1 unless it is told to stand in: already in its intensity, and taken
     * back out where it stands in, so its blocks' light comes back at its own strength.
     */
    default float blockPart() {
        return 1F;
    }

    /**
     * How many lights it counts as, 1 and up ({@link dev.luminel.api.Light#countsAs}): already in its intensity, taken
     * back out with its share where it stands in, and added as that many copies where lights add up.
     */
    default float countsAs() {
        return 1F;
    }

    /** How far it reaches from the nearest point of its stretch, in blocks. */
    float reach();

    /** How much a point or spot light dims on the way to its reach, from 0, the gentlest, to 1; 1 for any other. */
    default float falloff() {
        return 1F;
    }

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
     * The angle from its facing beyond which it lights nothing, in radians, from 0 to a right angle for a spot
     * light; {@link #OPEN_CONE} for any other light.
     */
    default float coneOuter() {
        return OPEN_CONE;
    }

    /** Whether it shines only in a cone round its facing, as a spot light does. */
    default boolean hasCone() {
        return coneOuter() < OPEN_CONE;
    }

    /** How strongly its beam shows in the air, from 0 for not at all to 1, for a spot light; 0 for any other. */
    default float haze() {
        return 0F;
    }

    /** How wide that beam starts, the radius of its lamp's lens in blocks, for a spot light; 0 for any other. */
    default float lens() {
        return 0F;
    }

    /** The mask it shines through, its angle filled in, for a spot light given one; null for none. */
    default SpotMask mask() {
        return null;
    }

    /**
     * Where the top of its mask's image points in world coordinates: of unit length and square to its facing, or zero
     * without a mask.
     */
    default double maskUpX() {
        return 0;
    }

    default double maskUpY() {
        return 0;
    }

    default double maskUpZ() {
        return 0;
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
     * The blocks whose game light it stands in for now ({@link dev.luminel.api.Light#standsIn(boolean)}), packed by
     * {@link BlockCells}; a backend keeps those giving off light. The same array while the blocks are the same.
     */
    default long[] standInBlocks() {
        return BlockCells.NONE;
    }

    /**
     * The blocks it lies in in its ship's plot, packed by {@link BlockCells}, where it is placed standing in aboard a
     * ship: it then lights the world round the ship as their game light would where the ship shows them, and stands in
     * for none of the world's ({@link #standInBlocks}).
     */
    default long[] aboardBlocks() {
        return BlockCells.NONE;
    }

    /**
     * The box among the blocks it stands in for now ({@link dev.luminel.api.Light#standInBox}), from whose nearest
     * point its blocks' light is recolored as from its own; null for none.
     */
    default BlockBox standInBox() {
        return null;
    }

    /**
     * The box holding its stretch, at {@code ends} (six numbers, each end's x, y and z), and its stand-in box, least x,
     * y and z then most, into {@code into}: what it may recolor round by its reach.
     */
    default void spanned(double[] ends, double[] into) {
        for (int axis = 0; axis < 3; axis++) {
            into[axis] = Math.min(ends[axis], ends[axis + 3]);
            into[axis + 3] = Math.max(ends[axis], ends[axis + 3]);
        }
        BlockBox box = standInBox();
        if (box != null) {
            into[0] = Math.min(into[0], box.minX());
            into[1] = Math.min(into[1], box.minY());
            into[2] = Math.min(into[2], box.minZ());
            into[3] = Math.max(into[3], box.maxX() + 1);
            into[4] = Math.max(into[4], box.maxY() + 1);
            into[5] = Math.max(into[5], box.maxZ() + 1);
        }
    }

    /**
     * Whether it was placed to stand in for its blocks' game light, taken over yet or not: off a ship it then leaves
     * the faces of the block it lies in to that block's own glow.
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

    /** The color's red, from 0 to 1. */
    default float red() {
        return red(color());
    }

    /** The color's green, from 0 to 1. */
    default float green() {
        return green(color());
    }

    /** The color's blue, from 0 to 1. */
    default float blue() {
        return blue(color());
    }

    /** A 0xRRGGBB color's red, from 0 to 1. */
    static float red(int rgb) {
        return (rgb >> 16 & 0xFF) / 255F;
    }

    /** A 0xRRGGBB color's green, from 0 to 1. */
    static float green(int rgb) {
        return (rgb >> 8 & 0xFF) / 255F;
    }

    /** A 0xRRGGBB color's blue, from 0 to 1. */
    static float blue(int rgb) {
        return (rgb & 0xFF) / 255F;
    }

    /**
     * The color at the point of its stretch {@code along} of the way from the first end to the second, 0 to 1, each
     * channel mixed straight between the ends', from 0 to 1: red, green and blue into {@code into}.
     */
    default void colorAlong(double along, float[] into) {
        int start = color();
        int end = endColor();
        float share = (float) Math.min(Math.max(along, 0), 1);
        into[0] = red(start) + (red(end) - red(start)) * share;
        into[1] = green(start) + (green(end) - green(start)) * share;
        into[2] = blue(start) + (blue(end) - blue(start)) * share;
    }
}
