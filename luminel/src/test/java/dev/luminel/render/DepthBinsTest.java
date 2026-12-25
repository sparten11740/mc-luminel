package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.DrawnLight;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The view's depth cut into bins as the shader reads them: bins widening with depth, a light in every bin its reach
 * meets, every light in every bin while held whole, the frame block's rows where light_blocks.glsl reads them, and the
 * shader's walk over a set from any light on, its lowest bit found exactly, in the order of the lights' block.
 */
class DepthBinsTest {
    /** The rows of the frame's block the shader reads the bins and the lights standing in from, in bytes. */
    private static final int ROW_BYTES = 16;

    private final DepthBins bins = new DepthBins();

    @Test
    void theBinsWidenWithDepthFromAboutTwoBlocks() {
        assertEquals(0, DepthBins.bin(-5F), "behind the eye");
        assertEquals(0, DepthBins.bin(0F));
        assertEquals(0, DepthBins.bin(1.9F));
        assertEquals(1, DepthBins.bin(2F), "the first bin about two blocks deep");
        assertEquals(DepthBins.COUNT - 1, DepthBins.bin(5000F), "far past the last edge, the last bin");
        float lastEdge = edge(DepthBins.COUNT - 1);
        assertTrue(lastEdge > 400F && lastEdge < 600F, "the last bin starts some 500 blocks off: " + lastEdge);
        int before = 0;
        for (float depth = 0F; depth < 700F; depth += 0.05F) {
            int bin = DepthBins.bin(depth);
            assertTrue(bin == before || bin == before + 1, "no bin skipped at " + depth);
            before = bin;
        }
        assertTrue(edge(13) - edge(12) > 4 * (edge(1) - edge(0)), "a bin 50 blocks off far deeper than the first");
    }

    @Test
    void aLightIsInEveryBinItsReachMeetsAndNoOther() {
        bins.add(3, 10F, 30F);
        bins.add(40, -4F, 6F);
        for (int bin = 0; bin < DepthBins.COUNT; bin++) {
            boolean meets = edge(bin + 1) > 10F && edge(bin) <= 30F;
            assertEquals(meets, (bins.word(bin, 0) & 1 << 3) != 0, "the first light in bin " + bin);
            assertEquals(edge(bin) <= 6F, (bins.word(bin, 1) & 1 << 8) != 0, "the second, behind the eye, in " + bin);
        }
    }

    @Test
    void heldWholeEveryBinHoldsEveryLight() {
        bins.add(0, 10F, 12F);
        bins.add(36, 100F, 120F);
        bins.holdWhole(true);
        for (int bin = 0; bin < DepthBins.COUNT; bin++) {
            assertEquals(-1, bins.word(bin, 0));
            assertEquals((1 << 5) - 1, bins.word(bin, 1), "lights 32 to 36");
            assertEquals(0, bins.word(bin, 2));
        }
        assertEquals(DepthBins.COUNT, bins.holding());
        bins.holdWhole(false);
        assertEquals(1, bins.word(DepthBins.bin(11F), 0), "back to its own bins");
        assertEquals(0, bins.word(DepthBins.bin(50F), 0));
    }

    @Test
    void theFirstLightsOfTheBlockFillTheirWords() {
        assertEquals(0, DepthBins.firstLights(0, 0));
        assertEquals(0b111, DepthBins.firstLights(3, 0));
        assertEquals(-1, DepthBins.firstLights(40, 0));
        assertEquals(0xFF, DepthBins.firstLights(40, 1));
        assertEquals(0, DepthBins.firstLights(40, 2));
        assertEquals(-1, DepthBins.firstLights(LightBlocks.MAX_LIGHTS, DepthBins.WORDS - 1));
    }

