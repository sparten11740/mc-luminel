package dev.luminel.lights;

import dev.luminel.api.BlockBox;
import dev.luminel.api.Light;
import dev.luminel.api.LightHandle;
import dev.luminel.api.PoseSource;
import dev.luminel.api.SpotMask;
import dev.luminel.api.engine.EngineSide;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import org.joml.Matrix4dc;
import org.joml.Vector3d;

/**
 * A light placed through the API, as the registry keeps it and a backend draws it: the light as last set, its ends in
 * its group's coordinates and in the world this frame, the ship it lies aboard, and how it stands in the frame's
 * choice. It goes on being drawn where it was last placed while it fades out.
 *
 * <p>While it eases (its group and itself smooth) its color (each end's, for a segment whose color runs), intensity,
 * share of its blocks' light, count and falloff ease between the last two ticks' keyframes, so at most a tick behind;
 * its ends, cone, facing and reach are never eased, so a light moved is never swept across. Otherwise all of it is
 * drawn as last set from the next frame.
 */
final class PlacedLight implements DrawnLight {
    /**
     * The longest a flash held back by the backend waits before its time starts all the same, in ticks, so a backend
     * never showing it cannot keep it placed for good.
     */
    static final double MOST_FLASH_WAIT_TICKS = 20;

    /** The bits of one channel of a 0xRRGGBB color, and how far apart each channel's bits lie. */
    private static final int CHANNEL_BITS = 0xFF;
    private static final int CHANNEL_WIDTH = 8;
    /** How far up a 0xRRGGBB color its top channel, red, lies. */
    private static final int TOP_CHANNEL_SHIFT = 16;

