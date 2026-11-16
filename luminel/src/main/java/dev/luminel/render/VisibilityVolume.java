package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.LongSupplier;

/**
 * How much of one light reaches each block round it past the blocks that stop light, for its shadows: a box of cells,
 * one a block, over the light's reach, each holding the share of the light seen from the cell's middle, which the light
 * shader samples just off each lit surface, filtered between cells, instead of marching a ray from every pixel to the
 * light each frame.
 *
 * <p>Each cell's share is found by marching a ray from its middle to the light's nearest point, block by block
 * (Amanatides and Woo): none at the first block that stops light, all of it at the first of the light's own cells. A
 * segment hidden at its nearest point tries two more rays, to the points of its stretch as far either way along it as
 * the cell is from it, and keeps the share of the three that are clear, for a soft edge behind posts. Spreading the
 * share outward from the light instead, each cell from its neighbours nearer the light, cost about as much at a reach
 * of 8 but blurred a pillar's shadow away within a few blocks, or, taking the nearest neighbour alone, let the rays
 * drift past it.
 *
 * <p>The light shines from the cells its stretch passes through, lifted half a block before a facing light's facing, as
 * the shader lights a surface turned the light's way from there ({@code LUMINEL_FACING_LIFT}). Its own block never
 * hides it: a light inside a solid block, as in a lamp, shines from that block to all round it; but one within a
 * quarter of a block of a solid block's face shines from the cell beyond that face instead, so that the end of a strip
 * run into the corner of a room does not pass its light through the wall to the next room.
 *
 * <p>The work goes cell by cell and can stop at any cell and go on in a later frame ({@link #advance}), so a light of
 * long reach is worked out over several frames rather than holding one up. Cells whose blocks stop light, and cells
 * beyond the reach, which the shader never reads for any light the light adds, are left dark without a ray; a ray that
 * misses the box round every cell whose block stops light is clear without being marched, as most are round a ship's
 * hull lying in a corner of the box. A light whose stretch lies wholly within that box, as one between a floor and a
 * wall does, has every ray end inside it, so its rays are all marched without the test.
 *
 * <p>Once done, the cells become RGBA8 texels, the box's slices along z laid out in rows within a rectangle of a
 * texture, each texel holding two neighbouring slices, its own and the next, so that one filtered read gives the shader
 * the eight cells round a place: red the cell's share where it lets light through and 0 where it stops it, green 1
 * where it lets light through and 0 where it stops it, and blue and alpha the same for the cell above it in z (the
 * last slice's own again). Filtered between cells, red over green is the share at a place counting only the cells
 * that let light through, so a wall beside a lit floor does not darken it and the dark side of a wall takes nothing
 * from the wall's own cells. A lamp's own block counts as letting its light through.
 */
final class VisibilityVolume {
    /**
     * How far before a facing light's stretch it shines from, in blocks: as far as the shader's LUMINEL_FACING_LIFT
     * lifts it for a surface turned the light's way.
     */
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
     * How far beyond a light's reach, in blocks, cells still have their share worked out: the shader samples half a
     * block off a lit surface within the reach, between the cells round that place, whose middles lie at most another
     * 0.87 blocks off; cells further out are never read for any light it adds, and are left dark.
     */
    private static final double LIFT_MARGIN = 1.5;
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
    /** A row of the grid along x, in blocks, as {@link Occupancy#stopsLightRow} gives it. */
    private static final int ROW = OcclusionGrid.SECTION_BLOCKS;
    /**
     * How far the box round the cells whose blocks stop light is grown each way for the box test, in cells: more than
     * a march's rounding, so that a ray the march would take through a corner of a solid cell never counts as missing.
     */
    private static final double SOLIDS_MARGIN = 1e-3;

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
    /** The light it was last fitted to: its ends, facing and reach then. */
    final double[] ends = new double[6];
    final double[] facing = new double[3];
    float reach;
    /** The grid's count of changes when the work began, to tell whether a block in its box has changed since. */
    long gridMark;
    /**
     * The clear box once worked out: the cells, from its least to its most on each axis and counted from the box's
     * least corner, of a box round the light whose every cell sees all of it or lies beyond its reach, so that the
     * shader need not read the texture for a place whose cells round it all lie within.
     */
    final int[] clearLeast = new int[3];
    final int[] clearMost = new int[3];
    /** The texels once worked out, its rectangle's rows one after another, or null before. */
    ByteBuffer texels;

