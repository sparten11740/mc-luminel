package dev.luminel.render;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * A frame's lights laid out for a renderer that draws them all with one quad: the lights reaching round the camera
 * come first in the lights' block, and the others are listed tile by tile ({@link TileGrid}), and every light in the
 * bins of depth its reach meets ({@link DepthBins}), so a pixel tests only the lights both its tile and its depth's bin
 * hold. Each is a set of the lights, a bit a light by its place in the lights' block, in words of 32: a tile's in a
 * texture, RGBA8, a texel a word, low byte in red, a tile's {@link DepthBins#WORDS} words side by side and a row of
 * tiles a row; the bins' sets, and that of the lights standing in, in the frame's block.
 */
public final class TiledLights {
    /** The tile grid's columns and rows: a tile about sixty pixels square when the grid covers a 1080p screen. */
    public static final int COLUMNS = 32;
    public static final int ROWS = 18;
    /** Texels a row of the texture: a row of tiles. */
    public static final int WIDTH = COLUMNS * DepthBins.WORDS;
    /** The texture's rows. */
    public static final int HEIGHT = ROWS;
    /** Bytes a texel. */
    public static final int TEXEL_BYTES = 4;
    /** The texture's bytes. */
    public static final int BYTES = WIDTH * HEIGHT * TEXEL_BYTES;
    /**
     * The frame block's bytes past the mask's row ({@link LightBlocks#writeFrame}): the bins' and the set of the
     * lights standing in, two rows of four ints.
     */
    public static final int BINS_BYTES = DepthBins.BYTES + DepthBins.WORDS * Integer.BYTES;

    private final TileGrid tiles = new TileGrid(COLUMNS, ROWS, LightBlocks.MAX_LIGHTS);
    private final TileGrid.Coverage coverage = this::cover;
    /**
     * The lights whose tiles along a row start, and end, at each tile, a bit a light by tile and word: a light covers
     * one span of each of its rows, so a tile holds its bit from the span's start through its end.
     */
    private final int[] starts = new int[COLUMNS * ROWS * DepthBins.WORDS];
    private final int[] ends = new int[COLUMNS * ROWS * DepthBins.WORDS];
    private final DepthBins bins = new DepthBins();
    /** The lights placed standing in, a bit a light, as {@code luminelStandsIn} tells them by their color. */
    private final int[] standingIn = new int[DepthBins.WORDS];
    /** The words of the lights reaching round the camera, which every tile holds, and every tile's, as written. */
    private final int[] roundCameraWords = new int[DepthBins.WORDS];
    private final int[] tileWords = new int[COLUMNS * ROWS * DepthBins.WORDS];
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
        bins.clear();
        Arrays.fill(standingIn, 0);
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
        if (standsIn) {
            standingIn[light / DepthBins.WORD_BITS] |= 1 << (light % DepthBins.WORD_BITS);
        }
    }

    /** Has every bin hold every light from the next frame, so a pixel tries every light its tile lists, or not. */
    public void holdBinsWhole(boolean whole) {
        bins.holdWhole(whole);
    }

    /** How many of the bins hold any light this frame, for the status. */
    public int binsHolding() {
        return bins.holding();
    }

    /** Lists each light in the tiles it reaches, once every light is added, over the screen where it is known. */
    public void lay(ScreenBounds screen) {
        Arrays.fill(starts, 0);
        Arrays.fill(ends, 0);
        tiles.lay(screen, coverage);
    }

    private void cover(int listedIndex, int left, int right, int bottom, int top) {
        int light = roundCamera + listedIndex;
        int word = light / DepthBins.WORD_BITS;
        int bit = 1 << (light % DepthBins.WORD_BITS);
        for (int row = bottom; row <= top; row++) {
            starts[(row * COLUMNS + left) * DepthBins.WORDS + word] |= bit;
            ends[(row * COLUMNS + right) * DepthBins.WORDS + word] |= bit;
        }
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
        bins.write(into);
        for (int word : standingIn) {
            into.putInt(word);
        }
    }

    /**
     * Writes the texture's texels from the buffer's position on, every tile's set: the lights reaching round the camera
     * and those it lists; how many rows those are.
     */
    public int writeTexture(ByteBuffer into) {
        for (int word = 0; word < DepthBins.WORDS; word++) {
            roundCameraWords[word] = DepthBins.firstLights(roundCamera, word);
        }
        for (int row = 0; row < ROWS; row++) {
            writeRow(row);
        }
        into.slice().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(tileWords);
        into.position(into.position() + BYTES);
        return HEIGHT;
    }

    private void writeRow(int row) {
        int rowStart = row * COLUMNS * DepthBins.WORDS;
        for (int word = 0; word < DepthBins.WORDS; word++) {
            int within = 0;
            for (int at = rowStart + word; at < rowStart + COLUMNS * DepthBins.WORDS; at += DepthBins.WORDS) {
                within |= starts[at];
                tileWords[at] = roundCameraWords[word] | within;
                within &= ~ends[at];
            }
        }
    }
}
