package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.LongSupplier;

/**
 * How much of one light reaches each block round it past the blocks that stop light, for its shadows: a box of cells,
 * one a block, over the light's reach, each holding the share of the light seen from its middle, which the light shader
 * reads just off each lit surface instead of marching a ray from every pixel each frame.
 *
 * <p>A cell's share comes from a ray marched block by block (Amanatides and Woo) from its middle to the light's nearest
 * point: none at the first block that stops light, all at the first of the light's own cells; a segment hidden there
 * tries two more points along it, for a soft edge behind posts. The light's own block never hides it, so a light set in
 * a lamp shines all round. The work can stop at any cell and go on in a later frame ({@link #advance}).
 *
 * <p>Each RGBA8 texel holds two neighbouring slices along z, so one filtered read gives the shader the eight cells
 * round a place: red a cell's share where it lets light through and 0 where it stops it, green 1 where it lets light
 * through, and blue and alpha the same for the cell above (the last slice's own again). Red over green is then the
 * share among the cells that let light through; a lamp's own block counts as letting its light through.
 *
 * <p>A box holding a block that tints light ({@link GlassTints}) is {@link #coloured}: each ray keeps what each channel
 * of the light keeps through the glass it crosses, and each texel holds one cell, its share of each channel and then
 * 1 where it lets light in. No light gets into a block of glass there, so a place beside a pane reads the cells on its
 * own side of it.
 *
 * <p>A block with faces that stop light whole ({@link BlockFaces}), a slab, stairs or a closed door, stops a ray only
 * as it crosses such a face, and counts as stopping light in the texels, so no place reads its cell across them.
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
    /** Cell flag: some of the cell's block's faces stop light whole ({@link BlockFaces}). */
    private static final byte SHAPED = 16;
    /** The faces of a cell's block toward the least end of each axis, and toward the most. */
    private static final int LEAST_FACES = 0b010101;
    private static final int MOST_FACES = 0b101010;
    /** A colour letting every channel through whole, 0xRRGGBB. */
    private static final int WHITE = 0xFFFFFF;
    /** The tints of a box holding no glass. */
    private static final int[] NO_TINTS = new int[0];
    /** The faces of a box holding no block with faces that stop light whole. */
    private static final byte[] NO_FACES = new byte[0];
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
    /** The light it was last fitted to: its ends, facing and reach then. */
    final double[] ends = new double[6];
    final double[] facing = new double[3];
    float reach;
    /** The grid's count of changes when the work began, to tell whether a block in its box has changed since. */
    long gridMark;
    /**
     * The clear box once worked out, its least and most cell from the box's least corner: round the light, every cell
     * seeing all of it or lying beyond its reach, so the shader reads nothing for a place within.
     */
    final int[] clearLeast = new int[3];
    final int[] clearMost = new int[3];
    /** The texels once worked out, its rectangle's rows one after another, or null before. */
    ByteBuffer texels;
    /** Whether the box holds a block that tints light, so the texels hold a colour a cell. */
    boolean coloured;

    /** Each cell's flags and share, the light's lifted stretch in blocks from the box's corner, and the next cell. */
    private byte[] flags = new byte[0];
    private byte[] shares = new byte[0];
    /**
     * In a coloured box, each cell's block's tint ({@link GlassTints}), and what each channel of the light keeps
     * through glass on the way to each cell, 0xRRGGBB, the mean over its clear rays.
     */
    private int[] blockTints = NO_TINTS;
    private int[] seenTints = NO_TINTS;
    /** In a box holding blocks with faces that stop light whole, each cell's block's ({@link BlockFaces}). */
    private byte[] cellFaces = NO_FACES;
    /** Whether the box holds a block with faces that stop light whole, which rays must look for. */
    private boolean shaped;
    /** Where the ray marched last aimed, in blocks from the box's corner ({@link #aimAt}). */
    private double aimX;
    private double aimY;
    private double aimZ;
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
    /** Whether the box's sections may hold a block with faces that stop light whole, so their faces are read. */
    private boolean mayShape;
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
     * Notes the light it is for and sets the box over the blocks within its reach of its stretch; false when it is too
     * large to work out, which leaves the light without shadows.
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
     * Whether the light still has the reach it was last fitted to, and its ends and each part of its facing lie within
     * {@code tolerance} of what they were; a facing so near moves where a facing light shines from by half as much.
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
     * Whether a block of the box has changed in the grid since the work began, asked of a volume worked out. The box is
     * read only once a section it touches has changed, and one found as it was counts from now, so a section read
     * again, or changed outside the box, costs no volume.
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
        int shift = SectionSlots.SECTION_SHIFT;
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
        int worldY = leastY + y;
        int worldZ = leastZ + z;
        int bits = 0;
        int[] tints = null;
        byte[] faces = null;
        int rowStart = Integer.MIN_VALUE;
        for (int x = 0; x < sizeX; x++, cell++) {
            int worldX = leastX + x;
            if ((worldX & -ROW) != rowStart) {
                rowStart = worldX & -ROW;
                bits = grid.stopsLightRow(worldX, worldY, worldZ);
                tints = grid.tintsOf(worldX, worldY, worldZ);
                faces = grid.facesOf(worldX, worldY, worldZ);
            }
            if ((bits >> (worldX & ROW - 1) & SOLID) != (flags[cell] & SOLID)
                || tintIn(tints, worldX, worldY, worldZ) != tintOf(cell)
                || facesIn(faces, worldX, worldY, worldZ) != facesOf(cell)) {
                return true;
            }
        }
        return false;
    }

    /** A block's faces in its section's faces, which may be null for none. */
    private static int facesIn(byte[] faces, int x, int y, int z) {
        return faces == null ? BlockFaces.NONE : faces[SectionSlots.inSection(x, y, z)];
    }

    /** The faces of a cell's block as the work read them. */
    private int facesOf(int cell) {
        return (flags[cell] & SHAPED) != 0 ? cellFaces[cell] : BlockFaces.NONE;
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
     * it holds them now and finds the cells the light shines from.
     */
    void begin(Occupancy grid, boolean hasFacing) {
        int cells = sizeX * sizeY * sizeZ;
        if (flags.length < cells) {
            flags = new byte[cells];
            shares = new byte[cells];
        }
        mayTint = grid.anyTints(leastX, leastY, leastZ, leastX + sizeX - 1, leastY + sizeY - 1, leastZ + sizeZ - 1);
        mayShape = grid.anyFaces(leastX, leastY, leastZ, leastX + sizeX - 1, leastY + sizeY - 1, leastZ + sizeZ - 1);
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
        anyInWay = false;
        coloured = false;
        shaped = false;
        readBlocks(grid);
        if (!coloured) {
            blockTints = NO_TINTS;
            seenTints = NO_TINTS;
        }
        if (!shaped) {
            cellFaces = NO_FACES;
        }
        raysTested = boxTest && !(withinInWay(fromX, fromY, fromZ)
            && withinInWay(fromX + alongX, fromY + alongY, fromZ + alongZ));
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
     * Works out one cell's share: all of it where the light shines from, none where the block stops or tints light or
     * has faces that do, and otherwise by its rays, a cell beyond the reach marked so and left dark; in a coloured box,
     * with what each channel keeps through glass on the way.
     */
    private void workOut(int cell) {
        byte flag = flags[cell];
        if (coloured) {
            seenTints[cell] = WHITE;
        }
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
        if (coloured && clearRays > 0) {
            seenTints[cell] = packed(seenRed / clearRays, seenGreen / clearRays, seenBlue / clearRays);
        }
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
     * nothing, or one whose block lets light through and which sees all of the light untinted.
     */
    private boolean clearCell(int cell) {
        byte flag = flags[cell];
        return (flag & (SOURCE | BEYOND)) != 0 || flag == 0 && (shares[cell] & FULL) == FULL && !tinted(cell);
    }

    /** Whether the light reaches a cell tinted by glass on the way. */
    private boolean tinted(int cell) {
        return coloured && seenTints[cell] != WHITE;
    }

    /** Marks the cells whose blocks stop or tint light, reading the grid a row of up to 16 blocks at a time. */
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
        int[] tints = null;
        byte[] faces = null;
        int rowStart = Integer.MIN_VALUE;
        int first = -1;
        int last = -1;
        for (int x = 0; x < sizeX; x++, cell++) {
            int worldX = leastX + x;
            if ((worldX & -ROW) != rowStart) {
                rowStart = worldX & -ROW;
                bits = grid.stopsLightRow(worldX, worldY, worldZ);
                tints = mayTint ? grid.tintsOf(worldX, worldY, worldZ) : null;
                faces = mayShape ? grid.facesOf(worldX, worldY, worldZ) : null;
            }
            flags[cell] = (byte) (bits >> (worldX & ROW - 1) & SOLID);
            int tint = flags[cell] == 0 ? tintIn(tints, worldX, worldY, worldZ) : GlassTints.NONE;
            if (tint != GlassTints.NONE) {
                markGlass(cell, tint);
            }
            int blockFaces = flags[cell] == 0 ? facesIn(faces, worldX, worldY, worldZ) : BlockFaces.NONE;
            if (blockFaces != BlockFaces.NONE) {
                markShaped(cell, blockFaces);
            }
            first = first < 0 && flags[cell] != 0 ? x : first;
            last = flags[cell] != 0 ? x : last;
        }
        if (first >= 0) {
            addInWay(first, last, y, z);
        }
    }

    /** Marks a cell's block as one that tints light by {@code tint}, which makes the box coloured. */
    private void markGlass(int cell, int tint) {
        if (blockTints.length != cells()) {
            blockTints = new int[cells()];
            seenTints = new int[cells()];
        }
        flags[cell] = GLASS;
        blockTints[cell] = tint;
        coloured = true;
    }

    /** Marks a cell's block as one with faces that stop light whole, which makes the box shaped. */
    private void markShaped(int cell, int blockFaces) {
        if (cellFaces.length != cells()) {
            cellFaces = new byte[cells()];
        }
        flags[cell] = SHAPED;
        cellFaces[cell] = (byte) blockFaces;
        shaped = true;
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
     * Has the light shine from a cell its stretch passes through, {@code t} the way along the stretch to the middle of
     * the part within it: that cell if its block neither stops nor tints light nor has faces that do, else the cell
     * beyond the nearest face (of those faces, for a block with them) if the stretch lies within {@link #LAMP_DEPTH}
     * of it and that cell's block neither stops nor tints light, else the block itself, as a lamp, glass whose light
     * is its own, or a slab a light lies on.
     */
    private void shineFrom(int x, int y, int z, double t) {
        int cellX = clamp(x, sizeX);
        int cellY = clamp(y, sizeY);
        int cellZ = clamp(z, sizeZ);
        int cell = index(cellX, cellY, cellZ);
        if ((flags[cell] & (SOLID | GLASS | SHAPED)) == 0) {
            addSource(cell);
            return;
        }
        int beyond = beyondNearFace(cellX, cellY, cellZ, fromX + alongX * t, fromY + alongY * t, fromZ + alongZ * t);
        addSource(beyond >= 0 ? beyond : cell);
    }

    /**
     * The cell beyond the nearest face of a cell that a place in it, in blocks from the box's corner, lies within
     * {@link #LAMP_DEPTH} of and whose cell neither stops nor tints light, noting the face ({@link #face}); else -1.
     * Of a block with faces that stop light whole, only those faces count. A stretch ending on a face between two
     * blocks of glass so shines from the open side, as it does along its length.
     */
    private int beyondNearFace(int cellX, int cellY, int cellZ, double x, double y, double z) {
        int found = -1;
        double nearest = LAMP_DEPTH;
        int cell = index(cellX, cellY, cellZ);
        int faces = (flags[cell] & SHAPED) != 0 ? cellFaces[cell] : BlockFaces.ALL;
        for (int axis = 0; axis < 3; axis++) {
            double in = axis == 0 ? x - cellX : axis == 1 ? y - cellY : z - cellZ;
            double toFace = Math.min(in, 1 - in);
            int step = in < 0.5 ? -1 : 1;
            boolean counts = toFace < nearest && (faces & BlockFaces.face(axis, step > 0)) != 0;
            int beyond = counts ? cellAt(cellX + (axis == 0 ? step : 0), cellY + (axis == 1 ? step : 0),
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
     * Aims a ray at a point of the light's lifted stretch ({@link #aimX}): the point itself, or, where the block it
     * lies in has the light shine from the cell beyond its nearest face ({@link #shineFrom}), just past that face, so
     * a slanted ray reaches the light without crossing the block.
     */
    private void aimAt(double x, double y, double z) {
        aimX = x;
        aimY = y;
        aimZ = z;
        int cellX = clamp((int) Math.floor(x), sizeX);
        int cellY = clamp((int) Math.floor(y), sizeY);
        int cellZ = clamp((int) Math.floor(z), sizeZ);
        byte flag = flags[index(cellX, cellY, cellZ)];
        if ((flag & SOURCE) != 0 || (flag & (SOLID | GLASS | SHAPED)) == 0) {
            return;
        }
        int beyond = beyondNearFace(cellX, cellY, cellZ, x, y, z);
        if (beyond < 0 || (flags[beyond] & SOURCE) == 0) {
            return;
        }
        double past = face % 2 == 1 ? 1 + AIM_PAST : -AIM_PAST;
        if (face < 2) {
            aimX = cellX + past;
        } else if (face < 4) {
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
     * The share of the light seen from a cell's middle: its ray to the light's nearest point clear or not, and for a
     * segment hidden there, the share of three rays that are clear; -1 for a cell beyond the light's reach. The clear
     * rays and what they keep through glass are counted ({@link #clearRays}).
     */
    private float share(int x, int y, int z) {
        clearRays = 0;
        seenRed = 0;
        seenGreen = 0;
        seenBlue = 0;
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
     * Whether the ray from a cell's middle to a point of the light is clear: aimed at it ({@link #aimAt}) and marched
     * block by block, it reaches a cell the light shines from before any block that stops light, keeping of each
     * channel what the glass it crosses lets through ({@link #rayRed}), once for each run of glass of one tint, as the
     * game draws no face between two blocks of the same glass, and stopping at a face that stops light whole
     * ({@link BlockFaces}) as it crosses one. The cell it starts from never counts. A ray missing the box round the
     * cells in the way meets none, so it is clear and untinted unmarched.
     */
    private boolean clear(int x, int y, int z, double pointX, double pointY, double pointZ) {
        rayRed = 1F;
        rayGreen = 1F;
        rayBlue = 1F;
        aimAt(pointX, pointY, pointZ);
        double toX = aimX;
        double toY = aimY;
        double toZ = aimZ;
        double wayX = toX - (x + 0.5);
        double wayY = toY - (y + 0.5);
        double wayZ = toZ - (z + 0.5);
        if (raysTested && !meetsInWay(x + 0.5, y + 0.5, z + 0.5, wayX, wayY, wayZ)) {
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
        int lastTint = GlassTints.NONE;
        int leaveX = BlockFaces.face(0, stepX > 0);
        int leaveY = BlockFaces.face(1, stepY > 0);
        int leaveZ = BlockFaces.face(2, stepZ > 0);
        while (leftX + leftY + leftZ > 0) {
            int from = cell;
            int leave;
            if (leftX > 0 && (edgeX <= edgeY || leftY == 0) && (edgeX <= edgeZ || leftZ == 0)) {
                cell += stepX;
                edgeX += perX;
                leftX--;
                leave = leaveX;
            } else if (leftY > 0 && (edgeY <= edgeZ || leftZ == 0)) {
                cell += stepY;
                edgeY += perY;
                leftY--;
                leave = leaveY;
            } else {
                cell += stepZ;
                edgeZ += perZ;
                leftZ--;
                leave = leaveZ;
            }
            if (shaped && stopsBetween(from, cell, leave)) {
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

    /**
     * Whether light passing from one cell to the next, leaving the first through its face {@code leave}, meets a face
     * that stops it whole: that face of the first block, or the second's face turned to it.
     */
    private boolean stopsBetween(int from, int to, int leave) {
        int enter = (leave & LEAST_FACES) << 1 | (leave & MOST_FACES) >> 1;
        return (flags[from] & SHAPED) != 0 && (cellFaces[from] & leave) != 0
            || (flags[to] & SHAPED) != 0 && (cellFaces[to] & enter) != 0;
    }

    /** Takes what a block of glass lets through of each channel, by its tint, off the ray being marched. */
    private void passGlass(int tint) {
        rayRed *= (tint >> 16 & FULL) / (float) FULL;
        rayGreen *= (tint >> 8 & FULL) / (float) FULL;
        rayBlue *= (tint & FULL) / (float) FULL;
    }

    /** A colour as 0xRRGGBB, each channel from 0 to 1. */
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

    /** A cell's texel in a coloured box: the share of each channel that reaches it, then whether it lets light in. */
    private int colouredTexel(int cell) {
        if (closed(flags[cell])) {
            return 0;
        }
        int share = shares[cell] & FULL;
        int seen = seenTints[cell];
        return times(share, seen >> 16) | times(share, seen >> 8) << 8 | times(share, seen) << 16 | FULL << 24;
    }

    /** A share times a channel's byte, as a byte. */
    private static int times(int share, int channel) {
        return (share * (channel & FULL) + FULL / 2) / FULL;
    }

    private void writeRow(int z, int y, int start) {
        int cell = (z * sizeY + y) * sizeX;
        int above = z + 1 < sizeZ ? sizeX * sizeY : 0;
        for (int x = 0; x < sizeX; x++, cell++) {
            int texel = coloured ? colouredTexel(cell) : layer(cell) | layer(cell + above) << 16;
            texels.putInt(start + x * TEXEL_BYTES, texel);
        }
    }

    /** A cell's two bytes of a texel: its share where it lets light through, then whether it does. */
    private int layer(int cell) {
        return closed(flags[cell]) ? 0 : shares[cell] & FULL | FULL << 8;
    }

    /**
     * Whether a cell counts as letting no light in, for the texels and the mask: its block stops or tints light and the
     * light does not shine from it, or it has faces that stop light whole, light shining from it or not.
     */
    private static boolean closed(byte flag) {
        return (flag & SHAPED) != 0 || (flag & (SOLID | GLASS)) != 0 && (flag & SOURCE) == 0;
    }

    /**
     * Marks in a light's plane of {@code mask} the blocks where the volume, once worked out, may show a shadow, so
     * that a place in any other block reads all of the light without the texture: every block that lets light through
     * and sees less than all of it or sees it tinted, with the blocks round it, as the shader reads the eight cells
     * round a place, and the blocks that stop or tint light or have faces that do, where a place among nothing else
     * sees none.
     * {@code scratch} is two arrays of at least its cells.
     */
    void markShadowed(ShadowMask mask, int plane, byte[][] scratch) {
        int cells = sizeX * sizeY * sizeZ;
        byte[] dimmed = scratch[0];
        byte[] spread = scratch[1];
        for (int cell = 0; cell < cells; cell++) {
            dimmed[cell] = (byte) (flags[cell] == 0 && ((shares[cell] & FULL) != FULL || tinted(cell)) ? 1 : 0);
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

    /** Whether a block, by its world coordinates, stops light as the work read it. */
    boolean solidAt(int x, int y, int z) {
        return (flags[index(x - leastX, y - leastY, z - leastZ)] & SOLID) != 0;
    }

    /** Whether a block, by its world coordinates, lets no light in as the texels hold it, once the work is done. */
    boolean closedAt(int x, int y, int z) {
        return closed(flags[index(x - leastX, y - leastY, z - leastZ)]);
    }

    /** What each channel of the light keeps through glass on the way to a block, 0xRRGGBB, once the work is done. */
    int tintSeenAt(int x, int y, int z) {
        return coloured ? seenTints[index(x - leastX, y - leastY, z - leastZ)] : WHITE;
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