    /** Each cell's flags and share, the light's lifted stretch in blocks from the box's corner, and the next cell. */
    private byte[] flags = new byte[0];
    private byte[] shares = new byte[0];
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
     * The box round every cell whose block stops light, its least and most cell on each axis, and whether there is
     * any such cell: a ray missing it is clear.
     */
    private final int[] solidsLeast = new int[3];
    private final int[] solidsMost = new int[3];
    private boolean anySolid;
    /** The part of a ray within the box round the solid cells, from 0 at its start to 1 at its end, as found. */
    private double within;
    private double until;
    /**
     * Whether a ray missing the box round the solid cells is taken as clear without being marched: always, but for the
     * tests, which compare the shares worked out without it.
     */
    boolean boxTest = true;
    /** Whether this light's rays are put to the box test: not when its stretch lies wholly within the box. */
    private boolean raysTested;

    /** The rectangle's width and height in texels. */
    int width() {
        return columns * sizeX;
    }

    int height() {
        return rows * sizeY;
    }

    /** Whether work has begun and not yet finished. */
    boolean working() {
        return next >= 0;
    }

    /** Gives up the work under way, as for a light now in another ship's frame; the texels kept stay as they are. */
    void stop() {
        next = -1;
    }

    /**
     * Notes the light it is for and sets the box: the blocks within its reach of its stretch, a whole number of blocks
     * round the blocks its ends are in; false when it is too large to work out, which leaves the light without
     * shadows.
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
        int grown = (int) Math.ceil(light.reach());
        leastX = (int) Math.floor(Math.min(light.x1(), light.x2())) - grown;
        leastY = (int) Math.floor(Math.min(light.y1(), light.y2())) - grown;
        leastZ = (int) Math.floor(Math.min(light.z1(), light.z2())) - grown;
        sizeX = (int) Math.floor(Math.max(light.x1(), light.x2())) + grown - leastX + 1;
        sizeY = (int) Math.floor(Math.max(light.y1(), light.y2())) + grown - leastY + 1;
        sizeZ = (int) Math.floor(Math.max(light.z1(), light.z2())) + grown - leastZ + 1;
        columns = (int) Math.ceil(Math.sqrt(sizeZ));
        rows = (sizeZ + columns - 1) / columns;
        next = -1;
        return sizeX <= MOST_ACROSS && sizeY <= MOST_ACROSS && sizeZ <= MOST_ACROSS
            && (long) sizeX * sizeY * sizeZ <= MOST_CELLS;
    }

    /**
     * Whether the light still has the reach, and its ends lie within {@code tolerance} blocks and each of its facing's
     * parts within as much, as when it was last fitted: a facing so near moves the place a facing light shines from,
     * {@link #FACING_LIFT} before it, by no more than half as much, as a light in the world turns in a turning ship's
     * frame.
     */
    boolean fits(DrawnLight light, double tolerance) {
        return light.reach() == reach && Math.abs(light.facingX() - facing[0]) <= tolerance
            && Math.abs(light.facingY() - facing[1]) <= tolerance && Math.abs(light.facingZ() - facing[2]) <= tolerance
            && Math.abs(light.x1() - ends[0]) <= tolerance
            && Math.abs(light.y1() - ends[1]) <= tolerance && Math.abs(light.z1() - ends[2]) <= tolerance
            && Math.abs(light.x2() - ends[3]) <= tolerance && Math.abs(light.y2() - ends[4]) <= tolerance
            && Math.abs(light.z2() - ends[5]) <= tolerance;
    }

