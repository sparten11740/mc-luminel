package dev.luminel.render;

import java.nio.ByteBuffer;

/**
 * A frame's lights laid out for a renderer that draws them all with one quad, each pixel looking up the lights that can
 * reach it: the lights reaching round the camera, which every pixel tests, come first in the lights' block, and the
 * others are listed tile by tile ({@link LightTiles}) in a texture, so that a pixel rebuilds its position and its
 * normal once however many lights crowd it and tests only the lights whose part of the screen meets its tile. Drawn one
 * quad to a crowd of lights instead, a pixel under several quads rebuilt them once for each, which was most of what a
 * grid of lights seen from above cost. The texture is RGBA8, {@link #WIDTH} texels a row, read row after row: a texel
 * for each tile first, holding where its list starts among the entries (red the low byte, green the high) and how many
 * lights it lists (blue the low byte, alpha the high), then the entries, a texel each, red the light's place in the
 * lights' block. One is kept from frame to frame, so that a frame makes nothing new.
 */
public final class TiledLights {
    /** Texels a row of the texture. */
    public static final int WIDTH = 256;
    /** The tile grid's columns and rows: a tile about sixty pixels square when the grid covers a 1080p screen. */
    public static final int COLUMNS = 32;
    public static final int ROWS = 18;
    /** The texture's rows: the tiles' texels and every light listed in every tile. */
    public static final int HEIGHT = (COLUMNS * ROWS * (1 + LightBlocks.MAX_LIGHTS) + WIDTH - 1) / WIDTH;
    /** Bytes a texel. */
    public static final int TEXEL_BYTES = 4;
    /** The texture's bytes. */
    public static final int BYTES = WIDTH * HEIGHT * TEXEL_BYTES;
    /** What a byte holds at most, into which a 16-bit number is split. */
    private static final int BYTE = 0xFF;

    private final LightTiles tiles = new LightTiles(COLUMNS, ROWS, LightBlocks.MAX_LIGHTS, LightBlocks.MAX_LIGHTS);
    /** How many lights reach round the camera, the first in the lights' block. */
    private int roundCamera;
    /** How many lights are listed by tile, which come after those in the lights' block. */
    private int listed;
    /** The rectangle of view slopes holding every listed light's, and the farthest depth any of them is set up at. */
    private float leastX;
    private float leastY;
    private float mostX;
    private float mostY;
    private float depth;

    /** Forgets the last frame's lights. */
    public void clear() {
        tiles.clear();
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

    /** Lists each light in the tiles it reaches, once every light is added. */
    public void lay() {
        tiles.lay();
    }

    /** How many lights were added, those reaching round the camera and those listed. */
    public int lights() {
        return roundCamera + listed;
    }

    /**
     * Writes the quad's block, two vec4s as {@code luminel:lighting.glsl} packs them: over the whole screen when a
     * light reaches round the camera, else over the rectangle holding every listed light's, set up as far off as the
     * farthest of them reaches, which keeps it round all of them when the view bobbing moves the eye, as
     * {@link LightVolume} says.
     */
    public void writeQuad(ByteBuffer into) {
        boolean whole = roundCamera > 0;
        into.putFloat(whole ? 0F : leastX).putFloat(whole ? 0F : leastY).putFloat(whole ? 0F : mostX)
            .putFloat(whole ? 0F : mostY);
        into.putFloat(depth).putFloat(whole ? 1F : 0F).putFloat(1F).putFloat(0F);
    }

    /**
     * Writes what the light shader looks a pixel's tile up by, three rows of four after the frame's own: the grid's
     * rectangle of view slopes (least x, least y, most x, most y); the rectangle holding every listed light's, outside
     * which a pixel looks nothing up, its least above its most when no light is listed; and, as ints, the grid's
     * columns and rows, how many lights reach round the camera, and the texel the entries start at.
     */
    public void writeFrame(ByteBuffer into) {
        into.putFloat(tiles.leastX()).putFloat(tiles.leastY()).putFloat(tiles.mostX()).putFloat(tiles.mostY());
        if (listed == 0) {
            into.putFloat(1F).putFloat(1F).putFloat(-1F).putFloat(-1F);
        } else {
            into.putFloat(leastX).putFloat(leastY).putFloat(mostX).putFloat(mostY);
        }
        into.putInt(COLUMNS).putInt(ROWS).putInt(roundCamera).putInt(COLUMNS * ROWS);
    }

    /**
     * Writes the texture's texels from the buffer's position on, as many whole rows as the tiles and their lists
     * take; how many rows those are.
     */
    public int writeTexture(ByteBuffer into) {
        int start = into.position();
        int entries = 0;
        for (int tile = 0; tile < COLUMNS * ROWS; tile++) {
            int count = tiles.count(tile);
            into.put((byte) (entries & BYTE)).put((byte) (entries >>> Byte.SIZE)).put((byte) (count & BYTE))
                .put((byte) (count >>> Byte.SIZE));
            entries += count;
        }
        for (int tile = 0; tile < COLUMNS * ROWS; tile++) {
            writeList(into, tile);
        }
        int rows = (COLUMNS * ROWS + entries + WIDTH - 1) / WIDTH;
        int end = start + rows * WIDTH * TEXEL_BYTES;
        while (into.position() < end) {
            into.put((byte) 0);
        }
        return rows;
    }

    /** Writes a tile's entries, each light's place in the lights' block, after the lights reaching round the camera. */
    private void writeList(ByteBuffer into, int tile) {
        for (int at = 0; at < tiles.count(tile); at++) {
            into.put((byte) (roundCamera + tiles.light(tile, at))).put((byte) 0).put((byte) 0).put((byte) 0);
        }
    }
}