    @Test
    void theShaderFindsAPixelsBinAsTheyAreWritten() {
        bins.add(7, 20F, 21F);
        ByteBuffer rows = ByteBuffer.allocate(DepthBins.BYTES).order(ByteOrder.nativeOrder());
        bins.write(rows, 0);
        assertEquals(DepthBins.BYTES, rows.position());
        float scale = rows.getFloat(0);
        float perDoubling = rows.getFloat(4);
        int last = rows.getInt(8);
        assertEquals(DepthBins.COUNT - 1, last);
        for (float depth = 0.05F; depth < 800F; depth *= 1.01F) {
            int bin = Math.clamp((int) (log2(1F + depth * scale) * perDoubling), 0, last);
            assertEquals(DepthBins.bin(depth), bin, "at " + depth);
        }
        int bin = DepthBins.bin(20.5F);
        assertEquals(1 << 7, rows.getInt(ROW_BYTES + bin * DepthBins.WORDS * Integer.BYTES), "the light's bin");
    }

    @Test
    void theShaderReadsTheFrameBlocksRowsWhereTheyAreWritten() throws IOException {
        String blocks = shader("light_blocks.glsl");
        int binsRow = 192 / ROW_BYTES;
        int standingInRow = binsRow + DepthBins.BYTES / ROW_BYTES;
        assertTrue(blocks.contains("#define LUMINEL_BINS_ROW " + binsRow + "\n"), "after the mask's row");
        assertTrue(blocks.contains("#define LUMINEL_STANDING_IN_ROW " + standingInRow + "\n"), "after the bins");
        assertTrue(blocks.contains("#define FRAME_ROWS " + LightBlocks.FRAME_BYTES / ROW_BYTES + "\n"));
        int partsRow = (LightBlocks.FRAME_BYTES - LightBlocks.MASKS_BYTES - LightBlocks.MASKED_BYTES
            - LightBlocks.SOURCES_BYTES - LightBlocks.COUNTS_BYTES
            - LightBlocks.BOXES_BYTES - LightBlocks.PARTS_BYTES) / ROW_BYTES;
        int boxesRow = partsRow + LightBlocks.PARTS_BYTES / ROW_BYTES;
        int countsRow = boxesRow + LightBlocks.BOXES_BYTES / ROW_BYTES;
        assertTrue(blocks.contains("#define LUMINEL_PARTS_ROW " + partsRow + "\n"), "the lights' parts");
        assertTrue(blocks.contains("#define LUMINEL_BOXES_ROW " + boxesRow + "\n"), "the lights' stand-in boxes");
        assertTrue(blocks.contains("#define LUMINEL_COUNTS_ROW " + countsRow + "\n"), "the lights' counts");
        assertTrue(blocks.contains("#define LUMINEL_SOURCES_ROW " + (countsRow + LightBlocks.COUNTS_BYTES / ROW_BYTES)
            + "\n"), "the lights' blocks aboard a ship, last");
        assertTrue(blocks.contains("const float LUMINEL_PART_STEPS = " + DrawnLight.PART_STEPS + ".0;"));
        assertTrue(blocks.contains("    int bits = Frame[LUMINEL_PARTS_ROW + word / 4][word - word / 4 * 4];\n"
            + "    return float((bits >> (light - word * 4) * 8) & 255) / LUMINEL_PART_STEPS;\n"),
            "a light's part read as LightBlocksTest.partRead reads it");
        assertTrue(blocks.contains("const int LUMINEL_WORD_BITS = " + DepthBins.WORD_BITS + ";"));
        assertTrue(blocks.contains("#define LUMINEL_SET_ROWS " + DepthBins.WORDS / 4 + "\n"), "a set's rows of four");
        assertTrue(shader("lighting.glsl").contains("const int LUMINEL_TILE_ROW = " + TiledLights.WIDTH + ";"));
    }