    /** Whether the grid has changed anywhere since the volume was last found as it is, so that it may be stale. */
    boolean mayBeStale(Occupancy grid) {
        return grid.changes() != gridMark;
    }

    /**
     * Whether a block of the box stops light in the grid now that did not when the work began, or the other way
     * round; asked of a volume worked out, not one being worked on. The box is read again only when a section it
     * touches has changed since, and a box whose blocks are found as they were counts from now: a section read again as
     * the camera comes back to it, or changed outside the box, leaves the volume as good as it was.
     */
    boolean stale(Occupancy grid) {
        if (grid.changes() == gridMark || !anySectionChanged(grid)) {
            return false;
        }
        if (blocksChanged(grid)) {
            return true;
        }
        gridMark = grid.changes();
        return false;
    }

    /** Whether a section the box touches has changed in the grid since the work began. */
    private boolean anySectionChanged(Occupancy grid) {
        int shift = Integer.numberOfTrailingZeros(OcclusionGrid.SECTION_BLOCKS);
        for (int sectionY = leastY >> shift; sectionY <= leastY + sizeY - 1 >> shift; sectionY++) {
            for (int sectionZ = leastZ >> shift; sectionZ <= leastZ + sizeZ - 1 >> shift; sectionZ++) {
                if (staleRow(grid, sectionY, sectionZ, shift)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether any cell's block stops light in the grid otherwise than the cell's flag says. */
    private boolean blocksChanged(Occupancy grid) {
        for (int row = 0; row < sizeY * sizeZ; row++) {
            if (rowChanged(grid, row / sizeY, row % sizeY)) {
                return true;
            }
        }
        return false;
    }

    private boolean rowChanged(Occupancy grid, int z, int y) {
        int cell = (z * sizeY + y) * sizeX;
        int bits = 0;
        int rowStart = Integer.MIN_VALUE;
        for (int x = 0; x < sizeX; x++, cell++) {
            int worldX = leastX + x;
            if ((worldX & -ROW) != rowStart) {
                rowStart = worldX & -ROW;
                bits = grid.stopsLightRow(worldX, leastY + y, leastZ + z);
            }
            if ((bits >> (worldX & ROW - 1) & SOLID) != (flags[cell] & SOLID)) {
                return true;
            }
        }
        return false;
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
     * it holds them now and finds the cells the light shines from.
     */
    void begin(Occupancy grid, boolean hasFacing) {
        int cells = sizeX * sizeY * sizeZ;
        if (flags.length < cells) {
            flags = new byte[cells];
            shares = new byte[cells];
        }
        gridMark = grid.changes();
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
        anySolid = false;
        readBlocks(grid);
        raysTested = boxTest && !(withinSolids(fromX, fromY, fromZ)
            && withinSolids(fromX + alongX, fromY + alongY, fromZ + alongZ));
        anySource = false;
        findSources();
        next = 0;
    }

    /**
     * Marches cells until every one is done or {@code deadline} has passed by {@code clock}, in nanoseconds; true once
     * every cell is done and the texels are written.
     */
    boolean advance(long deadline, LongSupplier clock) {
        int cells = sizeX * sizeY * sizeZ;
        while (next < cells) {
            int stop = Math.min(cells, next + CELLS_BETWEEN_CHECKS);
            for (; next < stop; next++) {
                workOut(next);
            }
            if (next < cells && clock.getAsLong() >= deadline) {
                return false;
            }
        }
        writeTexels();
        findClearBox();
        next = -1;
        return true;
    }

    /**
     * Works out one cell's share: all of it where the light shines from, none where the block stops light, and
     * otherwise by its rays, a cell beyond the reach marked so and left dark.
     */
    private void workOut(int cell) {
        byte flag = flags[cell];
        if ((flag & SOURCE) != 0) {
            shares[cell] = (byte) FULL;
            return;
        }
        if (flag != 0) {
            shares[cell] = 0;
            return;
        }
        float share = share(cell % sizeX, cell / sizeX % sizeY, cell / (sizeX * sizeY));
        shares[cell] = (byte) Math.round(Math.max(share, 0) * FULL);
        flags[cell] |= share < 0 ? BEYOND : 0;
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
        int[] least = clearLeast.clone();
        int[] most = clearMost.clone();
        least[axis] = at;
        most[axis] = at;
        int spanX = most[0] - least[0] + 1;
        int spanY = most[1] - least[1] + 1;
        int count = spanX * spanY * (most[2] - least[2] + 1);
        for (int k = 0; k < count; k++) {
            int cell = index(least[0] + k % spanX, least[1] + k / spanX % spanY, least[2] + k / (spanX * spanY));
            if (!clearCell(cell)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether a cell is clear for the clear box: one the light shines from, one beyond its reach, where it adds
     * nothing, or one whose block lets light through and which sees all of the light.
     */
    private boolean clearCell(int cell) {
        byte flag = flags[cell];
        return (flag & (SOURCE | BEYOND)) != 0 || flag == 0 && (shares[cell] & FULL) == FULL;
    }

    /** Marks the cells whose blocks stop light, reading the grid a row of up to 16 blocks at a time. */
    private void readBlocks(Occupancy grid) {
        for (int z = 0; z < sizeZ; z++) {
            for (int y = 0; y < sizeY; y++) {
                readRow(grid, z, y);
            }
        }
    }

    private void readRow(Occupancy grid, int z, int y) {
        int cell = (z * sizeY + y) * sizeX;
        int worldY = leastY + y;
        int worldZ = leastZ + z;
        int bits = 0;
        int rowStart = Integer.MIN_VALUE;
        int first = -1;
        int last = -1;
        for (int x = 0; x < sizeX; x++, cell++) {
            int worldX = leastX + x;
            if ((worldX & -ROW) != rowStart) {
                rowStart = worldX & -ROW;
                bits = grid.stopsLightRow(worldX, worldY, worldZ);
            }
            flags[cell] = (byte) (bits >> (worldX & ROW - 1) & SOLID);
            first = first < 0 && flags[cell] != 0 ? x : first;
            last = flags[cell] != 0 ? x : last;
        }
        if (first >= 0) {
            addSolids(first, last, y, z);
        }
    }

    /** Grows the box round the solid cells to hold a row's, from its first to its last along x. */
    private void addSolids(int firstX, int lastX, int y, int z) {
        if (!anySolid) {
            anySolid = true;
            solidsLeast[0] = firstX;
            solidsLeast[1] = y;
            solidsLeast[2] = z;
            solidsMost[0] = lastX;
            solidsMost[1] = y;
            solidsMost[2] = z;
            return;
        }
        solidsLeast[0] = Math.min(solidsLeast[0], firstX);
        solidsLeast[1] = Math.min(solidsLeast[1], y);
        solidsLeast[2] = Math.min(solidsLeast[2], z);
        solidsMost[0] = Math.max(solidsMost[0], lastX);
        solidsMost[1] = Math.max(solidsMost[1], y);
        solidsMost[2] = Math.max(solidsMost[2], z);
    }

    /**
     * Finds the cells the light shines from, walking its lifted stretch block by block: each it passes that lets
     * light through, and for each it passes inside a solid block the cell beyond the nearest face when the stretch
     * lies within a quarter block of it there and that cell lets light through, or else the solid block itself, as a
     * lamp.
     */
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
     * Has the light shine from a cell its stretch passes through, {@code t} the way along the stretch, from 0 to 1, of
     * the middle of the part within it, or from the cell its own block's rules give instead.
     */
    private void shineFrom(int x, int y, int z, double t) {
        int cellX = clamp(x, sizeX);
        int cellY = clamp(y, sizeY);
        int cellZ = clamp(z, sizeZ);
        int cell = index(cellX, cellY, cellZ);
        if ((flags[cell] & SOLID) == 0) {
            addSource(cell);
            return;
        }
        double inX = fromX + alongX * t - cellX;
        double inY = fromY + alongY * t - cellY;
        double inZ = fromZ + alongZ * t - cellZ;
        double toFaceX = Math.min(inX, 1 - inX);
        double toFaceY = Math.min(inY, 1 - inY);
        double toFaceZ = Math.min(inZ, 1 - inZ);
        double nearest = Math.min(Math.min(toFaceX, toFaceY), toFaceZ);
        int beyond = -1;
        if (nearest < LAMP_DEPTH) {
            if (toFaceX == nearest) {
                beyond = cellAt(cellX + (inX < 0.5 ? -1 : 1), cellY, cellZ);
            } else if (toFaceY == nearest) {
                beyond = cellAt(cellX, cellY + (inY < 0.5 ? -1 : 1), cellZ);
            } else {
                beyond = cellAt(cellX, cellY, cellZ + (inZ < 0.5 ? -1 : 1));
            }
        }
        addSource(beyond >= 0 && (flags[beyond] & SOLID) == 0 ? beyond : cell);
    }

    private void addSource(int cell) {
        if ((flags[cell] & SOURCE) == 0 && !anySource) {
            firstSource = cell;
            anySource = true;
        }
        flags[cell] |= SOURCE;
    }

    /**
     * The share of the light seen from a cell's middle: its ray to the light's nearest point clear or not, and for a
     * segment hidden there, the share of three rays that are clear; -1 for a cell beyond the light's reach.
     */
    private float share(int x, int y, int z) {
        double middleX = x + 0.5;
        double middleY = y + 0.5;
        double middleZ = z + 0.5;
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
            return 1F;
        }
        if (lengthSquared <= 0) {
            return 0F;
        }
        double length = Math.sqrt(lengthSquared);
        double spread = Math.sqrt(apartSquared);
        int seen = 0;
        for (int side = -1; side <= 1; side += 2) {
            double aside = Math.min(Math.max(t * length + side * spread, 0), length) / length;
            seen += clear(x, y, z, fromX + alongX * aside, fromY + alongY * aside, fromZ + alongZ * aside) ? 1 : 0;
        }
        return seen / 3F;
    }

    /**
     * Whether the ray from a cell's middle to a place is clear: marched block by block, it reaches a cell the light
     * shines from before any block that stops light. The cell it starts from never counts. A ray missing the box round
     * the solid cells meets none, so it is clear unmarched.
     */
    private boolean clear(int x, int y, int z, double toX, double toY, double toZ) {
        double wayX = toX - (x + 0.5);
        double wayY = toY - (y + 0.5);
        double wayZ = toZ - (z + 0.5);
        if (raysTested && !meetsSolids(x + 0.5, y + 0.5, z + 0.5, wayX, wayY, wayZ)) {
            return true;
        }
        int lastX = clamp((int) Math.floor(toX), sizeX);
        int lastY = clamp((int) Math.floor(toY), sizeY);
        int lastZ = clamp((int) Math.floor(toZ), sizeZ);
        int stepX = Integer.signum(lastX - x);
        int stepY = Integer.signum(lastY - y) * sizeX;
        int stepZ = Integer.signum(lastZ - z) * sizeX * sizeY;
        double perX = 1 / Math.max(Math.abs(wayX), LEVEL);
        double perY = 1 / Math.max(Math.abs(wayY), LEVEL);
        double perZ = 1 / Math.max(Math.abs(wayZ), LEVEL);
        double edgeX = 0.5 * perX;
        double edgeY = 0.5 * perY;
        double edgeZ = 0.5 * perZ;
        int leftX = Math.abs(lastX - x);
        int leftY = Math.abs(lastY - y);
        int leftZ = Math.abs(lastZ - z);
        int cell = index(x, y, z);
        while (leftX + leftY + leftZ > 0) {
            if (leftX > 0 && (edgeX <= edgeY || leftY == 0) && (edgeX <= edgeZ || leftZ == 0)) {
                cell += stepX;
                edgeX += perX;
                leftX--;
            } else if (leftY > 0 && (edgeY <= edgeZ || leftZ == 0)) {
                cell += stepY;
                edgeY += perY;
                leftY--;
            } else {
                cell += stepZ;
                edgeZ += perZ;
                leftZ--;
            }
            byte flag = flags[cell];
            if ((flag & SOURCE) != 0) {
                return true;
            }
            if ((flag & SOLID) != 0) {
                return false;
            }
        }
        return true;
    }

    /** Whether a place, in blocks from the box's corner, lies within the box round the solid cells. */
    private boolean withinSolids(double x, double y, double z) {
        return anySolid && x >= solidsLeast[0] && x <= solidsMost[0] + 1 && y >= solidsLeast[1]
            && y <= solidsMost[1] + 1 && z >= solidsLeast[2] && z <= solidsMost[2] + 1;
    }

    /**
     * Whether a ray from a place, along a way to its end, passes through the box round the solid cells, grown by
     * {@link #SOLIDS_MARGIN}: the slabs of its three axes cut down to the part of the ray within all three.
     */
    private boolean meetsSolids(double startX, double startY, double startZ, double wayX, double wayY, double wayZ) {
        within = 0;
        until = 1;
        return anySolid && withinSlab(startX, wayX, solidsLeast[0], solidsMost[0])
            && withinSlab(startY, wayY, solidsLeast[1], solidsMost[1])
            && withinSlab(startZ, wayZ, solidsLeast[2], solidsMost[2]);
    }

    /**
     * Cuts the part of the ray found so far down to where it lies between the box's faces on one axis, from its least
     * cell to its most; whether any of it is left.
     */
    private boolean withinSlab(double start, double way, int least, int most) {
        double low = least - SOLIDS_MARGIN;
        double high = most + 1 + SOLIDS_MARGIN;
        if (Math.abs(way) < LEVEL) {
            return start >= low && start <= high;
        }
        double toLow = (low - start) / way;
        double toHigh = (high - start) / way;
        within = Math.max(within, Math.min(toLow, toHigh));
        until = Math.min(until, Math.max(toLow, toHigh));
        return within <= until;
    }

    /** Writes the shares worked out into the texels, slice by slice in rows. */
    private void writeTexels() {
        int bytes = width() * height() * TEXEL_BYTES;
        if (texels == null || texels.capacity() < bytes) {
            texels = ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN);
        }
        texels.clear().limit(bytes);
        int rowBytes = width() * TEXEL_BYTES;
        for (int z = 0; z < sizeZ; z++) {
            int sliceStart = z / columns * sizeY * rowBytes + z % columns * sizeX * TEXEL_BYTES;
            for (int y = 0; y < sizeY; y++) {
                writeRow(z, y, sliceStart + y * rowBytes);
            }
        }
    }

    private void writeRow(int z, int y, int start) {
        int cell = (z * sizeY + y) * sizeX;
        int above = z + 1 < sizeZ ? sizeX * sizeY : 0;
        for (int x = 0; x < sizeX; x++, cell++) {
            texels.putInt(start + x * TEXEL_BYTES, layer(cell) | layer(cell + above) << 16);
        }
    }

    /** A cell's two bytes of a texel: its share where it lets light through, then whether it does. */
    private int layer(int cell) {
        return (flags[cell] & SOLID) != 0 && (flags[cell] & SOURCE) == 0 ? 0 : shares[cell] & FULL | FULL << 8;
    }

    /** The share worked out for a block, by its world coordinates, once the work is done. */
    float shareAt(int x, int y, int z) {
        return (shares[index(x - leastX, y - leastY, z - leastZ)] & FULL) / (float) FULL;
    }

    /** Whether a block, by its world coordinates, stops light as the work read it. */
    boolean solidAt(int x, int y, int z) {
        return (flags[index(x - leastX, y - leastY, z - leastZ)] & SOLID) != 0;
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
