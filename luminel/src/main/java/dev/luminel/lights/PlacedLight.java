package dev.luminel.lights;

import dev.luminel.api.Light;
import dev.luminel.api.LightHandle;
import dev.luminel.backend.BlockCells;
import dev.luminel.backend.DrawnLight;
import dev.luminel.backend.Ship;
import java.util.Arrays;
import org.joml.Matrix4dc;
import org.joml.Vector3d;

/**
 * A light placed through the API, as the registry keeps it and a backend draws it: the light as last set, its ends in
 * its group's own coordinates and the cone it shines in, those ends and its facing in the world this frame (placed by
 * its group's pose, or aboard the ship whose plot it is given in), the ship it lies aboard, given in that ship's plot
 * whether a pose places it or not, the colour and intensity drawn this frame, and how it stands in the frame's choice,
 * its distance and rank and the fade it is drawn at. It goes on being drawn where it was last placed while it fades
 * out, removed or hidden.
 *
 * <p>In a smooth group its colour and intensity are eased between ticks: each client tick the colour and intensity
 * last set become the latest keyframe, and each frame draws them {@code partialTick} of the way from the keyframe
 * before, so at most a tick behind. Its ends, cone, facing and reach are drawn as last set from the next frame, never
 * eased: a light given another place is never swept across to it. In a group not smooth all of it is drawn as last set
 * from the next frame.
 */
final class PlacedLight implements DrawnLight {
    /**
     * The longest a flash waits for its first frame drawn while the backend holds it back, in ticks, as one waiting for
     * its first shadow volume, after which its time starts all the same: a second, far longer than such a wait takes,
     * so that a backend never showing it cannot keep it placed for good.
     */
    static final double MOST_FLASH_WAIT_TICKS = 20;

    /** The bits of one channel of a 0xRRGGBB colour, and how far apart each channel's bits lie. */
    private static final int CHANNEL_BITS = 0xFF;
    private static final int CHANNEL_WIDTH = 8;
    /** How far up a 0xRRGGBB colour its top channel, red, lies. */
    private static final int TOP_CHANNEL_SHIFT = 16;

    /** The handle it is known by, or null when its group's {@code set} placed it, known by its position alone. */
    final LightHandle handle;
    final Group group;
    private Light light;
    /**
     * The colour and intensity of the keyframe before and of the latest, eased between each frame: the light's as last
     * set at the client tick before last and at the last, or, out of a smooth group, both as last set.
     */
    private int fromColour;
    private float fromIntensity;
    private int toColour;
    private float toIntensity;
    /** The colour and intensity drawn this frame, eased from the keyframe before to the latest. */
    private int colour;
    private float intensity;
    /** The two ends in the group's own coordinates (the world's, unless it follows a pose): x, y, z, then x, y, z. */
    private final double[] local = new double[6];
    /** The cone it shines in round its facing, as its kind gives it: the inner and outer angles, in radians. */
    private float coneInner;
    private float coneOuter;
    /** The two ends and the facing in the world, as last placed; the ends in the same order. */
    private final double[] world = new double[6];
    private final Vector3d facing = new Vector3d();
    /** An end on its way through the pose, kept so that placing a light each frame makes nothing new. */
    private final Vector3d end = new Vector3d();
    /** The light as given, in the level's own blocks, for what reads the level round it ({@link #inLevel}). */
    private final DrawnLight asGiven = new AsGiven();
    /**
     * Whether its place as given lies in the plot grid, at a block of a ship's plot: placed aboard the ship holding it
     * unless its group follows a pose, and counted as aboard that ship either way, so that a pose given in the plot's
     * coordinates still has its lights aboard.
     */
    private boolean inPlotGrid;
    /**
     * The ship whose plot holds its place as given: in a group without a pose the ship it was last placed aboard, kept
     * while it fades out once no ship holds it; in a group following one, the ship holding it this frame, if any.
     */
    private Ship ship;
    /**
     * Whether it is placed this frame: false while it lies in the plot grid, in a group without a pose, and no ship
     * holds its place, so that it is not chosen and fades out where it was last drawn.
     */
    boolean placed;
    /** Whether it holds one of the backend's places, drawn at its fade. */
    boolean drawn;
    /** Whether the backend showed it in the frame it last drew, rather than holding it back. */
    boolean shown;
    /** Whether it is among the lights the frame chose to draw. */
    boolean chosen;
    float fade;
    /** Its square distance from the camera this frame, in square blocks, and how much it adds to the picture. */
    double distanceSquared;
    double contribution;
    /** Whether any of its reach may be in sight this frame. */
    boolean inSight;

