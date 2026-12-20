package dev.luminel.render;

import dev.luminel.lights.RecentCost;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Arrays;

/**
 * A frame's lights laid out for a renderer that draws them all with one quad: the lights reaching round the camera
 * come first in the lights' block, and the others are listed tile by tile ({@link TileGrid}), and every light in the
 * bins of depth its reach meets ({@link DepthBins}), so a pixel tests only the lights both its tile and its depth's bin
 * hold. Each is a set of the lights, a bit a light by its place in the lights' block, in words of 32: a tile's in a
 * texture, RGBA8, a texel a word, low byte in red, a tile's {@link DepthBins#WORDS} words side by side and a row of
 * tiles a row; the bins' sets, and that of the lights standing in, in the frame's block. Past the tiles' rows, the
 * texture holds a row of cells for each bin holding a light: a tile's set cut to the lights whose reach meets the bin's
 * slab of depth within the tile, so a pixel tries fewer ({@link #cellsWord}).
 */
public final class TiledLights {
    /** The tile grid's columns and rows: a tile about sixty pixels square when the grid covers a 1080p screen. */
    public static final int COLUMNS = 32;
    public static final int ROWS = 18;
    /** Texels a row of the texture: a row of tiles. */
    public static final int WIDTH = COLUMNS * DepthBins.WORDS;
    /** The tiles' rows of the texture, the cells' following ({@link #rows}). */
    public static final int HEIGHT = ROWS;
    /** The most rows the tiles and their cells take: a row of cells for every bin. */
    public static final int MOST_ROWS = HEIGHT + DepthBins.COUNT * ROWS;
    /** Bytes a texel. */
    public static final int TEXEL_BYTES = 4;
    /** The tiles' rows' bytes: the texture's with no bin cut into cells. */
    public static final int BYTES = WIDTH * HEIGHT * TEXEL_BYTES;
    /**
     * The frame block's bytes past the mask's row ({@link LightBlocks#writeFrame}): the bins' and the set of the
     * lights standing in, two rows of four ints.
     */
    public static final int BINS_BYTES = DepthBins.BYTES + DepthBins.WORDS * Integer.BYTES;
    /**
     * How much farther than its ball a light with a stand-in box is cut into cells, in blocks: the shader's
     * LUMINEL_VOLUME_LIFT, which the box's reach is measured from, past the ball's own margin.
     */
    static final float BOX_SLACK = 0.5F - 1F / 64F - LightVolume.BOB_MARGIN;
    /** How far past a cell's edges a light's slopes are taken, against the floats' rounding, in view slopes. */
    private static final float CELL_SLACK = 1e-5F;
    /** How far past its bin's a cell's depths are taken, against the shader's rounding, a share of the depth. */
    private static final float DEPTH_SLACK = 1F / 256F;
    /** Floats a light's slopes in a bin take: least x, least y, most x, most y. */
    private static final int SLOPE_FLOATS = 4;
    /** The tiles, and the ints the tiles' or a bin's cells' starts and ends take, a word's after another. */
    private static final int TILES = COLUMNS * ROWS;
    private static final int SPAN_INTS = TILES * DepthBins.WORDS;
    /** A tile's words all, as bits, and words of no light. */
    private static final int ALL_WORDS = (1 << DepthBins.WORDS) - 1;
    private static final int[] NO_WORDS = new int[DepthBins.WORDS];
    /** The depths each bin's cells are cut from and to, past its own by {@link #DEPTH_SLACK}; the last unbounded. */
    private static final float[] CUT_NEAR = new float[DepthBins.COUNT];
    private static final float[] CUT_FAR = new float[DepthBins.COUNT];

    static {
        for (int bin = 0; bin < DepthBins.COUNT; bin++) {
            CUT_NEAR[bin] = DepthBins.start(bin) * (1F - DEPTH_SLACK);
            CUT_FAR[bin] = bin == DepthBins.COUNT - 1 ? Float.POSITIVE_INFINITY
                : DepthBins.start(bin + 1) * (1F + DEPTH_SLACK);
        }
    }

