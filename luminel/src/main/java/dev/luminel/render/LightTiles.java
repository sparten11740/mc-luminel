package dev.luminel.render;

import java.util.Arrays;

/**
 * The tiles of the view a shader pack (docs/shader-packs.md) and our own renderer's one quad ({@link TiledLights}) look
 * lights up by, so a pixel tests a handful rather than every light: a grid of rectangles of view slopes laid over the
 * part of the view the lights reach, no farther than {@link #MOST_SLOPE}, each listing up to {@link #capacity()} of
 * the lights whose volume ({@link LightVolume}) meets it, in the order they come; our renderer's grid no farther than
 * the screen spans, a little wider, where it is known ({@link ScreenBounds}). A position or rectangle past the grid's
 * edge falls in the edge tile, so the lookup finds every light that can reach a position, the tile's cap aside.
 */
final class LightTiles {
    /** How far the grid reaches either way at most, in view slopes: past the widest field of view the game draws. */
    static final float MOST_SLOPE = 4F;
    /** How far the grid reaches either way, in view slopes, when no light has a rectangle to lay it over. */
    static final float DEFAULT_SLOPE = 1F;
    /** The least the grid spans either way, in view slopes, so that a light covering a sliver still has tiles. */
    static final float LEAST_SPAN = 0.01F;
    /** Floats a light's rectangle takes: least x, least y, most x, most y. */
    private static final int SPAN_FLOATS = 4;

    private final int columns;
    private final int rows;
    private final int capacity;
    /** How many lights each tile lists, by tile, row after row. */
    private final int[] counts;
    /** The lights each tile lists, {@link #capacity} places a tile, by their number in the order they came. */
    private final int[] lights;
    /** The lights added since the grid was last cleared: whether each reaches round the camera, and its rectangle. */
    private final boolean[] wholeScreen;
    private final float[] spans;
    private int added;
    private float leastX;
    private float leastY;
    private float mostX;
    private float mostY;

    /** Each tile lists at most {@code capacity} lights, of at most {@code mostLights} a frame. */
    LightTiles(int columns, int rows, int capacity, int mostLights) {
        this.columns = columns;
        this.rows = rows;
        this.capacity = capacity;
        counts = new int[columns * rows];
        lights = new int[columns * rows * capacity];
        wholeScreen = new boolean[mostLights];
        spans = new float[mostLights * SPAN_FLOATS];
    }

    /** Forgets the lights added, for the next frame's. */
    void clear() {
        added = 0;
    }

    /** Takes the next light by the part of the view its volume reaches; the lights are numbered from 0 as added. */
    void add(LightVolume volume) {
        wholeScreen[added] = volume.wholeScreen();
        int at = added * SPAN_FLOATS;
        spans[at] = volume.leastX();
        spans[at + 1] = volume.leastY();
        spans[at + 2] = volume.mostX();
        spans[at + 3] = volume.mostY();
        added++;
    }

    /** Lays the grid over the lights' rectangles and lists each light in the tiles it reaches, while they have room. */
    void lay() {
        lay(null);
    }

    /** Lays the grid as {@link #lay()} does, held to the screen's rectangle where {@code screen} knows it. */
    void lay(ScreenBounds screen) {
        frame(screen);
        Arrays.fill(counts, 0);
        for (int light = 0; light < added; light++) {
            int at = light * SPAN_FLOATS;
            boolean whole = wholeScreen[light];
            int firstColumn = whole ? 0 : column(spans[at]);
            int lastColumn = whole ? columns - 1 : column(spans[at + 2]);
            int firstRow = whole ? 0 : row(spans[at + 1]);
            int lastRow = whole ? rows - 1 : row(spans[at + 3]);
            for (int row = firstRow; row <= lastRow; row++) {
                listAlong(light, row, firstColumn, lastColumn);
            }
        }
    }

    /** Lists a light in the tiles of a row from one column to another, those with room. */
    private void listAlong(int light, int row, int firstColumn, int lastColumn) {
        for (int column = firstColumn; column <= lastColumn; column++) {
            int tile = row * columns + column;
            if (counts[tile] < capacity) {
                lights[tile * capacity + counts[tile]++] = light;
            }
        }
    }

    /**
     * Sets the grid's rectangle to hold every light's that does not reach round the camera, within the bounds and the
     * screen's rectangle where that is known: a light reaching past the screen is listed in its edge tiles, where a
     * pixel past the rectangle looks it up.
     */
    private void frame(ScreenBounds screen) {
        leastX = Float.POSITIVE_INFINITY;
        leastY = Float.POSITIVE_INFINITY;
        mostX = Float.NEGATIVE_INFINITY;
        mostY = Float.NEGATIVE_INFINITY;
        for (int light = 0; light < added; light++) {
            int at = light * SPAN_FLOATS;
            if (!wholeScreen[light]) {
                leastX = Math.min(leastX, spans[at]);
                leastY = Math.min(leastY, spans[at + 1]);
                mostX = Math.max(mostX, spans[at + 2]);
                mostY = Math.max(mostY, spans[at + 3]);
            }
        }
        if (leastX > mostX) {
            leastX = -DEFAULT_SLOPE;
            leastY = -DEFAULT_SLOPE;
            mostX = DEFAULT_SLOPE;
            mostY = DEFAULT_SLOPE;
        }
        boolean held = screen != null && screen.known();
        leastX = Math.max(leastX, held ? screen.leastX() : -MOST_SLOPE);
        leastY = Math.max(leastY, held ? screen.leastY() : -MOST_SLOPE);
        mostX = Math.max(Math.min(mostX, held ? screen.mostX() : MOST_SLOPE), leastX + LEAST_SPAN);
        mostY = Math.max(Math.min(mostY, held ? screen.mostY() : MOST_SLOPE), leastY + LEAST_SPAN);
    }

    /** The column a slope across falls in, held to the grid. */
    private int column(float slope) {
        return place(slope, leastX, mostX, columns);
    }

    /** The row a slope up falls in, held to the grid. */
    private int row(float slope) {
        return place(slope, leastY, mostY, rows);
    }

    private static int place(float slope, float least, float most, int count) {
        int at = (int) Math.floor((slope - least) / (most - least) * count);
        return Math.clamp(at, 0, count - 1);
    }

    int columns() {
        return columns;
    }

    int rows() {
        return rows;
    }

    /** The most lights a tile lists. */
    int capacity() {
        return capacity;
    }

    /** How many lights a tile lists, the tile numbered row after row. */
    int count(int tile) {
        return counts[tile];
    }

    /** The number of the {@code at}th light a tile lists. */
    int light(int tile, int at) {
        return lights[tile * capacity + at];
    }

    /** The grid's least slope across. */
    float leastX() {
        return leastX;
    }

    /** The grid's least slope up. */
    float leastY() {
        return leastY;
    }

    /** The grid's most slope across. */
    float mostX() {
        return mostX;
    }

    /** The grid's most slope up. */
    float mostY() {
        return mostY;
    }
}
