package dev.luminel.api;

import java.util.Optional;

/**
 * An immutable light. Choose a {@link PointLight} for a lamp, a {@link SegmentLight} for a strip or a
 * {@link SpotLight} for a beam. Each change returns a value. Submit that value to the group or handle to change the
 * picture. Include a default branch when switching on light shapes because a minor release can add more.
 *
 * <p>Give positions in blocks as doubles, in world coordinates or local to a group's
 * {@link AbstractLightGroup#follow pose}. Positions in Sable ship plots follow their ship automatically unless you
 * supply a pose. If the ship disappears, the light fades at its last visible position. Numeric inputs must be
 * finite. NaN and infinity throw {@link IllegalArgumentException}.
 *
 * <p>Luminel's renderer adds overlapping colors in any order, limiting each channel as it approaches white. Opposite
 * colors can mix to a pale light. Dark surfaces reflect less except very near the source. In a dark room, surface
 * detail remains visible in the light's color. Other renderers may shade the same lights differently.
 */
@CheckReturnValue
public abstract sealed class Light permits PointLight, SegmentLight, SpotLight {
    /**
     * Maximum reach in blocks of a point or segment light. Later versions may raise it. A
     * {@linkplain SpotLight#reach spot light} can reach 96.
     */
    public static final float MAX_REACH = atRunTime(32F);
    /** Initial RGB color, white. */
    public static final int DEFAULT_COLOR = atRunTime(0xFFFFFF);
    /** Initial intensity, full strength. */
    public static final float DEFAULT_INTENSITY = atRunTime(1F);
    /** Initial reach in blocks. */
    public static final float DEFAULT_REACH = atRunTime(8F);
    /** Upper bound for {@link #countsAs(float)}. */
    public static final float MAX_COUNT = atRunTime(256F);
    /** The brightest block light level the game has. */
    private static final int BRIGHTEST_LEVEL = 15;

    private final Shine shine;
    /** Its key by place once asked ({@link LightKey#at}); a race only works an equal key out twice. */
    LightKey placeKey;

    Light(Shine shine) {
        this.shine = shine;
    }

    /** Returns the RGB color as {@code 0xRRGGBB}. For a gradient this is the first end's color. */
    public int color() {
        return shine.color;
    }

    /** Returns the strength from 0 (off) to 1 (full). */
    public float intensity() {
        return shine.intensity;
    }

    /** Returns the reach set, in blocks from the nearest point of the light. */
    public float reach() {
        return shine.reach;
    }

    /**
     * Returns a light with the given RGB color. Only the low 24 bits of {@code 0xRRGGBB} count. Pass the full color
     * even at low block levels to avoid dimming twice. Use {@link #intensity(float)} to dim it deliberately. A
     * segment takes this color at both ends.
     */
    public abstract Light color(int rgb);

    /**
     * Sets the strength, clamped to 0 through 1. At zero the light stays placed and can still occupy a drawing slot,
     * but contributes nothing to the ranking. To exceed full strength use {@link #countsAs(float)}.
     */
    public abstract Light intensity(float intensity);

    /**
     * Sets the distance in blocks, clamped to 0 through {@link #MAX_REACH}, or through 96 for a
     * {@linkplain SpotLight#reach spot light}. At zero the light stays placed but cannot draw or stand in
     * ({@link LightState#NOT_DRAWABLE}). Call this <em>after</em> {@link #standsInFor(int)} to override the reach set
     * by the block level.
     */
    public abstract Light reach(float blocks);

    /**
     * Asks Luminel to replace the warm block light around a lamp with its own color. This changes the picture only.
     * Mob spawning and the light levels read by other mods stay the same. Standing in defaults to off throughout
     * 1.x. Check {@link LightStatus#standIns()} for renderer support.
     *
     * <p>Use valid packed block positions throughout the light and box. X and Z range from -33,554,432 to
     * 33,554,431 and Y from -2,048 to 2,047. The light covers emitting blocks it occupies or touches. A
     * segment ending on a face stops there. Where the colored light is strong enough it replaces the block light.
     * Around corners and on faces turned away, Luminel tints the remaining block light. Beyond the light's reach,
     * the original color remains.
     *
     * <p>Changes to this setting take effect without smoothing. Moving between blocks more than once a second
     * suspends replacement until the light settles. If the block's light just changed, the light can wait at its
     * previous position for a frame or two until the terrain catches up.
     *
     * <p>Flashes use ordinary lighting. On a Sable ship, the emitting blocks along the light illuminate the
     * surrounding world in the lamp's color within its reach and shadows. The ship's own blocks keep their original
     * block light underneath. The extra {@link #standInBox(BlockBox) box} has no effect aboard.
     *
     * <p>A group following a pose currently uses ordinary lighting even when you request a stand-in. The lamp can
     * look dimmer than it would on the ground. Luminel logs the request once per mod. A later 1.x release may
     * honor it by lighting the surrounding world at the lamp's block light level, as on a ship. To keep ordinary
     * lighting, leave this setting off or call {@code standsIn(false)} after {@link #standsInFor(int)}.
     */
    public abstract Light standsIn(boolean standsIn);