    private final TileGrid tiles = new TileGrid(COLUMNS, ROWS, LightBlocks.MAX_LIGHTS);
    private final TileGrid.Coverage coverage = this::cover;
    /**
     * The lights whose tiles along a row start, and end, at each tile, a bit a light by word and tile: a light covers
     * one span of each of its rows, so a tile holds its bit from the span's start through its end.
     */
    private final int[] starts = new int[SPAN_INTS];
    private final int[] ends = new int[SPAN_INTS];
    private final DepthBins bins = new DepthBins();
    /** The lights placed standing in, a bit a light, as {@code luminelStandsIn} tells them by their color. */
    private final int[] standingIn = new int[DepthBins.WORDS];
    /** The words of the lights reaching round the camera, which every tile holds, and every tile's, as written. */
    private final int[] roundCameraWords = new int[DepthBins.WORDS];
    private final int[] tileWords = new int[SPAN_INTS];
    /** How many lights reach round the camera, the first in the lights' block. */
    private int roundCamera;
    /** How many lights are listed by tile, which come after those in the lights' block. */
    private int listed;
    /** Whether the sets are cut into cells, as players have it. */
    private boolean cellsOn = true;
    /** Each light's first and last bin, the first -1 for one not binned this frame. */
    private final int[] firstBin = new int[LightBlocks.MAX_LIGHTS];
    private final int[] lastBin = new int[LightBlocks.MAX_LIGHTS];
    /** Each binned light's volume and whether its stand-in box is held, to cut it by ({@link #cut}); null for none. */
    private final LightVolume[] cutVolumes = new LightVolume[LightBlocks.MAX_LIGHTS];
    private final boolean[] boxed = new boolean[LightBlocks.MAX_LIGHTS];
    /** The view slopes a light's reach meets in each of its bins as it is cut, least past most for none. */
    private final float[] slopes = new float[DepthBins.COUNT * SLOPE_FLOATS];
    /** Each listed light's tiles along each row, its least and most column, least past most for none. */
    private final int[] rowLeast = new int[LightBlocks.MAX_LIGHTS * ROWS];
    private final int[] rowMost = new int[LightBlocks.MAX_LIGHTS * ROWS];
    /**
     * The bins cut into cells this frame, a bit a bin, those holding a light; each one's place among them; and their
     * sets' words holding a light, as bits, in turn.
     */
    private int cutBins;
    private final int[] cutPlace = new int[DepthBins.COUNT];
    private final int[] cutWords = new int[DepthBins.COUNT];
    /**
     * As {@link #starts} and {@link #ends}, a cut bin's cells after another's; and a bin's written, and the words it
     * may hold lights in, as bits, the others 0.
     */
    private final int[] cellStarts = new int[DepthBins.COUNT * SPAN_INTS];
    private final int[] cellEnds = new int[DepthBins.COUNT * SPAN_INTS];
    private final int[] cellWords = new int[SPAN_INTS];
    private int cellWordsHeld;
    /** What cutting into cells cost the CPU, frame by frame, and this frame's laying, its upload left out. */
    private final RecentCost cellsCost = new RecentCost();
    private long cellsNanos;
    /** The rectangle of view slopes holding every listed light's, and the farthest depth any of them is set up at. */
    private float leastX;
    private float leastY;
    private float mostX;
    private float mostY;
    private float depth;

    /** Forgets the last frame's lights. */
    public void clear() {
        tiles.clear();
        bins.clear();
        Arrays.fill(standingIn, 0);
        Arrays.fill(firstBin, -1);
        cellsNanos = 0;
        cutBins = 0;
        roundCamera = 0;
        listed = 0;
        leastX = Float.POSITIVE_INFINITY;
        leastY = Float.POSITIVE_INFINITY;
        mostX = Float.NEGATIVE_INFINITY;
        mostY = Float.NEGATIVE_INFINITY;
        depth = 0F;
    }

