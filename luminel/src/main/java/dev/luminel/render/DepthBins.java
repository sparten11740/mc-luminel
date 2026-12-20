package dev.luminel.render;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * The view's depth cut into bins, each the set of the frame's lights whose reach meets its slab of depth, a bit a light
 * by its place in the lights' block: a pixel tries only the lights both its tile ({@link TiledLights}) and its depth's
 * bin hold, as a tile, a wedge from the eye to the horizon, holds lights at every depth. The bins widen with depth as
 * the tiles do, from about two blocks before the eye; a pixel past the last falls in it. Bins hold every light reaching
 * a place in their slab, so a light a pixel's bin leaves out lies past its reach there.
 */
final class DepthBins {
    /** How many bins the depth is cut into. */
    static final int COUNT = 32;
    /** Lights a word of a set holds, and the words a set of the most lights a frame takes. */
    static final int WORD_BITS = Integer.SIZE;
    static final int WORDS = LightBlocks.MAX_LIGHTS / WORD_BITS;
    /**
     * The depth, in blocks, the bins' edges grow from: bin {@code k} starts at {@code NEAR_DEPTH (2^(k / PER_DOUBLING)
     * - 1)}, so the first are about two blocks deep and the last start some 500 blocks off.
     */
    static final float NEAR_DEPTH = 16F;
    /** How many bins span each doubling of the depth past {@link #NEAR_DEPTH}'s. */
    static final float PER_DOUBLING = 6F;
    /** The bytes the frame's block holds them in: a row of four for their scale, then a set, of two rows, a bin. */
    static final int BYTES = 16 + COUNT * WORDS * Integer.BYTES;

    private final int[] words = new int[COUNT * WORDS];
    /** How many lights were added: the bins held whole hold every one. */
    private int lights;
    /** Whether every bin holds every light, as the play tests' control has it. */
    private boolean whole;

    /** Forgets the last frame's lights. */
    void clear() {
        Arrays.fill(words, 0);
        lights = 0;
    }

    /** Has every bin hold every light from the next frame, so a pixel tries every light its tile lists, or not. */
    void holdWhole(boolean whole) {
        this.whole = whole;
    }

    /**
     * Puts the light at that place in the lights' block in every bin from the one holding {@code nearDepth} to the one
     * holding {@code farDepth}, the depths in front of the camera, in blocks, its reach bounds.
     */
    void add(int light, float nearDepth, float farDepth) {
        int bit = 1 << (light % WORD_BITS);
        int word = light / WORD_BITS;
        int last = bin(farDepth);
        for (int bin = bin(nearDepth); bin <= last; bin++) {
            words[bin * WORDS + word] |= bit;
        }
        lights = Math.max(lights, light + 1);
    }

    /** The bin a depth in front of the camera, in blocks, falls in, as the shader works it out; 0 for none in front. */
    static int bin(float depth) {
        if (!(depth > 0F)) {
            return 0;
        }
        double edges = Math.log1p(depth / (double) NEAR_DEPTH) / Math.log(2) * PER_DOUBLING;
        return (int) Math.min(COUNT - 1, Math.floor(edges));
    }

    /** The depth in front of the camera a bin starts at, in blocks; a bin ends where the next starts. */
    static float start(int bin) {
        return (float) (NEAR_DEPTH * (Math.pow(2, bin / (double) PER_DOUBLING) - 1));
    }

    /** Whether every bin holds every light, as the play tests' control has it. */
    boolean whole() {
        return whole;
    }

    /** The lights a bin holds, a word of them, from 0. */
    int word(int bin, int word) {
        return whole ? firstLights(lights, word) : words[bin * WORDS + word];
    }

    /** A word, from 0, of the set of the first {@code count} lights of the lights' block. */
    static int firstLights(int count, int word) {
        int inWord = Math.clamp(count - word * WORD_BITS, 0, WORD_BITS);
        return inWord == WORD_BITS ? -1 : (1 << inWord) - 1;
    }

    /** How many bins hold any light, for the status. */
    int holding() {
        int holding = 0;
        for (int bin = 0; bin < COUNT; bin++) {
            boolean any = false;
            for (int word = 0; word < WORDS; word++) {
                any |= word(bin, word) != 0;
            }
            holding += any ? 1 : 0;
        }
        return holding;
    }

    /**
     * Writes the frame block's rows for the bins: (1 / {@link #NEAR_DEPTH}, {@link #PER_DOUBLING}, the last bin as
     * an int, {@code cells} as {@link TiledLights#cellsWord} gives it), then each bin's set, its eight words in two
     * rows.
     */
    void write(ByteBuffer into, int cells) {
        into.putFloat(1F / NEAR_DEPTH).putFloat(PER_DOUBLING).putInt(COUNT - 1).putInt(cells);
        for (int bin = 0; bin < COUNT; bin++) {
            for (int word = 0; word < WORDS; word++) {
                into.putInt(word(bin, word));
            }
        }
    }
}
