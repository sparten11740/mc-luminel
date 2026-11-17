package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The tint of glass from its sprite's mean colour and alpha: a coloured glass keeps its full hue at about its own
 * brightness, a dark one dims, a white one changes little.
 */
class GlassTintsTest {
    /** Vanilla stained glass's alpha: the mean of its pixels' share of the picture. */
    private static final float ALPHA = 117 / 255F;

    @Test
    void redGlassLetsRedThroughAndLittleElse() {
        int tint = GlassTints.tint(new float[] {153 / 255F, 51 / 255F, 51 / 255F, ALPHA, 0F});
        assertEquals(0xFF, tint >>> 24, "marked as a tint");
        int red = tint >> 16 & 0xFF;
        int green = tint >> 8 & 0xFF;
        assertEquals(green, tint & 0xFF, "green and blue alike, as in the glass");
        assertTrue(red > 190 && green < 90, "red " + red + ", green " + green);
    }

    @Test
    void darkGlassDimsWhereWhiteGlassBarelyDoes() {
        int black = GlassTints.tint(new float[] {25 / 255F, 25 / 255F, 25 / 255F, ALPHA, 0F});
        int white = GlassTints.tint(new float[] {250 / 255F, 250 / 255F, 250 / 255F, ALPHA, 0F});
        assertEquals(black >> 8 & 0xFF, black & 0xFF, "a grey, no hue");
        assertTrue((black & 0xFF) < 160, "black glass dims to " + (black & 0xFF));
        assertTrue((white & 0xFF) > 245, "white glass keeps " + (white & 0xFF));
    }

    @Test
    void glassThatShowsLittleTintsLittle() {
        int faint = GlassTints.tint(new float[] {153 / 255F, 51 / 255F, 51 / 255F, 0.05F, 0F});
        assertTrue((faint >> 8 & 0xFF) > 220, "green kept " + (faint >> 8 & 0xFF));
    }
}