    /**
     * The blocks whose game light it is to stand in for, by where it lies ({@link StandInPlaces#blocksOf}), and those
     * it stands in for now: the same, or none while it is restless, its blocks changed twice within
     * {@link StandInPlaces#SETTLE_TICKS}.
     */
    private long[] standsFor = BlockCells.NONE;
    private long[] standingFor = BlockCells.NONE;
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
     * Takes a new value, a map write: drawn from the next frame on, but for its colour and intensity in a smooth group,
     * which wait for the next client tick's keyframe ({@link #keyframe}).
     */
    void set(Light light) {
        take(light);
        if (!group.smooth) {
            snap();
        }
    }

    /** Takes the light as last set, with its ends and cone. */
    private void take(Light given) {
        light = given;
        LightKind kind = LightKind.of(given);
        kind.ends(given, local);
        coneInner = kind.coneInner(given);
        coneOuter = kind.coneOuter(given);
    }

    /**
     * A client tick, in a smooth group: the latest keyframe becomes the one before, and the colour and intensity last
     * set the latest, eased to over the tick to come.
     */
    void keyframe() {
        fromColour = toColour;
        fromIntensity = toIntensity;
        toColour = light.colour();
        toIntensity = light.intensity();
    }

    /** Draws the colour and intensity as last set from now on, with nothing to ease from, as out of a smooth group. */
    void snap() {
        fromColour = toColour = colour = light.colour();
        fromIntensity = toIntensity = intensity = light.intensity();
    }

