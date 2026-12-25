package dev.luminel.render;

import dev.luminel.api.Light;
import dev.luminel.api.SpotLight;
import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import java.util.function.LongSupplier;

/**
 * How much of one light reaches each block round it past the blocks that stop light, for its shadows: a box of cells,
 * one a block, over the light's reach, each holding the share of the light seen from its middle, which the light shader
 * reads just off each lit surface instead of marching a ray from every pixel each frame.
 *
 * <p>A cell's share comes from a ray marched block by block (Amanatides and Woo) from its middle to the light's nearest
 * point: none at the first block that stops light, all at the first of the light's own cells; a segment hidden there
 * tries two more points along it, for a soft edge behind posts. The light's own block never hides it, and a lamp
 * shines from each of its open faces ({@link #clear}). The work can stop at any cell and go on later
 * ({@link #advance}), and reads only the volume's own arrays and the grid's copy it began from, so a worker may do it.
 *
 * <p>Each RGBA8 texel holds two neighboring slices along z, so one filtered read gives the shader the eight cells
 * round a place: green how much of a cell lets light through, 1 for open air and 0 for a block that stops it, red its
 * share times that, and blue and alpha the same for the cell above (the last slice's own again). Red over green is
 * then the share among the cells round a place, each weighed by how open it is; a lamp's own block counts as open.
 *
 * <p>A box holding a block that tints light ({@link GlassTints}) is {@link #colored}: each ray keeps what each channel
 * of the light keeps through the glass it crosses, and each texel holds one cell, its share of each channel and then
 * how open it is, each channel times that. No light gets into a block of glass there, so a place beside a pane reads
 * the cells on its own side of it.
 *
 * <p>A block stopping light only in part ({@link BlockShapes}), a snow layer, a slab, stairs or a closed door, stops a
 * ray only where the ray crosses its shape, its cell's share is seen from the middle of its open part and weighed by
 * how much of the block is open. A box holding one is {@link #partial}: a second layer of texels, a cell a texel,
 * holds which of its 26 neighbors it reaches ({@link #pairMask}), stepping from cell to cell along each axis no more
 * than once, through faces where both open parts touch the same quarter; the shader counts only the cells round a
 * place that its own cell reaches, so no place under a slab, a trapdoor or past a door's plate reads the open part
 * beyond it. A cell whose open part wraps its shape, as round a lectern's post, keeps its share for each side too, in a
 * third layer, which a place within a block of it reads by the side it lies on.
 */
final class VisibilityVolume {
    /** How far before a facing light's stretch it shines from, in blocks: the shader's LUMINEL_FACING_LIFT. */
    static final double FACING_LIFT = 0.5;
    /**
     * How deep inside a solid block a light must lie, in blocks, to shine from that block itself, as from a lamp; one
     * nearer a face shines from the cell beyond that face.
     */
    static final double LAMP_DEPTH = 0.25;
    /** The most cells along an edge of a volume: each edge's length goes to the shader in a byte. */
    static final int MOST_ACROSS = 255;
    /** The most cells in a volume, enough for a point light of the longest reach, 65 blocks a side. */
    static final int MOST_CELLS = 65 * 65 * 65;
    /** The bytes of a cell's texel. */
    static final int TEXEL_BYTES = 4;
    /**
     * How far beyond a light's reach, in blocks, cells still get a share: the shader reads half a block off a surface
     * within the reach, between cells whose middles lie up to 0.87 blocks further; cells beyond are left dark.
     */
    private static final double LIFT_MARGIN = 1.5;
    /** How far past a block's face a ray aims into the cell beyond, where the light shines from there, in blocks. */
    private static final double AIM_PAST = 1e-3;
    /** How many cells are marched between looks at the clock. */
    private static final int CELLS_BETWEEN_CHECKS = 256;
    /** A step along an axis shorter than this, in blocks, counts as none. */
    private static final double LEVEL = 1e-6;
    /** The most a byte of the texture holds, standing for all of the light. */
    private static final int FULL = 255;
    /** Cell flags: the cell's block stops light; the light shines from the cell. */
    private static final byte SOLID = 1;
    private static final byte SOURCE = 2;
    /** Cell flag: the cell lies beyond the light's reach, so no share is worked out for it. */
    private static final byte BEYOND = 4;
    /** Cell flag: the cell's block tints light. */
    private static final byte GLASS = 8;
    /** Cell flag: the cell's block stops light only in part, by its shape ({@link BlockShapes}). */
    private static final byte SHAPED = 16;
    /** The layers of a partial box's rectangle: its texels, then each cell's neighbors it reaches. */
    private static final int PARTIAL_LAYERS = 2;
    /** The layers of a wrapping box's rectangle: a partial box's, then each wrapping cell's share on each side. */
    private static final int WRAPPING_LAYERS = 3;
    /** A third layer's texel for a cell keeping no share for each side, read as its one share: every byte whole. */
    private static final int ONE_SHARE = -1;
    /**
     * A cell's 26 neighbors, by their step along x, y and z, numbered x fastest with the cell itself left out, and
     * the orders of the axes a path to each may step along; every neighbor reached, as for a cell letting no light in.
     */
    private static final int[][] NEIGHBORS = neighbors();
    private static final int[][][] PATHS = paths();
    private static final int ALL_NEIGHBORS = (1 << NEIGHBORS.length) - 1;
    /** A mask's bit past its neighbors': a cell round this one or this one wraps its shape, read by its sides. */
    private static final int WRAPPING_NEAR = 1 << NEIGHBORS.length;
    /**
     * Where a mask's last bits begin, past {@link #WRAPPING_NEAR}: which cell round this one, or this one, wraps its
     * shape, by its step from this one numbered x fastest (13 for this one), or {@link #WRAPPING_MANY} where two or
     * more do, so the shader reads only that cell by its sides.
     */
    private static final int WRAPPING_SHIFT = NEIGHBORS.length + 1;
    private static final int WRAPPING_MANY = 31;
    /** The cells round one and the cell itself, a block a side. */
    private static final int AROUND_CELLS = 27;
    /** The steps from a cell's least neighbor to its greatest, along each axis. */
    private static final int[] AROUND = {2, 2, 2};
    /** The one point a cell's share is seen from, unless its block is filled in part: its middle. */
    private static final double[][] MIDDLE = {{0.5, 0.5, 0.5}};
    /** The points a cell of a light with a beam in the air is seen from within its cone: the middles of its eighths. */
    private static final double[][] EIGHTHS = {{0.25, 0.25, 0.25}, {0.75, 0.25, 0.25}, {0.25, 0.75, 0.25},
        {0.75, 0.75, 0.25}, {0.25, 0.25, 0.75}, {0.75, 0.25, 0.75}, {0.25, 0.75, 0.75}, {0.75, 0.75, 0.75}};
    /** How far outside its cone, in blocks, a cell still takes eight rays: its half diagonal and a read's reach. */
    private static final double CONE_MARGIN = 1.75;
    /**
     * How far a far light's box reaches past its cone, in blocks: its outermost cells, kept dark, then lie past any a
     * place in the cone reads, and a place outside the box reads only those.
     */
    private static final double FAR_ROOM = 1.9;
    /** What that cone's half-angle is rounded up to a multiple of, in radians. */
    private static final double CONE_STEP = Math.toRadians(5);
    /** A ray's part within a shape's box shorter than this, a share of the ray, grazes it and passes. */
    private static final double GRAZE = 1e-6;
    /** A block's edge in sixteenths, as shapes' boxes are held. */
    private static final double SIXTEENTHS = 16;
    /** A color letting every channel through whole, 0xRRGGBB. */
    private static final int WHITE = 0xFFFFFF;
    /** The tints of a box holding no glass. */
    private static final int[] NO_TINTS = new int[0];
    /** The shapes of a box holding no block that stops light only in part. */
    private static final byte[] NO_SHAPES = new byte[0];
    /** A row of the grid along x, in blocks, as {@link Occupancy#stopsLightRow} gives it. */
    private static final int ROW = SectionSlots.SECTION_BLOCKS;
    /**
     * How far the box round the cells in the way is grown each way for the box test, in cells: more than a march's
     * rounding, so a ray the march takes through such a cell's corner never counts as missing.
     */
    private static final double IN_WAY_MARGIN = 1e-3;

    /** The box's least cell in world blocks, and its size in cells along each axis. */
    int leastX;
    int leastY;
    int leastZ;
    int sizeX;
    int sizeY;
    int sizeZ;
    /** How many of the box's slices lie side by side in each row of its rectangle, and how many rows there are. */
    int columns;
    int rows;
    /** The light it was last fitted to: its ends, facing, reach and whether it shines from before its facing. */
    final double[] ends = new double[6];
    final double[] facing = new double[3];
    float reach;
    /** The half-angle of the cone whose cells take eight rays, in radians, or 0 for none. */
    private double cone;
    private boolean lifted;
    /** A far light's cone with room to turn: its half-angle in radians, 0 for any other light, its cosine and sine. */
    private double farCone;
    private double farCos;
    private double farSin;
    /** The grid's count of changes when the work began, to tell whether a block in its box has changed since. */
    long gridMark;
    /**
     * The clear box once worked out, its least and most cell from the box's least corner: round the light, every cell
     * seeing all of it or lying beyond its reach, so the shader reads nothing for a place within.
     */
    final int[] clearLeast = new int[3];
    final int[] clearMost = new int[3];
    /**
     * The clear box's sides, a bit each numbered as {@link #grow} numbers them, beyond which a whole layer of blocks
     * stops light: a place reading that layer reads the clear cells alone, so the box may reach into it as far as a
     * place there still reads enough of them, which holds the places just off those blocks' faces.
     */
    int solidSides;
    /**
     * The texels of the volume worked out, its rectangle's rows one after another, or null before: what is uploaded. A
     * renderer shows one volume while the next is worked out in another.
     */
    ByteBuffer texels;
    /** Whether the box holds a block that tints light, so the texels hold a color a cell. */
    boolean colored;
    /** Whether beams are drawn at all: the player's setting, without which no light's shadows are worked out finer. */
    static volatile boolean beams = true;
    /**
     * How many of a renderer's jobs read this volume now, as a copy's source or for the mask, so that none works into
     * it meanwhile; kept by the render thread alone.
     */
    int readers;