    /** The handle it is known by, or null when its group's {@code set} placed it. */
    final LightHandle handle;
    /** Its group: the one it was placed in, or the one that took it from those waiting under its key. */
    Group group;
    /**
     * The key its group's set by key gave it by, or null for a light placed by handle, by index or as a flash, and the
     * key's hash then, by which a key changed since is told.
     */
    Object key;
    int keyHash;
    /** Its group's set by key that last gave it, and the one that took it from those waiting, by the group's count. */
    int keyedSet;
    int continuedAt;
    /** The frames the registry had chosen as it was placed, which it has not been through while they are its count. */
    long placedAt;
    /** The level the client was in as the light was last given, which leaving that level takes it away with. */
    Object givenIn;
    /** The frames chosen as it last began to wait under its key, and as a group last took it from there. */
    long waitedFrom;
    long takenAt = -1;
    /** The lights it waits among under its key once taken away, or null while placed and once it no longer waits. */
    Map<Object, PlacedLight> waitingIn;
    /** Whether it is listed among the registry's lights waiting under their keys, which a frame walks. */
    boolean waitListed;
    /** Whether it waits because its group was cleared: an object gone, not a light passing to another group. */
    boolean clearedAway;
    private Light light;
    /**
     * The keyframe before and the latest, eased between each frame; while it doesn't ease, both as last set. The
     * colors are the first end's and the second's.
     */
    private int fromColor;
    private int fromEndColor;
    private float fromIntensity;
    private int toColor;
    private int toEndColor;
    private float toIntensity;
    /** Its share of its blocks' light at each keyframe and drawn, which its intensity holds, eased alike. */
    private float fromPart;
    private float toPart;
    private float part;
    /** The lights it counts as at each keyframe and drawn, which its intensity holds too, eased alike. */
    private float fromCount;
    private float toCount;
    private float count;
    /** Its falloff at each keyframe and drawn, eased alike. */
    private float fromFalloff;
    private float toFalloff;
    private float falloff;
    /** The colors and intensity drawn this frame, eased from the keyframe before to the latest. */
    private int color;
    private int endColor;
    private float intensity;
    /** Its kind, as last set. */
    private LightKind kind;
    /** The two ends in the group's own coordinates (the world's, unless it follows a pose): x, y, z, then x, y, z. */
    private final double[] local = new double[6];
    /** The ends of the light as last set, in its order, and whether {@link #local} holds them the other way round. */
    private final double[] given = new double[6];
    private boolean turned;
    /** The cone round its facing: inner and outer angles, in radians. */
    private float coneInner;
    private float coneOuter;
    private float farthest;
    private float haze;
    private float lens;
    /** Its facing as last set, in the group's coordinates, of unit length or zero, and whether it is not zero. */
    private final double[] givenFacing = new double[3];
    private boolean faces;
    /** The two ends and the facing in the world, as last placed; the ends in the same order. */
    private final double[] world = new double[6];
    private final Vector3d facing = new Vector3d();
    /**
     * The mask it shines through, or null, and where its image's top points, square to the facing: in the group's
     * coordinates as last set, so a pose turns also what an up along the aim falls back to, and in the world.
     */
    private SpotMask mask;
    private final Vector3d givenUp = new Vector3d();
    private final Vector3d up = new Vector3d();
    /** Scratch for an end on its way through the pose, so placing allocates nothing. */
    private final Vector3d end = new Vector3d();
    /** The light as given, in the level's own blocks, for what reads the level round it ({@link #inLevel}). */
    private MovedLight asGiven;
    /**
     * Whether its place as given lies in a ship's plot, where it counts as aboard that ship even when a pose places
     * it; asked again only as it moves.
     */
    private boolean inPlotGrid;
    private boolean plotGridAsked;
    /**
     * The ship whose plot holds its place as given: without a pose, the one it was last aboard, kept while it fades
     * out; with one, this frame's, if any.
     */
    private Ship ship;
    /** Whether it is placed this frame: false while, without a pose, no ship holds its place, so it fades out. */
    boolean placed;
    /** Whether it is set aside past {@link LightRegistry#MOST_LIGHTS_PER_OWNER}: kept, but not placed or chosen. */
    boolean setAside;
    /** Its place among its owner's lights placed, or -1 once taken away, and among its group's in play, or -1. */
    int ownerAt = -1;
    int playingAt = -1;
    /** Whether it is among the registry's lights on their way to the color or intensity last set. */
    boolean easing;
    /** Whether it holds one of the backend's places, drawn at its fade. */
    boolean drawn;
    /** Whether the backend showed it in the frame it last drew, rather than holding it back. */
    boolean shown;
    /** Whether it is among the lights the frame chose to draw. */
    boolean chosen;
    float fade;
    /** The light taken away whose place and fade it took over this frame ({@link #tookOver}), or null. */
    PlacedLight tookOver;
    /**
     * Its square distance from the camera this frame, in square blocks, how much it adds to the picture, and that as
     * ranked, favored while drawn or due ({@link Selection#DUE_TICKS}).
     */
    double distanceSquared;
    double merit;
    double contribution;
    /** How long it has outranked the worst light chosen without a place, in ticks, as of that frame. */
    float pressedTicks;
    long pressedFrame = Long.MIN_VALUE;
    /** Whether the frame's backend draws the shadows a light reaching past {@link Light#MAX_REACH} needs. */
    boolean drawnFar;
    /** Whether any of its reach may be in sight this frame. */
    boolean inSight;
    /** Its place among the frame's candidates as they were gathered, which breaks a tie in their ranking. */
    int gathered;

    /**
     * The blocks it is to stand in for ({@link StandInPlaces#blocksOf}), and those it stands in for now: the same, or
     * none while restless.
     */
    private long[] standsFor = BlockCells.NONE;
    private long[] standingFor = BlockCells.NONE;
    /** The stand-in box among the blocks it is to stand in for and among those it stands in for now, or null. */
    private BlockBox standsForBox;
    private BlockBox standingForBox;
    /** Whether the last placement had blocks to stand in for, even while settling. Stays set through the fade. */
    boolean placedStandingIn;
    /** The blocks it stands in for aboard a ship ({@link #aboardBlocks}), and the ends they were worked out for. */
    private long[] aboardFor = BlockCells.NONE;
    private final double[] aboardAt = new double[6];
    /** The ends and box its blocks were last worked out for, so that a light set where it was works nothing out. */
    private final double[] stoodAt = new double[6];
    private BlockBox stoodBox;
    /** Room for what {@link #look} reads its box from ({@link #spanned}). */
    private final double[] spanned = new double[6];
    /** The client tick its blocks last changed at, once placed; far back before that. */
    private long blocksChangedAt = Long.MIN_VALUE / 2;

