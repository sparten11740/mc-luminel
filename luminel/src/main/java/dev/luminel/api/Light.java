package dev.luminel.api;

/**
 * A coloured light, as a value: its colour as it looks on a block, how strong it is, how far it reaches and,
 * optionally, which way it faces. Each kind adds where the light is: a {@link PointLight} at one point, a
 * {@link SegmentLight} along a straight stretch, a {@link SpotLight} at one point in a cone round the way it aims. A
 * light never changes: every setter gives a new light, and a placed light changes when its handle is given the new one
 * ({@link LightHandle#set}).
 *
 * <p>Colour and intensity are apart, so dimming a light keeps its hue. Reach is a hard edge: nothing beyond it is lit.
 * Light levels are not the unit; {@link #reachOfLevel(int)} converts one. A light given a facing lights only what is
 * before it, so a strip on a wall does not light the room behind the wall. Solid blocks stop light, as walls stop the
 * game's own, unless its group says otherwise ({@link LightGroup#shadows}).
 *
 * <p>A light is placed at a position in world blocks. A position aboard one of Sable's ships, in the plot far out in
 * the level where Sable keeps the ship's blocks (as a block entity aboard has it for its own), is drawn where the ship
 * shows that block, moving and turning with it, unless the light's group follows a pose ({@link LightGroup#follow});
 * once no ship holds that place, the light fades out where it was last drawn.
 *
 * <p>Where lights overlap, each adds only into the headroom the surface has left up to white, never past it, and
 * lights in any number come out the same in any order: on an unlit surface a light shows as strong as its colour, on a
 * bright one only as much as the surface has room for, and many lights together brighten it towards white without
 * clipping. A light takes on the colour of what it falls on wherever the game's own light shows that colour, as real
 * light does: it shows weakly on a dark surface and keeps a coloured one's hue, though within about a block of its
 * source it shows on any but the darkest surface nearly as strongly as on white, so a strip lights the wall it lies on
 * in its colour. In a dark room it takes on only how dark each surface is, so the walls keep their textures under it
 * and the light its own colour; only where the game shows next to nothing, as under the Darkness effect, is every
 * surface taken for a mid grey. This is how Luminel's own renderer draws; another backend, such as Veil's lights,
 * shades in its own way.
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

    Light(Shine shine) {
        this.shine = shine;
    }

    /**
     * The reach of a light as bright as a block of that light level, from 1 to 15: the game's light falls by a level a
     * block, so a level-14 torch reaches 14 blocks. Levels outside 1 to 15 are refused, 0 among them: a lamp that is
     * off has no light, its group's lights set to none ({@code group.set(List.of())}).
     */
    public static float reachOfLevel(int level) {
        if (level < DIMMEST_LEVEL || level > BRIGHTEST_LEVEL) {
            throw new IllegalArgumentException("A block light level is from 1 to 15, not " + level + (level == 0
                ? "; a lamp that is off has no light: set its group's lights to none, group.set(List.of())" : ""));
        }
        return level;
    }

    /** The colour as it looks on a block, 0xRRGGBB. */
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

    /** The same light in another colour, 0xRRGGBB; whatever is above those bits, such as an alpha, is dropped. */
    public abstract Light colour(int rgb);

    /** The same light at another intensity, from 0 to 1; beyond them it is held to them, and NaN is refused. */
    public abstract Light intensity(float intensity);

    /** The same light with another reach in blocks, cut to {@link #MAX_REACH}; a reach not above 0 is refused. */
    public abstract Light reach(float blocks);

    /** The same light facing the direction given, of any length but zero; it lights only what is before it. */
    public abstract Light facing(double nx, double ny, double nz);

    /**
     * The same light standing in, or no longer, for the game light of the light-emitting blocks it lies in: for a
     * coloured lamp whose block must give off game light, so that mobs do not spawn round it and the game lights the
     * world, yet whose light should show in its own colour rather than pale over the game's warm white. The blocks are
     * those that hold the light's point or that its stretch passes through, a block it only touches included, so a
     * machine's light on its front face counts, but not the block past a stretch's end on a face; their light level is
     * read from the world, and a block giving off none is passed over. Where the light's own light falls as strong as
     * such a block's game light, Luminel takes that game light out of the picture, and what is left of it, round
     * corners and on faces turned from the light, it turns to the light's hue at the brightness it had. Only the
     * picture changes: the world's light, and with it mob spawning and what every other mod reads, stays as the block
     * gives it.
     *
     * <p>A light does not stand in until it is told to, as it will not throughout a major version. Give it the reach
     * of its block's light level ({@link #reachOfLevel(int)}): the game's light past the light's reach keeps its own
     * colour. Where stand-ins are not drawn ({@link LightStatus#standIns()}: under another backend than Luminel's own
     * renderer, or a shader pack), for a light in a group that follows a pose or aboard one of Sable's ships, and for
     * a flash, the game's light is drawn as it was, the light over it as any other. Changing it is never eased, and a
     * light moved from block to block more than once a second stands in for nothing until it rests.
     */
    public abstract Light standingIn(boolean standsIn);

    /** Whether the light stands in for the game light of the blocks it lies in ({@link #standingIn}). */
    public boolean standsIn() {
        return shine.standsIn;
    }

    Shine shine() {
        return shine;
    }

    /**
     * The value given, through a call so that a field set from it is no compile-time constant: a mod reading the field
     * reads it from the Luminel installed, not from the one it was compiled against.
     */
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
