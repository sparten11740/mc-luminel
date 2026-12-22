package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Which pixels our renderer shades: by default about as many rows as 1080p's at every 2nd, whatever the window's size
 * or shape; and how the shader finds and weighs the kept pixels round a pixel, worked out here as it does.
 */
class LightDetailTest {
    /** The longest side of a screen the shader's division is tried over, in pixels: 16K. */
    private static final int LONGEST_SIDE = 15360;
    private static final int[] SPACINGS = {2, 3, 4};

    @Test
    void autoKeepsAboutAsManyRowsAs1080pDoes() {
        int[][] spacings = {{854, 480, 2}, {1280, 720, 2}, {1600, 900, 2}, {1920, 1080, 2}, {1920, 1200, 2},
            {2304, 1296, 2}, {2312, 1300, 3},
            {2560, 1440, 3}, {2560, 1600, 3}, {2880, 1800, 3}, {3456, 2234, 4}, {3840, 2160, 4}, {3840, 2054, 4},
            {7680, 4320, 4}};
        for (int[] window : spacings) {
            assertEquals(window[2], LightDetail.AUTO.spacing(window[0], window[1]), window[0] + "x" + window[1]);
        }
    }

    @Test
    void autoGoesByTheShorterSideOfAWideOrHighWindow() {
        int[][] spacings = {{2560, 1080, 2}, {3440, 1440, 3}, {5120, 1440, 3}, {5120, 2160, 4}, {1080, 1920, 2},
            {1440, 2560, 3}, {1920, 2160, 4}, {1280, 1440, 2}, {1, 1, 2}};
        for (int[] window : spacings) {
            assertEquals(window[2], LightDetail.AUTO.spacing(window[0], window[1]), window[0] + "x" + window[1]);
        }
    }

    @Test
    void autoKeepsTheLinesNearest540AndNeverCoarsensAsAWindowShrinks() {
        int before = 0;
        for (int side = 1; side <= LONGEST_SIDE; side++) {
            int spacing = LightDetail.AUTO.spacing(2 * side, side);
            int misses = Math.abs(LightDetail.kept(side, spacing) - 540);
            for (int other : SPACINGS) {
                assertTrue(misses <= Math.abs(LightDetail.kept(side, other) - 540), side + " rows by " + other);
            }
            assertTrue(side < 864 || LightDetail.kept(side, spacing) >= 432, side + " rows");
            assertTrue(spacing >= before, side + " rows");
            before = spacing;
        }
    }

    @Test
    void aDetailHeldIsThatSpacingAtEverySize() {
        for (int side : new int[] {1, 1080, 4320}) {
            assertEquals(1, LightDetail.FULL.spacing(side, side));
            assertEquals(2, LightDetail.HALF.spacing(side, side));
            assertEquals(3, LightDetail.THIRD.spacing(side, side));
            assertEquals(4, LightDetail.QUARTER.spacing(side, side));
        }
    }

    @Test
    void theOldSettingsWordsStandForWhatTheyDrew() {
        assertEquals(Optional.of(LightDetail.AUTO), LightDetail.ofHalfWord("auto"));
        assertEquals(Optional.of(LightDetail.HALF), LightDetail.ofHalfWord("on"));
        assertEquals(Optional.of(LightDetail.FULL), LightDetail.ofHalfWord("off"));
        assertEquals(Optional.empty(), LightDetail.ofHalfWord("third"));
        assertEquals("on", LightDetail.QUARTER.halfWord(), "the status's word where fewer pixels are held");
    }

    /** The shader divides a pixel by the spacing in floats, which must find the kept pixel before it every time. */
    @Test
    void theShadersDivisionFindsTheKeptPixelBefore() {
        for (int spacing : SPACINGS) {
            float share = 1F / spacing;
            // GLSL lets a division be 2.5 units in the last place off.
            assertDivides(spacing, share - 3 * Math.ulp(share));
            assertDivides(spacing, share);
            assertDivides(spacing, share + 3 * Math.ulp(share));
        }
    }

    private static void assertDivides(int spacing, float share) {
        for (int pixel = 0; pixel < LONGEST_SIDE; pixel++) {
            assertEquals(pixel / spacing, (int) ((pixel + 0.5F) * share), pixel + " by " + spacing);
        }
    }

    @Test
    void theKeptPixelsRoundAPixelWeighByTheirDistance() {
        for (int spacing : SPACINGS) {
            for (int past = 0; past < spacing; past++) {
                assertEquals(spacing, near(spacing, 0, past) + near(spacing, 1, past));
                assertTrue(near(spacing, 0, past) > 0, "the one before always counts, so the target's last pixels,"
                    + " with none after them, take its light");
                assertEquals(past, near(spacing, 1, past), "the nearer the one after, the more it counts");
            }
        }
        assertEquals(near(2, 0, 1), near(2, 1, 1), "at every 2nd, all round a pixel alike");
    }

    @Test
    void theTargetHoldsTheLastPixelsOfASideOfAnyLength() {
        for (int spacing : SPACINGS) {
            for (int side = 1; side < 100; side++) {
                int last = LightDetail.kept(side, spacing) - 1;
                assertTrue(last * spacing < side && side <= (last + 1) * spacing, side + " by " + spacing);
            }
        }
        assertEquals(960, LightDetail.kept(1919, 2), "as half the size rounded up");
    }

    @Test
    void theShaderDividesAndWeighsSo() throws IOException {
        String shader = shaderInclude("depth_lights.glsl");
        String blocks = shaderInclude("light_blocks.glsl");
        assertTrue(blocks.contains("#define LUMINEL_SPACING_SHIFT " + LightBlocks.SPACING_SHIFT + "\n"));
        assertTrue(LightBlocks.OWN_SHADED < 1 << LightBlocks.SPACING_SHIFT, "past every bit of what the scene holds");
        assertTrue(shader.contains("ivec2 base = ivec2((vec2(pixel) + 0.5) * (1.0 / float(spacing)));"));
        assertTrue(shader.contains("ivec2 near = abs(spacing * (1 - offset) - past);"));
    }

    /** A kept pixel's weight on one axis: offset 0 for the one before a pixel, 1 after, {@code past} pixels past it. */
    private static int near(int spacing, int offset, int past) {
        return Math.abs(spacing * (1 - offset) - past);
    }

    private static String shaderInclude(String name) throws IOException {
        try (InputStream in = LightDetailTest.class.getResourceAsStream("/assets/luminel/shaders/include/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