    /** For a flash, the ticks it stays lit; 0 for a light that stays until taken away. */
    final int flashTicks;
    /** For a flash, the frame time in ticks it goes at, known once it has been drawn; below 0 until then. */
    double goesAt = -1;
    /** For a flash, the frame time in ticks of the first frame that saw it; below 0 until then. */
    private double firstFrame = -1;

    /** A light placed by its handle, or by none when a group's set placed it; a flash of that many ticks, or 0. */
    PlacedLight(LightHandle handle, Group group, Light light, int flashTicks) {
        this.handle = handle;
        this.group = group;
        this.flashTicks = flashTicks;
        take(light);
        snap();
        transform(null);
    }

    /**
     * Takes a new value, drawn from the next frame; while it eases, its color and intensity wait for the next
     * {@link #keyframe}. Whether they are on their way.
     */
    boolean set(Light light) {
        take(light);
        if (!eases()) {
            snap();
        }
        return !steady();
    }

    /**
     * Takes the light as last set, with its ends and cone. A segment whose ends lie nearer its last ends swapped is
     * kept the way it lay, its colors with them, the same light; a tie, as ends meeting give, keeps it as given.
     */
    private void take(Light set) {
        boolean first = kind == null;
        light = set;
        kind = LightKind.of(set);
        double wasX = middleX();
        double wasZ = middleZ();
        kind.ends(set, given);
        turned = !first && kind == LightKind.SEGMENT && nearerSwapped(given, local);
        for (int at = 0; at < local.length; at++) {
            local[at] = given[turned ? (at + 3) % local.length : at];
        }
        plotGridAsked &= wasX == middleX() && wasZ == middleZ();
        coneInner = kind.coneInner(set);
        coneOuter = kind.coneOuter(set);
        farthest = DrawnLight.farthest(coneOuter);
        haze = kind.haze(set);
        lens = kind.lens(set);
        kind.facing(set, givenFacing);
        faces = givenFacing[0] != 0 || givenFacing[1] != 0 || givenFacing[2] != 0;
        mask = kind.mask(set);
        if (mask != null) {
            MaskUp.square(givenUp.set(mask.upX(), mask.upY(), mask.upZ()),
                new Vector3d(givenFacing[0], givenFacing[1], givenFacing[2]));
        }
    }

    /** Whether two ends lie nearer two others swapped than in order, by the sum of the square distances. */
    private static boolean nearerSwapped(double[] ends, double[] others) {
        double inOrder = 0;
        double swapped = 0;
        for (int axis = 0; axis < 3; axis++) {
            inOrder += square(ends[axis] - others[axis]) + square(ends[axis + 3] - others[axis + 3]);
            swapped += square(ends[axis] - others[axis + 3]) + square(ends[axis + 3] - others[axis]);
        }
        return swapped < inOrder;
    }

    private static double square(double value) {
        return value * value;
    }

    /** The color at its first end as kept, and at its second, of the light as last set. */
    private int firstColor() {
        return turned ? kind.endColor(light) : light.color();
    }

    private int secondColor() {
        return turned ? light.color() : kind.endColor(light);
    }

    /** A client tick while it eases: the latest keyframe becomes the one before, the light as set the latest. */
    void keyframe() {
        fromColor = toColor;
        fromEndColor = toEndColor;
        fromIntensity = toIntensity;
        fromPart = toPart;
        fromCount = toCount;
        fromFalloff = toFalloff;
        toColor = firstColor();
        toEndColor = secondColor();
        toIntensity = drawnIntensity(light);
        toPart = blockPart(light);
        toCount = drawnCount(light);
        toFalloff = kind.falloff(light);
    }