    @Test
    void theLowestBitIsFoundExactlyAtEveryPlace() throws IOException {
        assertTrue(shader("lighting.glsl").contains(
            "    return ((floatBitsToInt(float(bits & -bits)) >> 23) & 255) - 127;"), "the shader's, as pinned here");
        for (int place = 0; place < Integer.SIZE; place++) {
            assertEquals(place, lowestBit(1 << place));
            assertEquals(place, lowestBit(-1 << place), "with every bit above it set");
        }
        Random random = new Random(7);
        for (int word = 0; word < 10_000; word++) {
            int bits = random.nextInt() | 1 << random.nextInt(Integer.SIZE);
            assertEquals(Integer.numberOfTrailingZeros(bits), lowestBit(bits));
        }
    }

    @Test
    void theShadersWalkOverASetTriesItsLightsInOrder() throws IOException {
        String blocks = shader("light_blocks.glsl");
        assertTrue(blocks.contains("        bits &= -1 << (from - word * LUMINEL_WORD_BITS);"), "the shader's mask");
        assertTrue(shader("depth_lights.glsl").contains(
            "        for (int bits = luminelWordFrom(lights, word, first); bits != 0; bits &= bits - 1) {"),
            "the shader's walk, as pinned here");
        Random random = new Random(11);
        for (int round = 0; round < 200; round++) {
            int[] set = new int[DepthBins.WORDS];
            List<Integer> lights = new ArrayList<>();
            fillAtRandom(random, round % 7 + 2, set, lights);
            int from = random.nextInt(LightBlocks.MAX_LIGHTS);
            assertEquals(lights.stream().filter(light -> light >= from).toList(), walk(set, from));
        }
    }

    /** Puts each light in the set one time in {@code odds}, at random, and lists those put in. */
    private static void fillAtRandom(Random random, int odds, int[] set, List<Integer> lights) {
        for (int light = 0; light < LightBlocks.MAX_LIGHTS; light++) {
            if (random.nextInt(odds) == 0) {
                set[light / Integer.SIZE] |= 1 << light % Integer.SIZE;
                lights.add(light);
            }
        }
    }

    /** Where bin {@code k} starts, in blocks in front of the camera. */
    private static float edge(int bin) {
        return (float) (DepthBins.NEAR_DEPTH * (Math.pow(2, bin / DepthBins.PER_DOUBLING) - 1));
    }

    private static float log2(float value) {
        return (float) (Math.log(value) / Math.log(2));
    }

    /** A pin of lighting.glsl's luminelLowestBit: the lowest bit alone, as a float, its exponent read off its bits. */
    private static int lowestBit(int bits) {
        return ((Float.floatToRawIntBits((float) (bits & -bits)) >> 23) & 255) - 127;
    }

    /**
     * A pin of the shader's walk over a set from a light on (light_blocks.glsl's luminelWordFrom and the loops of
     * depth_lights.glsl): word by word, each word's lowest bit taken and cleared in turn.
     */
    private static List<Integer> walk(int[] set, int from) {
        List<Integer> walked = new ArrayList<>();
        for (int word = from / Integer.SIZE; word < DepthBins.WORDS; word++) {
            int bits = set[word];
            if (word == from / Integer.SIZE) {
                bits &= -1 << (from - word * Integer.SIZE);
            }
            for (; bits != 0; bits &= bits - 1) {
                walked.add(word * Integer.SIZE + lowestBit(bits));
            }
        }
        return walked;
    }

    @Test
    void aLightWithABoxIsMeasuredAsFarAsTheShaderMeasuresTheBoxsReach() throws IOException {
        assertTrue(shader("occlusion.glsl").contains("const float LUMINEL_VOLUME_LIFT = 0.5 - 1.0 / 64.0;\n"));
        assertEquals(0.5F - 1F / 64F, LightVolume.BOB_MARGIN + LightBlocks.BOX_SLACK,
            "the ball's margin and the slack");
    }

    /** An include of the light shaders, as the jar holds it. */
    static String shader(String name) throws IOException {
        try (InputStream in = DepthBinsTest.class.getResourceAsStream("/assets/luminel/shaders/include/" + name)) {
            assertNotNull(in, name + " is in the jar");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