    /** Eases the colour and intensity drawn this frame {@code progress} of the way from the keyframe before, 0 to 1. */
    private void ease(float progress) {
        intensity = fromIntensity + (toIntensity - fromIntensity) * progress;
        if (fromColour == toColour) {
            colour = toColour;
            return;
        }
        int mixed = 0;
        for (int shift = 0; shift <= TOP_CHANNEL_SHIFT; shift += CHANNEL_WIDTH) {
            int from = fromColour >> shift & CHANNEL_BITS;
            int to = toColour >> shift & CHANNEL_BITS;
            mixed |= Math.round(from + (to - from) * progress) << shift;
        }
        colour = mixed;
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
     * Has the light stand in for the blocks it lies in, as given in the level's own blocks, or for none: counted in
     * {@code places} from now on, unless they are the blocks it was to stand in for already. Its blocks changing a
     * second time within {@link StandInPlaces#SETTLE_TICKS} of {@code tick}, the client tick now, leave it standing
     * in for nothing until {@link #settle} finds it rested; whether it is left so.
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
     * Starts a flash's time, by the frame's time {@code now} and the last frame's, {@code previous}, in ticks: from
     * the last frame, once the flash has been through one without the backend holding it back, as a backend holds back
     * a light waiting for its first shadow volume, so that a short flash is drawn its whole time; held back for {@link
     * #MOST_FLASH_WAIT_TICKS}, its time starts all the same. A flash left out of a frame, past the cap or out of sight,
     * is not held back: its time runs as it would were it drawn.
     */
    void startFlashTime(double now, double previous) {
        if (firstFrame < 0) {
            firstFrame = now;
        } else if (!(drawn && !shown) || previous - firstFrame >= MOST_FLASH_WAIT_TICKS) {
            goesAt = previous + flashTicks;
        }
    }

    /**
     * The fade it is drawn at in the frame being drawn, for the API's {@code shown}, asked while the mods draw their
     * own fallbacks, before the frame's lights are chosen: the fade it was drawn at in the last frame taken on by
     * {@code step}, the share of a whole fade the time since makes, in if it was chosen then and out if not, as the
     * frame's choice takes it unless that choice changes; 0 when it did not hold one of the backend's places in the
     * last frame, shown by it. Once the frame's lights are chosen the step is none, and this is the fade drawn.
     */
    float shownThisFrame(float step) {
        return drawn && shown ? Selection.faded(fade, chosen, step) : 0F;
    }

    /**
     * Places the light in the world for this frame, {@code partialTick} of the way from the last tick to the next,
     * easing its colour and intensity by it: by its group's pose when it follows one; otherwise where it was put, or,
     * given in the plot grid, where the ship whose plot holds it shows that place this frame, and not at all while no
     * ship does. Given in a ship's plot, it lies aboard that ship whichever places it ({@link #ship()}).
     */
    void place(Matrix4dc localToWorld, Ships ships, float partialTick) {
        ease(partialTick);
        boolean posed = localToWorld != null;
        inPlotGrid = ships.inPlotGrid(middleX(), middleZ());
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

    /**
     * Measures the light from the camera: its square distance from the nearest point of its stretch, and whether the
     * box round its reach may be in sight.
     */
    void measure(Viewpoint view) {
        distanceSquared = squareDistanceTo(view.x(), view.y(), view.z());
        float reach = light.reach();
        inSight = view.sight().sees(Math.min(world[0], world[3]) - reach, Math.min(world[1], world[4]) - reach,
            Math.min(world[2], world[5]) - reach, Math.max(world[0], world[3]) + reach,
            Math.max(world[1], world[4]) + reach, Math.max(world[2], world[5]) + reach);
    }

    /** The square distance from that place to the nearest point of its stretch as last placed, in square blocks. */
    double squareDistanceTo(double x, double y, double z) {
        double alongX = world[3] - world[0];
        double alongY = world[4] - world[1];
        double alongZ = world[5] - world[2];
        double lengthSquared = alongX * alongX + alongY * alongY + alongZ * alongZ;
        double t = 0;
        if (lengthSquared > 0) {
            double dot = (x - world[0]) * alongX + (y - world[1]) * alongY + (z - world[2]) * alongZ;
            t = Math.min(Math.max(dot / lengthSquared, 0), 1);
        }
        double dx = world[0] + alongX * t - x;
        double dy = world[1] + alongY * t - y;
        double dz = world[2] + alongZ * t - z;
        return dx * dx + dy * dy + dz * dz;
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
    public int colour() {
        return colour;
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
    public long[] standInBlocks() {
        return standingFor;
    }

    @Override
    public Ship ship() {
        return inPlotGrid ? ship : null;
    }

    @Override
    public DrawnLight inLevel() {
        return ship() == null ? this : asGiven;
    }

    /**
     * The light as it was given, its ends and facing in the plot of the ship it lies aboard, where the level keeps the
     * ship's blocks and the game's light on them; all else, its cone among it, as the light drawn.
     */
    private final class AsGiven implements DrawnLight {
        @Override
        public double x1() {
            return local[0];
        }

        @Override
        public double y1() {
            return local[1];
        }

        @Override
        public double z1() {
            return local[2];
        }

        @Override
        public double x2() {
            return local[3];
        }

        @Override
        public double y2() {
            return local[4];
        }

        @Override
        public double z2() {
            return local[5];
        }

        @Override
        public int colour() {
            return colour;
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
            return light.facingX();
        }

        @Override
        public double facingY() {
            return light.facingY();
        }

        @Override
        public double facingZ() {
            return light.facingZ();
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
        public Ship ship() {
            return PlacedLight.this.ship();
        }

        @Override
        public DrawnLight inLevel() {
            return this;
        }
    }
}