    /** Whether its color and intensity ease between ticks: its group smooth and its light too. */
    boolean eases() {
        return group.smooth && light.smooth();
    }

    /**
     * Whether its keyframes are both the colors, intensity, share, count and falloff as set, so a keyframe would change
     * nothing.
     */
    boolean steady() {
        return fromColor == toColor && toColor == firstColor() && fromEndColor == toEndColor
            && toEndColor == secondColor() && fromIntensity == toIntensity && toIntensity == drawnIntensity(light)
            && fromPart == toPart && toPart == blockPart(light) && fromCount == toCount
            && toCount == drawnCount(light) && fromFalloff == toFalloff && toFalloff == kind.falloff(light);
    }

    /**
     * While it eases, takes on the keyframes of the light whose place it took over, so that its color and intensity
     * ease from that one's to its own as a set on that one would have them, drawn this frame {@code partialTick} of the
     * way; whether they are on their way. Otherwise it is drawn as set, as a set would have it.
     */
    boolean easeOnFrom(PlacedLight gone, float partialTick) {
        if (!eases()) {
            return false;
        }
        fromColor = gone.fromColor;
        fromEndColor = gone.fromEndColor;
        fromIntensity = gone.fromIntensity;
        fromPart = gone.fromPart;
        fromCount = gone.fromCount;
        fromFalloff = gone.fromFalloff;
        toColor = gone.toColor;
        toEndColor = gone.toEndColor;
        toIntensity = gone.toIntensity;
        toPart = gone.toPart;
        toCount = gone.toCount;
        toFalloff = gone.toFalloff;
        ease(partialTick);
        return !steady();
    }

    /** Draws the colors and intensity as last set from now on, with nothing to ease from, as one that doesn't ease. */
    void snap() {
        fromColor = toColor = color = firstColor();
        fromEndColor = toEndColor = endColor = secondColor();
        fromIntensity = toIntensity = intensity = drawnIntensity(light);
        fromPart = toPart = part = blockPart(light);
        fromCount = toCount = count = drawnCount(light);
        fromFalloff = toFalloff = falloff = kind.falloff(light);
    }

    /**
     * A light's intensity as drawn: as set, times its share of its blocks' light ({@link #blockPart(Light)}) and the
     * lights it counts as ({@link #drawnCount(Light)}).
     */
    static float drawnIntensity(Light light) {
        return light.intensity() * blockPart(light) * drawnCount(light);
    }

    /**
     * A light's share of its blocks' game light as drawn ({@link Light#standInShare(float)}), in
     * {@link DrawnLight#PART_STEPS}, any above 0 at least one: 1 for one not told to stand in.
     */
    static float blockPart(Light light) {
        if (!light.standsIn()) {
            return 1F;
        }
        float share = light.standInShare();
        return share > 0F ? Math.max(1, Math.round(share * PART_STEPS)) / (float) PART_STEPS : 0F;
    }

    /** The lights a light counts as, as drawn ({@link Light#countsAs(float)}), in {@link DrawnLight#PART_STEPS}. */
    static float drawnCount(Light light) {
        return Math.round(light.countsAs() * PART_STEPS) / (float) PART_STEPS;
    }

    /** Eases the colors and intensity drawn this frame {@code progress} of the way from the keyframe before. */
    private void ease(float progress) {
        intensity = fromIntensity + (toIntensity - fromIntensity) * progress;
        part = fromPart + (toPart - fromPart) * progress;
        count = fromCount + (toCount - fromCount) * progress;
        falloff = fromFalloff + (toFalloff - fromFalloff) * progress;
        color = eased(fromColor, toColor, progress);
        endColor = eased(fromEndColor, toEndColor, progress);
    }