    /** Each cell's flags and share, the light's lifted stretch in blocks from the box's corner, and the next cell. */
    private byte[] flags = new byte[0];
    private byte[] shares = new byte[0];
    /**
     * In a colored box, each cell's block's tint ({@link GlassTints}), and what each channel of the light keeps
     * through glass on the way to each cell, 0xRRGGBB, the mean over its clear rays.
     */
    private int[] blockTints = NO_TINTS;
    private int[] seenTints = NO_TINTS;
    /** In a box holding blocks that stop light only in part, each cell's block's shape's name ({@link BlockShapes}). */
    private byte[] cellShapes = NO_SHAPES;
    /**
     * While a partial box's texels are written, whether each cell's open part meets its neighbor's a step up along x,
     * y and z, a bit each; kept for the next box as large.
     */
    private byte[] meetsUp = NO_SHAPES;
    /** How many steps of writing the texels are done: each cell's meetings in a partial box, then each row. */
    private int written;
    /** Whether the box holds a block that stops light only in part, whose shape rays must look for. */
    private boolean shaped;
    /**
     * Whether the box holds a block whose open part wraps its shape ({@link BlockShapes#wraps}), so its cells keep
     * their shares by side; not where a third layer would make the rectangle taller than the texture can grow, its
     * wrapping cells then read by their one share.
     */
    private boolean wrapping;
    /**
     * In a wrapping box, while its texels are written, which wrapping cell lies within a block of each cell: none (0),
     * the one by its step numbered as {@link #WRAPPING_SHIFT} says plus one, or {@link #WRAPPING_MANY} plus one; kept
     * for the next box as large.
     */
    private byte[] wrappingNear = NO_SHAPES;
    /** In a wrapping box, each wrapping cell's share on each side, {@link BlockShapes#SIDES} bytes a cell. */
    private byte[] sideShares = NO_SHAPES;
    /** The shapes the grid names blocks' shapes by, as the work began. */
    private BlockShapes named;
    /** Where the rays of the cell being worked out start, in blocks from the box's corner, and their way. */
    private double startX;
    private double startY;
    private double startZ;
    private double wayX;
    private double wayY;
    private double wayZ;
    /** The cell the ray marched has reached, by its place in the box. */
    private int marchX;
    private int marchY;
    private int marchZ;
    /** Where the ray marched last aimed, in blocks from the box's corner ({@link #aimAt}). */
    private double aimX;
    private double aimY;
    private double aimZ;
    /** Where {@link #escapeShape} took a place out of a shape, in blocks from the box's corner. */
    private double escapeX;
    private double escapeY;
    private double escapeZ;
    /** The face {@link #beyondNearFace} found last, numbered twice its axis, plus 1 for its far side. */
    private int face;
    /** What each channel keeps through glass along the ray marched last, 0 to 1. */
    private float rayRed;
    private float rayGreen;
    private float rayBlue;
    /** The clear rays of the cell worked out last, and what each channel keeps through glass along them together. */
    private int clearRays;
    private float seenRed;
    private float seenGreen;
    private float seenBlue;
    private double fromX;
    private double fromY;
    private double fromZ;
    private double alongX;
    private double alongY;
    private double alongZ;
    private double lengthSquared;
    /** The square of the distance from the lifted stretch beyond which no share is worked out, in square blocks. */
    private double beyondSquared;
    private int next = -1;
    /** A cell the light shines from, where the clear box starts, and whether one has been found. */
    private int firstSource;
    private boolean anySource;
    /**
     * The box round the cells in the way, which stop or tint light, its least and most cell, and whether there is one:
     * a ray missing it is clear and keeps all of the light.
     */
    private final int[] inWayLeast = new int[3];
    private final int[] inWayMost = new int[3];
    private boolean anyInWay;
    /** The part of a ray within the box round the cells in the way, from 0 at its start to 1 at its end, as found. */
    private double within;
    private double until;
    /** Whether a ray missing the box round the cells in the way is clear unmarched: false only in tests. */
    boolean boxTest = true;
    /** Whether the box's sections may hold a block that tints light, so their tints are read. */
    private boolean mayTint;
    /** Whether the box's sections may hold a block that stops light only in part, so their shapes are read. */
    private boolean mayShape;
    /** Whether this light's rays are put to the box test: not when its stretch lies wholly within the box. */
    private boolean raysTested;

    /** The rectangle's width and height in texels. */
    int width() {
        return columns * sizeX;
    }

    int height() {
        return rows * sizeY * (wrapping ? WRAPPING_LAYERS : shaped ? PARTIAL_LAYERS : 1);
    }

    /** Whether the box holds a block stopping light only in part, so its rectangle holds a second layer. */
    boolean partial() {
        return shaped;
    }

    /** Whether the box's cells keep side shares, in a third layer, for a block whose open part wraps its shape. */
    boolean wrapping() {
        return wrapping;
    }

    /** Whether work has begun and not yet finished. */
    boolean working() {
        return next >= 0;
    }

    /** Whether it was last begun for a light shining from before its facing. */
    boolean lifted() {
        return lifted;
    }

    /**
     * Whether a light reaches farther than others may ({@link SpotLight#farReach}): its volume holds its cone alone,
     * read from a grid of its own, and it is dark wherever its shadows are not known.
     */
    static boolean far(DrawnLight light) {
        return light.reach() > Light.MAX_REACH;
    }

    /**
     * Notes the light it is for and sets the box over the blocks within its reach of its stretch, a far light's within
     * its cone; false when it is too large to work out, which leaves the light without shadows.
     */
    boolean fit(DrawnLight light) {
        ends[0] = light.x1();
        ends[1] = light.y1();
        ends[2] = light.z1();
        ends[3] = light.x2();
        ends[4] = light.y2();
        ends[5] = light.z2();
        facing[0] = light.facingX();
        facing[1] = light.facingY();
        facing[2] = light.facingZ();
        reach = light.reach();
        lifted = light.hasFacing();
        cone = fineCone(light);
        farCone = far(light) ? light.coneOuter() + DrawnLight.FAR_TURN : 0;
        farCos = Math.cos(farCone);
        farSin = Math.sin(farCone);
        if (farCone > 0) {
            boxCone();
        } else {
            boxReach(light);
        }
        columns = (int) Math.ceil(Math.sqrt(sizeZ));
        rows = (sizeZ + columns - 1) / columns;
        next = -1;
        return sizeX <= MOST_ACROSS && sizeY <= MOST_ACROSS && sizeZ <= MOST_ACROSS
            && (farCone > 0 || (long) sizeX * sizeY * sizeZ <= MOST_CELLS);
    }

    private void boxReach(DrawnLight light) {
        int grown = (int) Math.ceil(light.reach());
        leastX = (int) Math.floor(Math.min(light.x1(), light.x2())) - grown;
        leastY = (int) Math.floor(Math.min(light.y1(), light.y2())) - grown;
        leastZ = (int) Math.floor(Math.min(light.z1(), light.z2())) - grown;
        sizeX = (int) Math.floor(Math.max(light.x1(), light.x2())) + grown - leastX + 1;
        sizeY = (int) Math.floor(Math.max(light.y1(), light.y2())) + grown - leastY + 1;
        sizeZ = (int) Math.floor(Math.max(light.z1(), light.z2())) + grown - leastZ + 1;
    }

    /** Whether it was last fitted to a far light, all outside its cone dark. */
    boolean holdsConeAlone() {
        return farCone > 0;
    }

    /** Sets the box over a far light's cone, at most 113 blocks a side ({@link DrawnLight#farthest}). */
    private void boxCone() {
        leastX = (int) Math.floor(ends[0] - coneAlong(-facing[0]) - FAR_ROOM);
        leastY = (int) Math.floor(ends[1] - coneAlong(-facing[1]) - FAR_ROOM);
        leastZ = (int) Math.floor(ends[2] - coneAlong(-facing[2]) - FAR_ROOM);
        sizeX = (int) Math.floor(ends[0] + coneAlong(facing[0]) + FAR_ROOM) - leastX + 1;
        sizeY = (int) Math.floor(ends[1] + coneAlong(facing[1]) + FAR_ROOM) - leastY + 1;
        sizeZ = (int) Math.floor(ends[2] + coneAlong(facing[2]) + FAR_ROOM) - leastZ + 1;
    }

    /** How far the far cone reaches along an axis, in blocks, by the cosine between its aim and that axis. */
    private double coneAlong(double cosine) {
        double off = Math.acos(Math.min(Math.max(cosine, -1), 1)) - farCone;
        return reach * Math.max(Math.cos(Math.max(off, 0)), 0);
    }

    /** Whether the light's cone lies within the one the volume was fitted to, any light's that is not far. */
    private boolean holdsCone(DrawnLight light) {
        double cosine = light.facingX() * facing[0] + light.facingY() * facing[1] + light.facingZ() * facing[2];
        return farCone == 0 || light.coneOuter() + Math.acos(Math.min(cosine, 1)) <= farCone;
    }

    /** Whether a far light's cell is kept dark: outside its cone, or outermost in the box. */
    private boolean keptDark(int x, int y, int z) {
        return x == 0 || y == 0 || z == 0 || x == sizeX - 1 || y == sizeY - 1 || z == sizeZ - 1
            || outsideCone(x, y, z, farCos, farSin);
    }

    /**
     * Whether the light still has the reach it was last fitted to, and its ends and each part of its facing lie within
     * {@code tolerance} of what they were; a facing so near moves where a facing light shines from by half as much;
     * and no cell its cone reaches lacks its eight rays ({@link #fineCone}) or, for a far light, its share.
     */
    boolean fits(DrawnLight light, double tolerance) {
        return light.reach() == reach && fineCone(light) <= cone && holdsCone(light)
            && Math.abs(light.facingX() - facing[0]) <= tolerance
            && Math.abs(light.facingY() - facing[1]) <= tolerance && Math.abs(light.facingZ() - facing[2]) <= tolerance
            && Math.abs(light.x1() - ends[0]) <= tolerance
            && Math.abs(light.y1() - ends[1]) <= tolerance && Math.abs(light.z1() - ends[2]) <= tolerance
            && Math.abs(light.x2() - ends[3]) <= tolerance && Math.abs(light.y2() - ends[4]) <= tolerance
            && Math.abs(light.z2() - ends[5]) <= tolerance;
    }

