package dev.luminel.render;

/**
 * A grid laid over the view slopes the lights reach, clipped to the screen where known. Each light covers one
 * rectangle of tiles. Slopes past the grid fall in its edge tiles, where the shader looks them up.
 */
class TileGrid {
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
    /** The lights added since the grid was last cleared: whether each reaches round the camera, and its rectangle. */
    private final boolean[] wholeScreen;
    private final float[] spans;
    private int added;
    private float leastX;
    private float leastY;
    private float mostX;
    private float mostY;

    /** Receives one inclusive rectangle per light in insertion order. */
    @FunctionalInterface
    interface Coverage {
        void cover(int light, int left, int right, int bottom, int top);
    }

    TileGrid(int columns, int rows, int mostLights) {
        this.columns = columns;
        this.rows = rows;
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

    /** Lays out the lights once, clipping to the screen where known. */
    final void lay(ScreenBounds screen, Coverage coverage) {
        frame(screen);
        for (int light = 0; light < added; light++) {
            int at = light * SPAN_FLOATS;
            boolean whole = wholeScreen[light];
            int firstColumn = whole ? 0 : column(spans[at]);
            int lastColumn = whole ? columns - 1 : column(spans[at + 2]);
            int firstRow = whole ? 0 : row(spans[at + 1]);
            int lastRow = whole ? rows - 1 : row(spans[at + 3]);
            coverage.cover(light, firstColumn, lastColumn, firstRow, lastRow);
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
