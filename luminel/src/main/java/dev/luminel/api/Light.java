package dev.luminel.api;

import java.util.Optional;

/**
 * A colored light, as a value: its color as it looks on a block, intensity and reach. Each kind adds where it is: a
 * {@link PointLight} at a point, a {@link SegmentLight} along a stretch, a {@link SpotLight} in a cone. More kinds may
 * come in a minor version, so a switch over a light keeps a default. A light never changes: every setter gives a new
 * one, and a placed light changes by its handle ({@link LightHandle#set}).
 *
 * <p>Color and intensity are apart, so dimming keeps the hue. Reach is a hard edge in blocks, not a light level
 * ({@link #standsInFor(int)} sets it from one). A point or segment light facing one way ({@link PointLight#facing})
 * lights only what is before it, so a strip on a wall does not light the room behind. Solid blocks stop light unless
 * its group says otherwise ({@link AbstractLightGroup#shadows}).
 *
 * <p>Every finite number given is held to what the light takes, as each setter says; only NaN, infinity and a
 * position not finite are refused.
 *
 * <p>Positions are world coordinates in blocks, as doubles, so a light millions of blocks out stays put; in a group
 * following a pose ({@link AbstractLightGroup#follow}) they are the group's own. A position in the plot of one of
 * Sable's ships, as a block entity aboard has it, is drawn where the ship shows that block, moving with it, unless the
 * group follows a pose; once no ship holds that place the light fades out where it was last drawn.
 *
 * <p>Luminel's own renderer adds overlapping lights into the headroom left up to white, the same in any order, so many
 * lights brighten a surface without clipping. Their colors add as light does, pale where two opposite ones balance,
 * and only a channel nearly full is held back, so another light never darkens a surface. A light takes on the color of
 * what it falls on where the game's light shows it: weak on a dark surface, though nearly as strong as on white within
 * about a block of its source, and in a dark room only each surface's darkness, so textures stay and the light keeps
 * its color. Other backends, such as Veil's lights, shade in their own way.
 */
@CheckReturnValue
public abstract sealed class Light permits PointLight, SegmentLight, SpotLight {
    /** The farthest a light reaches, in blocks; a longer reach is cut to it. It may rise in a later version. */
    public static final float MAX_REACH = atRunTime(32F);
    /** A new light's color, white, as 0xRRGGBB. */
    public static final int DEFAULT_COLOR = atRunTime(0xFFFFFF);
    /** A new light's intensity, full. */
    public static final float DEFAULT_INTENSITY = atRunTime(1F);
    /** A new light's reach, in blocks. */
    public static final float DEFAULT_REACH = atRunTime(8F);
    /** The most lights one light counts as ({@link #countsAs(float)}); a larger count is cut to it. */
    public static final float MAX_COUNT = atRunTime(256F);
    /** The brightest block light level the game has. */
    private static final int BRIGHTEST_LEVEL = 15;

    private final Shine shine;
    /** Its key by place once asked ({@link LightKey#at}); a race only works an equal key out twice. */
    LightKey placeKey;

    Light(Shine shine) {
        this.shine = shine;
    }

    /** The color as it looks on a block, 0xRRGGBB; for a segment whose color runs along it, its first end's. */
    public int color() {
        return shine.color;
    }

    /** How strong the light is, from 0 (off) to 1 (its color at full strength). */
    public float intensity() {
        return shine.intensity;
    }

    /** How far the light reaches, in blocks, measured from the nearest point of the light. */
    public float reach() {
        return shine.reach;
    }

    /**
     * The same light in another color, 0xRRGGBB; whatever is above those bits, such as an alpha, is dropped. Its light
     * scales with this color times its intensity and falls to nothing at its reach. Its reach and, standing in, its
     * blocks' level set its brightness already ({@link #standsInFor}), so give it its full color: a color darkened for
     * the level is dimmed twice.
     */
    public abstract Light color(int rgb);

    /**
     * The same light at another intensity, from 0 to 1, held to them; NaN and infinity are refused. It multiplies the
     * color, and dims a light standing in as a darker color would ({@link #standsInFor}). At 0 it lights nothing but
     * stays placed and keeps its place among the lights drawn, though at the cap it ranks as adding no light. For a
     * light brighter than full, count it as more lights ({@link #countsAs(float)}).
     */
    public abstract Light intensity(float intensity);

    /**
     * The same light with another reach in blocks, held to 0 and {@link #MAX_REACH}; NaN and infinity are refused. At
     * 0 it stays placed but lights nothing: it is never drawn ({@link LightState#NOT_DRAWABLE}) and stands in for
     * nothing.
     */
    public abstract Light reach(float blocks);