    /** Counts a light reaching round the camera. */
    public void addRoundCamera() {
        roundCamera++;
    }

    /** Takes the next light listed by tile, by its volume; they are numbered in the order they are added. */
    public void addListed(LightVolume volume) {
        tiles.add(volume);
        listed++;
        leastX = Math.min(leastX, volume.leastX());
        leastY = Math.min(leastY, volume.leastY());
        mostX = Math.max(mostX, volume.mostX());
        mostY = Math.max(mostY, volume.mostY());
        depth = Math.max(depth, volume.depth());
    }

    /**
     * Puts the light at that place in the lights' block in the bins its reach meets, from {@code nearDepth} to {@code
     * farDepth} in front of the camera, in blocks, and among the lights standing in if it is placed so.
     */
    public void bin(int light, float nearDepth, float farDepth, boolean standsIn) {
        bins.add(light, nearDepth, farDepth);
        firstBin[light] = DepthBins.bin(nearDepth);
        lastBin[light] = DepthBins.bin(farDepth);
        cutVolumes[light] = null;
        if (standsIn) {
            standingIn[light / DepthBins.WORD_BITS] |= 1 << (light % DepthBins.WORD_BITS);
        }
    }

    /**
     * Has the light at that place in the lights' block, binned already, cut into cells by its volume as the tiles are
     * laid, which stays as it is till then; grown by {@link #BOX_SLACK} for one with a stand-in box held.
     */
    public void cut(int light, LightVolume volume, boolean boxed) {
        cutVolumes[light] = volume;
        this.boxed[light] = boxed;
    }

    /** Has every bin hold every light from the next frame, so a pixel tries every light its tile lists, or not. */
    public void holdBinsWhole(boolean whole) {
        bins.holdWhole(whole);
    }

    /**
     * Has a pixel read its tile's set cut to its depth's bin from the next frame, or its tile's whole, as it does while
     * the bins are held whole.
     */
    public void cutIntoCells(boolean on) {
        cellsOn = on;
    }

    /** How many of the bins hold any light this frame, for the status. */
    public int binsHolding() {
        return bins.holding();
    }

    /** Lists each light in the tiles it reaches, once every light is added, over the screen where it is known. */
    public void lay(ScreenBounds screen) {
        Arrays.fill(starts, 0);
        Arrays.fill(ends, 0);
        boolean cells = cellsOn && !bins.whole();
        if (cells) {
            Arrays.fill(rowLeast, roundCamera * ROWS, lights() * ROWS, COLUMNS);
            Arrays.fill(rowMost, roundCamera * ROWS, lights() * ROWS, -1);
        }
        tiles.lay(screen, coverage);
        if (cells) {
            long from = System.nanoTime();
            layCells();
            cellsNanos = System.nanoTime() - from;
        }
    }

    private void cover(int listedIndex, int left, int right, int bottom, int top) {
        int light = roundCamera + listedIndex;
        int word = light / DepthBins.WORD_BITS;
        int bit = 1 << (light % DepthBins.WORD_BITS);
        for (int row = bottom; row <= top; row++) {
            starts[word * TILES + row * COLUMNS + left] |= bit;
            ends[word * TILES + row * COLUMNS + right] |= bit;
            rowLeast[light * ROWS + row] = left;
            rowMost[light * ROWS + row] = right;
        }
    }

    /**
     * Cuts each bin holding a light into cells, clearing their words holding any, and marks each binned light's spans
     * of cells, a row's in each of its bins: its tiles along the row (all for one reaching round the camera) within the
     * columns and rows its slopes there meet.
     */
    private void layCells() {
        cutBins = 0;
        int place = 0;
        for (int bin = 0; bin < DepthBins.COUNT; bin++) {
            cutWords[place] = held(bin);
            if (cutWords[place] != 0) {
                cutBins |= 1 << bin;
                cutPlace[bin] = place;
                clearCells(place++);
            }
        }
        for (int light = 0; light < lights(); light++) {
            if (firstBin[light] < 0) {
                continue;
            }
            boolean bounded = cutVolumes[light] != null;
            if (bounded) {
                cutLight(light);
            }
            for (int bin = firstBin[light]; bin <= lastBin[light]; bin++) {
                markCells(light, bin, bounded);
            }
        }
    }

