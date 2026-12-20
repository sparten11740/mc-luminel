package dev.luminel.render;

/**
 * A grid laid over the view slopes the lights reach, clipped to the screen where known. Each light covers one
 * rectangle of tiles, a ball's (a point or spot light's reach) only the tiles of each row its ellipse of slopes meets.
 * Slopes past the grid fall in its edge tiles, where the shader looks them up.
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
    /** Floats a light's ball takes: its middle across, up and in front, and its radius, 0 for none. */
    private static final int BALL_FLOATS = 4;
    /** How far past a row's slopes up a ball's are taken in it, against the floats' rounding, in view slopes. */
    private static final double ROW_SLACK = 1e-5;

    private final int columns;
    private final int rows;
    /** The lights added since the grid was last cleared: whether each reaches round the camera, and its rectangle. */
    private final boolean[] wholeScreen;
    private final float[] spans;
    private final float[] balls;
    private int added;
    private float leastX;
    private float leastY;
    private float mostX;
    private float mostY;

    /** Receives each light's inclusive rectangles of tiles, a ball's one a row, the lights in insertion order. */
    @FunctionalInterface
    interface Coverage {
        void cover(int light, int left, int right, int bottom, int top);
    }

    TileGrid(int columns, int rows, int mostLights) {
        this.columns = columns;
        this.rows = rows;
        wholeScreen = new boolean[mostLights];
        spans = new float[mostLights * SPAN_FLOATS];
        balls = new float[mostLights * BALL_FLOATS];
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
        int ball = added * BALL_FLOATS;
        balls[ball] = volume.ballX();
        balls[ball + 1] = volume.ballY();
        balls[ball + 2] = volume.ballDepth();
        balls[ball + 3] = volume.ballRadius();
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
            if (whole || balls[light * BALL_FLOATS + 3] <= 0F) {
                coverage.cover(light, firstColumn, lastColumn, firstRow, lastRow);
            } else {
                coverBall(coverage, light, firstColumn, lastColumn, firstRow, lastRow);
            }
        }
    }

    /**
     * Covers, row by row, the tiles a ball's slopes meet. Slopes (u, v) whose ray (u, v, 1), across, up and in front,
     * meets the ball (x, y, d, radius r) fill the ellipse (xu + yv + d)^2 >= k (u^2 + v^2 + 1), k = x^2 + y^2 + d^2 -
     * r^2. At a slope up v its slopes across lie between the roots in u; across a row's band of v the least lies at the
     * v of the ellipse's leftmost point held to the band, the most at its rightmost's.
     */
    private void coverBall(Coverage coverage, int light, int firstColumn, int lastColumn, int firstRow, int lastRow) {
        int at = light * SPAN_FLOATS;
        int ball = light * BALL_FLOATS;
        double x = balls[ball];
        double y = balls[ball + 1];
        double d = balls[ball + 2];
        double r = balls[ball + 3];
        double k = x * x + y * y + d * d - r * r;
        // Where the derivative of the ellipse's equation along v is 0, at the least and most slope across.
        double leftmostV = y * (x * spans[at] + d) / (k - y * y);
        double rightmostV = y * (x * spans[at + 2] + d) / (k - y * y);
        for (int row = firstRow; row <= lastRow; row++) {
            double low = row == 0 ? spans[at + 1] : Math.max(rowSlope(row) - ROW_SLACK, spans[at + 1]);
            double high = row == rows - 1 ? spans[at + 3] : Math.min(rowSlope(row + 1) + ROW_SLACK, spans[at + 3]);
            double leftV = Math.clamp(leftmostV, low, Math.max(low, high));
            double rightV = Math.clamp(rightmostV, low, Math.max(low, high));
            double left = across(x, y, d, k, leftV, -1);
            // Mostly both are held to one edge of the band, the row wholly above or below the ellipse's widest.
            double right = rightV == leftV ? (2 * x * (y * leftV + d)) / (k - x * x) - left
                : across(x, y, d, k, rightV, 1);
            int first = Math.max(column((float) (left - ROW_SLACK)), firstColumn);
            int last = Math.min(column((float) (right + ROW_SLACK)), lastColumn);
            coverage.cover(light, first, Math.max(first, last), row, row);
        }
    }

    /** The least (side -1) or most (1) slope across of a ball's ellipse (coverBall) at slope up v. */
    private static double across(double x, double y, double d, double k, double v, int side) {
        double a = x * x - k;
        double b = 2 * x * (y * v + d);
        double c = (y * v + d) * (y * v + d) - k * (v * v + 1);
        // a < 0 for a ball wholly in front of the eye.
        return (b + side * Math.sqrt(Math.max(b * b - 4 * a * c, 0))) / (-2 * a);
    }

    /** The slope up a row starts at. */
    private double rowSlope(int row) {
        return leastY + (mostY - leastY) * row / (double) rows;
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