    /** A 0xRRGGBB color {@code progress} of the way from one to another, 0 to 1, each channel rounded. */
    private static int eased(int fromRgb, int toRgb, float progress) {
        if (fromRgb == toRgb) {
            return toRgb;
        }
        int mixed = 0;
        for (int shift = 0; shift <= TOP_CHANNEL_SHIFT; shift += CHANNEL_WIDTH) {
            int from = fromRgb >> shift & CHANNEL_BITS;
            int to = toRgb >> shift & CHANNEL_BITS;
            mixed |= Math.round(from + (to - from) * progress) << shift;
        }
        return mixed;
    }

    Light light() {
        return light;
    }

    /**
     * Whether a light given to the group lies in or touches a block this one does; never unless both are in the same
     * coordinates, the world's (a ship's plot aboard) or one pose still held, and all their blocks have numbers.
     */
    boolean sharesABlock(Group with, Light given) {
        PoseSource pose = group.givenPose();
        boolean sameCoordinates = group.followsPose() ? pose != null && with.givenPose() == pose : !with.followsPose();
        if (!sameCoordinates) {
            return false;
        }
        double[] ends = new double[6];
        LightKind.of(given).ends(given, ends);
        long[] its = StandInPlaces.blocksOf(ends);
        if (its.length == 0) {
            return false;
        }
        for (long block : StandInPlaces.blocksOf(local)) {
            if (Arrays.binarySearch(its, block) >= 0) {
                return true;
            }
        }
        return false;
    }

    /** The middle of its stretch as given, by x and z, by which it is found to lie in a ship's plot or not. */
    double middleX() {
        return (local[0] + local[3]) / 2;
    }

    double middleZ() {
        return (local[2] + local[5]) / 2;
    }

    /**
     * Has the light stand in for the blocks it lies in and its box's, or for none. Its blocks changing again within
     * {@link StandInPlaces#SETTLE_TICKS} leave it standing in for nothing until {@link #settle}; whether it is left so.
     */
    boolean standIn(boolean stands, long tick, StandInPlaces places) {
        boolean stood = standsFor.length > 0;
        BlockBox box = EngineSide.standInBox(light);
        if (stands == stood && (!stands || Arrays.equals(local, stoodAt) && Objects.equals(box, stoodBox))) {
            return standingFor != standsFor;
        }
        System.arraycopy(local, 0, stoodAt, 0, local.length);
        stoodBox = box;
        long[] lying = stands ? StandInPlaces.blocksOf(local) : BlockCells.NONE;
        BlockBox taken = StandInPlaces.boxOf(lying, box);
        long[] blocks = StandInPlaces.withBox(lying, taken);
        if (Arrays.equals(blocks, standsFor) && Objects.equals(taken, standsForBox)) {
            return standingFor != standsFor;
        }
        boolean moved = standsFor.length > 0 && blocks.length > 0;
        boolean restless = moved && tick - blocksChangedAt < StandInPlaces.SETTLE_TICKS;
        blocksChangedAt = moved ? tick : blocksChangedAt;
        standsFor = blocks;
        standsForBox = taken;
        places.release(standingFor, standingForBox);
        standingFor = restless ? BlockCells.NONE : blocks;
        standingForBox = restless ? null : taken;
        places.hold(standingFor, standingForBox);
        return restless;
    }

    /** Has a light aboard a ship stand in for the blocks it lies in in the ship's plot, or for none. */
    void standInAboard(boolean stands) {
        if (!stands) {
            aboardFor = BlockCells.NONE;
        } else if (aboardFor.length == 0 || !Arrays.equals(local, aboardAt)) {
            System.arraycopy(local, 0, aboardAt, 0, local.length);
            aboardFor = StandInPlaces.blocksOf(local);
        }
    }

    /** Has a restless light stand in for its blocks once it has rested by {@code tick}; whether it has. */
    boolean settle(long tick, StandInPlaces places) {
        if (tick - blocksChangedAt < StandInPlaces.SETTLE_TICKS) {
            return false;
        }
        standingFor = standsFor;
        standingForBox = standsForBox;
        places.hold(standingFor, standingForBox);
        return true;
    }