    /** Puts the view slopes a light's reach meets in each of its bins into {@link #slopes}. */
    private void cutLight(int light) {
        for (int bin = firstBin[light]; bin <= lastBin[light]; bin++) {
            int at = bin * SLOPE_FLOATS;
            if (!cutVolumes[light].slopesWithin(CUT_NEAR[bin], CUT_FAR[bin], boxed[light] ? BOX_SLACK : 0F, slopes,
                at)) {
                slopes[at] = Float.POSITIVE_INFINITY;
                slopes[at + 2] = Float.NEGATIVE_INFINITY;
            }
        }
    }

    /** Clears a cut bin's starts and ends in the words its set holds a light in, the only ones marked or read. */
    private void clearCells(int place) {
        for (int word = 0; word < DepthBins.WORDS; word++) {
            int from = place * SPAN_INTS + word * TILES;
            if ((cutWords[place] & 1 << word) != 0) {
                Arrays.fill(cellStarts, from, from + TILES, 0);
                Arrays.fill(cellEnds, from, from + TILES, 0);
            }
        }
    }

    /** Marks a light's spans of cells in one of its bins, within its slopes there where it was cut. */
    private void markCells(int light, int bin, boolean bounded) {
        int at = bin * SLOPE_FLOATS;
        if (bounded && !(slopes[at] <= slopes[at + 2] && slopes[at + 1] <= slopes[at + 3])) {
            return;
        }
        int left = bounded ? tiles.column(slopes[at] - CELL_SLACK) : 0;
        int right = bounded ? tiles.column(slopes[at + 2] + CELL_SLACK) : COLUMNS - 1;
        int bottom = bounded ? tiles.row(slopes[at + 1] - CELL_SLACK) : 0;
        int top = bounded ? tiles.row(slopes[at + 3] + CELL_SLACK) : ROWS - 1;
        int word = light / DepthBins.WORD_BITS;
        int bit = 1 << (light % DepthBins.WORD_BITS);
        int from = cutPlace[bin] * SPAN_INTS + word * TILES;
        boolean round = light < roundCamera;
        for (int row = bottom; row <= top; row++) {
            int least = round ? left : Math.max(left, rowLeast[light * ROWS + row]);
            int most = round ? right : Math.min(right, rowMost[light * ROWS + row]);
            if (least <= most) {
                cellStarts[from + row * COLUMNS + least] |= bit;
                cellEnds[from + row * COLUMNS + most] |= bit;
            }
        }
    }

    /** How many bins the frame last laid cut into cells. */
    public int binsCut() {
        return Integer.bitCount(cutBins);
    }

    /** What cutting into cells cost the CPU of late, their texels' upload left out. */
    public RecentCost cellsCost() {
        return cellsCost;
    }

    /** The texture's rows this frame: the tiles' and those of the bins cut into cells. */
    public int rows() {
        return HEIGHT + binsCut() * ROWS;
    }

    /**
     * The bins' scale row's w for the shader (luminelLightsAt): the bins cut into cells, a bit a bin, their rows in
     * turn; 0 for none, so a pixel reads its tile's own row.
     */
    int cellsWord() {
        return cutBins;
    }

    /** How many of the lights added reach round the camera, the only ones that may reach the eye. */
    public int roundCamera() {
        return roundCamera;
    }

    /** How many lights were added, those reaching round the camera and those listed. */
    public int lights() {
        return roundCamera + listed;
    }

    /**
     * Writes the quad's block, two vec4s as {@code luminel:lighting.glsl} packs them: the whole screen when a light
     * reaches round the camera, else the rectangle holding every listed light's, set up as far off as the farthest
     * reaches ({@link LightVolume}).
     */
    public void writeQuad(ByteBuffer into) {
        boolean whole = roundCamera > 0;
        into.putFloat(whole ? 0F : leastX).putFloat(whole ? 0F : leastY).putFloat(whole ? 0F : mostX)
            .putFloat(whole ? 0F : mostY);
        into.putFloat(depth).putFloat(whole ? 1F : 0F).putFloat(1F).putFloat(0F);
    }