    /**
     * Whether it serves a light that went on or turned while it was worked out, in place of {@code shown}, or of none
     * for null: worked out from no farther off where the light shines from now. No distance or angle bars it, else a
     * light going on by more in the time the work takes would show its old volume until it stops. The reach must match,
     * as cells past the old one count as clear, whatever hides them.
     */
    boolean servesLate(DrawnLight light, VisibilityVolume shown) {
        return light.reach() == reach
            && (shown == null || shown.reach != reach || apartSquared(light) <= shown.apartSquared(light));
    }

    /**
     * Whether where the light shines from now is seen from where this shone, as its finished shares say: so shown, it
     * brings light through no wall into the room of a light that went on out of sight. A light shining from a block
     * stopping light, as a lamp, is seen by any cell beside that block.
     */
    boolean sees(DrawnLight light) {
        double offX = light.facingX() * FACING_LIFT - leastX;
        double offY = light.facingY() * FACING_LIFT - leastY;
        double offZ = light.facingZ() * FACING_LIFT - leastZ;
        return seesPlace(light.x1() + offX, light.y1() + offY, light.z1() + offZ)
            && seesPlace(light.x2() + offX, light.y2() + offY, light.z2() + offZ);
    }

    /** Whether light shining from a place, in blocks from the box's corner, is seen from where this shone. */
    private boolean seesPlace(double x, double y, double z) {
        int cellX = (int) Math.floor(x);
        int cellY = (int) Math.floor(y);
        int cellZ = (int) Math.floor(z);
        int cell = cellAt(cellX, cellY, cellZ);
        int source = cell < 0 ? -1 : sourceAt(cellX, cellY, cellZ, x, y, z);
        if (source < 0 || source != cell || (flags[cell] & (SOLID | GLASS)) == 0) {
            return lit(source);
        }
        return lit(cell) || lit(cellAt(cellX - 1, cellY, cellZ)) || lit(cellAt(cellX + 1, cellY, cellZ))
            || lit(cellAt(cellX, cellY - 1, cellZ)) || lit(cellAt(cellX, cellY + 1, cellZ))
            || lit(cellAt(cellX, cellY, cellZ - 1)) || lit(cellAt(cellX, cellY, cellZ + 1));
    }

    /** Whether any light reaches a cell, -1 for one outside the box. */
    private boolean lit(int cell) {
        return cell >= 0 && (shares[cell] & FULL) > 0;
    }

    /** The squares of how far the ends it was worked out to shine from lie from those the light shines from, summed. */
    private double apartSquared(DrawnLight light) {
        double liftX = (light.facingX() - facing[0]) * FACING_LIFT;
        double liftY = (light.facingY() - facing[1]) * FACING_LIFT;
        double liftZ = (light.facingZ() - facing[2]) * FACING_LIFT;
        return squared(light.x1() - ends[0] + liftX, light.y1() - ends[1] + liftY, light.z1() - ends[2] + liftZ)
            + squared(light.x2() - ends[3] + liftX, light.y2() - ends[4] + liftY, light.z2() - ends[5] + liftZ);
    }

    private static double squared(double x, double y, double z) {
        return x * x + y * y + z * z;
    }

    /**
     * The half-angle of the cone a light's volume takes eight rays a cell within, in radians, as the beam it shows in
     * the air would show a cell's one ray as stairs; 0 for a light without a beam and for a far one, whose cells are
     * too many. A step at a time, so that a cone opening from frame to frame is not worked out anew in each.
     */
    private static double fineCone(DrawnLight light) {
        return beams && light.haze() > 0 && !far(light) ? Math.ceil(light.coneOuter() / CONE_STEP) * CONE_STEP : 0;
    }

    /** Whether a cell lies more than {@link #CONE_MARGIN} outside a cone round the light's aim, by its half-angle's. */
    private boolean outsideCone(int x, int y, int z, double cosine, double sine) {
        double awayX = leastX + x + 0.5 - ends[0];
        double awayY = leastY + y + 0.5 - ends[1];
        double awayZ = leastZ + z + 0.5 - ends[2];
        double ahead = awayX * facing[0] + awayY * facing[1] + awayZ * facing[2];
        double aside = Math.sqrt(Math.max(awayX * awayX + awayY * awayY + awayZ * awayZ - ahead * ahead, 0));
        return aside * cosine - ahead * sine > CONE_MARGIN;
    }

    /** Whether the grid has changed anywhere since the volume was last found as it is, so that it may be stale. */
    boolean mayBeStale(Occupancy grid) {
        return grid.changes() != gridMark;
    }

    /**
     * Whether a block of the box has changed in the grid since the work began, asked of a volume worked out. The box is
     * read only once a section it touches has changed, and a grid found as it was there counts from now, so a section
     * read again, or a change outside the box, costs no volume and is not looked at again.
     */
    boolean stale(Occupancy grid) {
        if (grid.changes() == gridMark) {
            return false;
        }
        if (sectionsChanged(grid) && blocksChanged(grid)) {
            return true;
        }
        gridMark = grid.changes();
        return false;
    }

    /** Counts the volume as found as it is by a grid that had counted {@code changes}. */
    void foundAt(long changes) {
        gridMark = changes;
    }

    /** Whether a section the box touches has changed in the grid since the work began. */
    boolean sectionsChanged(Occupancy grid) {
        int shift = SectionSlots.SECTION_SHIFT;
        boolean stale = false;
        for (int sectionY = leastY >> shift; sectionY <= leastY + sizeY - 1 >> shift && !stale; sectionY++) {
            for (int sectionZ = leastZ >> shift; sectionZ <= leastZ + sizeZ - 1 >> shift && !stale; sectionZ++) {
                stale = staleRow(grid, sectionY, sectionZ, shift);
            }
        }
        return stale;
    }

    /**
     * Whether any cell's block stops light, tints it or has a shape in the grid, or a copy of it, otherwise than the
     * work read it.
     */
    boolean blocksChanged(OccupancyView grid) {
        for (int row = 0; row < sizeY * sizeZ; row++) {
            if (rowChanged(grid, row / sizeY, row % sizeY)) {
                return true;
            }
        }
        return false;
    }

    private boolean rowChanged(OccupancyView grid, int z, int y) {
        int cell = (z * sizeY + y) * sizeX;
        int worldY = leastY + y;
        int worldZ = leastZ + z;
        int bits = 0;
        int[] tints = null;
        byte[] shapes = null;
        int rowStart = Integer.MIN_VALUE;
        for (int x = 0; x < sizeX; x++, cell++) {
            int worldX = leastX + x;
            if ((worldX & -ROW) != rowStart) {
                rowStart = worldX & -ROW;
                bits = grid.stopsLightRow(worldX, worldY, worldZ);
                tints = grid.tintsOf(worldX, worldY, worldZ);
                shapes = grid.shapesOf(worldX, worldY, worldZ);
            }
            if ((bits >> (worldX & ROW - 1) & SOLID) != (flags[cell] & SOLID)
                || tintIn(tints, worldX, worldY, worldZ) != tintOf(cell)
                || shapeIn(shapes, worldX, worldY, worldZ) != shapeOf(cell)) {
                return true;
            }
        }
        return false;
    }

    /** A block's shape's name in its section's shapes, which may be null for none. */
    private static int shapeIn(byte[] shapes, int x, int y, int z) {
        return shapes == null ? BlockShapes.NONE : shapes[SectionSlots.inSection(x, y, z)] & 0xFF;
    }

    /** The name of a cell's block's shape as the work read it. */
    private int shapeOf(int cell) {
        return (flags[cell] & SHAPED) != 0 ? cellShapes[cell] & 0xFF : BlockShapes.NONE;
    }

    /** A block's tint in its section's tints, which may be null for none. */
    private static int tintIn(int[] tints, int x, int y, int z) {
        return tints == null ? GlassTints.NONE : tints[SectionSlots.inSection(x, y, z)];
    }

    /** The tint of a cell's block as the work read it. */
    private int tintOf(int cell) {
        return (flags[cell] & GLASS) != 0 ? blockTints[cell] : GlassTints.NONE;
    }