    /**
     * Enables {@link #standsIn(boolean) block light replacement} and replaces any earlier reach with the block
     * level, clamped to 0 through 15. To override the distance, call {@link #reach(float)} afterwards. A level of
     * zero sets reach to zero.
     *
     * <p>At full strength the lamp gives the brightness of its block's own light in the chosen color. The brightest
     * channel times intensity scales that brightness. For example, {@code color(0xFFAA33).standsInFor(7)} gives an
     * orange level-7 lamp. Dimming the orange for level 7 would reduce brightness twice.
     */
    public abstract Light standsInFor(int level);

    /**
     * Divides a block's light among several lights. For eight equal tubes use {@code standInShare(0.125F)} on each.
     * When shares total 1 in a block, together they light it like one lamp at that block's level.
     *
     * <p>The share scales this light's contribution and the amount of block light it replaces. The brightness of the
     * replacement color still depends on color and intensity. The share multiplies with {@link #countsAs(float)} and
     * affects ranking and smoothing like intensity.
     *
     * <p>Defaults to 1. Luminel clamps the share to 0 through 1. For rendering, it rounds the share to steps
     * of 1/255 before smoothing. A positive share gets at least one step.
     */
    public abstract Light standInShare(float share);

    /**
     * Includes emitting blocks throughout a box when the light stands in. Pass null to clear the box. On a sign,
     * cover every cell so white light from uncovered cells cannot wash out the color. Give every tube the same box
     * to split the light evenly. Each share counts in every block of its box, even a neighboring lamp.
     *
     * <p>The light shines from its own position and recolors block light out to its reach from the box. The box must
     * fit {@link BlockBox}'s limits and include or touch a block occupied by the light. Otherwise Luminel ignores
     * the box. Changing it counts as a move.
     */
    public abstract Light standInBox(BlockBox box);

    /**
     * Makes one light contribute like several in the same place. Useful when merging distant lights. Count scales
     * the light's contribution, ranking and amount of block light replaced. The replacement color still uses the
     * light's intensity. Shadows still cost one light.
     *
     * <p>Defaults to 1. Luminel clamps the count to 1 through {@link #MAX_COUNT}. For rendering, it rounds
     * the count to steps of 1/255 before smoothing it like intensity. Changing the count preserves the
     * {@link LightKey}.
     */
    public abstract Light countsAs(float lights);

    /**
     * Enables interpolation of color and intensity when the {@link AbstractLightGroup#smooth(boolean) group} also
     * allows it. Both settings default to on throughout 1.x. Turning this off stops interpolation in progress. It
     * leaves the {@link LightKey} unchanged.
     *
     * <p>Luminel samples updates at the end of the client tick and eases them over the next tick. To synchronize
     * animation from a block entity ticker, sample at {@code getGameTime() + 2} with smoothing or
     * {@code getGameTime() + 1} without it.
     */
    public abstract Light smooth(boolean on);

    /** Whether this light requests block light replacement, regardless of renderer support. */
    public boolean standsIn() {
        return shine.standsIn;
    }

    /** Returns the requested share of each covered block's light, initially 1. */
    public float standInShare() {
        return shine.share;
    }

    /** Returns the extra box, or empty if none is set. */
    public Optional<BlockBox> standInBox() {
        return Optional.ofNullable(shine.box);
    }

    /** Returns the number of lights this one represents, initially 1. */
    public float countsAs() {
        return shine.count;
    }

    /** Whether this light allows smoothing, initially true. */
    public boolean smooth() {
        return shine.smooth;
    }

    Shine shine() {
        return shine;
    }

    /** The reach of blocks giving that light level, held to the levels the game has: 0 lights nothing. */
    static float levelReach(int level) {
        return Math.min(Math.max(level, 0), BRIGHTEST_LEVEL);
    }

    /** The value, through a call so the field is no compile-time constant and mods read the installed Luminel's. */
    static float atRunTime(float value) {
        return value;
    }

    /** The same, for an int. */
    static int atRunTime(int value) {
        return value;
    }

    /** A coordinate as given, refused unless it is a finite number of blocks. */
    static double coordinate(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("A light's position is finite, not " + value);
        }
        return value;
    }
}