    /**
     * Writes the frame block's three rows of four for the tiles: the grid's rectangle of view slopes (least x, least y,
     * most x, most y); the rectangle holding every listed light's, least above most when none is listed; and, as ints,
     * the grid's columns and rows, the lights reaching round the camera, and the words a tile holds.
     */
    public void writeFrame(ByteBuffer into) {
        into.putFloat(tiles.leastX()).putFloat(tiles.leastY()).putFloat(tiles.mostX()).putFloat(tiles.mostY());
        if (listed == 0) {
            into.putFloat(1F).putFloat(1F).putFloat(-1F).putFloat(-1F);
        } else {
            into.putFloat(leastX).putFloat(leastY).putFloat(mostX).putFloat(mostY);
        }
        into.putInt(COLUMNS).putInt(ROWS).putInt(roundCamera).putInt(DepthBins.WORDS);
    }

    /** Writes the frame block's rows past the mask's: the bins' ({@link DepthBins#write}), the lights standing in. */
    public void writeBins(ByteBuffer into) {
        bins.write(into, cellsWord());
        for (int word : standingIn) {
            into.putInt(word);
        }
    }

    /**
     * Writes the texture's texels from the buffer's position on: every tile's set, the lights reaching round the camera
     * and those it lists, then each cut bin's cells; how many rows those are.
     */
    public int writeTexture(ByteBuffer into) {
        for (int word = 0; word < DepthBins.WORDS; word++) {
            roundCameraWords[word] = DepthBins.firstLights(roundCamera, word);
        }
        sweep(starts, ends, 0, roundCameraWords, tileWords, ALL_WORDS);
        IntBuffer texels = into.slice().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        texels.put(tileWords);
        long from = System.nanoTime();
        for (int place = 0; place < binsCut(); place++) {
            clearWords(cellWords, cellWordsHeld & ~cutWords[place]);
            sweep(cellStarts, cellEnds, place * SPAN_INTS, NO_WORDS, cellWords, cutWords[place]);
            cellWordsHeld = cutWords[place];
            texels.put(cellWords);
        }
        cellsCost.add(cellsNanos + System.nanoTime() - from);
        into.position(into.position() + rows() * WIDTH * TEXEL_BYTES);
        return rows();
    }

    /** The words of a bin's set holding any light, as bits: a pixel reads no other word of its cell. */
    private int held(int bin) {
        int words = 0;
        for (int word = 0; word < DepthBins.WORDS; word++) {
            words |= bins.word(bin, word) != 0 ? 1 << word : 0;
        }
        return words;
    }

    /**
     * Writes every tile's set into {@code into}, the words given as bits: those every tile holds ({@code every}) and
     * the lights from their span's start in {@code starts} through its end in {@code ends}, read from {@code from}; a
     * span ends in its row.
     */
    private static void sweep(int[] starts, int[] ends, int from, int[] every, int[] into, int words) {
        for (int word = 0; word < DepthBins.WORDS; word++) {
            if ((words & 1 << word) == 0) {
                continue;
            }
            int within = 0;
            int at = from + word * TILES;
            for (int tile = 0; tile < TILES; tile++) {
                within |= starts[at + tile];
                into[tile * DepthBins.WORDS + word] = every[word] | within;
                within &= ~ends[at + tile];
            }
        }
    }

    /** Zeroes the words given as bits of every tile's set. */
    private static void clearWords(int[] into, int words) {
        for (int word = 0; word < DepthBins.WORDS; word++) {
            if ((words & 1 << word) == 0) {
                continue;
            }
            for (int tile = 0; tile < TILES; tile++) {
                into[tile * DepthBins.WORDS + word] = 0;
            }
        }
    }
}