    /**
     * The same light standing in, or no longer, for the game light of the light-emitting blocks it lies in: for a
     * colored lamp whose block must give off game light (so mobs do not spawn round it) yet whose light should show in
     * its own color, not pale over the game's warm white. The blocks are those holding its point or crossed by its
     * stretch, one it only touches included, but not the block past a stretch's end on a face; a block giving off no
     * light is passed over. Where the light at its full color falls as strong as their game light, Luminel takes that
     * light out of the picture and turns what is left, round corners and on faces turned away, to the light's color
     * at its strength. Only the picture changes: the world's light, mob spawning and what other mods read stay as the
     * block gives them.
     *
     * <p>A light stands in only when told to, throughout a major version. Give it the reach of its block's level, as
     * game light past its reach keeps its own color, and its full color ({@link #standsInFor}). Where
     * {@link LightStatus#standIns()} is false, in a group following a pose and for a flash, the game's light is drawn
     * as it was; one placed in a group following a pose or flashed is logged once for its mod. Aboard one of Sable's
     * ships, its blocks' game light falls in the ship's plot, not round the ship: the light then lights the world
     * round the ship as that light would where the ship shows its blocks, in its color at the same strength, within its
     * reach and as far as its shadows let it; the ship's own blocks keep the game's light under it, and a stand-in box
     * counts for nothing there. Changing it is never eased, and a light moved from block to block
     * more than once a second stands in for nothing until it rests. Moved onto or off a block whose light changed, as
     * a run lengthened over a block placed in the same tick, it is drawn where it was until the game's terrain shows
     * that block, a frame or two, so it never runs ahead of the picture.
     */
    public abstract Light standsIn(boolean standsIn);

    /**
     * The same light standing in ({@link #standsIn(boolean)}) for blocks giving that light level, with the level's
     * reach: call {@link #reach(float)} after it to change that. The game's light falls a level a block, so the
     * reach is the level in blocks. Levels above 15 are held at 15, and one of 0 or below gives a reach of 0, so the
     * light lights nothing. At full strength it lights as their game light does, in its color, and its strength, the
     * color's brightest channel times its intensity, scales that. So pass the light's full color; Luminel takes its
     * brightness from the level: {@code color(0xFFAA33).standsInFor(7)} is a level-7 lamp in orange, and a color
     * darkened for level 7 is dimmed twice. Its share ({@link #standInShare(float)}) and the lights it counts as
     * ({@link #countsAs(float)}) multiply what it gives.
     */
    public abstract Light standsInFor(int level);

    /**
     * The same light with another share of its blocks' game light, 0 to 1, for lights standing in for the same blocks
     * ({@link #standsIn(boolean)}), such as a sign's tubes: where the shares of each block's lights add up to 1, they
     * light as one light of the block's level. A share counts in every block the light stands in for. It scales the
     * light's own light and what it takes out, not the strength that light comes back at, and ranks and eases as
     * intensity does. It multiplies with the lights it counts as ({@link #countsAs(float)}): a share splits a block's
     * light among lights, a count merges lights into one. It is 1 until told otherwise, held to 0 and 1, NaN and
     * infinity refused, and kept in 255ths, any above 0 at least one.
     */
    public abstract Light standInShare(float share);

    /**
     * The same light standing in, while it does ({@link #standsIn(boolean)}), for the light-emitting blocks in a box as
     * well as those it lies in; null for none. The game's light comes from the nearest lit block, so lights standing
     * in for a lit area must cover all of it: a light through a sign, given the sign's box, stands in for every cell.
     * The box must hold or touch a block the light lies in, or it is passed over, as is one past {@link BlockBox}'s
     * limits. The light still shines from where it lies, and recolors its blocks' light as far from the box as from
     * itself. Its share counts in every block of the box, a neighbor's lamp in it too, so give all of a sign's lights
     * the same box. A changed box counts as a move.
     */
    public abstract Light standInBox(BlockBox box);

    /**
     * The same light counting as that many lights, from 1 to {@link #MAX_COUNT}: it lights as that many copies of it in
     * the same place would. Its own light, what it takes out where it stands in, its rank at the cap and how it adds
     * with other lights grow with the count, but the strength its blocks' light comes back at stays its intensity's,
     * and shadows judge it as one light. The guide's section 9 works out one light standing for several. It is 1 until
     * told otherwise, held to 1 and the most, NaN and infinity refused, kept in 255ths, eased as intensity is and no
     * part of the light's key ({@link LightKey}).
     */
    public abstract Light countsAs(float lights);

    /**
     * The same light eased between client ticks, or not: a light is eased only where it and its group
     * ({@link AbstractLightGroup#smooth}) are both smooth, and every light is smooth until told otherwise, throughout a
     * major version. Not smooth, its color and intensity are drawn as set from the next frame while the group's other
     * lights ease, and a set not smooth drops any easing under way. Smoothing is the light's value, not its key
     * ({@link LightKey}).
     *
     * <p>Lights set in a client tick are taken as it ends, and a smooth one eases there over the next tick, so set it
     * for a tick later than one not smooth. A block entity's ticker reads the level's game time before the tick moves
     * it on, so the frames that follow draw it plus one: set a light not smooth for {@code getGameTime() + 1} and a
     * smooth one for {@code getGameTime() + 2}.
     */
    public abstract Light smooth(boolean on);

    /** Whether the light stands in for the game light of the blocks it lies in ({@link #standsIn(boolean)}). */
    public boolean standsIn() {
        return shine.standsIn;
    }

    /** The light's share of its blocks' game light, from 0 to 1 ({@link #standInShare(float)}). */
    public float standInShare() {
        return shine.share;
    }

    /** The box the light stands in for besides the blocks it lies in, or empty ({@link #standInBox(BlockBox)}). */
    public Optional<BlockBox> standInBox() {
        return Optional.ofNullable(shine.box);
    }

    /** How many lights it counts as, from 1 ({@link #countsAs(float)}). */
    public float countsAs() {
        return shine.count;
    }

    /** Whether the light is eased between ticks while its group is smooth ({@link #smooth(boolean)}). */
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
