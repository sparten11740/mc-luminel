package dev.luminel.api;

/**
 * A coloured light, as a value: its colour as it looks on a block, intensity, reach and, optionally, facing. Each kind
 * adds where it is: a {@link PointLight} at a point, a {@link SegmentLight} along a stretch, a {@link SpotLight} in a
 * cone. A light never changes: every setter gives a new one, and a placed light changes by its handle
 * ({@link LightHandle#set}).
 *
 * <p>Colour and intensity are apart, so dimming keeps the hue. Reach is a hard edge in blocks, not a light level
 * ({@link #reachOfLevel(int)} converts one). A facing light lights only what is before it, so a strip on a wall does
 * not light the room behind. Solid blocks stop light unless its group says otherwise ({@link LightGroup#shadows}).
 *
 * <p>Positions are world coordinates in blocks, as doubles, so a light millions of blocks out stays put; in a group
 * following a pose ({@link LightGroup#follow}) they are the group's own. A position in the plot of one of Sable's
 * ships, as a block entity aboard has it, is drawn where the ship shows that block, moving with it, unless the group
 * follows a pose; once no ship holds that place the light fades out where it was last drawn.
 *
 * <p>Luminel's own renderer adds overlapping lights into the headroom left up to white, the same in any order, so many
 * lights brighten a surface without clipping. Their colours add as light does, pale where two opposite ones balance,
 * and only a channel nearly full is held back, so another light never darkens a surface. A light takes on the colour of
 * what it falls on where the game's light shows it: weak on a dark surface, though nearly as strong as on white within
 * about a block of its source, and in a dark room only each surface's darkness, so textures stay and the light keeps
 * its colour. Other backends, such as Veil's lights, shade in their own way.
 */
public abstract sealed class Light permits PointLight, SegmentLight, SpotLight {
    /** The farthest a light reaches, in blocks; a longer reach is cut to it. It may rise in a later version. */
    public static final float MAX_REACH = atRunTime(32F);
    /** A new light's colour, white, as 0xRRGGBB. */
    public static final int DEFAULT_COLOUR = atRunTime(0xFFFFFF);
    /** A new light's intensity, full. */
    public static final float DEFAULT_INTENSITY = atRunTime(1F);
    /** A new light's reach, in blocks. */
    public static final float DEFAULT_REACH = atRunTime(8F);
    /** The dimmest and the brightest block light levels the game has. */
    private static final int DIMMEST_LEVEL = 1;
    private static final int BRIGHTEST_LEVEL = 15;

    private final Shine shine;
    /** Its key by place once asked ({@link LightKey#at}); a race only works an equal key out twice. */
    LightKey placeKey;

    Light(Shine shine) {
        this.shine = shine;
    }

    /**
     * The reach of a light as bright as a block of that light level, from 1 to 15: the game's light falls a level a
     * block, so a level-14 torch reaches 14 blocks. Other levels are refused, 0 included: a lamp that is off sets its
     * group's lights to none ({@code group.set(List.of())}).
     */
    public static float reachOfLevel(int level) {
        if (level < DIMMEST_LEVEL || level > BRIGHTEST_LEVEL) {
            throw new IllegalArgumentException("A block light level is from 1 to 15, not " + level + (level == 0
                ? "; a lamp that is off has no light: set its group's lights to none, group.set(List.of())" : ""));
        }
        return level;
    }

    /**
     * The colour as it looks on a block, 0xRRGGBB; for a segment whose colour runs along it, its first end's
     * ({@link SegmentLight#startColour()}).
     */
    public int colour() {
        return shine.colour;
    }

    /** How strong the light is, from 0 (off) to 1 (its colour at full strength). */
    public float intensity() {
        return shine.intensity;
    }

    /** How far the light reaches, in blocks, measured from the nearest point of the light. */
    public float reach() {
        return shine.reach;
    }

    /** Whether the light faces one way and lights only what is before it. */
    public boolean hasFacing() {
        return shine.faces();
    }

    /** The facing normal, of unit length, or zero when the light faces every way. */
    public double facingX() {
        return shine.facingX;
    }

    public double facingY() {
        return shine.facingY;
    }

    public double facingZ() {
        return shine.facingZ;
    }

    /**
     * The same light in another colour, 0xRRGGBB; whatever is above those bits, such as an alpha, is dropped. Its light
     * scales with this colour times its intensity and falls to nothing at its reach; a light standing in takes its
     * brightness from its blocks' level, so give it its full colour ({@link #standingInFor}).
     */
    public abstract Light colour(int rgb);

    /**
     * The same light at another intensity, from 0 to 1; beyond them it is held to them, and NaN is refused. It
     * multiplies the colour, and dims a light standing in as a darker colour would ({@link #standingInFor}).
     */
    public abstract Light intensity(float intensity);

    /** The same light with another reach in blocks, cut to {@link #MAX_REACH}; a reach not above 0 is refused. */
    public abstract Light reach(float blocks);

    /** The same light facing the direction given, of any length but zero; it lights only what is before it. */
    public abstract Light facing(double nx, double ny, double nz);

    /**
     * The same light standing in, or no longer, for the game light of the light-emitting blocks it lies in: for a
     * coloured lamp whose block must give off game light (so mobs do not spawn round it) yet whose light should show in
     * its own colour, not pale over the game's warm white. The blocks are those holding its point or crossed by its
     * stretch, one it only touches included, but not the block past a stretch's end on a face; a block giving off no
     * light is passed over. Where the light at its full colour falls as strong as their game light, Luminel takes that
     * light out of the picture and turns what is left, round corners and on faces turned away, to the light's colour
     * at its strength. Only the picture changes: the world's light, mob spawning and what other mods read stay as the
     * block gives them.
     *
     * <p>A light stands in only when told to, throughout a major version. Give it the reach of its block's level, as
     * game light past its reach keeps its own colour, and its full colour ({@link #standingInFor}). Where
     * {@link LightStatus#standIns()} is false, in a group following a pose, aboard one of Sable's ships and for a
     * flash, the game's light is drawn as it was. Changing it is never eased, and a light moved from block to block
     * more than once a second stands in for nothing until it rests. Moved onto or off a block whose light changed, as
     * a run lengthened over a block placed in the same tick, it is drawn where it was until the game's terrain shows
     * that block, a frame or two, so it never runs ahead of the picture.
     */
    public abstract Light standingIn(boolean standsIn);

    /**
     * The same light standing in ({@link #standingIn}) for blocks giving that light level, from 1 to 15, reaching as
     * far as their light does ({@link #reachOfLevel}); other levels are refused. At full strength it lights as their
     * game light does, in its colour, and its strength, the colour's brightest channel times its intensity, scales
     * that. So pass the light's full colour; Luminel takes its brightness from the level:
     * {@code colour(0xFFAA33).standingInFor(7)} is a level-7 lamp in orange, and a colour darkened for level 7 is
     * dimmed twice. The level is kept as the reach, which a later {@link #reach(float)} changes.
     */
    public abstract Light standingInFor(int level);

    /** Whether the light stands in for the game light of the blocks it lies in ({@link #standingIn}). */
    public boolean standsIn() {
        return shine.standsIn;
    }

    Shine shine() {
        return shine;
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
