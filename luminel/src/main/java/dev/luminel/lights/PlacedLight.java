package dev.luminel.lights;

import dev.luminel.api.Light;
import dev.luminel.api.LightHandle;
import java.util.Arrays;
import java.util.Map;
import org.joml.Matrix4dc;
import org.joml.Vector3d;

/**
 * A light placed through the API, as the registry keeps it and a backend draws it: the light as last set, its ends in
 * its group's coordinates and in the world this frame, the ship it lies aboard, and how it stands in the frame's
 * choice. It goes on being drawn where it was last placed while it fades out.
 *
 * <p>In a smooth group its color (each end's, for a segment whose color runs) and intensity ease between the last two
 * ticks' keyframes, so at most a tick behind;
 * its ends, cone, facing and reach are never eased, so a light moved is never swept across. Out of a smooth group all
 * of it is drawn as last set from the next frame.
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
    /** The key its group's set by key gave it by, or null for a light placed by handle, by index or as a flash. */
    Object key;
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
    private Light light;
    /**
     * The keyframe before and the latest, eased between each frame; out of a smooth group, both as last set. The
     * colors are the first end's and the second's.
     */
    private int fromColor;
    private int fromEndColor;
    private float fromIntensity;
    private int toColor;
    private int toEndColor;
    private float toIntensity;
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
    /** The two ends and the facing in the world, as last placed; the ends in the same order. */
    private final double[] world = new double[6];
    private final Vector3d facing = new Vector3d();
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
    /** Its square distance from the camera this frame, in square blocks, and how much it adds to the picture. */
    double distanceSquared;
    double contribution;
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
    /** Whether it was last placed to stand in, which it stays as it fades out. */
    boolean placedStandingIn;
    /** The ends its blocks were last worked out for, so that a light set where it was works nothing out. */
    private final double[] stoodAt = new double[6];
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
     * Takes a new value, drawn from the next frame; in a smooth group its color and intensity wait for the next
     * {@link #keyframe}. Whether they are on their way.
     */
    boolean set(Light light) {
        take(light);
        if (!group.smooth) {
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

    /** A client tick in a smooth group: the latest keyframe becomes the one before, the light as set the latest. */
    void keyframe() {
        fromColor = toColor;
        fromEndColor = toEndColor;
        fromIntensity = toIntensity;
        toColor = firstColor();
        toEndColor = secondColor();
        toIntensity = light.intensity();
    }

    /** Whether its keyframes are both the colors and intensity as last set, so a keyframe would change nothing. */
    boolean steady() {
        return fromColor == toColor && toColor == firstColor() && fromEndColor == toEndColor
            && toEndColor == secondColor() && fromIntensity == toIntensity && toIntensity == light.intensity();
    }

    /**
     * In a smooth group, takes on the keyframes of the light whose place it took over, so that its color and intensity
     * ease from that one's to its own as a set on that one would have them, drawn this frame {@code partialTick} of the
     * way; whether they are on their way. Out of a smooth group it is drawn as set, as a set would have it.
     */
    boolean easeOnFrom(PlacedLight gone, float partialTick) {
        if (!group.smooth) {
            return false;
        }
        fromColor = gone.fromColor;
        fromEndColor = gone.fromEndColor;
        fromIntensity = gone.fromIntensity;
        toColor = gone.toColor;
        toEndColor = gone.toEndColor;
        toIntensity = gone.toIntensity;
        ease(partialTick);
        return !steady();
    }

    /** Draws the colors and intensity as last set from now on, with nothing to ease from, as out of a smooth group. */
    void snap() {
        fromColor = toColor = color = firstColor();
        fromEndColor = toEndColor = endColor = secondColor();
        fromIntensity = toIntensity = intensity = light.intensity();
    }

    /** Eases the colors and intensity drawn this frame {@code progress} of the way from the keyframe before. */
    private void ease(float progress) {
        intensity = fromIntensity + (toIntensity - fromIntensity) * progress;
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

    /** The middle of its stretch as given, by x and z, by which it is found to lie in a ship's plot or not. */
    double middleX() {
        return (local[0] + local[3]) / 2;
    }

    double middleZ() {
        return (local[2] + local[5]) / 2;
    }

    /**
     * Has the light stand in for the blocks it lies in, or for none. Its blocks changing again within
     * {@link StandInPlaces#SETTLE_TICKS} leave it standing in for nothing until {@link #settle}; whether it is left so.
     */
    boolean standIn(boolean stands, long tick, StandInPlaces places) {
        boolean stood = standsFor.length > 0;
        if (stands == stood && (!stands || Arrays.equals(local, stoodAt))) {
            return standingFor != standsFor;
        }
        System.arraycopy(local, 0, stoodAt, 0, local.length);
        long[] blocks = stands ? StandInPlaces.blocksOf(local) : BlockCells.NONE;
        if (Arrays.equals(blocks, standsFor)) {
            return standingFor != standsFor;
        }
        boolean moved = standsFor.length > 0 && blocks.length > 0;
        boolean restless = moved && tick - blocksChangedAt < StandInPlaces.SETTLE_TICKS;
        blocksChangedAt = moved ? tick : blocksChangedAt;
        standsFor = blocks;
        places.release(standingFor);
        standingFor = restless ? BlockCells.NONE : blocks;
        places.hold(standingFor);
        return restless;
    }

    /** Has a restless light stand in for its blocks once it has rested by {@code tick}; whether it has. */
    boolean settle(long tick, StandInPlaces places) {
        if (tick - blocksChangedAt < StandInPlaces.SETTLE_TICKS) {
            return false;
        }
        standingFor = standsFor;
        places.hold(standingFor);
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
     * Its fade this frame, for the API's {@code shown}, asked before the frame's lights are chosen: last frame's fade
     * taken on by {@code step} as the choice would take it; 0 unless the backend showed it last frame.
     */
    float shownThisFrame(float step) {
        return drawn && shown ? Selection.faded(fade, chosen, step) : 0F;
    }

    /** Its fade this frame, as {@link #shownThisFrame} gives it, for a light taken away the choice will not choose. */
    float fadingThisFrame(float step) {
        return drawn && shown ? Selection.faded(fade, false, step) : 0F;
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

    /** Puts the ends and the facing in the world through a transform, or as they are given when there is none. */
    private void transform(Matrix4dc localToWorld) {
        facing.set(light.facingX(), light.facingY(), light.facingZ());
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
        if (light.hasFacing()) {
            localToWorld.transformDirection(facing).normalize();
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

    /** Notes whether the box round the light's reach may be in sight from the camera. */
    void look(Viewpoint view) {
        float reach = light.reach();
        inSight = view.sight().sees(Math.min(world[0], world[3]) - reach, Math.min(world[1], world[4]) - reach,
            Math.min(world[2], world[5]) - reach, Math.max(world[0], world[3]) + reach,
            Math.max(world[1], world[4]) + reach, Math.max(world[2], world[5]) + reach);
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
    public float reach() {
        return light.reach();
    }

    @Override
    public boolean hasFacing() {
        return light.hasFacing();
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
            facing.y, facing.z, coneInner, coneOuter, light.reach(), placedStandingIn, group.shadows);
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
        return asGiven.to(this, local, light.facingX(), light.facingY(), light.facingZ());
    }
}