    /**
     * Starts a flash's time from the last frame, {@code previous}, once a frame has not held it back, so a short flash
     * is drawn its whole time. A flash left out by the cap or sight is not held back; one held back past
     * {@link #MOST_FLASH_WAIT_TICKS} starts all the same.
     */
    void startFlashTime(double now, double previous) {
        if (firstFrame < 0) {
            firstFrame = now;
        } else if (!(drawn && !shown) || previous - firstFrame >= MOST_FLASH_WAIT_TICKS) {
            goesAt = previous + flashTicks;
        }
    }

    /**
     * Its fade this frame, for the API's {@code visibility}, asked before the frame's lights are chosen: last frame's
     * fade taken on by {@code step} as the choice would take it; 0 unless the backend showed it last frame.
     */
    float shownThisFrame(float step) {
        return drawn && shown && Selection.reaches(light()) ? Selection.faded(fade, chosen, step) : 0F;
    }

    /** Its fade this frame, as {@link #shownThisFrame} gives it, for a light taken away the choice will not choose. */
    float fadingThisFrame(float step) {
        return drawn && shown && Selection.reaches(light()) ? Selection.faded(fade, false, step) : 0F;
    }

    /**
     * Places the light in the world for this frame, easing its color and intensity by {@code partialTick}: by its
     * group's pose, else where given or, in a ship's plot, where that ship shows it, and nowhere while no ship does.
     */
    void place(Matrix4dc localToWorld, Ships ships, float partialTick) {
        ease(partialTick);
        boolean posed = localToWorld != null;
        if (!plotGridAsked) {
            inPlotGrid = ships.inPlotGrid(middleX(), middleZ());
            plotGridAsked = true;
        }
        Ship holding = inPlotGrid ? ships.holding(middleX(), middleZ()) : null;
        placed = posed || !inPlotGrid || holding != null;
        if (posed || holding != null) {
            ship = holding;
        }
        if (posed) {
            transform(localToWorld);
        } else if (placed) {
            transform(holding == null ? null : holding.plotToWorld());
        }
    }

    /**
     * Puts the ends and the facing in the world through a transform, or as they are given when there is none. A
     * transform squashing the facing to nothing keeps it as given, so no backend takes a facing of no length.
     */
    private void transform(Matrix4dc localToWorld) {
        facing.set(givenFacing[0], givenFacing[1], givenFacing[2]);
        up.set(givenUp);
        if (localToWorld == null) {
            System.arraycopy(local, 0, world, 0, local.length);
            return;
        }
        for (int at = 0; at < local.length; at += 3) {
            localToWorld.transformPosition(end.set(local[at], local[at + 1], local[at + 2]));
            world[at] = end.x;
            world[at + 1] = end.y;
            world[at + 2] = end.z;
        }
        if (faces) {
            double length = localToWorld.transformDirection(facing).length();
            if (length > 0 && Double.isFinite(length)) {
                facing.div(length);
            } else {
                facing.set(givenFacing[0], givenFacing[1], givenFacing[2]);
            }
        }
        if (mask != null) {
            MaskUp.square(localToWorld.transformDirection(up), facing);
        }
    }

    /** Measures the light from the camera: its square distance from the nearest point of its stretch. */
    void measure(Viewpoint view) {
        distanceSquared = distanceSquaredTo(view.x(), view.y(), view.z());
    }

    /** Its square distance from the camera without a pose: where given, or aboard the ship holding it, placing it. */
    double distanceSquaredUnposed(Viewpoint view, Ships ships) {
        if (!plotGridAsked || inPlotGrid) {
            place(null, ships, view.partialTick());
            return distanceSquaredTo(view.x(), view.y(), view.z());
        }
        return DrawnLight.distanceSquared(local[0], local[1], local[2], local[3], local[4], local[5], view.x(),
            view.y(), view.z());
    }

    /** Notes whether the box round the light's reach, and its stand-in box's, may be in sight from the camera. */
    void look(Viewpoint view) {
        float reach = reach();
        spanned(world, spanned);
        inSight = view.sight().sees(spanned[0] - reach, spanned[1] - reach, spanned[2] - reach, spanned[3] + reach,
            spanned[4] + reach, spanned[5] + reach);
    }