    private boolean staleRow(Occupancy grid, int sectionY, int sectionZ, int shift) {
        for (int sectionX = leastX >> shift; sectionX <= leastX + sizeX - 1 >> shift; sectionX++) {
            if (grid.changedSince(sectionX, sectionY, sectionZ, gridMark)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Begins the work for the light it was last fitted to: reads which of the box's blocks stop light from the grid as
     * it holds them now, or its copy, and finds the cells the light shines from.
     */
    void begin(OccupancyView grid, boolean hasFacing) {
        int cells = sizeX * sizeY * sizeZ;
        if (flags.length < cells) {
            flags = new byte[cells];
            shares = new byte[cells];
        }
        mayTint = grid.anyTints(leastX, leastY, leastZ, leastX + sizeX - 1, leastY + sizeY - 1, leastZ + sizeZ - 1);
        mayShape = grid.anyShapes(leastX, leastY, leastZ, leastX + sizeX - 1, leastY + sizeY - 1, leastZ + sizeZ - 1);
        named = grid.shapes();
        gridMark = grid.changes();
        lifted = hasFacing;
        double lift = hasFacing ? FACING_LIFT : 0;
        fromX = ends[0] + facing[0] * lift - leastX;
        fromY = ends[1] + facing[1] * lift - leastY;
        fromZ = ends[2] + facing[2] * lift - leastZ;
        alongX = ends[3] - ends[0];
        alongY = ends[4] - ends[1];
        alongZ = ends[5] - ends[2];
        lengthSquared = alongX * alongX + alongY * alongY + alongZ * alongZ;
        double beyond = reach + LIFT_MARGIN + lift;
        beyondSquared = beyond * beyond;
        anyInWay = false;
        colored = false;
        shaped = false;
        wrapping = false;
        readBlocks(grid);
        if (!colored) {
            blockTints = NO_TINTS;
            seenTints = NO_TINTS;
        }
        if (!shaped) {
            cellShapes = NO_SHAPES;
        }
        if (wrapping && rows * sizeY * WRAPPING_LAYERS > VisibilityAtlas.MOST_EDGE) {
            wrapping = false;
        }
        raysTested = boxTest && !(withinInWay(fromX, fromY, fromZ)
            && withinInWay(fromX + alongX, fromY + alongY, fromZ + alongZ));
        anySource = false;
        findSources();
        next = 0;
        written = 0;
    }

    /**
     * Marches cells until every one is done or {@code deadline} has passed by {@code clock}, in nanoseconds; true once
     * every cell is done and the texels are written.
     */
    boolean advance(long deadline, LongSupplier clock) {
        return advance(() -> clock.getAsLong() >= deadline);
    }

    /**
     * Marches cells until every one is done or {@code stop} says to, asked every few hundred cells; true once every
     * cell is done and the texels are written.
     */
    boolean advance(BooleanSupplier stop) {
        int cells = sizeX * sizeY * sizeZ;
        while (next < cells) {
            int end = Math.min(cells, next + CELLS_BETWEEN_CHECKS);
            for (; next < end; next++) {
                workOut(next);
            }
            if (next < cells && stop.getAsBoolean()) {
                return false;
            }
        }
        if (!writeTexels(stop)) {
            return false;
        }
        findClearBox();
        next = -1;
        return true;
    }

    /**
     * Works out one cell's share: all of it where the light shines from, none where the block stops or tints light, and
     * otherwise by its rays, from the middle of the open part of a block stopping light only in part, a cell beyond the
     * reach marked so and left dark; in a colored box, with what each channel keeps through glass on the way.
     */
    private void workOut(int cell) {
        byte flag = flags[cell];
        if (colored) {
            seenTints[cell] = WHITE;
        }
        if ((flag & SOURCE) != 0) {
            shares[cell] = (byte) FULL;
            return;
        }
        if (!marched(flag)) {
            shares[cell] = 0;
            return;
        }
        int x = cell % sizeX;
        int y = cell / sizeX % sizeY;
        int z = cell / (sizeX * sizeY);
        if (farCone > 0 && keptDark(x, y, z)) {
            shares[cell] = 0;
            if (wraps(cell)) {
                Arrays.fill(sideShares, cell * BlockShapes.SIDES, (cell + 1) * BlockShapes.SIDES, (byte) 0);
            }
            return;
        }
        double[][] whole = cone > 0 && !outsideCone(x, y, z, Math.cos(cone), Math.sin(cone)) ? EIGHTHS : MIDDLE;
        double[][] points = (flag & SHAPED) != 0 ? named.openPoints(cellShapes[cell] & 0xFF) : whole;
        float total = 0;
        int within = 0;
        float red = 0;
        float green = 0;
        float blue = 0;
        int rays = 0;
        for (double[] open : points) {
            startX = x + open[0];
            startY = y + open[1];
            startZ = z + open[2];
            float share = share(x, y, z);
            total += Math.max(share, 0);
            within += share < 0 ? 0 : 1;
            red += seenRed;
            green += seenGreen;
            blue += seenBlue;
            rays += clearRays;
        }
        shares[cell] = (byte) Math.round(within == 0 ? 0 : total / within * FULL);
        flags[cell] |= within == 0 ? BEYOND : 0;
        if (colored && rays > 0) {
            seenTints[cell] = packed(red / rays, green / rays, blue / rays);
        }
        if (wraps(cell)) {
            workOutSides(cell, x, y, z);
        }
    }

    /** Works out a wrapping cell's share on each side, the mean over its open points on that side within the reach. */
    private void workOutSides(int cell, int x, int y, int z) {
        for (int side = 0; side < BlockShapes.SIDES; side++) {
            float total = 0;
            int within = 0;
            for (double[] open : named.sidePoints(cellShapes[cell] & 0xFF, side)) {
                startX = x + open[0];
                startY = y + open[1];
                startZ = z + open[2];
                float share = share(x, y, z);
                total += Math.max(share, 0);
                within += share < 0 ? 0 : 1;
            }
            sideShares[cell * BlockShapes.SIDES + side] = (byte) Math.round(within == 0 ? 0 : total / within * FULL);
        }
    }

    /** Whether a cell's block wraps its shape and the light does not shine from it, so its share is kept by side. */
    private boolean wraps(int cell) {
        return wrapping && (flags[cell] & (SHAPED | SOURCE)) == SHAPED && named.wraps(cellShapes[cell] & 0xFF);
    }

    /** A cell's third-layer texel: its share on each side, a byte each in {@link BlockShapes#SIDES}' order. */
    private int sidesTexel(int cell) {
        if (!wraps(cell)) {
            return ONE_SHARE;
        }
        int at = cell * BlockShapes.SIDES;
        return sideShares[at] & FULL | (sideShares[at + 1] & FULL) << 8 | (sideShares[at + 2] & FULL) << 16
            | (sideShares[at + 3] & FULL) << 24;
    }

    /**
     * Finds the clear box: grown from a cell the light shines from, a layer at a time on each side while every cell of
     * the next layer is clear ({@link #clearCell}), until no side can grow. A side that cannot grow never can, as its
     * layer only widens.
     */
    private void findClearBox() {
        int[] size = {sizeX, sizeY, sizeZ};
        int start = firstSource;
        clearLeast[0] = start % sizeX;
        clearLeast[1] = start / sizeX % sizeY;
        clearLeast[2] = start / (sizeX * sizeY);
        System.arraycopy(clearLeast, 0, clearMost, 0, 3);
        boolean[] blocked = new boolean[6];
        for (boolean grew = true; grew; ) {
            grew = false;
            for (int side = 0; side < blocked.length; side++) {
                grew |= !blocked[side] && grow(side, size, blocked);
            }
        }
        findSolidSides(size);
    }

    /**
     * Finds the clear box's {@link #solidSides}: each side whose next layer, across the box as grown into the solid
     * layers found before it, holds only blocks stopping light wholly or cells beyond the reach, and whose own outer
     * layer holds no block filled in part, so a place reading both reads open cells whole.
     */
    private void findSolidSides(int[] size) {
        solidSides = 0;
        int[] least = clearLeast.clone();
        int[] most = clearMost.clone();
        for (int side = 0; side < 6; side++) {
            int axis = side / 2;
            boolean far = side % 2 == 1;
            int outer = far ? most[axis] : least[axis];
            int layer = far ? outer + 1 : outer - 1;
            if (layer < 0 || layer >= size[axis] || !layerAll(axis, layer, least, most, this::solidOrBeyond)
                || !layerAll(axis, outer, least, most, cell -> (flags[cell] & SHAPED) == 0)) {
                continue;
            }
            solidSides |= 1 << side;
            if (far) {
                most[axis] = layer;
            } else {
                least[axis] = layer;
            }
        }
    }

    /** Whether a cell's block stops light wholly, neither tinting nor shaped nor shining, or it lies past the reach. */
    private boolean solidOrBeyond(int cell) {
        return flags[cell] == SOLID || (flags[cell] & BEYOND) != 0;
    }

    /** Grows the clear box by a layer on one side, numbered twice its axis, plus 1 for its far end; whether it did. */
    private boolean grow(int side, int[] size, boolean[] blocked) {
        int axis = side / 2;
        boolean far = side % 2 == 1;
        int layer = far ? clearMost[axis] + 1 : clearLeast[axis] - 1;
        if (layer < 0 || layer >= size[axis] || !layerClear(axis, layer)) {
            blocked[side] = true;
            return false;
        }
        if (far) {
            clearMost[axis] = layer;
        } else {
            clearLeast[axis] = layer;
        }
        return true;
    }

    /** Whether every cell of a layer across the clear box, at {@code at} along {@code axis}, is clear. */
    private boolean layerClear(int axis, int at) {
        return layerAll(axis, at, clearLeast, clearMost, this::clearCell);
    }

    /** Whether every cell of a layer across a box, at {@code at} along {@code axis}, passes a test. */
    private boolean layerAll(int axis, int at, int[] boxLeast, int[] boxMost, IntPredicate test) {
        int[] least = boxLeast.clone();
        int[] most = boxMost.clone();
        least[axis] = at;
        most[axis] = at;
        int spanX = most[0] - least[0] + 1;
        int spanY = most[1] - least[1] + 1;
        int count = spanX * spanY * (most[2] - least[2] + 1);
        for (int k = 0; k < count; k++) {
            int cell = index(least[0] + k % spanX, least[1] + k / spanX % spanY, least[2] + k / (spanX * spanY));
            if (!test.test(cell)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether a cell is clear for the clear box: one the light shines from, one beyond its reach, where it adds
     * nothing, or one whose block lets light through and which sees all of the light untinted.
     */
    private boolean clearCell(int cell) {
        byte flag = flags[cell];
        return (flag & (SOURCE | BEYOND)) != 0
            || marched(flag) && (shares[cell] & FULL) == FULL && !tinted(cell) && sidesTexel(cell) == ONE_SHARE;
    }

    /** Whether the light reaches a cell tinted by glass on the way. */
    private boolean tinted(int cell) {
        return colored && seenTints[cell] != WHITE;
    }

    /** Marks the cells whose blocks stop or tint light, reading the grid a row of up to 16 blocks at a time. */
    private void readBlocks(OccupancyView grid) {
        for (int z = 0; z < sizeZ; z++) {
            for (int y = 0; y < sizeY; y++) {
                readRow(grid, z, y);
            }
        }
    }

    private void readRow(OccupancyView grid, int z, int y) {
        int cell = (z * sizeY + y) * sizeX;
        int worldY = leastY + y;
        int worldZ = leastZ + z;
        int bits = 0;
        int[] tints = null;
        byte[] shapes = null;
        int rowStart = Integer.MIN_VALUE;
        int first = -1;
        int last = -1;
        for (int x = 0; x < sizeX; x++, cell++) {
            int worldX = leastX + x;
            if ((worldX & -ROW) != rowStart) {
                rowStart = worldX & -ROW;
                bits = grid.stopsLightRow(worldX, worldY, worldZ);
                tints = mayTint ? grid.tintsOf(worldX, worldY, worldZ) : null;
                shapes = mayShape ? grid.shapesOf(worldX, worldY, worldZ) : null;
            }
            flags[cell] = (byte) (bits >> (worldX & ROW - 1) & SOLID);
            int tint = flags[cell] == 0 ? tintIn(tints, worldX, worldY, worldZ) : GlassTints.NONE;
            if (tint != GlassTints.NONE) {
                markGlass(cell, tint);
            }
            int shape = flags[cell] == 0 ? shapeIn(shapes, worldX, worldY, worldZ) : BlockShapes.NONE;
            if (shape != BlockShapes.NONE) {
                markShaped(cell, shape);
            }
            first = first < 0 && flags[cell] != 0 ? x : first;
            last = flags[cell] != 0 ? x : last;
        }
        if (first >= 0) {
            addInWay(first, last, y, z);
        }
    }

    /** Marks a cell's block as one that tints light by {@code tint}, which makes the box colored. */
    private void markGlass(int cell, int tint) {
        if (blockTints.length != cells()) {
            blockTints = new int[cells()];
            seenTints = new int[cells()];
        }
        flags[cell] = GLASS;
        blockTints[cell] = tint;
        colored = true;
    }

    /** Marks a cell's block as one stopping light only in part, by that shape, which makes the box shaped. */
    private void markShaped(int cell, int shape) {
        if (cellShapes.length != cells()) {
            cellShapes = new byte[cells()];
        }
        flags[cell] = SHAPED;
        cellShapes[cell] = (byte) shape;
        shaped = true;
        if (named.wraps(shape) && sideShares.length < cells() * BlockShapes.SIDES) {
            sideShares = new byte[cells() * BlockShapes.SIDES];
        }
        wrapping |= named.wraps(shape);
    }

    /** Grows the box round the cells in the way to hold a row's, from its first to its last along x. */
    private void addInWay(int firstX, int lastX, int y, int z) {
        if (!anyInWay) {
            anyInWay = true;
            inWayLeast[0] = firstX;
            inWayLeast[1] = y;
            inWayLeast[2] = z;
            inWayMost[0] = lastX;
            inWayMost[1] = y;
            inWayMost[2] = z;
            return;
        }
        inWayLeast[0] = Math.min(inWayLeast[0], firstX);
        inWayLeast[1] = Math.min(inWayLeast[1], y);
        inWayLeast[2] = Math.min(inWayLeast[2], z);
        inWayMost[0] = Math.max(inWayMost[0], lastX);
        inWayMost[1] = Math.max(inWayMost[1], y);
        inWayMost[2] = Math.max(inWayMost[2], z);
    }

    /** Finds the cells the light shines from, walking its lifted stretch block by block. */
    private void findSources() {
        int x = (int) Math.floor(fromX);
        int y = (int) Math.floor(fromY);
        int z = (int) Math.floor(fromZ);
        int lastX = (int) Math.floor(fromX + alongX);
        int lastY = (int) Math.floor(fromY + alongY);
        int lastZ = (int) Math.floor(fromZ + alongZ);
        int strideX = Integer.signum(lastX - x);
        int strideY = Integer.signum(lastY - y);
        int strideZ = Integer.signum(lastZ - z);
        double perX = 1 / Math.max(Math.abs(alongX), LEVEL);
        double perY = 1 / Math.max(Math.abs(alongY), LEVEL);
        double perZ = 1 / Math.max(Math.abs(alongZ), LEVEL);
        double edgeX = strideX == 0 ? Double.MAX_VALUE : (x + (strideX > 0 ? 1 : 0) - fromX) * strideX * perX;
        double edgeY = strideY == 0 ? Double.MAX_VALUE : (y + (strideY > 0 ? 1 : 0) - fromY) * strideY * perY;
        double edgeZ = strideZ == 0 ? Double.MAX_VALUE : (z + (strideZ > 0 ? 1 : 0) - fromZ) * strideZ * perZ;
        double entered = 0;
        int most = Math.abs(lastX - x) + Math.abs(lastY - y) + Math.abs(lastZ - z);
        for (int step = 0; step <= most; step++) {
            double left = Math.min(Math.min(Math.min(edgeX, edgeY), edgeZ), 1);
            shineFrom(x, y, z, (entered + left) / 2);
            entered = left;
            if (edgeX <= edgeY && edgeX <= edgeZ) {
                x += strideX;
                edgeX += perX;
            } else if (edgeY <= edgeZ) {
                y += strideY;
                edgeY += perY;
            } else {
                z += strideZ;
                edgeZ += perZ;
            }
        }
    }

    /**
     * Has the light shine from a cell its stretch passes through, or from the one it shines from instead
     * ({@link #sourceAt}), {@code t} the way along the stretch to the middle of the part within it.
     */
    private void shineFrom(int x, int y, int z, double t) {
        int cellX = clamp(x, sizeX);
        int cellY = clamp(y, sizeY);
        int cellZ = clamp(z, sizeZ);
        addSource(sourceAt(cellX, cellY, cellZ, fromX + alongX * t, fromY + alongY * t, fromZ + alongZ * t));
    }

    /**
     * The cell a light at a place in a cell, in blocks from the box's corner, shines from: that cell if its block
     * neither stops nor tints light, else the cell beyond the nearest face if the place lies within
     * {@link #LAMP_DEPTH} of it and that cell's block does neither, else the block itself, as a lamp, or glass whose
     * light is its own. In a block stopping light only in part, the place is first taken out of the shape where it lies
     * within it ({@link #escapeShape}), and the light shines from the cell it then lies in.
     */
    private int sourceAt(int cellX, int cellY, int cellZ, double x, double y, double z) {
        int cell = index(cellX, cellY, cellZ);
        if ((flags[cell] & SHAPED) != 0 && escapeShape(cellX, cellY, cellZ, x, y, z)) {
            return cellOf(escapeX, escapeY, escapeZ);
        }
        if ((flags[cell] & (SOLID | GLASS)) == 0) {
            return cell;
        }
        int beyond = beyondNearFace(cellX, cellY, cellZ, x, y, z);
        return beyond >= 0 ? beyond : cell;
    }

    /**
     * The cell beyond the nearest face of a cell that a place in it, in blocks from the box's corner, lies within
     * {@link #LAMP_DEPTH} of and whose cell neither stops nor tints light, noting the face ({@link #face}); else -1.
     * A stretch ending on a face between two blocks of glass so shines from the open side, as it does along its length.
     */
    private int beyondNearFace(int cellX, int cellY, int cellZ, double x, double y, double z) {
        int found = -1;
        double nearest = LAMP_DEPTH;
        for (int axis = 0; axis < 3; axis++) {
            double in = axis == 0 ? x - cellX : axis == 1 ? y - cellY : z - cellZ;
            double toFace = Math.min(in, 1 - in);
            int step = in < 0.5 ? -1 : 1;
            int beyond = toFace < nearest ? cellAt(cellX + (axis == 0 ? step : 0), cellY + (axis == 1 ? step : 0),
                cellZ + (axis == 2 ? step : 0)) : -1;
            if (beyond >= 0 && (flags[beyond] & (SOLID | GLASS)) == 0) {
                nearest = toFace;
                found = beyond;
                face = axis * 2 + (step > 0 ? 1 : 0);
            }
        }
        return found;
    }

    /**
     * Takes a place, in blocks from the box's corner, lying within the shape of the block stopping light only in part
     * at that cell just past the nearest face of its box that leads out of the shape into open air ({@link #escapeX}),
     * in that cell or the one beyond, which must not stop or tint light; false where the place lies outside the shape,
     * or no face leads out.
     */
    private boolean escapeShape(int cellX, int cellY, int cellZ, double x, double y, double z) {
        byte[] shape = named.boxes(cellShapes[index(cellX, cellY, cellZ)] & 0xFF);
        double[] in = {x - cellX, y - cellY, z - cellZ};
        int box = boxHolding(shape, in);
        double nearest = Double.MAX_VALUE;
        for (int side = 0; box >= 0 && side < 6; side++) {
            double edge = shape[box + side / 2 + (side % 2) * 3] / SIXTEENTHS;
            double apart = Math.abs(edge - in[side / 2]);
            if (apart < nearest && leadsOut(shape, cellX, cellY, cellZ, in, side, edge)) {
                nearest = apart;
            }
        }
        return nearest < Double.MAX_VALUE;
    }

    /** The first box of a shape holding a place, in blocks from its block's corner, as its first byte; else -1. */
    private static int boxHolding(byte[] shape, double[] in) {
        for (int box = 0; box < shape.length; box += BlockShapes.BOX_BYTES) {
            if (BlockShapes.inBox(shape, box, in[0], in[1], in[2])) {
                return box;
            }
        }
        return -1;
    }

    /**
     * Whether stepping a place, in blocks from its cell's corner, just past a box's face, numbered twice its axis plus
     * 1 for its far side, at {@code edge} along that axis, leaves the shape for open air; where it does, the place
     * stepped to is noted ({@link #escapeX}).
     */
    private boolean leadsOut(byte[] shape, int cellX, int cellY, int cellZ, double[] in, int side, double edge) {
        double[] past = in.clone();
        past[side / 2] = edge + (side % 2 == 1 ? AIM_PAST : -AIM_PAST);
        int beyond = cellAt(cellX + (int) Math.floor(past[0]), cellY + (int) Math.floor(past[1]),
            cellZ + (int) Math.floor(past[2]));
        boolean out = beyond >= 0 && (flags[beyond] & (SOLID | GLASS)) == 0
            && !BlockShapes.inside(shape, past[0], past[1], past[2]);
        if (out) {
            escapeX = cellX + past[0];
            escapeY = cellY + past[1];
            escapeZ = cellZ + past[2];
        }
        return out;
    }

    /** The cell holding a place in blocks from the box's corner, clamped to the box. */
    private int cellOf(double x, double y, double z) {
        return index(clamp((int) Math.floor(x), sizeX), clamp((int) Math.floor(y), sizeY),
            clamp((int) Math.floor(z), sizeZ));
    }

    /**
     * Aims a ray at a point of the light's lifted stretch ({@link #aimX}): the point itself, or, where the block it
     * lies in has the light shine from the cell beyond its nearest face ({@link #shineFrom}), just past that face, so
     * a slanted ray reaches the light without crossing the block; within a shape, the place it was taken out to.
     */
    private void aimAt(double x, double y, double z) {
        aimX = x;
        aimY = y;
        aimZ = z;
        int cellX = clamp((int) Math.floor(x), sizeX);
        int cellY = clamp((int) Math.floor(y), sizeY);
        int cellZ = clamp((int) Math.floor(z), sizeZ);
        byte flag = flags[index(cellX, cellY, cellZ)];
        if ((flag & SHAPED) != 0 && escapeShape(cellX, cellY, cellZ, x, y, z)) {
            aimX = escapeX;
            aimY = escapeY;
            aimZ = escapeZ;
            return;
        }
        if ((flag & SOURCE) != 0 || (flag & (SOLID | GLASS)) == 0) {
            return;
        }
        int beyond = beyondNearFace(cellX, cellY, cellZ, x, y, z);
        if (beyond >= 0 && (flags[beyond] & SOURCE) != 0) {
            aimPast(cellX, cellY, cellZ, face);
        }
    }

    /**
     * The face of a lamp's block, numbered as {@link #face} and not among those tried (a bit a face), that the start of
     * the rays ({@link #startX}) lies furthest beyond among those whose cell beside lets light through; -1 for none.
     */
    private int openFaceTowards(int cellX, int cellY, int cellZ, int tried) {
        int found = -1;
        double furthest = 0.5;
        for (int axis = 0; axis < 3; axis++) {
            double off = (axis == 0 ? startX - cellX : axis == 1 ? startY - cellY : startZ - cellZ) - 0.5;
            int step = off > 0 ? 1 : -1;
            int side = axis * 2 + (step > 0 ? 1 : 0);
            int beside = Math.abs(off) > furthest && (tried & 1 << side) == 0 ? cellAt(cellX + (axis == 0 ? step : 0),
                cellY + (axis == 1 ? step : 0), cellZ + (axis == 2 ? step : 0)) : -1;
            if (beside >= 0 && (flags[beside] & SOLID) == 0) {
                furthest = Math.abs(off);
                found = side;
            }
        }
        return found;
    }

    /** Moves the aim just past a face of a cell, numbered as {@link #face}, into the cell beyond. */
    private void aimPast(int cellX, int cellY, int cellZ, int side) {
        double past = side % 2 == 1 ? 1 + AIM_PAST : -AIM_PAST;
        if (side < 2) {
            aimX = cellX + past;
        } else if (side < 4) {
            aimY = cellY + past;
        } else {
            aimZ = cellZ + past;
        }
    }

    private void addSource(int cell) {
        if ((flags[cell] & SOURCE) == 0 && !anySource) {
            firstSource = cell;
            anySource = true;
        }
        flags[cell] |= SOURCE;
    }

    /**
     * The share of the light seen from where a cell's rays start ({@link #startX}): its ray to the light's nearest
     * point clear or not, and for a segment hidden there, the share of three rays that are clear; -1 for a cell beyond
     * the light's reach. The clear rays and what they keep through glass are counted ({@link #clearRays}).
     */
    private float share(int x, int y, int z) {
        clearRays = 0;
        seenRed = 0;
        seenGreen = 0;
        seenBlue = 0;
        double middleX = startX;
        double middleY = startY;
        double middleZ = startZ;
        double t = 0;
        if (lengthSquared > 0) {
            t = ((middleX - fromX) * alongX + (middleY - fromY) * alongY + (middleZ - fromZ) * alongZ) / lengthSquared;
            t = Math.min(Math.max(t, 0), 1);
        }
        double nearX = fromX + alongX * t;
        double nearY = fromY + alongY * t;
        double nearZ = fromZ + alongZ * t;
        double apartSquared = (middleX - nearX) * (middleX - nearX) + (middleY - nearY) * (middleY - nearY)
            + (middleZ - nearZ) * (middleZ - nearZ);
        if (apartSquared > beyondSquared) {
            return -1F;
        }
        if (clear(x, y, z, nearX, nearY, nearZ)) {
            countClear();
            return 1F;
        }
        if (lengthSquared <= 0) {
            return 0F;
        }
        double length = Math.sqrt(lengthSquared);
        double spread = Math.sqrt(apartSquared);
        for (int side = -1; side <= 1; side += 2) {
            double aside = Math.min(Math.max(t * length + side * spread, 0), length) / length;
            if (clear(x, y, z, fromX + alongX * aside, fromY + alongY * aside, fromZ + alongZ * aside)) {
                countClear();
            }
        }
        return clearRays / 3F;
    }

    /** Counts the ray just marched as clear, with what it kept of each channel. */
    private void countClear() {
        clearRays++;
        seenRed += rayRed;
        seenGreen += rayGreen;
        seenBlue += rayBlue;
    }

    /**
     * Whether a ray from where a cell's rays start ({@link #startX}) to a point of the light is clear, aimed at it
     * ({@link #aimAt}). A lamp shines from its open faces, so a point in a lamp's own block is seen if a ray reaches
     * just past any of them the start lies beyond, the one it lies furthest beyond first, or reaches the point itself.
     */
    private boolean clear(int x, int y, int z, double pointX, double pointY, double pointZ) {
        aimAt(pointX, pointY, pointZ);
        int lampX = clamp((int) Math.floor(pointX), sizeX);
        int lampY = clamp((int) Math.floor(pointY), sizeY);
        int lampZ = clamp((int) Math.floor(pointZ), sizeZ);
        if ((flags[index(lampX, lampY, lampZ)] & (SOURCE | SOLID)) != (SOURCE | SOLID)) {
            return marches(x, y, z);
        }
        int tried = 0;
        int side = openFaceTowards(lampX, lampY, lampZ, tried);
        while (side >= 0) {
            aimPast(lampX, lampY, lampZ, side);
            if (marches(x, y, z)) {
                return true;
            }
            aimAt(pointX, pointY, pointZ);
            tried |= 1 << side;
            side = openFaceTowards(lampX, lampY, lampZ, tried);
        }
        return marches(x, y, z);
    }

    /**
     * Whether the ray from where a cell's rays start to where it aims ({@link #aimX}) is clear: marched block by block,
     * it reaches a cell the light shines from, or where it aims, before any block that stops light or the shape of one
     * that stops it in part, keeping of each channel what the glass it crosses lets through ({@link #rayRed}), once for
     * each run of glass of one tint, as the game draws no face between two blocks of the same glass. The cell it starts
     * from stops it only by its shape. A ray missing the box round the cells in the way meets none, so it is clear and
     * untinted unmarched.
     */
    private boolean marches(int x, int y, int z) {
        rayRed = 1F;
        rayGreen = 1F;
        rayBlue = 1F;
        double toX = aimX;
        double toY = aimY;
        double toZ = aimZ;
        wayX = toX - startX;
        wayY = toY - startY;
        wayZ = toZ - startZ;
        if (raysTested && !meetsInWay(startX, startY, startZ, wayX, wayY, wayZ)) {
            return true;
        }
        int lastX = clamp((int) Math.floor(toX), sizeX);
        int lastY = clamp((int) Math.floor(toY), sizeY);
        int lastZ = clamp((int) Math.floor(toZ), sizeZ);
        int signX = Integer.signum(lastX - x);
        int signY = Integer.signum(lastY - y);
        int signZ = Integer.signum(lastZ - z);
        double perX = 1 / Math.max(Math.abs(wayX), LEVEL);
        double perY = 1 / Math.max(Math.abs(wayY), LEVEL);
        double perZ = 1 / Math.max(Math.abs(wayZ), LEVEL);
        double edgeX = (signX > 0 ? x + 1 - startX : startX - x) * perX;
        double edgeY = (signY > 0 ? y + 1 - startY : startY - y) * perY;
        double edgeZ = (signZ > 0 ? z + 1 - startZ : startZ - z) * perZ;
        int leftX = Math.abs(lastX - x);
        int leftY = Math.abs(lastY - y);
        int leftZ = Math.abs(lastZ - z);
        int cell = index(x, y, z);
        marchX = x;
        marchY = y;
        marchZ = z;
        if (shaped && crossesShape(cell, 0, exit(edgeX, leftX, edgeY, leftY, edgeZ, leftZ))) {
            return false;
        }
        int lastTint = GlassTints.NONE;
        while (leftX + leftY + leftZ > 0) {
            double crossed;
            if (leftX > 0 && (edgeX <= edgeY || leftY == 0) && (edgeX <= edgeZ || leftZ == 0)) {
                cell += signX;
                marchX += signX;
                crossed = edgeX;
                edgeX += perX;
                leftX--;
            } else if (leftY > 0 && (edgeY <= edgeZ || leftZ == 0)) {
                cell += signY * sizeX;
                marchY += signY;
                crossed = edgeY;
                edgeY += perY;
                leftY--;
            } else {
                cell += signZ * sizeX * sizeY;
                marchZ += signZ;
                crossed = edgeZ;
                edgeZ += perZ;
                leftZ--;
            }
            if (shaped && crossesShape(cell, crossed, exit(edgeX, leftX, edgeY, leftY, edgeZ, leftZ))) {
                return false;
            }
            byte flag = flags[cell];
            if ((flag & SOURCE) != 0) {
                return true;
            }
            if ((flag & SOLID) != 0) {
                return false;
            }
            int tint = (flag & GLASS) != 0 ? blockTints[cell] : GlassTints.NONE;
            if (tint != lastTint && tint != GlassTints.NONE) {
                passGlass(tint);
            }
            lastTint = tint;
        }
        return true;
    }

    /** Where the ray marched leaves its cell, a share of the ray: the nearest edge still to cross, or its end. */
    private static double exit(double edgeX, int leftX, double edgeY, int leftY, double edgeZ, int leftZ) {
        double exit = leftX > 0 ? Math.min(1, edgeX) : 1;
        exit = leftY > 0 ? Math.min(exit, edgeY) : exit;
        return leftZ > 0 ? Math.min(exit, edgeZ) : exit;
    }

    /**
     * Whether the ray marched ({@link #startX}, {@link #wayX}) crosses the shape of the block stopping light only in
     * part at the cell marched to ({@link #marchX}), if it holds one, between {@code from} and {@code to}, shares of
     * the ray.
     */
    private boolean crossesShape(int cell, double from, double to) {
        if ((flags[cell] & SHAPED) == 0) {
            return false;
        }
        byte[] shape = named.boxes(cellShapes[cell] & 0xFF);
        for (int box = 0; box < shape.length; box += BlockShapes.BOX_BYTES) {
            if (crossesBox(shape, box, from, to)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the ray marched crosses one box of a shape at the cell marched to, between from and to. */
    private boolean crossesBox(byte[] shape, int box, double from, double to) {
        within = from;
        until = to;
        return clip(startX - marchX, wayX, shape[box] / SIXTEENTHS, shape[box + 3] / SIXTEENTHS)
            && clip(startY - marchY, wayY, shape[box + 1] / SIXTEENTHS, shape[box + 4] / SIXTEENTHS)
            && clip(startZ - marchZ, wayZ, shape[box + 2] / SIXTEENTHS, shape[box + 5] / SIXTEENTHS)
            && until - within > GRAZE;
    }

    /**
     * Cuts the part of the ray found so far ({@link #within}) down to where it lies between {@code low} and
     * {@code high} along one axis, from {@code start} along {@code way}; whether any of it is left.
     */
    private boolean clip(double start, double way, double low, double high) {
        if (Math.abs(way) < LEVEL) {
            return start > low && start < high;
        }
        double toLow = (low - start) / way;
        double toHigh = (high - start) / way;
        within = Math.max(within, Math.min(toLow, toHigh));
        until = Math.min(until, Math.max(toLow, toHigh));
        return within < until;
    }

    /** Takes what a block of glass lets through of each channel, by its tint, off the ray being marched. */
    private void passGlass(int tint) {
        rayRed *= (tint >> 16 & FULL) / (float) FULL;
        rayGreen *= (tint >> 8 & FULL) / (float) FULL;
        rayBlue *= (tint & FULL) / (float) FULL;
    }

    /** A color as 0xRRGGBB, each channel from 0 to 1. */
    private static int packed(float red, float green, float blue) {
        return Math.round(red * FULL) << 16 | Math.round(green * FULL) << 8 | Math.round(blue * FULL);
    }

    /** Whether a place, in blocks from the box's corner, lies within the box round the cells in the way. */
    private boolean withinInWay(double x, double y, double z) {
        return anyInWay && x >= inWayLeast[0] && x <= inWayMost[0] + 1 && y >= inWayLeast[1]
            && y <= inWayMost[1] + 1 && z >= inWayLeast[2] && z <= inWayMost[2] + 1;
    }

    /**
     * Whether a ray from a place, along a way to its end, passes through the box round the cells in the way, grown by
     * {@link #IN_WAY_MARGIN}: the slabs of its three axes cut down to the part of the ray within all three.
     */
    private boolean meetsInWay(double startX, double startY, double startZ, double wayX, double wayY, double wayZ) {
        within = 0;
        until = 1;
        return anyInWay && withinSlab(startX, wayX, inWayLeast[0], inWayMost[0])
            && withinSlab(startY, wayY, inWayLeast[1], inWayMost[1])
            && withinSlab(startZ, wayZ, inWayLeast[2], inWayMost[2]);
    }

    /**
     * Cuts the part of the ray found so far down to where it lies between the box's faces on one axis, from its least
     * cell to its most; whether any of it is left.
     */
    private boolean withinSlab(double start, double way, int least, int most) {
        double low = least - IN_WAY_MARGIN;
        double high = most + 1 + IN_WAY_MARGIN;
        if (Math.abs(way) < LEVEL) {
            return start >= low && start <= high;
        }
        double toLow = (low - start) / way;
        double toHigh = (high - start) / way;
        within = Math.max(within, Math.min(toLow, toHigh));
        until = Math.min(until, Math.max(toLow, toHigh));
        return within <= until;
    }

    /**
     * Writes the shares worked out into the texels, slice by slice in rows, until {@code stop} says to; true once all
     * are written.
     */
    private boolean writeTexels(BooleanSupplier stop) {
        int meetings = shaped ? cells() : 0;
        int steps = meetings + sizeY * sizeZ;
        if (written == 0) {
            startTexels();
        }
        while (written < steps) {
            int end = Math.min(steps, written + (written < meetings ? CELLS_BETWEEN_CHECKS
                : Math.max(1, CELLS_BETWEEN_CHECKS / sizeX)));
            for (; written < end; written++) {
                writeStep(written, meetings);
            }
            if (written < steps && stop.getAsBoolean()) {
                return false;
            }
        }
        return true;
    }

    /** Readies the buffer the texels are written into, and in a partial box the cells' meetings. */
    private void startTexels() {
        int bytes = width() * height() * TEXEL_BYTES;
        if (texels == null || texels.capacity() < bytes) {
            texels = ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN);
        }
        texels.clear().limit(bytes);
        if (shaped && meetsUp.length < cells()) {
            meetsUp = new byte[cells()];
        }
        if (wrapping) {
            markWrappingNear();
        }
    }

    /** Does one step of writing the texels: a cell's meetings, the first {@code meetings} steps, then a row. */
    private void writeStep(int step, int meetings) {
        if (step < meetings) {
            meetsUp[step] = (byte) meetings(step);
            return;
        }
        int row = step - meetings;
        int z = row / sizeY;
        int y = row % sizeY;
        int rowBytes = width() * TEXEL_BYTES;
        int sliceStart = z / columns * sizeY * rowBytes + z % columns * sizeX * TEXEL_BYTES;
        writeRow(z, y, sliceStart + y * rowBytes, shaped ? rows * sizeY * rowBytes : 0);
    }

    /**
     * A cell's texel in a colored box: the share of each channel that reaches it, then how open it is, each channel
     * times that.
     */
    private int coloredTexel(int cell) {
        int open = openness(cell);
        int share = times(sidesTexel(cell) == ONE_SHARE ? shares[cell] & FULL : FULL, open);
        int seen = seenTints[cell];
        return times(share, seen >> 16) | times(share, seen >> 8) << 8 | times(share, seen) << 16 | open << 24;
    }

    /** How much of a cell lets light through, a byte: none for one letting no light in, a part-filled block's share. */
    private int openness(int cell) {
        if (closed(flags[cell])) {
            return 0;
        }
        return (flags[cell] & SHAPED) != 0 ? named.openShare(cellShapes[cell] & 0xFF) : FULL;
    }

    /** A share times a channel's byte, as a byte. */
    private static int times(int share, int channel) {
        return (share * (channel & FULL) + FULL / 2) / FULL;
    }

    /**
     * Writes a row of a slice's texels from {@code start}, and in a partial box its cells' neighbors they reach
     * {@code layer} bytes on.
     */
    private void writeRow(int z, int y, int start, int layer) {
        int cell = (z * sizeY + y) * sizeX;
        int above = z + 1 < sizeZ ? sizeX * sizeY : 0;
        for (int x = 0; x < sizeX; x++, cell++) {
            int at = start + x * TEXEL_BYTES;
            texels.putInt(at, colored ? coloredTexel(cell) : layer(cell) | layer(cell + above) << 16);
            if (layer > 0) {
                texels.putInt(at + layer, pairMask(x, y, z));
            }
            if (wrapping) {
                texels.putInt(at + 2 * layer, sidesTexel(cell));
            }
        }
    }

    /** Whether a cell's open part meets its neighbor's a step up along each axis, a bit each ({@link #meetsUp}). */
    private int meetings(int cell) {
        int quarters = openQuarters(cell);
        int meets = 0;
        for (int axis = 0; axis < 3; axis++) {
            boolean inside = cell / stride(axis) % size(axis) + 1 < size(axis);
            int above = inside ? openQuarters(cell + stride(axis)) : 0;
            int faceUp = quarters >> (2 * axis + 1) * BlockShapes.QUARTERS;
            int faceDown = above >> 2 * axis * BlockShapes.QUARTERS;
            meets |= (faceUp & faceDown & (1 << BlockShapes.QUARTERS) - 1) != 0 ? 1 << axis : 0;
        }
        return meets;
    }

    /**
     * Which of a cell's 26 neighbors it reaches, a bit each in {@link #NEIGHBORS}' order: those it joins by a path
     * stepping from cell to cell along each axis at most once, each step through a face where both open parts meet;
     * those letting no light in or past the box's edge too, as the shader weighs them nothing; and, as the old blend
     * reads them, every one whose box with the cell holds no block filled in part, and every one from a cell letting no
     * light in, which a place lies in only by an awry normal.
     */
    private int pairMask(int x, int y, int z) {
        int own = index(x, y, z);
        int near = wrapping && wrappingNear[own] != 0 ? WRAPPING_NEAR | wrappingNear[own] - 1 << WRAPPING_SHIFT : 0;
        if (closed(flags[own]) || !shapeBetween(x - 1, y - 1, z - 1, AROUND)) {
            return ALL_NEIGHBORS | near;
        }
        int mask = near;
        for (int neighbor = 0; neighbor < NEIGHBORS.length; neighbor++) {
            mask |= reaches(x, y, z, neighbor) ? 1 << neighbor : 0;
        }
        return mask;
    }

    /** Whether a cell reaches a neighbor, numbered as in {@link #NEIGHBORS}, as {@link #pairMask} says. */
    private boolean reaches(int x, int y, int z, int neighbor) {
        int[] step = NEIGHBORS[neighbor];
        int nx = x + step[0];
        int ny = y + step[1];
        int nz = z + step[2];
        boolean outside = nx < 0 || ny < 0 || nz < 0 || nx >= sizeX || ny >= sizeY || nz >= sizeZ;
        if (outside || closed(flags[index(nx, ny, nz)]) || !shapeBetween(x, y, z, step)) {
            return true;
        }
        for (int[] path : PATHS[neighbor]) {
            if (follows(index(x, y, z), step, path)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the box from a cell to the one so many steps away along each axis holds a block filled in part, the box
     * held within this one.
     */
    private boolean shapeBetween(int x, int y, int z, int[] step) {
        int[] from = {Math.max(Math.min(x, x + step[0]), 0), Math.max(Math.min(y, y + step[1]), 0),
            Math.max(Math.min(z, z + step[2]), 0)};
        int[] to = {Math.min(Math.max(x, x + step[0]), sizeX - 1), Math.min(Math.max(y, y + step[1]), sizeY - 1),
            Math.min(Math.max(z, z + step[2]), sizeZ - 1)};
        boolean shaped = false;
        for (int cz = from[2]; cz <= to[2] && !shaped; cz++) {
            for (int cy = from[1]; cy <= to[1] && !shaped; cy++) {
                shaped = rowShaped(index(from[0], cy, cz), to[0] - from[0]);
            }
        }
        return shaped;
    }

    /** Whether a cell or any of the next {@code more} along x is filled in part. */
    private boolean rowShaped(int cell, int more) {
        for (int at = cell; at <= cell + more; at++) {
            if ((flags[at] & SHAPED) != 0) {
                return true;
            }
        }
        return false;
    }

    /** Whether a path from a cell, stepping along the axes in that order, passes every face between its cells. */
    private boolean follows(int from, int[] step, int[] path) {
        int cell = from;
        for (int axis : path) {
            int next = cell + step[axis] * stride(axis);
            if ((meetsUp[Math.min(cell, next)] >> axis & 1) == 0) {
                return false;
            }
            cell = next;
        }
        return true;
    }

    /** How far apart in the cells' order two cells a step apart along an axis are. */
    private int stride(int axis) {
        return axis == 0 ? 1 : axis == 1 ? sizeX : sizeX * sizeY;
    }

    /** The box's size in cells along an axis. */
    private int size(int axis) {
        return axis == 0 ? sizeX : axis == 1 ? sizeY : sizeZ;
    }

    /**
     * The quarters of a cell's faces its open part touches ({@link BlockShapes#openQuarters}): all of open air's, none
     * of a cell letting no light in.
     */
    private int openQuarters(int cell) {
        if (closed(flags[cell])) {
            return 0;
        }
        return (flags[cell] & SHAPED) != 0 ? named.openQuarters(cellShapes[cell] & 0xFF) : BlockShapes.ALL_QUARTERS;
    }

    /** A cell's 26 neighbors by their steps along x, y and z, x fastest, the cell itself left out. */
    private static int[][] neighbors() {
        int[][] steps = new int[26][];
        int at = 0;
        for (int number = 0; number < 27; number++) {
            int[] step = {number % 3 - 1, number / 3 % 3 - 1, number / 9 - 1};
            steps[at] = step;
            at += number == 13 ? 0 : 1;
        }
        return steps;
    }

    /** For each neighbor, every order of the axes it lies a step along, each once. */
    private static int[][][] paths() {
        int[][] orders = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
        int[][][] paths = new int[NEIGHBORS.length][][];
        for (int neighbor = 0; neighbor < NEIGHBORS.length; neighbor++) {
            int[] step = NEIGHBORS[neighbor];
            Set<List<Integer>> kept = new LinkedHashSet<>();
            for (int[] order : orders) {
                kept.add(Arrays.stream(order).filter(axis -> step[axis] != 0).boxed().toList());
            }
            paths[neighbor] = kept.stream().map(path -> path.stream().mapToInt(Integer::intValue).toArray())
                .toArray(int[][]::new);
        }
        return paths;
    }

    /** A cell's two bytes of a texel: its share times how open it is, then how open it is. */
    private int layer(int cell) {
        int open = openness(cell);
        return times(shares[cell] & FULL, open) | open << 8;
    }

    /**
     * Whether a cell counts as letting no light in, for the texels and the mask: its block stops or tints light and the
     * light does not shine from it.
     */
    private static boolean closed(byte flag) {
        return (flag & (SOLID | GLASS)) != 0 && (flag & SOURCE) == 0;
    }

    /** Whether a cell's share is worked out by its rays, before the work marks it: open air, or a part-filled block. */
    private static boolean marched(byte flag) {
        return flag == 0 || flag == SHAPED;
    }

    /**
     * Marks in a light's plane of {@code mask} the blocks where the volume, once worked out, may show a shadow, so
     * that a place in any other block reads all of the light without the texture: every block that lets light through
     * and sees less than all of it or sees it tinted, with the blocks round it, as the shader reads the eight cells
     * round a place, and the blocks that stop or tint light, where a place among nothing else sees none.
     * {@code scratch} is two arrays of at least its cells.
     */
    void markShadowed(ShadowMask mask, int plane, byte[][] scratch) {
        int cells = sizeX * sizeY * sizeZ;
        byte[] dimmed = scratch[0];
        byte[] spread = scratch[1];
        for (int cell = 0; cell < cells; cell++) {
            dimmed[cell] = (byte) (marched(flags[cell]) && ((shares[cell] & FULL) != FULL || tinted(cell)
                || sidesTexel(cell) != ONE_SHARE) ? 1 : 0);
        }
        spread(dimmed, spread, 1, sizeX);
        spread(spread, dimmed, sizeX, sizeY);
        spread(dimmed, spread, sizeX * sizeY, sizeZ);
        for (int cell = 0; cell < cells; cell++) {
            spread[cell] |= (byte) (closed(flags[cell]) ? 1 : 0);
        }
        for (int row = 0; row < sizeY * sizeZ; row++) {
            mask.mark(plane, leastX, leastY + row % sizeY, leastZ + row / sizeY, spread, row * sizeX, sizeX);
        }
    }

    /** How many cells the volume last fitted has. */
    int cells() {
        return sizeX * sizeY * sizeZ;
    }

    /**
     * Takes on another volume worked out, as if worked out here: its box and the light it was fitted to, each cell as
     * the work read and found it, its clear box and its texels; all but the mark of when its blocks were last found as
     * they are, which is set apart ({@link #foundAt}).
     */
    void copyFrom(VisibilityVolume from) {
        leastX = from.leastX;
        leastY = from.leastY;
        leastZ = from.leastZ;
        sizeX = from.sizeX;
        sizeY = from.sizeY;
        sizeZ = from.sizeZ;
        columns = from.columns;
        rows = from.rows;
        System.arraycopy(from.ends, 0, ends, 0, ends.length);
        System.arraycopy(from.facing, 0, facing, 0, facing.length);
        reach = from.reach;
        cone = from.cone;
        lifted = from.lifted;
        System.arraycopy(from.clearLeast, 0, clearLeast, 0, clearLeast.length);
        System.arraycopy(from.clearMost, 0, clearMost, 0, clearMost.length);
        solidSides = from.solidSides;
        colored = from.colored;
        shaped = from.shaped;
        wrapping = from.wrapping;
        named = from.named;
        int cells = cells();
        flags = copied(from.flags, flags, cells);
        shares = copied(from.shares, shares, cells);
        blockTints = from.colored ? copied(from.blockTints, blockTints, cells) : NO_TINTS;
        seenTints = from.colored ? copied(from.seenTints, seenTints, cells) : NO_TINTS;
        cellShapes = from.shaped ? copied(from.cellShapes, cellShapes, cells) : NO_SHAPES;
        if (from.wrapping) {
            sideShares = copied(from.sideShares, sideShares, cells * BlockShapes.SIDES);
        }
        int bytes = width() * height() * TEXEL_BYTES;
        if (texels == null || texels.capacity() < bytes) {
            texels = ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN);
        }
        texels.clear().put(from.texels.duplicate().position(0).limit(bytes)).flip();
        next = -1;
    }

    /** The first {@code length} of {@code from} in {@code into}, or in an array made anew where it is too short. */
    private static byte[] copied(byte[] from, byte[] into, int length) {
        byte[] room = into.length >= length ? into : new byte[length];
        System.arraycopy(from, 0, room, 0, length);
        return room;
    }

    private static int[] copied(int[] from, int[] into, int length) {
        int[] room = into.length >= length ? into : new int[length];
        System.arraycopy(from, 0, room, 0, length);
        return room;
    }

    /** Marks each cell with the wrapping cell that lies within a block of it, as {@link #wrappingNear} holds it. */
    private void markWrappingNear() {
        int cells = cells();
        if (wrappingNear.length < cells) {
            wrappingNear = new byte[cells];
        }
        Arrays.fill(wrappingNear, 0, cells, (byte) 0);
        for (int cell = 0; cell < cells; cell++) {
            if (wraps(cell)) {
                markAround(cell);
            }
        }
    }

    /** Marks each cell within a block of a wrapping cell with it, or with {@link #WRAPPING_MANY} if marked already. */
    private void markAround(int wrapped) {
        int x = wrapped % sizeX;
        int y = wrapped / sizeX % sizeY;
        int z = wrapped / (sizeX * sizeY);
        for (int step = 0; step < AROUND_CELLS; step++) {
            int nx = x - (step % 3 - 1);
            int ny = y - (step / 3 % 3 - 1);
            int nz = z - (step / 9 - 1);
            if (nx >= 0 && ny >= 0 && nz >= 0 && nx < sizeX && ny < sizeY && nz < sizeZ) {
                int cell = index(nx, ny, nz);
                wrappingNear[cell] = (byte) (wrappingNear[cell] == 0 ? step + 1 : WRAPPING_MANY + 1);
            }
        }
    }

    /** Spreads each mark to the cells either side of it along one axis, its cells {@code stride} apart. */
    private void spread(byte[] from, byte[] to, int stride, int length) {
        int cells = sizeX * sizeY * sizeZ;
        for (int cell = 0; cell < cells; cell++) {
            int along = cell / stride % length;
            int before = along > 0 ? from[cell - stride] : 0;
            int after = along < length - 1 ? from[cell + stride] : 0;
            to[cell] = (byte) (from[cell] | before | after);
        }
    }

    /** The share worked out for a block, by its world coordinates, once the work is done. */
    float shareAt(int x, int y, int z) {
        return (shares[index(x - leastX, y - leastY, z - leastZ)] & FULL) / (float) FULL;
    }

    /** A wrapping block's share on one side ({@link BlockShapes#SIDES}), by its world coordinates, once worked out. */
    float sideShareAt(int x, int y, int z, int side) {
        return (sideShares[index(x - leastX, y - leastY, z - leastZ) * BlockShapes.SIDES + side] & FULL) / (float) FULL;
    }

    /** Whether a block, by its world coordinates, keeps a share for each side, as the work read it. */
    boolean wrapsAt(int x, int y, int z) {
        return wraps(index(x - leastX, y - leastY, z - leastZ));
    }

    /** Whether a block, by its world coordinates, stops light as the work read it. */
    boolean solidAt(int x, int y, int z) {
        return (flags[index(x - leastX, y - leastY, z - leastZ)] & SOLID) != 0;
    }

    /** What each channel of the light keeps through glass on the way to a block, 0xRRGGBB, once the work is done. */
    int tintSeenAt(int x, int y, int z) {
        return colored ? seenTints[index(x - leastX, y - leastY, z - leastZ)] : WHITE;
    }

    /** The cell at those coordinates in the box, or -1 outside it. */
    private int cellAt(int x, int y, int z) {
        if (x < 0 || y < 0 || z < 0 || x >= sizeX || y >= sizeY || z >= sizeZ) {
            return -1;
        }
        return index(x, y, z);
    }

    private int index(int x, int y, int z) {
        return (z * sizeY + y) * sizeX + x;
    }

    private static int clamp(int at, int size) {
        return Math.min(Math.max(at, 0), size - 1);
    }
}
