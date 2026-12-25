package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.IntBinaryOperator;
import org.junit.jupiter.api.Test;

/** A mask's image as its slot holds it: times its alpha, scaled down, repeated past its edges and with its mips. */
class MaskLevelsTest {
    private static final int SIDE = MaskLevels.SIDE;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;

    private static MaskLevels levels(int width, int height, IntBinaryOperator argb) {
        int[] pixels = new int[width * height];
        for (int at = 0; at < pixels.length; at++) {
            pixels[at] = argb.applyAsInt(at % width, at / width);
        }
        return MaskLevels.of(new MaskLevels.Pixels(width, height, pixels));
    }

    private static void assertTexel(int rgba, MaskLevels levels, int level, int x, int y) {
        assertEquals(Integer.toHexString(rgba),
            Integer.toHexString(levels.texels()[level][y * (SIDE >> level) + x]), "level " + level);
    }

    @Test
    void anImageKeepsItsPlaceTimesItsAlphaAndIsRepeatedPastItsEdges() {
        int[] pixels = {0xFF102030, 0x80FF8040, 0x00FFFFFF, WHITE};
        MaskLevels corners = levels(2, 2, (x, y) -> pixels[y * 2 + x]);
        assertEquals(2, corners.width());
        assertEquals(2, corners.height());
        assertTexel(0x102030FF, corners, 0, 0, 0);
        assertTexel(0x804020FF, corners, 0, 1, 0);
        assertTexel(0x000000FF, corners, 0, 0, 1);
        assertTexel(0x804020FF, corners, 0, SIDE - 1, 0);
        assertTexel(0x000000FF, corners, 0, 0, SIDE - 1);
        assertTexel(WHITE, corners, 0, SIDE - 1, SIDE - 1);
    }

    @Test
    void eachMipIsTheMeanOfFourDownToOneTexel() {
        MaskLevels halves = levels(SIDE, SIDE, (x, y) -> x < SIDE / 2 ? WHITE : BLACK);
        assertTexel(WHITE, halves, 7, 0, 0);
        assertTexel(0x000000FF, halves, 7, 1, 0);
        assertTexel(0x808080FF, halves, 8, 0, 0);
        assertEquals(9, halves.texels().length);
        MaskLevels stripes = levels(SIDE, SIDE, (x, y) -> x % 2 == 0 ? 0xFF00FF00 : BLACK);
        assertTexel(0x008000FF, stripes, 1, 5, 9);
        assertTexel(0x008000FF, stripes, 8, 0, 0);
        assertTexel(WHITE, levels(3, 5, (x, y) -> WHITE), 8, 0, 0);
    }

    @Test
    void anImageLongerThanASlotIsScaledDownToItKeepingItsShape() {
        MaskLevels wide = levels(SIDE * 4, 6, (x, y) -> x % 4 == 0 ? WHITE : x / 4 == 9 ? 0xFFFF0000 : 0);
        assertEquals(SIDE, wide.width());
        assertEquals(2, wide.height(), "a quarter of six rows, rounded");
        assertTexel(0x404040FF, wide, 0, 8, 0);
        assertTexel(0xFF4040FF, wide, 0, 9, 1);
        MaskLevels thin = levels(1, SIDE * 3 / 2, (x, y) -> y < SIDE * 3 / 4 ? WHITE : BLACK);
        assertEquals(1, thin.width(), "never below one");
        assertTexel(WHITE, thin, 0, 0, SIDE / 2 - 1);
        assertTexel(0x000000FF, thin, 0, 0, SIDE / 2);
    }

    @Test
    void anImageLettingNoLightThroughSaysSo() {
        assertTrue(levels(8, 8, (x, y) -> x < 4 ? BLACK : 0x00FFFFFF).dark(), "a black shape on nothing");
        assertFalse(levels(8, 8, (x, y) -> x + y == 0 ? 0xFF010000 : BLACK).dark());
    }
}