    @Override
    public double x1() {
        return world[0];
    }

    @Override
    public double y1() {
        return world[1];
    }

    @Override
    public double z1() {
        return world[2];
    }

    @Override
    public double x2() {
        return world[3];
    }

    @Override
    public double y2() {
        return world[4];
    }

    @Override
    public double z2() {
        return world[5];
    }

    @Override
    public int color() {
        return color;
    }

    @Override
    public int endColor() {
        return endColor;
    }

    @Override
    public float intensity() {
        return intensity;
    }

    @Override
    public float blockPart() {
        return part;
    }

    @Override
    public float countsAs() {
        return count;
    }

    /**
     * As set, but past what others may reach only where its shadows are drawn, so that it passes no far wall, and only
     * as far as its cone lets it ({@link DrawnLight#farthest}).
     */
    @Override
    public float reach() {
        return Math.min(light.reach(), drawnFar && group.shadows ? farthest : Light.MAX_REACH);
    }

    @Override
    public float falloff() {
        return falloff;
    }

    /** How far it lights for ranking: its reach, plus half the diagonal of a box it stands in for, as it recolors. */
    double rankedReach() {
        BlockBox box = standingForBox;
        if (box == null) {
            return reach();
        }
        double width = box.maxX() - box.minX() + 1;
        double height = box.maxY() - box.minY() + 1;
        double depth = box.maxZ() - box.minZ() + 1;
        return reach() + Math.sqrt(width * width + height * height + depth * depth) / 2;
    }

    @Override
    public boolean hasFacing() {
        return faces;
    }

    @Override
    public double facingX() {
        return facing.x;
    }

    @Override
    public double facingY() {
        return facing.y;
    }

    @Override
    public double facingZ() {
        return facing.z;
    }

    @Override
    public float coneInner() {
        return coneInner;
    }

    @Override
    public float coneOuter() {
        return coneOuter;
    }

    @Override
    public float haze() {
        return haze;
    }

    @Override
    public float lens() {
        return lens;
    }

    @Override
    public SpotMask mask() {
        return mask;
    }

    @Override
    public double maskUpX() {
        return up.x;
    }

    @Override
    public double maskUpY() {
        return up.y;
    }

    @Override
    public double maskUpZ() {
        return up.z;
    }

    @Override
    public float fade() {
        return fade;
    }

    @Override
    public boolean shadows() {
        return group.shadows;
    }

    @Override
    public DrawnLight tookOver() {
        return tookOver;
    }

    /** Where and how it lies as drawn, which a light placed just as it was taken away finds it by. */
    Lying lying() {
        return new Lying(light.getClass(), world[0], world[1], world[2], world[3], world[4], world[5], facing.x,
            facing.y, facing.z, coneInner, coneOuter, reach(), placedStandingIn, group.shadows);
    }

    /** A light's kind, ends, facing, cone and reach as drawn, and whether it stands in and casts shadows. */
    record Lying(Class<? extends Light> kind, double x1, double y1, double z1, double x2, double y2, double z2,
        double facingX, double facingY, double facingZ, float coneInner, float coneOuter, float reach,
        boolean standsIn, boolean shadows) {
    }

    @Override
    public long[] standInBlocks() {
        return standingFor;
    }

    @Override
    public long[] aboardBlocks() {
        return aboardFor;
    }

    @Override
    public BlockBox standInBox() {
        return standingForBox;
    }

    @Override
    public boolean placedStandingIn() {
        return placedStandingIn;
    }

    @Override
    public Ship ship() {
        return inPlotGrid ? ship : null;
    }

    @Override
    public DrawnLight inLevel() {
        if (ship() == null) {
            return this;
        }
        if (asGiven == null) {
            asGiven = new MovedLight();
        }
        return asGiven.to(this, local, givenFacing[0], givenFacing[1], givenFacing[2]);
    }
}
