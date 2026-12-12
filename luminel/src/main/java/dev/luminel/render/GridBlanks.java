package dev.luminel.render;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Clears recycled sections as rectangles. Each row names its columns with a bit each, so moving a section along
 * x clears a single vertical strip and a teleport clears the whole texture in one write.
 */
final class GridBlanks {
    private static final int WIDTH = GameLightGrid.SECTION_TEXELS_WIDE;
    private static final int HEIGHT = GameLightGrid.SECTION_TEXELS_HIGH;
    private static final ByteBuffer DARK = ByteBuffer.allocateDirect(GameLightGrid.TEXTURE_WIDTH
        * GameLightGrid.TEXTURE_HEIGHT * GameLightGrid.TEXEL_BYTES);
    private final int[] rows = new int[GameLightGrid.TEXTURE_HEIGHT / HEIGHT];

    static void whole(GameLightGrid.Upload texture) {
        texture.rectangle(0, 0, GameLightGrid.TEXTURE_WIDTH, GameLightGrid.TEXTURE_HEIGHT, DARK.duplicate());
    }

    void add(int x, int y, int z) {
        rows[GameLightGrid.textureY(y, z) / HEIGHT] |= 1 << (GameLightGrid.textureX(x) / WIDTH);
    }

    /** Combines adjacent rows with identical runs of columns. */
    void write(GameLightGrid.Upload texture, GameLightGrid.Upload mirror) {
        int start = 0;
        while (start < rows.length) {
            int end = start + 1;
            while (end < rows.length && rows[end] == rows[start]) {
                end++;
            }
            writeRuns(texture, mirror, rows[start], start * HEIGHT, (end - start) * HEIGHT);
            start = end;
        }
        Arrays.fill(rows, 0);
    }

    private static void writeRuns(GameLightGrid.Upload texture, GameLightGrid.Upload mirror, int columns, int y,
        int height) {
        while (columns != 0) {
            int first = Integer.numberOfTrailingZeros(columns);
            int count = Integer.numberOfTrailingZeros(~(columns >>> first));
            int x = first * WIDTH;
            int width = count * WIDTH;
            int bytes = width * height * GameLightGrid.TEXEL_BYTES;
            texture.rectangle(x, y, width, height, DARK.slice(0, bytes));
            if (mirror != null) {
                mirror.rectangle(x, y, width, height, DARK.slice(0, bytes));
            }
            columns = withoutFirstRun(columns);
        }
    }

    /** Adding the lowest set bit carries through its whole run, including a run of all 32 bits. */
    static int withoutFirstRun(int columns) {
        return columns & (columns + Integer.lowestOneBit(columns));
    }
}
