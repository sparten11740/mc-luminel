package dev.luminel.render;

import java.util.Arrays;

/** The shader pack's ordered light lists, capped independently for each tile. */
final class LightTiles extends TileGrid {
    private final Coverage coverage = this::cover;
    private final int capacity;
    /** How many lights each tile lists, by tile, row after row. */
    private final int[] counts;
    /** The lights each tile lists, {@link #capacity} places a tile, by their number in the order they came. */
    private final int[] lights;

    LightTiles(int columns, int rows, int capacity, int mostLights) {
        super(columns, rows, mostLights);
        this.capacity = capacity;
        counts = new int[columns * rows];
        lights = new int[columns * rows * capacity];
    }

    /** Lays the grid over the lights' rectangles and lists each light in the tiles it reaches, while they have room. */
    void lay() {
        lay(null);
    }

    void lay(ScreenBounds screen) {
        Arrays.fill(counts, 0);
        lay(screen, coverage);
    }

    private void cover(int light, int firstColumn, int lastColumn, int firstRow, int lastRow) {
        for (int row = firstRow; row <= lastRow; row++) {
            listAlong(light, row, firstColumn, lastColumn);
        }
    }

    /** Lists a light in the tiles of a row from one column to another, those with room. */
    private void listAlong(int light, int row, int firstColumn, int lastColumn) {
        for (int column = firstColumn; column <= lastColumn; column++) {
            int tile = row * columns() + column;
            if (counts[tile] < capacity) {
                lights[tile * capacity + counts[tile]++] = light;
            }
        }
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
}
